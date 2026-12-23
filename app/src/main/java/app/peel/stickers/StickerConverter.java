package app.peel.stickers;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ImageDecoder;
import android.graphics.BitmapFactory;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.media.MediaMetadataRetriever;
import android.os.Build;

import androidx.annotation.Nullable;

import com.airbnb.lottie.LottieComposition;
import com.airbnb.lottie.LottieCompositionFactory;
import com.airbnb.lottie.LottieDrawable;
import com.airbnb.lottie.LottieResult;
import com.facebook.animated.gif.GifImage;
import com.facebook.animated.webp.WebPImage;
import com.facebook.imagepipeline.animated.base.AnimatedDrawableFrameInfo;
import com.facebook.imagepipeline.animated.base.AnimatedImage;
import com.facebook.imagepipeline.animated.base.AnimatedImageFrame;
import com.facebook.imagepipeline.common.ImageDecodeOptions;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.zip.GZIPInputStream;

/** Turns pictures, GIFs, videos and Telegram stickers into 512x512 frames. */
final class StickerConverter {
    private static final int SIZE = WebpWriter.SIZE;
    private static final int MAX_FRAMES = 50;
    private static final int MAX_DURATION_MS = 9500;

    private StickerConverter() {
    }

    /** Reads a file as sticker frames, with the person's changes if there are any. */
    static List<WebpWriter.Frame> decode(byte[] data, File tempDir, @Nullable Edit edit) throws IOException {
        if (data.length < 16) {
            throw new IOException("file is empty");
        }
        if (starts(data, 0, "GIF8")) {
            return animated(GifImage.createFromByteArray(data), edit);
        }
        if (starts(data, 0, "RIFF") && starts(data, 8, "WEBP") && starts(data, 12, "VP8X") && (data[20] & 0x02) != 0) {
            return animated(WebPImage.createFromByteArray(data, ImageDecodeOptions.defaults()), edit);
        }
        if ((data[0] & 0xFF) == 0x1F && (data[1] & 0xFF) == 0x8B) {
            return change(lottie(data), edit);
        }
        if ((data[0] & 0xFF) == 0x1A && (data[1] & 0xFF) == 0x45) {
            List<WebpWriter.Frame> frames = WebmAlphaDecoder.decode(data, MAX_FRAMES, MAX_DURATION_MS);
            return frames != null ? change(frames, edit) : video(data, tempDir, edit);
        }
        boolean heif = starts(data, 8, "hei") || starts(data, 8, "hev") || starts(data, 8, "mif") || starts(data, 8, "msf") || starts(data, 8, "avi");
        if (starts(data, 4, "ftyp") && !heif) {
            return video(data, tempDir, edit);
        }
        return Collections.singletonList(new WebpWriter.Frame(fit(still(data), edit), 0));
    }

    /** How long a GIF or moving WebP lasts, or 0. */
    static int durationMs(byte[] data) {
        AnimatedImage image = starts(data, 0, "GIF8") ? GifImage.createFromByteArray(data)
                : starts(data, 0, "RIFF") && starts(data, 12, "VP8X") && (data[20] & 0x02) != 0 ? WebPImage.createFromByteArray(data, ImageDecodeOptions.defaults()) : null;
        int total = 0;
        if (image != null) {
            for (int duration : image.getFrameDurations()) {
                total += duration < 20 ? 100 : duration;
            }
        }
        return total;
    }

    /** Applies changes to frames that already are 512x512. */
    private static List<WebpWriter.Frame> change(List<WebpWriter.Frame> frames, @Nullable Edit edit) {
        if (edit == null) {
            return frames;
        }
        List<WebpWriter.Frame> out = new ArrayList<>();
        int time = 0;
        for (WebpWriter.Frame frame : frames) {
            if (time >= edit.startMs && time < edit.startMs + edit.lengthMs() || time == 0 && frames.size() == 1) {
                out.add(new WebpWriter.Frame(edit.render(frame.bitmap), frame.durationMs));
            }
            time += frame.durationMs;
        }
        return out.isEmpty() ? Collections.singletonList(new WebpWriter.Frame(edit.render(frames.get(frames.size() - 1).bitmap), 0)) : out;
    }

