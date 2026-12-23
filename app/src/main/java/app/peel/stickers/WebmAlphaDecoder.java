package app.peel.stickers;

import android.graphics.Bitmap;
import android.graphics.Rect;
import android.media.Image;
import android.media.MediaFormat;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Decodes see-through VP9 WebM stickers. Android's own video reader drops the transparency. */
final class WebmAlphaDecoder {
    private static final String VP9 = "video/x-vnd.on2.vp9";
    private final byte[] data;
    private final List<byte[]> color = new ArrayList<>();
    private final List<byte[]> alpha = new ArrayList<>();
    private final List<Long> times = new ArrayList<>();
    private int width;
    private int height;
    private long clusterTime;
    private byte[] pendingBlock;
    private byte[] pendingAlpha;
    private long pendingTime;

    private WebmAlphaDecoder(byte[] data) {
        this.data = data;
    }

    /** Returns null when the file has no transparency layer. */
    static List<WebpWriter.Frame> decode(byte[] data, int maxFrames, int maxDurationMs) throws IOException {
        WebmAlphaDecoder decoder = new WebmAlphaDecoder(data);
        decoder.parse(0, data.length);
        if (decoder.color.isEmpty() || decoder.alpha.contains(null) || decoder.width <= 0 || decoder.height <= 0) {
            return null;
        }
        return decoder.run(maxFrames, maxDurationMs);
    }

    private void parse(int start, int end) {
        int pos = start;
        while (pos < end) {
            int idLength = Integer.numberOfLeadingZeros(data[pos] & 0xFF) - 23;
            if (idLength > 4 || pos + idLength >= end) {
                return;
            }
            long id = number(pos, idLength);
            pos += idLength;
            int sizeLength = Integer.numberOfLeadingZeros(data[pos] & 0xFF) - 23;
            if (sizeLength > 8 || pos + sizeLength > end) {
                return;
            }
            long mask = (1L << (7 * sizeLength)) - 1;
            long size = number(pos, sizeLength) & mask;
            pos += sizeLength;
            int stop = size == mask ? end : (int) Math.min(end, pos + size);
            if (id == 0x18538067L || id == 0x1F43B675L || id == 0x1654AE6BL || id == 0xAEL || id == 0xE0L || id == 0x75A1L || id == 0xA6L) {
                parse(pos, stop);
            } else if (id == 0xA0L) {
                pendingBlock = null;
                pendingAlpha = null;
                parse(pos, stop);
                addPending();
            } else if (id == 0xE7L) {
                clusterTime = number(pos, stop - pos);
            } else if (id == 0xB0L) {
                width = (int) number(pos, stop - pos);
            } else if (id == 0xBAL) {
                height = (int) number(pos, stop - pos);
            } else if (id == 0xA5L) {
                pendingAlpha = java.util.Arrays.copyOfRange(data, pos, stop);
            } else if ((id == 0xA1L || id == 0xA3L) && stop - pos > 4) {
                int track = Integer.numberOfLeadingZeros(data[pos] & 0xFF) - 23;
                pendingTime = clusterTime + (short) ((data[pos + track] & 0xFF) << 8 | data[pos + track + 1] & 0xFF);
                pendingBlock = java.util.Arrays.copyOfRange(data, pos + track + 3, stop);
                if (id == 0xA3L) {
                    pendingAlpha = null;
                    addPending();
                }
            }
            pos = stop;
        }
    }

    private void addPending() {
        if (pendingBlock != null) {
            color.add(pendingBlock);
            alpha.add(pendingAlpha);
            times.add(pendingTime);
            pendingBlock = null;
        }
    }

    private long number(int pos, int length) {
        long value = 0;
        for (int i = 0; i < length; i++) {
            value = value << 8 | data[pos + i] & 0xFF;
        }
        return value;
    }

    private List<WebpWriter.Frame> run(int maxFrames, int maxDurationMs) throws IOException {
        int count = 0;
        while (count < times.size() && times.get(count) - times.get(0) < maxDurationMs) {
            count++;
        }
        int step = Math.max(1, (count + maxFrames - 1) / maxFrames);
        int kept = (count + step - 1) / step;
        int[][] pixels = new int[kept][];
        int[] size = new int[2];
        decodeStream(color.subList(0, count), step, pixels, false, size);
        decodeStream(alpha.subList(0, count), step, pixels, true, size);
        List<WebpWriter.Frame> frames = new ArrayList<>();
        for (int i = 0; i < kept; i++) {
            if (pixels[i] == null) {
                continue;
            }
            Bitmap raw = Bitmap.createBitmap(pixels[i], size[0], size[1], Bitmap.Config.ARGB_8888);
            pixels[i] = null;
            long from = times.get(i * step);
            int next = Math.min((i + 1) * step, count);
            long to = next < times.size() ? times.get(next) : from + 33L * step;
            frames.add(new WebpWriter.Frame(StickerConverter.fit(raw), (int) Math.max(20, to - from)));
        }
        if (frames.isEmpty()) {
            throw new IOException("video sticker could not be read");
        }
        return frames;
    }

    private void decodeStream(List<byte[]> packets, int step, int[][] pixels, boolean isAlpha, int[] size) throws IOException {
        int[] next = {0};
        VideoFrames.decode(MediaFormat.createVideoFormat(VP9, width, height), "c2.android.vp9.decoder", buffer -> {
            if (next[0] == packets.size()) {
                return -1;
            }
            buffer.put(packets.get(next[0]));
            return next[0]++;
        }, (image, time) -> {
            int index = (int) time;
            if (index % step == 0 && index / step < pixels.length) {
                if (!isAlpha) {
                    pixels[index / step] = VideoFrames.toRgb(image, 1, size);
                } else if (pixels[index / step] != null) {
                    applyAlpha(image, pixels[index / step]);
                }
            }
            return true;
        });
    }

    private static void applyAlpha(Image image, int[] target) {
        Rect crop = image.getCropRect();
        int w = crop.width();
        if (w * crop.height() != target.length) {
            return;
        }
        byte[] plane = VideoFrames.bytes(image.getPlanes()[0]);
        int row = image.getPlanes()[0].getRowStride();
        int pixel = image.getPlanes()[0].getPixelStride();
        for (int i = 0; i < target.length; i++) {
            int a = plane[(i / w + crop.top) * row + (i % w + crop.left) * pixel] & 0xFF;
            target[i] = target[i] & 0xFFFFFF | a << 24;
        }
    }
}
