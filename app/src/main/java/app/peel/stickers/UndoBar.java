package app.peel.stickers;

import android.app.Activity;
import android.view.View;
import android.widget.TextView;

import com.google.android.material.snackbar.Snackbar;

import java.io.File;

/** Says what was just done and lets it be taken back at once, so nobody has to be asked beforehand. */
final class UndoBar {
    private UndoBar() {
    }

    static void offer(Activity activity, View above) {
        File done = Undo.fresh;
        Undo.fresh = null;
        Undo.Step step = done == null ? null : Undo.last(activity);
        if (step == null || !step.folder.equals(done)) {
            return;
        }
        Snackbar bar = Snackbar.make(above, step.what, 7000);
        bar.setAction(R.string.undo, v -> {
            Undo.Step last = Undo.last(activity);
            if (last != null && last.folder.equals(done)) {
                Progress.run(activity, PackJob.undo(activity), () -> activity.startActivity(new android.content.Intent(activity, EntryActivity.class)
                        .putExtra(EntryActivity.EXTRA_OPEN_PACK, activity instanceof StickerPackDetailsActivity ? step.packs.get(0) : null)
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK | android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK)));
            }
        });
        bar.setAnchorView(above);
        float dp = activity.getResources().getDisplayMetrics().density;
        View list = activity.findViewById(R.id.sticker_pack_list);
        View stickers = list == null ? activity.findViewById(R.id.sticker_list) : list;
        View sky = ((BaseActivity) activity).sky;
        Glass.put(bar.getView(), Glass.Kind.SOFT, 24, Glass.see(Look.color(activity, R.attr.sheet), .5f), Glass.see(Look.color(activity, R.attr.ground), .42f), false,
                stickers == null ? new View[]{sky} : new View[]{sky, stickers});
        android.view.ViewGroup.MarginLayoutParams place = (android.view.ViewGroup.MarginLayoutParams) bar.getView().getLayoutParams();
        place.leftMargin = place.rightMargin = Math.round(20 * dp);
        bar.getView().setLayoutParams(place);
        TextView undo = bar.getView().findViewById(com.google.android.material.R.id.snackbar_action);
        undo.setAllCaps(false);
        undo.setLetterSpacing(0);
        undo.setTextSize(16);
        bar.setTextColor(Look.color(activity, R.attr.ink));
        bar.setActionTextColor(Look.color(activity, R.attr.accent));
        TextView text = bar.getView().findViewById(com.google.android.material.R.id.snackbar_text);
        android.graphics.Typeface font = androidx.core.content.res.ResourcesCompat.getFont(activity, R.font.outfit);
        text.setTypeface(font);
        text.setTextSize(15);
        undo.setTypeface(font, android.graphics.Typeface.BOLD);
        bar.show();
    }
}
