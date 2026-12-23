package app.peel.stickers;

import android.graphics.Bitmap;
import android.graphics.Rect;
import android.os.Build;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Encodes frames into a static or animated WebP that fits WhatsApp's size limits. */
final class WebpWriter {
    static final int SIZE = 512;
    private static final int STATIC_LIMIT = 98 * 1024;
    private static final int ANIMATED_LIMIT = 490 * 1024;
    private static final int[] QUALITIES = {75, 50, 30, 15, 5};

    static final class Frame {
        final Bitmap bitmap;
        final int durationMs;

        Frame(Bitmap bitmap, int durationMs) {
            this.bitmap = bitmap;
            this.durationMs = durationMs;
        }
    }

    private WebpWriter() {
    }

    static byte[] writeStatic(Bitmap bitmap) throws IOException {
        for (int quality : new int[]{90, 75, 50, 30, 15, 5, 0}) {
            byte[] data = encode(bitmap, quality);
            if (data.length <= STATIC_LIMIT) {
                return data;
            }
        }
        throw new IOException("picture is too detailed to fit");
    }

    static byte[] writeAnimated(List<Frame> frames) throws IOException {
        List<Frame> current = frames;
        if (current.size() == 1) {
            Bitmap only = current.get(0).bitmap;
            current = new ArrayList<>();
            current.add(new Frame(only, 500));
            current.add(new Frame(only, 500));
        }
        current = mergeRepeats(current);
        double[] averages = new double[QUALITIES.length]; // bytes per frame, measured once per quality
        while (true) {
            for (int q = 0; q < QUALITIES.length; q++) {
                if (averages[q] == 0) {
                    averages[q] = averageSize(current, QUALITIES[q]);
                }
                if (averages[q] * current.size() > ANIMATED_LIMIT * 1.05) {
                    continue; // clearly too big, so don't encode every frame to find out
                }
                byte[] data = tryAnimated(current, QUALITIES[q]);
                if (data != null) {
                    return data;
                }
            }
            if (current.size() <= 2) {
                throw new IOException("animation is too big to fit");
            }
            current = halve(current);
        }
    }

    /** Whether a file already meets WhatsApp's rules, so it can be used untouched. */
    static boolean isReady(byte[] data, List<Frame> frames) {
        if (data.length < 30 || data[0] != 'R' || data[8] != 'W' || data[9] != 'E' || data[10] != 'B' || data[11] != 'P') {
            return false;
        }
        if (frames.size() == 1) {
            android.graphics.BitmapFactory.Options size = new android.graphics.BitmapFactory.Options();
            size.inJustDecodeBounds = true;
            android.graphics.BitmapFactory.decodeByteArray(data, 0, data.length, size);
            return data.length <= STATIC_LIMIT && size.outWidth == SIZE && size.outHeight == SIZE;
        }
        if (data.length > ANIMATED_LIMIT) {
            return false;
        }
        com.facebook.animated.webp.WebPImage image = com.facebook.animated.webp.WebPImage.createFromByteArray(data, com.facebook.imagepipeline.common.ImageDecodeOptions.defaults());
        try {
            int total = 0;
            for (int duration : image.getFrameDurations()) {
                if (duration < 8) {
                    return false;
                }
                total += duration;
            }
            return image.getWidth() == SIZE && image.getHeight() == SIZE && total <= 10000;
        } finally {
            image.dispose();
        }
    }

    /** Turns runs of identical frames into one longer frame. */
    private static List<Frame> mergeRepeats(List<Frame> frames) {
        List<Frame> out = new ArrayList<>();
        for (Frame frame : frames) {
            Frame last = out.isEmpty() ? null : out.get(out.size() - 1);
            if (last != null && last.bitmap.sameAs(frame.bitmap)) {
                out.set(out.size() - 1, new Frame(last.bitmap, last.durationMs + frame.durationMs));
            } else {
                out.add(frame);
            }
        }
        if (out.size() == 1) { // it has to stay an animation
            Frame only = out.get(0);
            out.set(0, new Frame(only.bitmap, only.durationMs / 2));
            out.add(new Frame(only.bitmap, only.durationMs - only.durationMs / 2));
        }
        return out;
    }

    /** Average encoded size, from a few evenly spread frames. */
    private static double averageSize(List<Frame> frames, int quality) throws IOException {
        int samples = Math.min(4, frames.size());
        long total = 0;
        for (int i = 0; i < samples; i++) {
            Bitmap bitmap = frames.get((2 * i + 1) * frames.size() / (2 * samples)).bitmap;
            total += encode(crop(bitmap, visible(bitmap)), quality).length;
        }
        return (double) total / samples;
    }

