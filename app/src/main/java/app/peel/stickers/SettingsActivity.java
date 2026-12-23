package app.peel.stickers;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.text.format.Formatter;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.DrawableRes;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AlertDialog;

import com.google.android.material.switchmaterial.SwitchMaterial;

import java.io.File;
import java.util.ArrayList;

/** Everything about Peel that you set once instead of doing it to a pack. */
public class SettingsActivity extends BaseActivity {
    static final String EXTRA_PACKS = "packs";
    static final String MOVING = "moving_sky";
    private static final int SAVE_BACKUP = 21;
    private static final int LOAD_BACKUP = 22;
    private ArrayList<StickerPack> packs;
    private LinearLayout page;
    private LinearLayout group;
    private int groups;

    @Override
    protected void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        packs = getIntent().getParcelableArrayListExtra(EXTRA_PACKS);
        if (packs == null) {
            packs = new ArrayList<>();
        }
        setContentView(R.layout.activity_settings);
        sky.setHorizon(1);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setTitle("");
        }
        page = findViewById(R.id.settings);
        Look.shine(findViewById(R.id.settings_title));

        group();
        row(R.drawable.ic_palette, R.string.themes, getString(Look.current(this).title)).setOnClickListener(v ->
                startActivity(new Intent(this, LookActivity.class).putParcelableArrayListExtra(LookActivity.EXTRA_PACKS, new ArrayList<>(packs.subList(0, Math.min(4, packs.size()))))));
        choice(R.drawable.ic_sparkle, R.string.moving_sky, MOVING);

        group();
        choice(R.drawable.ic_order, R.string.newest_first, "newest_first");
        choice(R.drawable.ic_sound_on, R.string.sound_in_new, "sound");

        group();
        row(R.drawable.ic_save, R.string.save_backup, null).setOnClickListener(v -> askWhereToSave());
        row(R.drawable.ic_load, R.string.load_backup, null).setOnClickListener(v -> askWhatToLoad());

        group();
        showKey(row(R.drawable.ic_key, R.string.telegram_key, ""));
        showUndo(row(R.drawable.ic_undo, R.string.undo_history, ""));

        TextView version = new TextView(this);
        version.setText(getString(R.string.version, getString(R.string.app_name), BuildConfig.VERSION_NAME));
        version.setTextColor(Look.color(this, R.attr.ink));
        version.setGravity(android.view.Gravity.CENTER);
        version.setPadding(0, dp(14), 0, 0);
        page.addView(version);
    }

    private int dp(float dp) {
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }

    private SharedPreferences saved() {
        return getSharedPreferences("app", MODE_PRIVATE);
    }

    private void group() {
        group = new LinearLayout(this);
        group.setOrientation(LinearLayout.VERTICAL);
        group.setBackground(Look.current(this).card(this, groups++));
        group.setClipToOutline(true);
        LinearLayout.LayoutParams place = new LinearLayout.LayoutParams(-1, -2);
        place.bottomMargin = dp(14);
        page.addView(group, place);
    }

    private View row(@DrawableRes int icon, @StringRes int title, @Nullable String value) {
        View row = getLayoutInflater().inflate(R.layout.settings_row, group, false);
        ((ImageView) row.findViewById(R.id.row_icon)).setImageResource(icon);
        ((TextView) row.findViewById(R.id.row_title)).setText(title);
        TextView below = row.findViewById(R.id.row_value);
        below.setText(value);
        below.setVisibility(value == null ? View.GONE : View.VISIBLE);
        group.addView(row);
        return row;
    }

    private void choice(@DrawableRes int icon, @StringRes int title, String key) {
        View row = row(icon, title, null);
        SwitchMaterial toggle = row.findViewById(R.id.row_switch);
        toggle.setVisibility(View.VISIBLE);
        toggle.setChecked(saved().getBoolean(key, true));
        toggle.setContentDescription(getString(title));
        row.setOnClickListener(v -> {
            toggle.toggle();
            saved().edit().putBoolean(key, toggle.isChecked()).apply();
            sky.readSettings();
        });
    }

    private void showKey(View row) {
        boolean has = saved().contains("telegram_key");
        ((TextView) row.findViewById(R.id.row_value)).setText(has ? R.string.telegram_key_saved : R.string.telegram_key_none);
        row.setOnClickListener(v -> ask(R.string.forget_key, () -> {
            saved().edit().remove("telegram_key").apply();
            showKey(row);
        }));
        row.setClickable(has);
    }

    private void showUndo(View row) {
        File folder = new File(getFilesDir(), "undo");
        long size = size(folder);
        ((TextView) row.findViewById(R.id.row_value)).setText(size == 0 ? getString(R.string.nothing_to_undo) : Formatter.formatShortFileSize(this, size));
        row.setOnClickListener(v -> ask(R.string.clear_undo, () -> {
            synchronized (PackStore.class) {
                delete(folder);
            }
            showUndo(row);
        }));
        row.setClickable(size > 0);
    }

    private static long size(File file) {
        long size = file.isFile() ? file.length() : 0;
        File[] inside = file.listFiles();
        if (inside != null) {
            for (File one : inside) {
                size += size(one);
            }
        }
        return size;
    }

    private static void delete(File file) {
        File[] inside = file.listFiles();
        if (inside != null) {
            for (File one : inside) {
                delete(one);
            }
        }
        file.delete();
    }

    private void ask(@StringRes int question, Runnable then) {
        AlertDialog dialog = new AlertDialog.Builder(this).setMessage(question)
                .setNegativeButton(" ", null)
                .setNegativeButtonIcon(getDrawable(R.drawable.ic_close))
                .setPositiveButton(" ", (d, which) -> then.run())
                .setPositiveButtonIcon(getDrawable(R.drawable.ic_delete))
                .show();
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setContentDescription(getString(R.string.cancel));
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setContentDescription(getString(question));
    }

    private void askWhereToSave() {
        if (packs.stream().noneMatch(pack -> PackStore.isStored(this, pack.identifier))) {
            Toast.makeText(this, R.string.nothing_to_back_up, Toast.LENGTH_LONG).show();
            return;
        }
        String day = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(new java.util.Date());
        startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/zip").putExtra(Intent.EXTRA_TITLE, "Peel backup " + day + ".zip"), SAVE_BACKUP);
    }

    private void askWhatToLoad() {
        startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
                .putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/zip", "application/x-zip-compressed", "application/octet-stream"}), LOAD_BACKUP);
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (result != RESULT_OK || data == null || data.getData() == null) {
            return;
        }
        if (request == SAVE_BACKUP) {
            Progress.run(this, PackJob.saveBackup(this, data.getData()), () -> { });
        } else if (request == LOAD_BACKUP) {
            Progress.run(this, PackJob.loadBackup(this, data.getData()), () -> startActivity(new Intent(this, EntryActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK)));
        }
    }
}
