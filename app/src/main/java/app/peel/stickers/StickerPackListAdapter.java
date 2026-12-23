/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 * All rights reserved.
 *
 * This source code is licensed under the BSD-style license found in the
 * LICENSE file in the root directory of this source tree.
 */

package app.peel.stickers;

import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.facebook.drawee.view.SimpleDraweeView;

import java.util.List;

public class StickerPackListAdapter extends RecyclerView.Adapter<StickerPackListItemViewHolder> {
    @NonNull
    private List<StickerPack> stickerPacks;
    @NonNull
    private final OnAddButtonClickedListener onAddButtonClickedListener;
    @NonNull
    private final Selection selection;
    private int maxNumberOfStickersInARow;
    private int minMarginBetweenImages;

    StickerPackListAdapter(@NonNull List<StickerPack> stickerPacks, @NonNull OnAddButtonClickedListener onAddButtonClickedListener, @NonNull Selection selection) {
        this.selection = selection;
        this.stickerPacks = stickerPacks;
        this.onAddButtonClickedListener = onAddButtonClickedListener;
    }

    @NonNull
    @Override
    public StickerPackListItemViewHolder onCreateViewHolder(@NonNull final ViewGroup viewGroup, final int i) {
        final Context context = viewGroup.getContext();
        final LayoutInflater layoutInflater = LayoutInflater.from(context);
        final View stickerPackRow = layoutInflater.inflate(R.layout.sticker_packs_list_item, viewGroup, false);
        return new StickerPackListItemViewHolder(stickerPackRow);
    }