    static Bitmap fit(Bitmap source, @Nullable Edit edit) {
        return edit == null ? fit(source) : edit.render(source);
    }

    private static Bitmap still(byte[] data) throws IOException {
        if (Build.VERSION.SDK_INT >= 28) {
            return ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(data)), (decoder, info, source) -> {
                decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                int longest = Math.max(info.getSize().getWidth(), info.getSize().getHeight());
                decoder.setTargetSampleSize(Math.max(1, longest / (SIZE * 2)));
            });
        }
        Bitmap bitmap = BitmapFactory.decodeByteArray(data, 0, data.length);
        if (bitmap == null) {
            throw new IOException("not a picture or video");
        }
        return bitmap;
    }

    /** Centres a picture on a see-through 512x512 square. */
    static Bitmap fit(Bitmap source) {
        Bitmap out = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888);
        new Canvas(out).drawBitmap(source, null, fitRect(source.getWidth(), source.getHeight()), new Paint(Paint.FILTER_BITMAP_FLAG));
        return out;
    }

    private static Rect fitRect(int width, int height) {
        float scale = (float) SIZE / Math.max(width, height);
        int w = Math.max(1, Math.round(width * scale));
        int h = Math.max(1, Math.round(height * scale));
        int x = (SIZE - w) / 2;
        int y = (SIZE - h) / 2;
        return new Rect(x, y, x + w, y + h);
    }

    private static final int MAX_FRAMES_AGAIN = 100; // finished stickers keep their smoothness when edited

    private static List<WebpWriter.Frame> animated(AnimatedImage image, @Nullable Edit edit) throws IOException {
        int[] durations = image.getFrameDurations();
        for (int i = 0; i < durations.length; i++) {
            durations[i] = durations[i] < 20 ? 100 : durations[i];
        }
        int first = 0;
        for (int skipped = 0; edit != null && first < durations.length - 1 && skipped + durations[first] <= edit.startMs; first++) {
            skipped += durations[first];
        }
        int longest = edit == null ? MAX_DURATION_MS : edit.lengthMs();
        int count = 0;
        int total = 0;
        for (int i = first; i < durations.length; i++) {
            if (count > 0 && total + durations[i] > longest) {
                break;
            }
            total += Math.min(durations[i], MAX_DURATION_MS);
            count++;
        }
        int most = image instanceof WebPImage && edit != null && !edit.raw ? MAX_FRAMES_AGAIN : MAX_FRAMES;
        int step = Math.max(1, (count + most - 1) / most);
        Bitmap screen = Bitmap.createBitmap(image.getWidth(), image.getHeight(), Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(screen);
        Paint clear = new Paint();
        clear.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR));
        List<WebpWriter.Frame> frames = new ArrayList<>();
        for (int i = 0; i < first + count; i++) {
            AnimatedDrawableFrameInfo info = image.getFrameInfo(i);
            Rect area = new Rect(info.xOffset, info.yOffset, info.xOffset + info.width, info.yOffset + info.height);
            Bitmap before = info.disposalMethod == AnimatedDrawableFrameInfo.DisposalMethod.DISPOSE_TO_PREVIOUS ? screen.copy(Bitmap.Config.ARGB_8888, false) : null;
            Bitmap part = Bitmap.createBitmap(info.width, info.height, Bitmap.Config.ARGB_8888);
            AnimatedImageFrame frame = image.getFrame(i);
            try {
                frame.renderFrame(info.width, info.height, part);
            } finally {
                frame.dispose();
            }
            if (info.blendOperation == AnimatedDrawableFrameInfo.BlendOperation.NO_BLEND) {
                canvas.drawRect(area, clear);
            }
            canvas.drawBitmap(part, info.xOffset, info.yOffset, null);
            part.recycle();
            if (i >= first && (i - first) % step == 0) {
                int duration = 0;
                for (int j = i; j < Math.min(i + step, first + count); j++) {
                    duration += Math.min(durations[j], MAX_DURATION_MS);
                }
                frames.add(new WebpWriter.Frame(fit(screen, edit), duration));
            }
            if (info.disposalMethod == AnimatedDrawableFrameInfo.DisposalMethod.DISPOSE_TO_BACKGROUND) {
                canvas.drawRect(area, clear);
            } else if (before != null) {
                canvas.drawColor(0, PorterDuff.Mode.CLEAR);
                canvas.drawBitmap(before, 0, 0, null);
                before.recycle();
            }
        }
        screen.recycle();
        if (frames.isEmpty()) {
            throw new IOException("animation has no frames");
        }
        return frames;
    }

    private static List<WebpWriter.Frame> lottie(byte[] data) throws IOException {
        LottieResult<LottieComposition> result = LottieCompositionFactory.fromJsonInputStreamSync(new GZIPInputStream(new ByteArrayInputStream(data)), null);
        LottieComposition composition = result.getValue();
        if (composition == null) {
            throw new IOException("animated sticker could not be read");
        }
        LottieDrawable drawable = new LottieDrawable();
        drawable.setComposition(composition);
        // Lottie sizes grow with the screen's density, so scale back to exactly 512.
        Rect natural = composition.getBounds();
        float scale = (float) SIZE / Math.max(natural.width(), natural.height());
        drawable.setScale(scale);
        float left = (SIZE - natural.width() * scale) / 2;
        float top = (SIZE - natural.height() * scale) / 2;
        int duration = Math.min(MAX_DURATION_MS, Math.max(100, (int) composition.getDuration()));
        int count = Math.max(2, Math.min(40, duration / 66));
        List<WebpWriter.Frame> frames = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            drawable.setProgress((float) i / count);
            Bitmap bitmap = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bitmap);
            canvas.translate(left, top);
            drawable.draw(canvas);
            frames.add(new WebpWriter.Frame(bitmap, duration / count));
        }
        return frames;
    }

    private static List<WebpWriter.Frame> video(byte[] data, File tempDir, @Nullable Edit edit) throws IOException {
        File temp = File.createTempFile("video", null, tempDir);
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        try {
            try (FileOutputStream out = new FileOutputStream(temp)) {
                out.write(data);
            }
            try {
                return VideoFrames.fromFile(temp.getPath(), MAX_FRAMES, MAX_DURATION_MS, edit);
            } catch (IOException | RuntimeException e) {
                android.util.Log.w("StickerConverter", "using the slower video reader", e);
            }
            retriever.setDataSource(temp.getPath());
            String length = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            int all = Math.max(100, length == null ? 1000 : Integer.parseInt(length));
            int start = edit == null ? 0 : Math.min(edit.startMs, all - 100);
            int duration = Math.min(edit == null ? MAX_DURATION_MS : edit.lengthMs(), all - start);
            int count = Math.max(2, Math.min(MAX_FRAMES, duration / 83));
            List<WebpWriter.Frame> frames = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                Bitmap bitmap = retriever.getScaledFrameAtTime(1000L * start + 1000L * duration * i / count, MediaMetadataRetriever.OPTION_CLOSEST, edit == null ? SIZE : SIZE * 2, edit == null ? SIZE : SIZE * 2);
                if (bitmap != null) {
                    frames.add(new WebpWriter.Frame(fit(bitmap, edit), duration / count));
                }
            }
            if (frames.isEmpty()) {
                throw new IOException("video could not be read");
            }
            return frames;
        } catch (RuntimeException e) {
            throw new IOException("video could not be read", e);
        } finally {
            retriever.release();
            temp.delete();
        }
    }

    private static boolean starts(byte[] data, int offset, String text) {
        for (int i = 0; i < text.length(); i++) {
            if (offset + i >= data.length || data[offset + i] != text.charAt(i)) {
                return false;
            }
        }
        return true;
    }
}
