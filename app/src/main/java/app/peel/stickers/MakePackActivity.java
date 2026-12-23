package app.peel.stickers;

import android.content.ClipData;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;

import com.google.android.material.button.MaterialButton;

import java.util.ArrayList;

/** One screen for both ways to add a pack: from files on the phone, or from Telegram. */
public class MakePackActivity extends BaseActivity {
    static final String EXTRA_TELEGRAM = "telegram";
    /** A pack that should get the new stickers, instead of making a new one. */
    static final String EXTRA_ADD_TO = "add_to";
    /** Files that were chosen already, shared from another app. */
    static final String EXTRA_FILES = "files";
    private static final int PICK = 1;
    private static final int REVIEW = 2;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean telegram;
    @Nullable
    private StickerPack addTo;
    private ArrayList<Uri> files = new ArrayList<>();
    private ArrayList<Edit> edits = new ArrayList<>(); // one for each file
    private MaterialButton reviewButton;
    private EditText nameField;
    private MaterialButton pickButton;
    private MaterialButton makeButton;
    private MaterialButton keyButton;
    private MaterialButton soundButton;
    private ProgressBar progress;
    private TextView status;
    private PackJob job;
    private androidx.recyclerview.widget.RecyclerView chosen;
    private boolean linkSought;

    @Override
    @SuppressWarnings("unchecked")
    protected void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        telegram = getIntent().getBooleanExtra(EXTRA_TELEGRAM, false);
        addTo = getIntent().getParcelableExtra(EXTRA_ADD_TO);
        setContentView(R.layout.activity_make_pack);
        sky.setHorizon(1);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setTitle(addTo == null ? "" : addTo.name);
        }
        nameField = findViewById(R.id.pack_name_field);
        pickButton = findViewById(R.id.pick_button);
        makeButton = findViewById(R.id.make_button);
        progress = findViewById(R.id.progress);
        status = findViewById(R.id.status);
        nameField.setHint(telegram ? getString(R.string.telegram_link_hint) : usualName());
        nameField.setCompoundDrawablesRelativeWithIntrinsicBounds(telegram ? R.drawable.ic_link : R.drawable.ic_edit, 0, 0, 0);
        nameField.setContentDescription(getString(telegram ? R.string.from_telegram : R.string.pack_name_hint));
        chosen = findViewById(R.id.chosen);
        chosen.setLayoutManager(new androidx.recyclerview.widget.GridLayoutManager(this, 4));
        chosen.setAdapter(new ChosenAdapter(this, files, edits, this::review));
        if (state != null) {
            ArrayList<Uri> saved = state.getParcelableArrayList("files");
            ArrayList<Edit> savedEdits = (ArrayList<Edit>) state.getSerializable("edits");
            if (saved != null && savedEdits != null) {
                files.addAll(saved);
                edits.addAll(savedEdits);
            }
        }
        ArrayList<Uri> shared = getIntent().getParcelableArrayListExtra(EXTRA_FILES);
        if (state == null && shared != null) {
            for (Uri uri : shared) {
                addFile(uri);
            }
        }
        reviewButton = findViewById(R.id.review_button);
        reviewButton.setOnClickListener(v -> review(0));
        showFileCount();
        pickButton.setOnClickListener(v -> pick());
        makeButton.setOnClickListener(v -> {
            if (!telegram && files.isEmpty()) {
                pick();
            } else {
                make();
            }
        });
        nameField.setOnEditorActionListener((v, action, event) -> {
            if (telegram) {
                make();
            }
            return telegram;
        });
        soundButton = findViewById(R.id.sound_button);
        soundButton.setVisibility(telegram ? View.GONE : View.VISIBLE);
        soundButton.setOnClickListener(v -> {
            saved().edit().putBoolean("sound", !saved().getBoolean("sound", true)).apply();
            showSound();
        });
        showSound();
        keyButton = findViewById(R.id.key_button);
        keyButton.setOnClickListener(v -> openBotFather());
        if (addTo != null) {
            nameField.setVisibility(View.GONE);
        }
        if (!telegram && state == null && files.isEmpty() && (PackJob.current == null || PackJob.current.finished)) {
            pick(); // there is nothing else to do here yet
        }
        if (PackJob.current != null && !PackJob.current.finished) {
            job = PackJob.current;
            poll();
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putParcelableArrayList("files", files);
        out.putSerializable("edits", edits);
    }

    /** Used when no name is given, so that nobody has to come up with one. */
    private String usualName() {
        return getString(R.string.usual_name, new java.text.SimpleDateFormat("d MMM", getResources().getConfiguration().getLocales().get(0)).format(new java.util.Date()));
    }

    /** A pack link that was copied just now is most likely what they came for. */
    private void pasteLink() {
        android.content.ClipboardManager clipboard = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        android.content.ClipDescription about = clipboard.getPrimaryClipDescription();
        if (nameField.length() > 0 || about == null || !about.hasMimeType("text/*")) {
            return;
        }
        ClipData clip = clipboard.getPrimaryClip();
        CharSequence text = clip == null || clip.getItemCount() == 0 ? null : clip.getItemAt(0).getText();
        if (text != null && text.toString().contains("t.me/") && TelegramClient.setName(text.toString().trim()) != null) {
            nameField.setText(text.toString().trim());
            nameField.setSelection(nameField.length());
        }
    }

    private android.content.SharedPreferences saved() {
        return getSharedPreferences("app", MODE_PRIVATE);
    }

    private void showSound() {
        boolean on = saved().getBoolean("sound", true);
        String label = getString(on ? R.string.sound_on : R.string.sound_off);
        soundButton.setIconResource(on ? R.drawable.ic_sound_on : R.drawable.ic_sound_off);
        soundButton.setContentDescription(label);
        soundButton.setTooltipText(label);
    }

    private void openBotFather() {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/BotFather")));
        } catch (android.content.ActivityNotFoundException e) {
            status.setText(R.string.no_telegram);
        }
    }

    /** Picks up a copied Telegram key when coming back, but only while one is wanted. */
    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (!hasFocus || !telegram || !saved().getBoolean("key_wanted", false)) {
            if (hasFocus && telegram && !linkSought) {
                linkSought = true;
                pasteLink();
            }
            return;
        }
        android.content.ClipboardManager clipboard = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        ClipData clip = clipboard.getPrimaryClip();
        String key = clip == null || clip.getItemCount() == 0 ? null : TelegramClient.findKey(clip.getItemAt(0).getText());
        if (key != null) {
            useKey(key);
            clipboard.clearPrimaryClip();
        }
    }

    private void useKey(String key) {
        saved().edit().putString("telegram_key", key).remove("key_wanted").apply();
        keyButton.setVisibility(View.GONE);
        status.setText(R.string.key_saved);
        if (TelegramClient.findKey(nameField.getText()) != null) {
            nameField.setText("");
        } else if (nameField.length() > 0 && (job == null || job.finished)) {
            make();
        }
    }

    /** Opens the photo picker, where each tap selects and the person stays until they press Done. */
    private void pick() {
        Intent photos = new Intent("android.provider.action.PICK_IMAGES");
        int most = addTo == null ? 100 : room() - files.size();
        if (most > 1) { // without it, the picker takes exactly one
            photos.putExtra("android.provider.extra.PICK_IMAGES_MAX", most);
        }
        try {
            startActivityForResult(photos, PICK);
        } catch (android.content.ActivityNotFoundException | SecurityException e) {
            pickFromFiles(); // older phones don't have it
        }
    }

    private int room() {
        return PackStore.MAX - addTo.getStickers().size();
    }

    private void pickFromFiles() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"image/*", "video/*"});
        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        startActivityForResult(intent, PICK);
    }

    private void review(int index) {
        startActivityForResult(new Intent(this, EditActivity.class)
                .putParcelableArrayListExtra(EditActivity.EXTRA_FILES, files)
                .putExtra(EditActivity.EXTRA_EDITS, edits)
                .putExtra(EditActivity.EXTRA_INDEX, index)
                .putExtra(EditActivity.EXTRA_SOUND, saved().getBoolean("sound", true)), REVIEW);
    }

    @Override
    @SuppressWarnings("unchecked")
    protected void onActivityResult(int request, int result, @Nullable Intent data) {
        super.onActivityResult(request, result, data);
        if (request == REVIEW && result == RESULT_OK && data != null) {
            ArrayList<Edit> made = (ArrayList<Edit>) data.getSerializableExtra(EditActivity.EXTRA_EDITS);
            edits.clear();
            edits.addAll(made);
            showFileCount();
            return;
        }
        if (request == PICK && result != RESULT_OK && addTo != null && files.isEmpty()) {
            finish(); // changed their mind
            return;
        }
        if (request != PICK || result != RESULT_OK || data == null) {
            return;
        }
        ClipData clip = data.getClipData();
        if (clip != null) {
            for (int i = 0; i < clip.getItemCount(); i++) {
                addFile(clip.getItemAt(i).getUri());
            }
        } else {
            addFile(data.getData());
        }
        showFileCount();
    }

    private void addFile(@Nullable Uri uri) {
        if (uri != null && !files.contains(uri)) {
            files.add(uri);
            edits.add(new Edit());
        }
    }

    private void showFileCount() {
        int kept = 0;
        for (Edit edit : edits) {
            kept += edit.leftOut ? 0 : 1;
        }
        boolean start = !telegram && files.isEmpty();
        boolean busy = job != null && !job.finished;
        // one bright button: choosing first, making after that
        makeButton.setIconResource(telegram ? R.drawable.ic_download : start ? R.drawable.ic_add_photo : R.drawable.ic_done);
        String action = getString(telegram ? R.string.download_pack : start ? R.string.choose_files : addTo == null ? R.string.make_pack : R.string.add_stickers);
        makeButton.setContentDescription(action);
        makeButton.setTooltipText(action);
        makeButton.setText(start || telegram ? "" : "  " + kept);
        makeButton.setEnabled(!busy && (telegram || start || kept > 0));
        pickButton.setVisibility(telegram || start ? View.GONE : View.VISIBLE);
        reviewButton.setVisibility(telegram || start ? View.GONE : View.VISIBLE);
        if (chosen.getAdapter() != null) {
            chosen.getAdapter().notifyDataSetChanged();
        }
    }

    private void make() {
        String text = nameField.getText().toString().trim();
        if (telegram) {
            String key = TelegramClient.findKey(text);
            if (key != null) {
                useKey(key);
                return;
            }
            String setName = TelegramClient.setName(text);
            if (setName == null) {
                nameField.setError(getString(R.string.bad_link));
                return;
            }
            job = PackJob.fromTelegram(this, TelegramClient.with(this), setName);
        } else {
            if (text.isEmpty()) {
                text = usualName();
            }
            ArrayList<Uri> keptFiles = new ArrayList<>();
            ArrayList<Edit> keptEdits = new ArrayList<>();
            for (int i = 0; i < files.size(); i++) {
                if (!edits.get(i).leftOut) {
                    keptFiles.add(files.get(i));
                    keptEdits.add(edits.get(i));
                }
            }
            if (keptFiles.isEmpty()) {
                status.setText(R.string.file_needed);
                return;
            }
            if (addTo != null && keptFiles.size() > room()) {
                status.setText(getString(R.string.room_left, room()));
                return;
            }
            boolean sound = saved().getBoolean("sound", true);
            job = addTo == null ? PackJob.fromFiles(this, text, keptFiles, keptEdits, sound) : PackJob.addFiles(this, addTo, keptFiles, keptEdits, sound);
        }
        poll();
    }

    private void poll() {
        setBusy(!job.finished);
        if (!job.finished) {
            progress.setIndeterminate(job.total == 0);
            progress.setMax(Math.max(1, job.total));
            progress.setProgress(job.done.get());
            status.setText(job.total == 0 ? "" : getString(R.string.converting, job.done.get(), job.total));
            handler.postDelayed(this::poll, 300);
        } else if (TelegramClient.KEY_NEEDED.equals(job.error)) {
            saved().edit().putBoolean("key_wanted", true).apply();
            keyButton.setVisibility(View.VISIBLE);
            status.setText(R.string.key_needed);
        } else if (job.error != null) {
            status.setText(job.error);
        } else {
            if (job.skipped > 0) {
                Toast.makeText(this, getString(R.string.pack_ready_skipped, job.skipped), Toast.LENGTH_LONG).show();
            }
            Burst.wanted = addTo == null;
            startActivity(new Intent(this, EntryActivity.class).putExtra(EntryActivity.EXTRA_OPEN_PACK, addTo == null ? null : addTo.identifier).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        }
    }

    private void setBusy(boolean busy) {
        progress.setVisibility(busy ? View.VISIBLE : View.GONE);
        makeButton.setEnabled(!busy);
        chosen.setAlpha(busy ? .45f : 1);
        pickButton.setEnabled(!busy);
        soundButton.setEnabled(!busy);
        reviewButton.setEnabled(!busy);
        nameField.setEnabled(!busy);
        if (busy) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } else {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
    }

    @Override
    public boolean onSupportNavigateUp() {
        onBackPressed();
        return true;
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        handler.removeCallbacksAndMessages(null);
        if (isFinishing() && job != null && !job.finished) {
            job.cancel();
        }
    }
}
