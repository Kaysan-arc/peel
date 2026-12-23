package app.peel.stickers;

import android.content.Intent;
import android.graphics.Color;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaMetadataRetriever;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.GridLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;

import com.google.android.material.slider.RangeSlider;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Optional step before making a pack: look at each clip, and change it if wanted. */
public class EditActivity extends BaseActivity {
    static final String EXTRA_FILES = "files";
    static final String EXTRA_EDITS = "edits";
    static final String EXTRA_SOUND = "sound";
    static final String EXTRA_INDEX = "index";
    /** Set when editing a finished pack: one entry per sticker, null for silent ones. */
    static final String EXTRA_PACK_SOUNDS = "pack_sounds";
    private static final int[] COLORS = {Color.WHITE, Color.BLACK, 0xFFFFD54F, 0xFFEF5350, 0xFF4FC3F7, 0xFF81C784, 0xFFF48FB1};
    static final String[] EMOJI = {"😂", "🤣", "😭", "😍", "😎", "😡", "😱", "🥶", "🤔", "🙄", "😴", "🤡", "💀", "👀", "🙏", "👍", "👎", "👏", "💪", "🔥", "💯", "❤️", "💔", "✨", "🎉", "🗿", "🤯", "🥲", "😏", "🫡"};

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private ArrayList<Uri> files;
    private ArrayList<Edit> edits;
    @Nullable
    private ArrayList<Uri> packSounds;
    private int index;
    private volatile int loading;
    private byte[] data;
    private int dataIndex = -1;
    private int lengthMs;
    private boolean hasSound;
    @Nullable
    private List<WebpWriter.Frame> frames;
    @Nullable
    private MediaPlayer player;
    private boolean playerReady;
    private boolean cropping;
    private boolean settingTrim;
    private float trimStart;
    private float trimEnd;

    private EditView view;
    private View progress;
    private RangeSlider trim;
    private View tools;
    private View cropTools;
    private View steps;
    private ImageButton soundButton;
    private ImageButton leaveOutButton;
    private ImageButton previousButton;
    private ImageButton nextButton;

