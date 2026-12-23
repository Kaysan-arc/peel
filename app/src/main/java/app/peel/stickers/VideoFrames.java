package app.peel.stickers;

import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.graphics.Rect;
import android.media.Image;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaExtractor;
import android.media.MediaFormat;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

/** Decodes a video front to back, which is far quicker than seeking to each frame. */
final class VideoFrames {
    interface PacketSource {
        /** Fills the buffer and returns the packet's time, or -1 at the end. */
        long next(ByteBuffer buffer) throws IOException;
    }

    interface FrameSink {
        /** Returns false to stop early. */
        boolean frame(Image image, long time) throws IOException;
    }

    private VideoFrames() {
    }

    static List<WebpWriter.Frame> fromFile(String path, int maxFrames, int maxDurationMs, @androidx.annotation.Nullable Edit edit) throws IOException {
        MediaExtractor extractor = new MediaExtractor();
        try {
            extractor.setDataSource(path);
            MediaFormat format = null;
            for (int i = 0; i < extractor.getTrackCount() && format == null; i++) {
                String mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("video/")) {
                    format = extractor.getTrackFormat(i);
                    extractor.selectTrack(i);
                }
            }
            if (format == null) {
                throw new IOException("no video in this file");
            }
            boolean hdr = format.containsKey(MediaFormat.KEY_COLOR_TRANSFER) && format.getInteger(MediaFormat.KEY_COLOR_TRANSFER) >= MediaFormat.COLOR_TRANSFER_ST2084;
            if (hdr) {
                throw new IOException("HDR video"); // the caller's slower reader handles its colours
            }
            int rotation = format.containsKey(MediaFormat.KEY_ROTATION) ? format.getInteger(MediaFormat.KEY_ROTATION) : 0;
            long lengthUs = format.containsKey(MediaFormat.KEY_DURATION) ? format.getLong(MediaFormat.KEY_DURATION) : maxDurationMs * 1000L;
            long startUs = edit == null ? 0 : Math.min(edit.startMs * 1000L, Math.max(0, lengthUs - 200000));
            long endUs = Math.min(lengthUs - startUs, (edit == null ? maxDurationMs : edit.lengthMs()) * 1000L); // counted from the start
            if (startUs > 0) {
                extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
            }
            int wanted = Math.max(2, Math.min(maxFrames, (int) (endUs / 83000)));
            long gap = Math.max(1, endUs / wanted);
            List<Bitmap> bitmaps = new ArrayList<>();
            List<Long> times = new ArrayList<>();
            int[] size = new int[2];
            decode(format, null, buffer -> {
                int read = extractor.readSampleData(buffer, 0);
                if (read < 0) {
                    return -1;
                }
                buffer.position(read);
                long time = Math.max(0, extractor.getSampleTime());
                extractor.advance();
                return time;
            }, (image, at) -> {
                long time = at - startUs;
                if (time < -1000) {
                    return true; // still on the way to the chosen part
                }
                time = Math.max(0, time);
                if (time >= endUs || bitmaps.size() >= wanted) {
                    return false;
                }
                if (time + 1000 >= bitmaps.size() * gap) {
                    int stride = Math.max(1, Math.max(image.getCropRect().width(), image.getCropRect().height()) / (edit != null && edit.raw ? Edit.PREVIEW_SIZE : WebpWriter.SIZE * 2));
                    int[] pixels = toRgb(image, stride, size);
                    Bitmap raw = Bitmap.createBitmap(pixels, size[0], size[1], Bitmap.Config.ARGB_8888);
                    if (rotation != 0) {
                        Matrix turn = new Matrix();
                        turn.postRotate(rotation);
                        raw = Bitmap.createBitmap(raw, 0, 0, raw.getWidth(), raw.getHeight(), turn, true);
                    }
                    bitmaps.add(StickerConverter.fit(raw, edit));
                    times.add(time);
                }
                return true;
            });
            if (bitmaps.isEmpty()) {
                throw new IOException("video could not be read");
            }
            List<WebpWriter.Frame> frames = new ArrayList<>();
            for (int i = 0; i < bitmaps.size(); i++) {
                long to = i + 1 < bitmaps.size() ? times.get(i + 1) : Math.max(endUs, times.get(i) + 20000);
                frames.add(new WebpWriter.Frame(bitmaps.get(i), (int) Math.max(20, (to - times.get(i)) / 1000)));
            }
            return frames;
        } finally {
            extractor.release();
        }
    }

    static void decode(MediaFormat format, String preferredCodec, PacketSource source, FrameSink sink) throws IOException {
        format.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible);
        MediaCodec codec = null;
        try {
            if (preferredCodec != null) {
                try {
                    codec = MediaCodec.createByCodecName(preferredCodec);
                } catch (IOException | IllegalArgumentException ignored) {
                    // use whatever the phone offers
                }
            }
            if (codec == null) {
                codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME));
            }
            codec.configure(format, null, null, 0);
            codec.start();
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean fed = false;
            long lastProgress = android.os.SystemClock.uptimeMillis();
            while (true) {
                int in = -1;
                while (!fed && (in = codec.dequeueInputBuffer(0)) >= 0) {
                    ByteBuffer buffer = codec.getInputBuffer(in);
                    buffer.clear();
                    long time = source.next(buffer);
                    fed = time < 0;
                    codec.queueInputBuffer(in, 0, fed ? 0 : buffer.position(), fed ? 0 : time, fed ? MediaCodec.BUFFER_FLAG_END_OF_STREAM : 0);
                }
                int out = codec.dequeueOutputBuffer(info, 5000);
                if (out >= 0) {
                    lastProgress = android.os.SystemClock.uptimeMillis();
                    boolean more = true;
                    if (info.size > 0) {
                        Image image = codec.getOutputImage(out);
                        if (image == null) {
                            throw new IOException("video format not supported");
                        }
                        more = sink.frame(image, info.presentationTimeUs);
                        image.close();
                    }
                    codec.releaseOutputBuffer(out, false);
                    if (!more || (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        return;
                    }
                } else if (android.os.SystemClock.uptimeMillis() - lastProgress > 10000) {
                    throw new IOException("video took too long to read");
                }
            }
        } catch (IllegalStateException e) {
            throw new IOException("video could not be read", e);
        } finally {
            if (codec != null) {
                codec.release();
            }
        }
    }

    static byte[] bytes(Image.Plane plane) {
        ByteBuffer buffer = plane.getBuffer();
        byte[] data = new byte[buffer.remaining()];
        buffer.get(data);
        return data;
    }

    /** Converts to RGB, keeping every stride-th pixel. */
    static int[] toRgb(Image image, int stride, int[] size) throws IOException {
        if (image.getFormat() != android.graphics.ImageFormat.YUV_420_888) {
            throw new IOException("video format not supported");
        }
        Rect crop = image.getCropRect();
        int w = crop.width() / stride;
        int h = crop.height() / stride;
        size[0] = w;
        size[1] = h;
        Image.Plane[] planes = image.getPlanes();
        byte[] ys = bytes(planes[0]);
        byte[] us = bytes(planes[1]);
        byte[] vs = bytes(planes[2]);
        int yRow = planes[0].getRowStride();
        int yPixel = planes[0].getPixelStride();
        int uvRow = planes[1].getRowStride();
        int uvPixel = planes[1].getPixelStride();
        boolean hd = crop.height() >= 720 && crop.width() >= 720; // HD video uses BT.709 colours
        int rv = hd ? 1836 : 1634;
        int gv = hd ? 546 : 833;
        int gu = hd ? 218 : 400;
        int bu = hd ? 2163 : 2066;
        int[] out = new int[w * h];
        for (int j = 0; j < h; j++) {
            int sy = j * stride + crop.top;
            for (int i = 0; i < w; i++) {
                int sx = i * stride + crop.left;
                int y = 1192 * ((ys[sy * yRow + sx * yPixel] & 0xFF) - 16);
                int uv = (sy >> 1) * uvRow + (sx >> 1) * uvPixel;
                int u = (us[uv] & 0xFF) - 128;
                int v = (vs[uv] & 0xFF) - 128;
                out[j * w + i] = 0xFF000000 | clamp(y + rv * v) << 16 | clamp(y - gv * v - gu * u) << 8 | clamp(y + bu * u);
            }
        }
        return out;
    }

    private static int clamp(int value) {
        int v = value >> 10;
        return v < 0 ? 0 : Math.min(v, 255);
    }
}
