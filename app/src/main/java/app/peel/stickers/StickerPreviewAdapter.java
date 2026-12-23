/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 * All rights reserved.
 *
 * This source code is licensed under the BSD-style license found in the
 * LICENSE file in the root directory of this source tree.
 */

package app.peel.stickers;

import android.media.MediaPlayer;
import android.net.Uri;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.RecyclerView;

import com.facebook.drawee.backends.pipeline.Fresco;
import com.facebook.drawee.interfaces.DraweeController;
import com.facebook.drawee.view.SimpleDraweeView;

import java.io.IOException;

public class StickerPreviewAdapter extends RecyclerView.Adapter<StickerPreviewViewHolder> {

    private static final float COLLAPSED_STICKER_PREVIEW_BACKGROUND_ALPHA = 1f;
    private static final float EXPANDED_STICKER_PREVIEW_BACKGROUND_ALPHA = 0.2f;

    @NonNull
    private final StickerPack stickerPack;

    private int cellSize;
    private int cellMargin;
    private final int cellLimit;
    private final int cellPadding;
    private final int errorResource;
    private final SimpleDraweeView expandedStickerPreview;

    private final LayoutInflater layoutInflater;
    private RecyclerView recyclerView;
    private View clickedStickerPreview;
    @Nullable
    private MediaPlayer soundPlayer;
    private int expandedPosition;
    @Nullable
    private java.util.Set<Sticker> picked;
    @Nullable
    private Runnable onPicked;

    StickerPreviewAdapter(
            @NonNull final LayoutInflater layoutInflater,
            final int errorResource,
            final int cellSize,
            final int cellPadding,
            @NonNull final StickerPack stickerPack,
            final SimpleDraweeView expandedStickerView) {
        this.cellSize = cellSize;
        this.cellPadding = cellPadding;
        this.cellLimit = 0;
        this.layoutInflater = layoutInflater;
        this.errorResource = errorResource;
        this.stickerPack = stickerPack;
        this.expandedStickerPreview = expandedStickerView;
        StickerPackListAdapter.round(expandedStickerView, 28);
    }

    @NonNull
    @Override
    public StickerPreviewViewHolder onCreateViewHolder(@NonNull final ViewGroup viewGroup, final int i) {
        View itemView = layoutInflater.inflate(R.layout.sticker_image_item, viewGroup, false);
        StickerPreviewViewHolder vh = new StickerPreviewViewHolder(itemView);
        StickerPackListAdapter.round(vh.stickerPreviewView, 20);

        vh.stickerPreviewView.setPadding(cellPadding, cellPadding, cellPadding, cellPadding);

        return vh;
    }

    @Override
    public void onBindViewHolder(@NonNull final StickerPreviewViewHolder stickerPreviewViewHolder, final int i) {
        final ViewGroup.LayoutParams layoutParams = stickerPreviewViewHolder.stickerPreviewView.getLayoutParams();
        layoutParams.height = cellSize;
        layoutParams.width = cellSize;
        stickerPreviewViewHolder.stickerPreviewView.setLayoutParams(layoutParams);
        final ViewGroup.MarginLayoutParams itemParams = (ViewGroup.MarginLayoutParams) stickerPreviewViewHolder.itemView.getLayoutParams();
        itemParams.leftMargin = cellMargin;
        stickerPreviewViewHolder.itemView.setLayoutParams(itemParams);
        Thumbnail.show(stickerPreviewViewHolder.stickerPreviewView, StickerPackLoader.getStickerAssetUri(stickerPack.identifier, stickerPack.getStickers().get(i).imageFileName), Math.min(512, cellSize));
        stickerPreviewViewHolder.stickerPreviewView.setOnClickListener(v -> {
            final int position = stickerPreviewViewHolder.getAdapterPosition(); // stickers can have moved since
            if (position == RecyclerView.NO_POSITION) {
                return;
            }
            if (picked == null) {
                expandPreview(position, stickerPreviewViewHolder.stickerPreviewView);
            } else {
                pick(position);
            }
        });
        bindTick(stickerPreviewViewHolder, i);
        stickerPreviewViewHolder.soundBadgeView.setVisibility(stickerPack.getStickers().get(i).hasSound() ? View.VISIBLE : View.GONE);
    }

