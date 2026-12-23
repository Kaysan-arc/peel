package app.peel.stickers;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.CheckBox;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;

import com.facebook.drawee.view.SimpleDraweeView;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** The small questions asked while organising packs. */
final class Dialogs {
    private static final int MAX_EMOJIS = 3; // WhatsApp's limit for one sticker

    interface PackChosen {
        /** The pack is null for a new one. */
        void chosen(@Nullable StickerPack pack, boolean keepCopy);
    }

    interface EmojisChosen {
        void chosen(List<String> emojis);
    }

    private Dialogs() {
    }

    private static int dp(Activity activity, float dp) {
        return Math.round(dp * activity.getResources().getDisplayMetrics().density);
    }

    /** Loads the packs and asks for one with room for the given number of stickers. */
    static void choosePack(Activity activity, @Nullable String except, int needed, boolean moving, PackChosen onChosen, @Nullable Runnable onCancel) {
        AlertDialog spinner = Progress.spinner(activity);
        new Thread(() -> {
            List<StickerPack> packs = new ArrayList<>();
            try {
                packs.addAll(StickerPackLoader.fetchStickerPacks(activity.getApplicationContext()));
            } catch (RuntimeException e) {
                android.util.Log.e("Dialogs", "no packs", e);
            }
            packs.removeIf(pack -> pack.identifier.equals(except));
            StickerPackListActivity.sort(activity, packs);
            activity.runOnUiThread(() -> {
                if (!activity.isDestroyed()) {
                    spinner.dismiss();
                    showPacks(activity, packs, needed, moving, onChosen, onCancel);
                }
            });
        }).start();
    }