    /** The part of a frame that isn't see-through, starting on even pixels as WebP requires. */
    private static Rect visible(Bitmap bitmap) {
        int width = bitmap.getWidth();
        int height = bitmap.getHeight();
        int[] pixels = new int[width * height];
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height);
        int left = width;
        int right = -1;
        int top = -1;
        int bottom = -1;
        for (int y = 0; y < height; y++) {
            int from = y * width;
            int x = 0;
            while (x < width && pixels[from + x] >>> 24 == 0) {
                x++;
            }
            if (x == width) {
                continue;
            }
            int end = width - 1;
            while (pixels[from + end] >>> 24 == 0) {
                end--;
            }
            left = Math.min(left, x);
            right = Math.max(right, end);
            top = top < 0 ? y : top;
            bottom = y;
        }
        return right < 0 ? new Rect(0, 0, 2, 2) : new Rect(left & ~1, top & ~1, right + 1, bottom + 1);
    }

    private static Bitmap crop(Bitmap bitmap, Rect area) {
        return area.width() == bitmap.getWidth() && area.height() == bitmap.getHeight() ? bitmap : Bitmap.createBitmap(bitmap, area.left, area.top, area.width(), area.height());
    }

    private static List<Frame> halve(List<Frame> frames) {
        List<Frame> out = new ArrayList<>();
        for (int i = 0; i < frames.size(); i += 2) {
            int duration = frames.get(i).durationMs;
            if (i + 1 < frames.size()) {
                duration += frames.get(i + 1).durationMs;
            }
            out.add(new Frame(frames.get(i).bitmap, duration));
        }
        if (out.size() < 2) {
            out.add(frames.get(frames.size() - 1));
        }
        return out;
    }

    private static byte[] tryAnimated(List<Frame> frames, int quality) throws IOException {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        body.write(new byte[]{'W', 'E', 'B', 'P'});
        ByteArrayOutputStream vp8x = new ByteArrayOutputStream();
        put(vp8x, 0x02 | 0x10, 4); // animation + alpha
        put(vp8x, SIZE - 1, 3);
        put(vp8x, SIZE - 1, 3);
        chunk(body, "VP8X", vp8x.toByteArray());
        chunk(body, "ANIM", new byte[6]); // transparent background, loop forever
        for (Frame frame : frames) {
            ByteArrayOutputStream anmf = new ByteArrayOutputStream();
            Rect area = visible(frame.bitmap);
            put(anmf, area.left / 2, 3);
            put(anmf, area.top / 2, 3);
            put(anmf, area.width() - 1, 3);
            put(anmf, area.height() - 1, 3);
            put(anmf, Math.max(frame.durationMs, 20), 3);
            anmf.write(0x03); // clear this frame before the next one, and don't blend
            copyImageChunks(encode(crop(frame.bitmap, area), quality), anmf);
            chunk(body, "ANMF", anmf.toByteArray());
            if (body.size() > ANIMATED_LIMIT) {
                return null;
            }
        }
        ByteArrayOutputStream file = new ByteArrayOutputStream();
        file.write(new byte[]{'R', 'I', 'F', 'F'});
        put(file, body.size(), 4);
        body.writeTo(file);
        return file.toByteArray();
    }

    @SuppressWarnings("deprecation")
    private static byte[] encode(Bitmap bitmap, int quality) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Bitmap.CompressFormat format = Build.VERSION.SDK_INT >= 30 ? Bitmap.CompressFormat.WEBP_LOSSY : Bitmap.CompressFormat.WEBP;
        if (!bitmap.compress(format, quality, out)) {
            throw new IOException("could not encode picture");
        }
        return out.toByteArray();
    }

    private static void copyImageChunks(byte[] webp, ByteArrayOutputStream out) {
        int pos = 12;
        while (pos + 8 <= webp.length) {
            String id = new String(webp, pos, 4, java.nio.charset.StandardCharsets.US_ASCII);
            int size = (webp[pos + 4] & 0xFF) | (webp[pos + 5] & 0xFF) << 8 | (webp[pos + 6] & 0xFF) << 16 | (webp[pos + 7] & 0xFF) << 24;
            int padded = 8 + size + (size & 1);
            if (id.equals("ALPH") || id.equals("VP8 ") || id.equals("VP8L")) {
                int available = Math.min(padded, webp.length - pos);
                out.write(webp, pos, available);
                for (int i = available; i < padded; i++) {
                    out.write(0);
                }
            }
            pos += padded;
        }
    }

    private static void chunk(ByteArrayOutputStream out, String id, byte[] data) throws IOException {
        out.write(id.getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        put(out, data.length, 4);
        out.write(data);
        if ((data.length & 1) == 1) {
            out.write(0);
        }
    }

    private static void put(ByteArrayOutputStream out, int value, int bytes) {
        for (int i = 0; i < bytes; i++) {
            out.write(value >> (8 * i) & 0xFF);
        }
    }
}
