package app.peel.stickers;

import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.util.Size;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.facebook.drawee.view.SimpleDraweeView;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.IntConsumer;

/** Shows the chosen photos and clips, so nobody has to remember what they picked. */
final class ChosenAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
    private static final ExecutorService LOADER = Executors.newFixedThreadPool(2);
    private static final LruCache<Uri, Bitmap> SEEN = new LruCache<>(60);
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final MakePackActivity activity;
    private final List<Uri> files;
    private final List<Edit> edits;
    private final IntConsumer onTap;

    ChosenAdapter(MakePackActivity activity, List<Uri> files, List<Edit> edits, IntConsumer onTap) {
        this.activity = activity;
        this.files = files;
        this.edits = edits;
        this.onTap = onTap;
    }

    @Override
    public int getItemCount() {
        return files.size();
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
        SimpleDraweeView picture = new SimpleDraweeView(activity) {
            @Override
            protected void onMeasure(int width, int height) {
                super.onMeasure(width, width);
            }
        };
        int space = Math.round(5 * activity.getResources().getDisplayMetrics().density);
        RecyclerView.LayoutParams place = new RecyclerView.LayoutParams(-1, -2);
        place.setMargins(space, space, space, space);
        picture.setLayoutParams(place);
        picture.setBackgroundResource(R.drawable.tile);
        picture.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
        picture.getHierarchy().setActualImageScaleType(com.facebook.drawee.drawable.ScalingUtils.ScaleType.CENTER_CROP);
        StickerPackListAdapter.round(picture, 18);
        return new RecyclerView.ViewHolder(picture) {
        };
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        SimpleDraweeView picture = (SimpleDraweeView) holder.itemView;
        Uri file = files.get(position);
        picture.setAlpha(edits.get(position).leftOut ? .25f : 1);
        picture.setContentDescription(activity.getString(R.string.review_clips) + " " + (position + 1));
        picture.setOnClickListener(v -> {
            int now = holder.getBindingAdapterPosition();
            if (now != RecyclerView.NO_POSITION) {
                onTap.accept(now);
            }
        });
        if (file.equals(picture.getTag(R.id.chosen))) {
            return;
        }
        picture.setTag(R.id.chosen, file);
        Bitmap seen = SEEN.get(file);
        if (seen != null) {
            picture.getHierarchy().setPlaceholderImage(new android.graphics.drawable.BitmapDrawable(activity.getResources(), seen), com.facebook.drawee.drawable.ScalingUtils.ScaleType.CENTER_CROP);
            return;
        }
        picture.getHierarchy().setPlaceholderImage(null);
        LOADER.execute(() -> {
            Bitmap small = null;
            try {
                if (Build.VERSION.SDK_INT >= 29) {
                    small = activity.getContentResolver().loadThumbnail(file, new Size(320, 320), null);
                }
            } catch (java.io.IOException | RuntimeException e) {
                // the picture itself is shown instead
            }
            Bitmap got = small;
            handler.post(() -> {
                if (got != null) {
                    SEEN.put(file, got);
                }
                if (!file.equals(picture.getTag(R.id.chosen))) {
                    return;
                }
                if (got != null) {
                    picture.getHierarchy().setPlaceholderImage(new android.graphics.drawable.BitmapDrawable(activity.getResources(), got), com.facebook.drawee.drawable.ScalingUtils.ScaleType.CENTER_CROP);
                } else {
                    Thumbnail.show(picture, file, 320);
                }
            });
        });
    }
}