    private static void showPacks(Activity activity, List<StickerPack> packs, int needed, boolean moving, PackChosen onChosen, @Nullable Runnable onCancel) {
        LinearLayout rows = new LinearLayout(activity);
        rows.setOrientation(LinearLayout.VERTICAL);
        rows.setPadding(0, dp(activity, 8), 0, dp(activity, 8));
        CheckBox keep = new CheckBox(activity);
        keep.setTextColor(Look.color(activity, R.attr.ink));
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(rows);
        LinearLayout all = new LinearLayout(activity);
        all.setOrientation(LinearLayout.VERTICAL);
        AlertDialog dialog = new AlertDialog.Builder(activity).setView(all).setOnCancelListener(d -> {
            if (onCancel != null) {
                onCancel.run();
            }
        }).create();
        if (moving) {
            keep.setText(R.string.keep_copy);
            keep.setMinHeight(dp(activity, 48));
            LinearLayout.LayoutParams place = new LinearLayout.LayoutParams(-1, -2);
            place.setMargins(dp(activity, 16), dp(activity, 8), dp(activity, 16), 0);
            all.addView(keep, place);
        } else {
            TextView fresh = row(activity, activity.getString(R.string.new_pack));
            fresh.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_add_photo, 0, 0, 0);
            fresh.setCompoundDrawablePadding(dp(activity, 28));
            fresh.setPadding(dp(activity, 28), 0, dp(activity, 16), 0);
            fresh.setOnClickListener(v -> {
                dialog.dismiss();
                onChosen.chosen(null, false);
            });
            rows.addView(fresh, new LinearLayout.LayoutParams(-1, dp(activity, 56)));
        }
        all.addView(scroll, new LinearLayout.LayoutParams(-1, -2, 1));
        for (StickerPack pack : packs) {
            LinearLayout line = new LinearLayout(activity);
            line.setGravity(Gravity.CENTER_VERTICAL);
            line.setPadding(dp(activity, 20), 0, dp(activity, 20), 0);
            SimpleDraweeView icon = new SimpleDraweeView(activity);
            icon.setImageURI(StickerPackLoader.getStickerAssetUri(pack.identifier, pack.trayImageFile));
            StickerPackListAdapter.round(icon, 10);
            line.addView(icon, dp(activity, 40), dp(activity, 40));
            line.addView(row(activity, pack.name), new LinearLayout.LayoutParams(0, -1, 1));
            int count = pack.getStickers().size();
            TextView number = row(activity, count + "/" + PackStore.MAX);
            number.setPadding(0, 0, 0, 0);
            line.addView(number, new LinearLayout.LayoutParams(-2, -1));
            boolean fits = count + needed <= PackStore.MAX;
            line.setAlpha(fits ? 1f : 0.35f);
            line.setEnabled(fits);
            if (fits) {
                line.setOnClickListener(v -> {
                    dialog.dismiss();
                    onChosen.chosen(pack, keep.isChecked());
                });
            }
            rows.addView(line, new LinearLayout.LayoutParams(-1, dp(activity, 56)));
        }
        dialog.show();
    }

    private static TextView row(Activity activity, String text) {
        TextView view = new TextView(activity);
        view.setText(text);
        view.setTextSize(16);
        view.setTextColor(Look.color(activity, R.attr.ink));
        view.setSingleLine();
        view.setEllipsize(android.text.TextUtils.TruncateAt.END);
        view.setGravity(Gravity.CENTER_VERTICAL);
        view.setPadding(dp(activity, 16), 0, dp(activity, 12), 0);
        return view;
    }

    static void chooseEmojis(Activity activity, List<String> current, EmojisChosen onChosen) {
        LinkedHashSet<String> chosen = new LinkedHashSet<>(current);
        Set<String> choices = new LinkedHashSet<>(current);
        choices.addAll(java.util.Arrays.asList(EditActivity.EMOJI));
        GridLayout grid = new GridLayout(activity);
        grid.setColumnCount(6);
        grid.setPadding(dp(activity, 12), dp(activity, 16), dp(activity, 12), 0);
        List<TextView> views = new ArrayList<>();
        Runnable paint = () -> {
            for (TextView view : views) {
                GradientDrawable back = new GradientDrawable();
                back.setCornerRadius(dp(activity, 12));
                boolean on = chosen.contains(view.getText().toString());
                back.setColor(on ? Look.color(activity, R.attr.accent) & 0xFFFFFF | 0x66000000 : Color.TRANSPARENT);
                view.setBackground(back);
                view.setSelected(on);
            }
        };
        for (String emoji : choices) {
            TextView one = new TextView(activity);
            one.setText(emoji);
            one.setTextSize(26);
            one.setTextColor(Look.color(activity, R.attr.ink));
            one.setGravity(Gravity.CENTER);
            one.setOnClickListener(v -> {
                if (!chosen.remove(emoji)) {
                    if (chosen.size() >= MAX_EMOJIS) {
                        chosen.remove(chosen.iterator().next());
                    }
                    chosen.add(emoji);
                }
                paint.run();
            });
            GridLayout.LayoutParams place = new GridLayout.LayoutParams(GridLayout.spec(GridLayout.UNDEFINED), GridLayout.spec(GridLayout.UNDEFINED, 1f));
            place.width = 0;
            place.height = dp(activity, 50);
            views.add(one);
            grid.addView(one, place);
        }
        paint.run();
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(grid);
        AlertDialog dialog = new AlertDialog.Builder(activity).setView(scroll)
                .setNegativeButton(" ", null)
                .setNegativeButtonIcon(activity.getDrawable(R.drawable.ic_close))
                .setPositiveButton(" ", (d, which) -> {
                    if (!chosen.isEmpty()) {
                        onChosen.chosen(new ArrayList<>(chosen));
                    }
                })
                .setPositiveButtonIcon(activity.getDrawable(R.drawable.ic_done))
                .show();
        label(dialog, R.string.save);
    }

    static void askToUndo(Activity activity, Undo.Step step, Runnable onYes) {
        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setMessage(activity.getString(R.string.undo_question, step.what))
                .setNegativeButton(" ", null)
                .setNegativeButtonIcon(activity.getDrawable(R.drawable.ic_close))
                .setPositiveButton(" ", (d, which) -> onYes.run())
                .setPositiveButtonIcon(activity.getDrawable(R.drawable.ic_undo))
                .show();
        label(dialog, R.string.undo);
    }

    private static void label(AlertDialog dialog, int yes) {
        View no = dialog.getButton(AlertDialog.BUTTON_NEGATIVE);
        no.setContentDescription(dialog.getContext().getString(R.string.cancel));
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setContentDescription(dialog.getContext().getString(yes));
    }
}