    @Override
    @SuppressWarnings("unchecked")
    protected void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_edit);
        sky.setHorizon(0);
        sky.setStill(true); // the clip is what moves here
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        files = getIntent().getParcelableArrayListExtra(EXTRA_FILES);
        edits = (ArrayList<Edit>) (state == null ? getIntent().getSerializableExtra(EXTRA_EDITS) : state.getSerializable(EXTRA_EDITS));
        index = state == null ? getIntent().getIntExtra(EXTRA_INDEX, 0) : state.getInt("index");
        packSounds = getIntent().getParcelableArrayListExtra(EXTRA_PACK_SOUNDS);
        view = findViewById(R.id.edit_view);
        progress = findViewById(R.id.edit_progress);
        trim = findViewById(R.id.trim);
        tools = findViewById(R.id.tools);
        cropTools = findViewById(R.id.crop_tools);
        steps = findViewById(R.id.steps);
        soundButton = button(R.id.clip_sound, v -> {
            edit().muted = !edit().muted;
            showSound();
        });
        leaveOutButton = button(R.id.leave_out, v -> {
            edit().leftOut = !edit().leftOut;
            showLeftOut();
        });
        button(R.id.crop, v -> setCropping(true));
        button(R.id.add_text, v -> editLabel(null));
        button(R.id.add_emoji, v -> pickEmoji());
        button(R.id.turn, v -> {
            edit().turn();
            view.invalidate();
        });
        button(R.id.flip, v -> {
            edit().flip();
            view.invalidate();
        });
        button(R.id.cut_bars, v -> {
            if (frames != null) {
                edit().setCrop(edit().withoutBars(frames));
                view.invalidate();
            }
        });
        button(R.id.square, v -> squareCrop());
        button(R.id.whole, v -> {
            edit().setCrop(new RectF(0, 0, 1, 1));
            view.invalidate();
        });
        button(R.id.crop_done, v -> setCropping(false));
        previousButton = button(R.id.previous, v -> open(index - 1));
        nextButton = button(R.id.next, v -> {
            if (index + 1 < files.size()) {
                open(index + 1);
            } else {
                finishWithEdits();
            }
        });
        view.onLabelTap = this::editLabel;
        view.onLoop = this::restartSound;
        trim.setLabelFormatter(value -> String.format(Locale.ROOT, "%.1f s", value));
        trim.addOnChangeListener((slider, value, fromUser) -> keepTrimShort());
        trim.addOnSliderTouchListener(new RangeSlider.OnSliderTouchListener() {
            @Override
            public void onStartTrackingTouch(@NonNull RangeSlider slider) {
            }

            @Override
            public void onStopTrackingTouch(@NonNull RangeSlider slider) {
                saveTrim();
            }
        });
        keepBackSwipeAway(trim);
        keepBackSwipeAway(view);
        open(index);
    }

    /** Drags that start near the screen's edge should move things, not go back. */
    private static void keepBackSwipeAway(View target) {
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            target.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) ->
                    v.setSystemGestureExclusionRects(java.util.Collections.singletonList(new android.graphics.Rect(0, 0, r - l, b - t))));
        }
    }

    private ImageButton button(int id, View.OnClickListener action) {
        ImageButton button = findViewById(id);
        button.setTooltipText(button.getContentDescription());
        button.setOnClickListener(action);
        return button;
    }

    private Edit edit() {
        return edits.get(index);
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        out.putSerializable(EXTRA_EDITS, edits);
        out.putInt("index", index);
    }

    private void open(int to) {
        index = to;
        hasSound = false;
        setCropping(false);
        setTitle((index + 1) + " / " + files.size());
        boolean last = index + 1 == files.size();
        previousButton.setVisibility(index == 0 ? View.INVISIBLE : View.VISIBLE);
        nextButton.setImageResource(last ? R.drawable.ic_done : R.drawable.ic_next);
        nextButton.setContentDescription(getString(last ? R.string.done : R.string.next_clip));
        nextButton.setTooltipText(nextButton.getContentDescription());
        trim.setVisibility(View.INVISIBLE);
        showLeftOut();
        showSound();
        load();
    }

    /** Reads the clip on another thread. Only the newest request gets shown. */
    private void load() {
        int ticket = ++loading;
        int at = index;
        Uri uri = files.get(at);
        Edit part = Edit.forPreview(edit().startMs, edit().endMs);
        stopSound();
        frames = null;
        view.show(edit(), null);
        progress.setVisibility(View.VISIBLE);
        worker.execute(() -> {
            if (ticket != loading) {
                return;
            }
            long started = System.currentTimeMillis();
            List<WebpWriter.Frame> read = null;
            try {
                if (dataIndex != at) {
                    data = null;
                    dataIndex = -1;
                    try (InputStream in = getContentResolver().openInputStream(uri)) {
                        if (in == null) {
                            throw new IOException("file could not be opened");
                        }
                        data = TelegramClient.readAll(in);
                    }
                    dataIndex = at;
                }
                read = StickerConverter.decode(data, getCacheDir(), part);
            } catch (IOException | RuntimeException | OutOfMemoryError e) {
                Log.w("EditActivity", "clip could not be shown", e);
            }
            Log.i("EditActivity", "clip read in " + (System.currentTimeMillis() - started) + " ms");
            int length = read == null ? 0 : StickerConverter.durationMs(data);
            boolean sound = false;
            if (read != null && StickerSound.mayHaveSound(data)) {
                MediaMetadataRetriever facts = new MediaMetadataRetriever();
                try {
                    facts.setDataSource(this, uri);
                    String ms = facts.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
                    length = ms == null ? 0 : Integer.parseInt(ms);
                    sound = facts.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) != null;
                } catch (RuntimeException e) {
                    Log.w("EditActivity", "no length", e);
                } finally {
                    facts.release();
                }
            }
            sound |= read != null && packSounds != null && packSounds.get(at) != null;
            List<WebpWriter.Frame> result = read;
            int resultLength = length;
            boolean resultSound = sound;
            runOnUiThread(() -> {
                if (ticket == loading && !isDestroyed()) {
                    loaded(result, resultLength, resultSound);
                }
            });
        });
    }

    private void loaded(@Nullable List<WebpWriter.Frame> read, int length, boolean sound) {
        progress.setVisibility(View.GONE);
        if (read == null) {
            android.widget.Toast.makeText(this, R.string.clip_unreadable, android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        frames = read;
        lengthMs = length;
        hasSound = sound && getIntent().getBooleanExtra(EXTRA_SOUND, true);
        view.show(edit(), frames);
        showSound();
        showTrim();
        startSound();
    }

    // ---- which part of the clip

    private void showTrim() {
        boolean useful = lengthMs >= 1000 && !cropping;
        trim.setVisibility(useful ? View.VISIBLE : View.INVISIBLE);
        if (lengthMs < 1000) {
            return;
        }
        settingTrim = true;
        float all = lengthMs / 1000f;
        trimStart = Math.min(edit().startMs / 1000f, all);
        trimEnd = Math.min(all, trimStart + edit().lengthMs() / 1000f);
        trim.setValueFrom(0);
        trim.setValueTo(all);
        trim.setValues(trimStart, trimEnd);
        settingTrim = false;
    }

    /** Stickers can be 9.5 seconds at most, so one end pulls the other along. */
    private void keepTrimShort() {
        if (settingTrim) {
            return;
        }
        settingTrim = true;
        float start = trim.getValues().get(0);
        float end = trim.getValues().get(1);
        float most = Edit.MAX_MS / 1000f;
        float least = 0.5f;
        if (start != trimStart) {
            start = Math.min(start, trim.getValueTo() - least);
            end = Math.max(start + least, Math.min(end, start + most));
        } else {
            end = Math.max(end, least);
            start = Math.min(end - least, Math.max(start, end - most));
        }
        trimStart = Math.max(0, start);
        trimEnd = Math.min(trim.getValueTo(), end);
        trim.setValues(trimStart, trimEnd);
        settingTrim = false;
    }

    private void saveTrim() {
        int start = Math.round(trimStart * 1000);
        int end = Math.round(trimEnd * 1000);
        boolean usual = start == 0 && end >= Math.min(lengthMs, Edit.MAX_MS) - 50;
        edit().startMs = usual ? 0 : start;
        edit().endMs = usual ? 0 : end;
        load();
    }

    // ---- sound

    private void startSound() {
        if (!hasSound) {
            return;
        }
        MediaPlayer now = new MediaPlayer();
        player = now;
        playerReady = false;
        try {
            now.setDataSource(this, packSounds == null ? files.get(index) : packSounds.get(index));
            now.setOnPreparedListener(p -> {
                if (player == p) {
                    playerReady = true;
                    restartSound();
                }
            });
            now.setOnErrorListener((p, what, extra) -> true);
            now.prepareAsync();
        } catch (IOException | RuntimeException e) {
            Log.w("EditActivity", "no sound preview", e);
        }
    }

    private void restartSound() {
        if (player == null || !playerReady || edit().muted) {
            return;
        }
        player.seekTo(edit().startMs, MediaPlayer.SEEK_CLOSEST);
        player.start();
    }

    private void stopSound() {
        if (player != null) {
            player.release();
            player = null;
        }
        playerReady = false;
    }

    private void showSound() {
        soundButton.setVisibility(hasSound ? View.VISIBLE : View.GONE);
        boolean on = !edit().muted;
        soundButton.setImageResource(on ? R.drawable.ic_sound_on : R.drawable.ic_sound_off);
        soundButton.setContentDescription(getString(on ? R.string.sound_on : R.string.sound_off));
        soundButton.setTooltipText(soundButton.getContentDescription());
        if (player != null && playerReady && !on) {
            player.pause();
        }
    }

    // ---- crop and leaving out

    private void setCropping(boolean on) {
        cropping = on;
        view.setCropping(on);
        tools.setVisibility(on ? View.GONE : View.VISIBLE);
        cropTools.setVisibility(on ? View.VISIBLE : View.GONE);
        steps.setVisibility(on ? View.INVISIBLE : View.VISIBLE);
        trim.setVisibility(!on && lengthMs >= 1000 && frames != null ? View.VISIBLE : View.INVISIBLE);
    }

    private void squareCrop() {
        if (frames == null) {
            return;
        }
        float w = edit().sideways() ? frames.get(0).bitmap.getHeight() : frames.get(0).bitmap.getWidth();
        float h = edit().sideways() ? frames.get(0).bitmap.getWidth() : frames.get(0).bitmap.getHeight();
        RectF now = edit().crop();
        float side = Math.min(now.width() * w, now.height() * h);
        float halfW = side / w / 2;
        float halfH = side / h / 2;
        edit().setCrop(new RectF(now.centerX() - halfW, now.centerY() - halfH, now.centerX() + halfW, now.centerY() + halfH));
        view.invalidate();
    }

    private void showLeftOut() {
        boolean out = edit().leftOut;
        leaveOutButton.setAlpha(out ? 0.4f : 1f);
        leaveOutButton.setContentDescription(getString(out ? R.string.keep_clip : R.string.leave_out));
        leaveOutButton.setTooltipText(leaveOutButton.getContentDescription());
        view.invalidate();
    }

    // ---- words and emoji

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void pickEmoji() {
        GridLayout grid = new GridLayout(this);
        grid.setColumnCount(6);
        grid.setPadding(dp(12), dp(16), dp(12), dp(12));
        AlertDialog dialog = new AlertDialog.Builder(this).setView(grid).create();
        for (String emoji : EMOJI) {
            TextView one = new TextView(this);
            one.setText(emoji);
            one.setTextSize(28);
            one.setTextColor(Look.color(this, R.attr.ink));
            one.setGravity(Gravity.CENTER);
            GridLayout.LayoutParams place = new GridLayout.LayoutParams(GridLayout.spec(GridLayout.UNDEFINED), GridLayout.spec(GridLayout.UNDEFINED, 1f));
            place.width = 0;
            place.height = dp(52);
            one.setOnClickListener(v -> {
                Edit.Label label = new Edit.Label();
                label.text = emoji;
                label.size = 0.25f;
                label.y = 0.5f;
                edit().labels.add(label);
                view.invalidate();
                dialog.dismiss();
            });
            grid.addView(one, place);
        }
        dialog.show();
    }

    private void editLabel(@Nullable Edit.Label existing) {
        Edit.Label label = existing == null ? new Edit.Label() : existing;
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(20), dp(20), 0);
        EditText field = new EditText(this);
        field.setText(label.text);
        field.setSelection(field.length());
        field.setHint(R.string.text_hint);
        field.setMaxLines(4);
        box.addView(field);
        LinearLayout dots = new LinearLayout(this);
        dots.setPadding(0, dp(12), 0, dp(12));
        int[] color = {label.color};
        for (int choice : COLORS) {
            View dot = new View(this);
            LinearLayout.LayoutParams place = new LinearLayout.LayoutParams(dp(30), dp(30));
            place.setMarginEnd(dp(10));
            dot.setTag(choice);
            dot.setOnClickListener(v -> {
                color[0] = choice;
                paintDots(dots, choice);
            });
            dots.addView(dot, place);
        }
        paintDots(dots, color[0]);
        box.addView(dots);
        SeekBar size = new SeekBar(this);
        size.setMax(86);
        size.setProgress(Math.round(label.size * 100) - 4);
        size.setContentDescription(getString(R.string.text_size));
        box.addView(size, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(44)));
        AlertDialog.Builder builder = new AlertDialog.Builder(this).setView(box).setPositiveButton(R.string.done, (d, which) -> {
            label.text = field.getText().toString().trim();
            label.color = color[0];
            label.size = (size.getProgress() + 4) / 100f;
            edit().labels.remove(label);
            if (!label.text.isEmpty()) {
                edit().labels.add(label);
            }
            view.invalidate();
        });
        builder.setPositiveButtonIcon(getDrawable(R.drawable.ic_done));
        if (existing != null) {
            builder.setNeutralButton(R.string.remove_text, (d, which) -> {
                edit().labels.remove(label);
                view.invalidate();
            });
            builder.setNeutralButtonIcon(getDrawable(R.drawable.ic_delete));
        }
        AlertDialog dialog = builder.create();
        if (existing == null && dialog.getWindow() != null) {
            dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        }
        dialog.show();
        iconOnly(dialog.getButton(AlertDialog.BUTTON_POSITIVE), R.string.done);
        iconOnly(dialog.getButton(AlertDialog.BUTTON_NEUTRAL), R.string.remove_text);
        field.requestFocus();
    }

    private void iconOnly(android.widget.Button button, int name) {
        button.setText("");
        button.setContentDescription(getString(name));
    }

    private void paintDots(LinearLayout dots, int chosen) {
        for (int i = 0; i < dots.getChildCount(); i++) {
            int color = (int) dots.getChildAt(i).getTag();
            GradientDrawable circle = new GradientDrawable();
            circle.setShape(GradientDrawable.OVAL);
            circle.setColor(color);
            circle.setStroke(dp(color == chosen ? 3 : 1), Look.color(this, color == chosen ? R.attr.accent : R.attr.cardLine));
            dots.getChildAt(i).setBackground(circle);
        }
    }

    // ---- leaving

    private void finishWithEdits() {
        if (packSounds != null && edits.stream().noneMatch(Edit::changesAnything)) {
            finish();
            return;
        }
        setResult(RESULT_OK, new Intent().putExtra(EXTRA_EDITS, edits));
        finish();
    }

    @Override
    public void onBackPressed() {
        if (cropping) {
            setCropping(false);
        } else {
            leave();
        }
    }

    @Override
    public boolean onSupportNavigateUp() {
        leave();
        return true;
    }

    @Override
    public boolean onCreateOptionsMenu(android.view.Menu menu) {
        if (packSounds != null) {
            getMenuInflater().inflate(R.menu.edit, menu);
        }
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull android.view.MenuItem item) {
        if (item.getItemId() == R.id.action_save) {
            finishWithEdits();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    /** A new pack isn't made yet, so its changes are simply kept. A finished pack only changes if the person says so. */
    private void leave() {
        if (packSounds == null || edits.stream().noneMatch(Edit::changesAnything)) {
            finishWithEdits();
            return;
        }
        AlertDialog dialog = new AlertDialog.Builder(this).setMessage(R.string.save_question)
                .setPositiveButton(R.string.save, (d, which) -> finishWithEdits())
                .setPositiveButtonIcon(getDrawable(R.drawable.ic_done))
                .setNegativeButton(R.string.discard, (d, which) -> finish())
                .setNegativeButtonIcon(getDrawable(R.drawable.ic_close))
                .show();
        iconOnly(dialog.getButton(AlertDialog.BUTTON_POSITIVE), R.string.save);
        iconOnly(dialog.getButton(AlertDialog.BUTTON_NEGATIVE), R.string.discard);
    }

    @Override
    protected void onPause() {
        super.onPause();
        view.pause();
        if (player != null && playerReady) {
            player.pause();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        view.play();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        loading++;
        stopSound();
        worker.shutdownNow();
    }
}