    @Override
    public void onBindViewHolder(@NonNull StickerPreviewViewHolder holder, int i, @NonNull java.util.List<Object> payloads) {
        if (payloads.isEmpty()) {
            onBindViewHolder(holder, i);
        } else {
            bindTick(holder, i); // leave the picture alone so it doesn't flicker
        }
    }

    private void bindTick(StickerPreviewViewHolder holder, int i) {
        final boolean chosen = picked != null && picked.contains(stickerPack.getStickers().get(i));
        holder.tickView.setVisibility(picked == null ? View.GONE : View.VISIBLE);
        holder.tickView.setImageResource(chosen ? R.drawable.ic_selected : R.drawable.ic_unselected);
        holder.stickerPreviewView.setAlpha(chosen ? 0.4f : 1f);
        holder.stickerPreviewView.setSelected(chosen);
    }

    /** Picks a sticker, or lets go of it again. */
    void pick(int position) {
        final java.util.Set<Integer> positions = picked == null ? new java.util.TreeSet<>() : picked();
        if (!positions.remove(position)) {
            positions.add(position);
        }
        setPicked(positions);
    }

    void move(int from, int to) {
        hideExpandedStickerPreview();
        stickerPack.getStickers().add(to, stickerPack.getStickers().remove(from));
        notifyItemMoved(from, to);
    }

    /** The places of the picked stickers, or null when not picking. */
    @Nullable
    java.util.Set<Integer> picked() {
        if (picked == null) {
            return null;
        }
        final java.util.Set<Integer> positions = new java.util.TreeSet<>();
        for (int i = 0; i < stickerPack.getStickers().size(); i++) {
            if (picked.contains(stickerPack.getStickers().get(i))) {
                positions.add(i);
            }
        }
        return positions;
    }

    void setPicked(@Nullable java.util.Set<Integer> positions) {
        hideExpandedStickerPreview();
        picked = positions == null ? null : new java.util.HashSet<>();
        if (positions != null) {
            for (int position : positions) {
                picked.add(stickerPack.getStickers().get(position));
            }
        }
        notifyItemRangeChanged(0, getItemCount(), "picked");
        if (onPicked != null) {
            onPicked.run();
        }
    }

    void setOnPicked(Runnable listener) {
        onPicked = listener;
    }

    @Override
    public void onAttachedToRecyclerView(@NonNull RecyclerView recyclerView) {
        super.onAttachedToRecyclerView(recyclerView);
        this.recyclerView = recyclerView;
        recyclerView.addOnScrollListener(hideExpandedViewScrollListener);
    }

    @Override
    public void onDetachedFromRecyclerView(@NonNull RecyclerView recyclerView) {
        super.onDetachedFromRecyclerView(recyclerView);
        recyclerView.removeOnScrollListener(hideExpandedViewScrollListener);
        this.recyclerView = null;
    }