    @Override
    public void onBindViewHolder(@NonNull final StickerPackListItemViewHolder viewHolder, final int index) {
        StickerPack pack = stickerPacks.get(index);
        final Context context = viewHolder.container.getContext();
        viewHolder.filesizeView.setText(pack.getStickers().size() + "/" + PackStore.MAX);

        viewHolder.titleView.setText(pack.name);
        ((android.widget.ProgressBar) viewHolder.container.findViewById(R.id.pack_meter)).setProgress(pack.getStickers().size());
        viewHolder.container.setOnLongClickListener(view -> {
            selection.onLongPress(pack);
            return true;
        });
        viewHolder.container.setOnClickListener(view -> {
            if (selection.isActive()) {
                selection.toggle(pack);
                return;
            }
            Intent intent = new Intent(view.getContext(), StickerPackDetailsActivity.class);
            intent.putExtra(StickerPackDetailsActivity.EXTRA_SHOW_UP_BUTTON, true);
            intent.putExtra(StickerPackDetailsActivity.EXTRA_STICKER_PACK_DATA, pack);
            view.getContext().startActivity(intent);
        });
        //if this sticker pack contains less stickers than the max, then take the smaller size.
        int actualNumberOfStickersToShow = Math.min(maxNumberOfStickersInARow, pack.getStickers().size());
        for (int i = 0; i < actualNumberOfStickersToShow; i++) {
            if (i == viewHolder.imageRowView.getChildCount()) { // rows are used again, and so are their pictures
                final View made = LayoutInflater.from(context).inflate(R.layout.sticker_packs_list_image_item, viewHolder.imageRowView, false);
                round(made.findViewById(R.id.sticker_pack_list_item_image), 14);
                viewHolder.imageRowView.addView(made);
            }
            final View rowImage = viewHolder.imageRowView.getChildAt(i);
            final Sticker sticker = pack.getStickers().get(i);
            final SimpleDraweeView stickerImage = rowImage.findViewById(R.id.sticker_pack_list_item_image);
            Thumbnail.show(stickerImage, StickerPackLoader.getStickerAssetUri(pack.identifier, sticker.imageFileName), 160);
            rowImage.findViewById(R.id.sticker_pack_list_item_sound_badge).setVisibility(sticker.hasSound() ? View.VISIBLE : View.GONE);
            final LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) rowImage.getLayoutParams();
            final int margin = i == actualNumberOfStickersToShow - 1 ? 0 : Math.max(0, minMarginBetweenImages); // none after the last image
            if (lp.rightMargin != margin) {
                lp.setMargins(lp.leftMargin, lp.topMargin, margin, lp.bottomMargin);
                rowImage.setLayoutParams(lp);
            }
        }
        int left = viewHolder.imageRowView.getChildCount() - actualNumberOfStickersToShow;
        if (left > 0) {
            viewHolder.imageRowView.removeViews(actualNumberOfStickersToShow, left);
        }
        bindSelection(viewHolder, pack);
    }

    @Override
    public void onBindViewHolder(@NonNull StickerPackListItemViewHolder viewHolder, int index, @NonNull List<Object> payloads) {
        if (payloads.isEmpty()) {
            onBindViewHolder(viewHolder, index);
        } else {
            bindSelection(viewHolder, stickerPacks.get(index)); // leave the pictures alone so they don't flicker
        }
    }

    /** Cuts the corners of a picture, leaving out its padding. */
    static void round(View view, float radius) {
        view.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View v, android.graphics.Outline outline) {
                outline.setRoundRect(v.getPaddingLeft(), v.getPaddingTop(), v.getWidth() - v.getPaddingRight(), v.getHeight() - v.getPaddingBottom(), radius * v.getResources().getDisplayMetrics().density);
            }
        });
        view.setClipToOutline(true);
    }

    void refreshSelection() {
        notifyItemRangeChanged(0, getItemCount(), "selection");
    }

    private void bindSelection(StickerPackListItemViewHolder viewHolder, StickerPack pack) {
        ImageView button = viewHolder.addButton;
        boolean chosen = selection.isActive() && selection.isSelected(pack);
        if (chosen) {
            viewHolder.container.setBackgroundResource(R.drawable.card_chosen);
        } else {
            viewHolder.container.setBackground(Look.current(button.getContext()).card(button.getContext(), viewHolder.getBindingAdapterPosition()));
        }
        viewHolder.container.setSelected(chosen);
        if (selection.isActive()) {
            button.setImageResource(chosen ? R.drawable.ic_selected : R.drawable.ic_unselected);
            button.setOnClickListener(v -> selection.toggle(pack));
            setBackground(button, null);
        } else {
            setAddButtonAppearance(button, pack);
        }
    }

    private void setAddButtonAppearance(ImageView addButton, StickerPack pack) {
        if (pack.getIsWhitelisted()) {
            addButton.setImageResource(R.drawable.ic_done);
            addButton.setClickable(false);
            addButton.setOnClickListener(null);
            setBackground(addButton, null);
        } else {
            addButton.setImageResource(R.drawable.ic_to_whatsapp);
            addButton.setOnClickListener(v -> onAddButtonClickedListener.onAddButtonClicked(pack));
            addButton.setBackground(Glass.orb(addButton.getContext()));
        }
    }

    private void setBackground(View view, Drawable background) {
        if (Build.VERSION.SDK_INT >= 16) {
            view.setBackground(background);
        } else {
            view.setBackgroundDrawable(background);
        }
    }

    @Override
    public int getItemCount() {
        return stickerPacks.size();
    }

    void setImageRowSpec(int maxNumberOfStickersInARow, int minMarginBetweenImages) {
        this.minMarginBetweenImages = minMarginBetweenImages;
        if (this.maxNumberOfStickersInARow != maxNumberOfStickersInARow) {
            this.maxNumberOfStickersInARow = maxNumberOfStickersInARow;
            notifyDataSetChanged();
        }
    }

    interface Selection {
        boolean isActive();

        boolean isSelected(StickerPack pack);

        void toggle(StickerPack pack);

        void onLongPress(StickerPack pack);
    }

    public interface OnAddButtonClickedListener {
        void onAddButtonClicked(StickerPack stickerPack);
    }
}
