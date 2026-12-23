package app.peel.stickers;

import android.graphics.Bitmap;
import android.graphics.Rect;
import android.net.Uri;

import com.facebook.cache.common.CacheKey;
import com.facebook.cache.common.SimpleCacheKey;
import com.facebook.common.references.CloseableReference;
import com.facebook.drawee.backends.pipeline.Fresco;
import com.facebook.drawee.view.SimpleDraweeView;
import com.facebook.imagepipeline.bitmaps.PlatformBitmapFactory;
import com.facebook.imagepipeline.common.ImageDecodeOptions;
import com.facebook.imagepipeline.request.BasePostprocessor;
import com.facebook.imagepipeline.request.ImageRequestBuilder;

/**
 * Shows the first picture of a sticker. It is unpacked and made small in the background: left to
 * itself, an animated sticker is unpacked in full while the screen is being drawn, and scrolling lags.
 */
final class Thumbnail {
    private Thumbnail() {
    }

    /** Leaves the view alone if it already shows this. */
    static void show(SimpleDraweeView view, Uri sticker, int size) {
        String key = sticker + " " + size;
        if (key.equals(view.getTag())) {
            return;
        }
        view.setTag(key);
        view.setController(Fresco.newDraweeControllerBuilder()
                .setOldController(view.getController())
                .setImageRequest(ImageRequestBuilder.newBuilderWithSource(sticker)
                        .setImageDecodeOptions(ImageDecodeOptions.newBuilder().setForceStaticImage(true).build())
                        .setPostprocessor(new Shrink(size))
                        .build())
                .build());
    }

    private static final class Shrink extends BasePostprocessor {
        private final int size;

        Shrink(int size) {
            this.size = size;
        }

        @Override
        public CloseableReference<Bitmap> process(Bitmap source, PlatformBitmapFactory factory) {
            float scale = Math.min(1, size / (float) Math.max(source.getWidth(), source.getHeight()));
            int width = Math.max(1, Math.round(source.getWidth() * scale)), height = Math.max(1, Math.round(source.getHeight() * scale));
            Bitmap half = source; // by halves, or small pictures get rough
            while (half.getWidth() >= width * 2 && half.getHeight() >= height * 2) {
                half = Bitmap.createScaledBitmap(half, half.getWidth() / 2, half.getHeight() / 2, true);
            }
            CloseableReference<Bitmap> small = factory.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            try {
                new android.graphics.Canvas(small.get()).drawBitmap(half, null, new Rect(0, 0, width, height), new android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG));
                return CloseableReference.cloneOrNull(small);
            } finally {
                CloseableReference.closeSafely(small);
            }
        }

        @Override
        public CacheKey getPostprocessorCacheKey() {
            return new SimpleCacheKey("small " + size);
        }
    }
}