    private final RecyclerView.OnScrollListener hideExpandedViewScrollListener =
            new RecyclerView.OnScrollListener() {
                @Override
                public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                    super.onScrolled(recyclerView, dx, dy);
                    if (dx != 0 || dy != 0) {
                        hideExpandedStickerPreview();
                    }
                }
            };

    private void positionExpandedStickerPreview(int selectedPosition) {
        if (expandedStickerPreview != null) {
            final StickerPreviewViewHolder clicked = (StickerPreviewViewHolder) recyclerView.findViewHolderForAdapterPosition(selectedPosition);
            if (clicked == null) {
                hideExpandedStickerPreview();
                return;
            }
            clickedStickerPreview = clicked.itemView;
            final int size = expandedStickerPreview.getLayoutParams().width;
            expandedStickerPreview.setX((recyclerView.getWidth() - size) / 2f);
            expandedStickerPreview.setY((recyclerView.getHeight() - size) / 2f);
            // it grows out of the one that was tapped
            expandedStickerPreview.setPivotX(clickedStickerPreview.getX() + clickedStickerPreview.getWidth() / 2f - expandedStickerPreview.getX());
            expandedStickerPreview.setPivotY(clickedStickerPreview.getY() + clickedStickerPreview.getHeight() / 2f - expandedStickerPreview.getY());
            final android.view.animation.ScaleAnimation grow = new android.view.animation.ScaleAnimation(.25f, 1, .25f, 1, expandedStickerPreview.getPivotX(), expandedStickerPreview.getPivotY());
            grow.setDuration(220);
            grow.setInterpolator(new android.view.animation.DecelerateInterpolator(2));
            expandedStickerPreview.startAnimation(grow);
        }
    }

    private void expandPreview(int position, View clickedStickerPreview) {
        if (isStickerPreviewExpanded()) {
            hideExpandedStickerPreview();
            return;
        }

        expandedPosition = position;
        this.clickedStickerPreview = clickedStickerPreview;
        if (expandedStickerPreview != null) {
            positionExpandedStickerPreview(position);

            final Uri stickerAssetUri = StickerPackLoader.getStickerAssetUri(stickerPack.identifier, stickerPack.getStickers().get(position).imageFileName);
            DraweeController controller = Fresco.newDraweeControllerBuilder()
                    .setUri(stickerAssetUri)
                    .setAutoPlayAnimations(true)
                    .build();
            expandedStickerPreview.setController(controller);

            expandedStickerPreview.setVisibility(View.VISIBLE);
            recyclerView.setAlpha(EXPANDED_STICKER_PREVIEW_BACKGROUND_ALPHA);

            expandedStickerPreview.setOnClickListener(v -> hideExpandedStickerPreview());

            final Sticker sticker = stickerPack.getStickers().get(position);
            if (sticker.hasSound()) {
                playSound(sticker.soundFileName);
            }
        }
    }

    private void playSound(@NonNull String soundFileName) {
        stopSound();
        final MediaPlayer player = new MediaPlayer();
        try {
            player.setDataSource(expandedStickerPreview.getContext(), StickerPackLoader.getStickerAssetUri(stickerPack.identifier, soundFileName));
            player.setOnPreparedListener(MediaPlayer::start);
            player.setOnCompletionListener(mp -> stopSound());
            player.setOnErrorListener((mp, what, extra) -> {
                stopSound();
                return true;
            });
            player.prepareAsync();
            soundPlayer = player;
        } catch (IOException | RuntimeException e) {
            Log.e("StickerPreviewAdapter", "cannot play sticker sound: " + soundFileName, e);
            player.release();
        }
    }

    void stopSound() {
        if (soundPlayer != null) {
            soundPlayer.release();
            soundPlayer = null;
        }
    }

    public void hideExpandedStickerPreview() {
        if (isStickerPreviewExpanded() && expandedStickerPreview != null) {
            clickedStickerPreview.setVisibility(View.VISIBLE);
            expandedStickerPreview.setVisibility(View.INVISIBLE);
            recyclerView.setAlpha(COLLAPSED_STICKER_PREVIEW_BACKGROUND_ALPHA);
        }
        stopSound();
    }

    /** The enlarged sticker is always bigger than the ones in the grid, as far as there is room. */
    void setCellSize(int size, int margin, int room) {
        if (size == cellSize && margin == cellMargin) {
            return;
        }
        hideExpandedStickerPreview();
        cellSize = size;
        cellMargin = margin;
        if (expandedStickerPreview != null) {
            final ViewGroup.LayoutParams params = expandedStickerPreview.getLayoutParams();
            params.width = params.height = Math.round(room * .84f);
            expandedStickerPreview.setLayoutParams(params);
        }
        notifyDataSetChanged();
    }

    /** The enlarged sticker, or the first one. */
    int positionToEdit() {
        return isStickerPreviewExpanded() ? expandedPosition : 0;
    }

    private boolean isStickerPreviewExpanded() {
        return expandedStickerPreview != null && expandedStickerPreview.getVisibility() == View.VISIBLE;
    }

    @Override
    public int getItemCount() {
        int numberOfPreviewImagesInPack;
        numberOfPreviewImagesInPack = stickerPack.getStickers().size();
        if (cellLimit > 0) {
            return Math.min(numberOfPreviewImagesInPack, cellLimit);
        }
        return numberOfPreviewImagesInPack;
    }
}
