/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 * All rights reserved.
 *
 * This source code is licensed under the BSD-style license found in the
 * LICENSE file in the root directory of this source tree.
 */

package app.peel.stickers;

import android.content.Intent;
import android.net.Uri;
import android.os.AsyncTask;
import android.os.Bundle;
import android.text.format.Formatter;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewTreeObserver;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.facebook.drawee.view.SimpleDraweeView;

import java.lang.ref.WeakReference;
import java.util.List;

public class StickerPackDetailsActivity extends AddStickerPackActivity {

    /**
     * Do not change below values of below 3 lines as this is also used by WhatsApp
     */
    public static final String EXTRA_STICKER_PACK_ID = "sticker_pack_id";
    public static final String EXTRA_STICKER_PACK_AUTHORITY = "sticker_pack_authority";
    public static final String EXTRA_STICKER_PACK_NAME = "sticker_pack_name";

    public static final String EXTRA_STICKER_PACK_WEBSITE = "sticker_pack_website";
    public static final String EXTRA_STICKER_PACK_EMAIL = "sticker_pack_email";
    public static final String EXTRA_STICKER_PACK_PRIVACY_POLICY = "sticker_pack_privacy_policy";
    public static final String EXTRA_STICKER_PACK_LICENSE_AGREEMENT = "sticker_pack_license_agreement";
    public static final String EXTRA_STICKER_PACK_TRAY_ICON = "sticker_pack_tray_icon";
    public static final String EXTRA_SHOW_UP_BUTTON = "show_up_button";
    public static final String EXTRA_STICKER_PACK_DATA = "sticker_pack";


    private RecyclerView recyclerView;
    private GridLayoutManager layoutManager;
    private StickerPreviewAdapter stickerPreviewAdapter;
    private int numColumns;
    private com.google.android.material.button.MaterialButton mainButton;
    private TextView sizeView;
    private boolean askedFor;
    private StickerPack stickerPack;
    private View divider;
    private WhiteListCheckAsyncTask whiteListCheckAsyncTask;


    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_sticker_pack_details);
        boolean showUpButton = getIntent().getBooleanExtra(EXTRA_SHOW_UP_BUTTON, false);
        stickerPack = getIntent().getParcelableExtra(EXTRA_STICKER_PACK_DATA);
        sky.setHorizon(.3f);
        sky.setQuiet();
        findViewById(R.id.pack_header).setBackground(Look.current(this).card(this, 0));
        TextView packNameTextView = findViewById(R.id.pack_name);
        ImageView packTrayIcon = findViewById(R.id.tray_image);
        StickerPackListAdapter.round(packTrayIcon, 18);
        ((android.widget.ProgressBar) findViewById(R.id.pack_meter)).setProgress(stickerPack.getStickers().size());
        TextView packSizeTextView = findViewById(R.id.pack_size);
        SimpleDraweeView expandedStickerView = findViewById(R.id.sticker_details_expanded_sticker);

        mainButton = findViewById(R.id.main_button);
        sizeView = packSizeTextView;
        findViewById(R.id.add_button).setOnClickListener(v -> add());
        findViewById(R.id.edit_button).setOnClickListener(v -> edit());
        findViewById(R.id.pick_all).setOnClickListener(v -> pickAll());
        findViewById(R.id.pick_emoji).setOnClickListener(v -> chooseEmojis());
        findViewById(R.id.pick_icon).setOnClickListener(v -> run(PackJob.icon(this, stickerPack, stickerPack.getStickers().get(stickerPreviewAdapter.picked().iterator().next()))));
        findViewById(R.id.pick_move).setOnClickListener(v -> move());
        findViewById(R.id.pick_delete).setOnClickListener(v -> deletePicked());
        layoutManager = new GridLayoutManager(this, 1);
        recyclerView = findViewById(R.id.sticker_list);
        recyclerView.setLayoutManager(layoutManager);
        recyclerView.getViewTreeObserver().addOnGlobalLayoutListener(pageLayoutListener);
        recyclerView.addOnScrollListener(dividerScrollListener);
        divider = findViewById(R.id.divider);
        if (stickerPreviewAdapter == null) {
            stickerPreviewAdapter = new StickerPreviewAdapter(getLayoutInflater(), R.drawable.sticker_error, getResources().getDimensionPixelSize(R.dimen.sticker_pack_details_image_size), getResources().getDimensionPixelSize(R.dimen.sticker_pack_details_image_padding), stickerPack, expandedStickerView);
            recyclerView.setAdapter(stickerPreviewAdapter);
            stickerPreviewAdapter.setOnPicked(this::showPicking);
            dragging.attachToRecyclerView(recyclerView);
        }
        packNameTextView.setText(stickerPack.name);
        android.graphics.drawable.Drawable pencil = getDrawable(R.drawable.ic_edit).mutate();
        float density = getResources().getDisplayMetrics().density;
        pencil.setBounds(0, 0, Math.round(14 * density), Math.round(14 * density));
        packNameTextView.setCompoundDrawablesRelative(null, null, pencil, null);
        packNameTextView.setCompoundDrawablePadding(Math.round(6 * density));
        View header = findViewById(R.id.pack_header); // easier to hit than the name alone
        header.setContentDescription(stickerPack.name + ", " + getString(R.string.rename_pack));
        header.setOnClickListener(v -> askForName());
        packTrayIcon.setImageURI(StickerPackLoader.getStickerAssetUri(stickerPack.identifier, stickerPack.trayImageFile));
        updateAddUI(stickerPack.getIsWhitelisted());
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(showUpButton);
            getSupportActionBar().setTitle("");
        }
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.toolbar, menu);
        return super.onCreateOptionsMenu(menu);
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        java.util.Set<Integer> picked = stickerPreviewAdapter.picked();
        if (item.getItemId() == R.id.action_delete) {
            stickerPreviewAdapter.setPicked(new java.util.TreeSet<>());
            return true;
        }
        if (item.getItemId() == android.R.id.home && picked != null) {
            stickerPreviewAdapter.setPicked(null);
            return true;
        }
        if (item.getItemId() == R.id.action_undo) {
            undo();
            return true;
        }
        if (item.getItemId() == android.R.id.home && leaveChanged()) {
            return true;
        }
        return super.onOptionsItemSelected(item);
    }


    @Override
    public boolean onPrepareOptionsMenu(Menu menu) {
        java.util.Set<Integer> picked = stickerPreviewAdapter.picked();
        Undo.Step step = Undo.last(this);
        menu.findItem(R.id.action_undo).setVisible(picked == null && (orderChanged || step != null && step.packs.contains(stickerPack.identifier)));
        menu.findItem(R.id.action_delete).setVisible(picked == null);
        return super.onPrepareOptionsMenu(menu);
    }

    private void showPicking() {
        java.util.Set<Integer> picked = stickerPreviewAdapter.picked();
        if (getSupportActionBar() != null) {
            getSupportActionBar().setTitle(picked == null ? "" : String.valueOf(picked.size()));
            getSupportActionBar().setHomeAsUpIndicator(picked == null ? 0 : R.drawable.ic_close);
        }
        findViewById(R.id.bottom_bar).setVisibility(picked == null ? View.VISIBLE : View.GONE);
        findViewById(R.id.pick_bar).setVisibility(picked == null ? View.GONE : View.VISIBLE);
        int count = picked == null ? 0 : picked.size();
        able(R.id.pick_emoji, count > 0);
        able(R.id.pick_icon, count == 1);
        able(R.id.pick_move, count > 0);
        able(R.id.pick_delete, count > 0);
        invalidateOptionsMenu();
    }

    private void able(int button, boolean usable) {
        View view = findViewById(button);
        view.setEnabled(usable);
        view.setAlpha(usable ? 1 : .35f);
    }

    private void pickAll() {
        java.util.Set<Integer> all = new java.util.TreeSet<>();
        for (int i = 0; i < stickerPack.getStickers().size(); i++) {
            all.add(i);
        }
        stickerPreviewAdapter.setPicked(all.equals(stickerPreviewAdapter.picked()) ? new java.util.TreeSet<>() : all);
    }

    private void add() {
        startActivity(new Intent(this, MakePackActivity.class).putExtra(MakePackActivity.EXTRA_ADD_TO, stickerPack));
    }

    @Override
    public void onBackPressed() {
        if (stickerPreviewAdapter.picked() != null) {
            stickerPreviewAdapter.setPicked(null);
        } else if (!leaveChanged()) {
            super.onBackPressed();
        }
    }

    private void deletePicked() {
        java.util.Set<Integer> picked = stickerPreviewAdapter.picked();
        if (picked == null) {
            return;
        }
        if (picked.size() == stickerPack.getStickers().size()) {
            deletePack();
            return;
        }
        java.util.ArrayList<Edit> edits = new java.util.ArrayList<>();
        for (int i = 0; i < stickerPack.getStickers().size(); i++) {
            Edit edit = new Edit();
            edit.leftOut = picked.contains(i);
            edits.add(edit);
        }
        save(edits);
    }

    private static final int EDIT = 7;

    /** Without stickers there is no pack. */
    private void deletePack() {
        orderChanged = false;
        Progress.run(this, PackJob.delete(this, java.util.Collections.singletonList(stickerPack)), () -> restart(null));
    }

    private void restart(String openPack) {
        startActivity(new Intent(this, EntryActivity.class).putExtra(EntryActivity.EXTRA_OPEN_PACK, openPack).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
    }

    private void edit() {
        java.util.ArrayList<Uri> pictures = new java.util.ArrayList<>();
        java.util.ArrayList<Uri> sounds = new java.util.ArrayList<>();
        java.util.ArrayList<Edit> edits = new java.util.ArrayList<>();
        for (Sticker sticker : stickerPack.getStickers()) {
            pictures.add(StickerPackLoader.getStickerAssetUri(stickerPack.identifier, sticker.imageFileName));
            sounds.add(sticker.hasSound() ? StickerPackLoader.getStickerAssetUri(stickerPack.identifier, sticker.soundFileName) : null);
            edits.add(new Edit());
        }
        startActivityForResult(new Intent(this, EditActivity.class)
                .putParcelableArrayListExtra(EditActivity.EXTRA_FILES, pictures)
                .putParcelableArrayListExtra(EditActivity.EXTRA_PACK_SOUNDS, sounds)
                .putExtra(EditActivity.EXTRA_EDITS, edits)
                .putExtra(EditActivity.EXTRA_INDEX, stickerPreviewAdapter.positionToEdit()), EDIT);
    }

    @Override
    @SuppressWarnings("unchecked")
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != EDIT || result != RESULT_OK || data == null) {
            return;
        }
        java.util.ArrayList<Edit> edits = (java.util.ArrayList<Edit>) data.getSerializableExtra(EditActivity.EXTRA_EDITS);
        if (edits.stream().allMatch(edit -> edit.leftOut)) {
            deletePack();
            return;
        }
        save(edits);
    }

    private void askForName() {
        if (stickerPreviewAdapter.picked() != null) {
            return;
        }
        android.widget.EditText field = new android.widget.EditText(this);
        field.setSingleLine();
        field.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        field.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(120)});
        field.setText(stickerPack.name);
        field.setSelectAllOnFocus(true);
        android.widget.FrameLayout box = new android.widget.FrameLayout(this);
        int space = Math.round(20 * getResources().getDisplayMetrics().density);
        box.setPadding(space, space, space, 0);
        box.addView(field);
        androidx.appcompat.app.AlertDialog dialog = new androidx.appcompat.app.AlertDialog.Builder(this).setView(box)
                .setNegativeButton(" ", null)
                .setNegativeButtonIcon(getDrawable(R.drawable.ic_close))
                .setPositiveButton(" ", (d, which) -> rename(field.getText().toString().trim()))
                .setPositiveButtonIcon(getDrawable(R.drawable.ic_done))
                .create();
        dialog.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        dialog.show();
        dialog.getButton(android.content.DialogInterface.BUTTON_NEGATIVE).setContentDescription(getString(R.string.cancel));
        dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setContentDescription(getString(R.string.save));
        field.requestFocus();
        field.setOnEditorActionListener((v, action, event) -> {
            dialog.dismiss();
            rename(field.getText().toString().trim());
            return true;
        });
    }

    private void rename(String name) {
        if (!name.isEmpty() && !name.equals(stickerPack.name)) {
            run(PackJob.rename(this, stickerPack, name));
        }
    }

    private void save(java.util.ArrayList<Edit> edits) {
        run(PackJob.editPack(this, stickerPack, edits));
    }

    private void run(PackJob job) {
        orderChanged = false; // every change saves the order that is on the screen
        Progress.run(this, job, () -> restart(stickerPack.identifier));
    }

    private boolean orderChanged;
    private boolean listIsOld;

    /** The screen behind this one still shows the pack as it was, so it is loaded again. */
    private boolean leaveChanged() {
        if (orderChanged) {
            orderChanged = false;
            Progress.run(this, PackJob.order(this, stickerPack), () -> restart(null));
            return true;
        }
        if (listIsOld) {
            restart(null);
        }
        return listIsOld;
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (orderChanged) {
            orderChanged = false;
            listIsOld = true;
            PackJob.order(this, stickerPack);
        }
    }

    private void move() {
        java.util.Set<Integer> picked = new java.util.TreeSet<>(stickerPreviewAdapter.picked());
        Dialogs.choosePack(this, stickerPack.identifier, picked.size(), true, (pack, keepCopy) -> run(PackJob.move(this, stickerPack, picked, pack, keepCopy)), null);
    }

    private void chooseEmojis() {
        java.util.Set<Integer> picked = new java.util.TreeSet<>(stickerPreviewAdapter.picked());
        List<String> same = null;
        for (int i : picked) {
            List<String> emojis = stickerPack.getStickers().get(i).emojis;
            same = same == null || same.equals(emojis) ? emojis : new java.util.ArrayList<>();
        }
        Dialogs.chooseEmojis(this, same, emojis -> run(PackJob.emojis(this, stickerPack, picked, emojis)));
    }

    private void undo() {
        if (orderChanged) { // not saved yet
            orderChanged = false;
            restart(stickerPack.identifier);
            return;
        }
        Undo.Step step = Undo.last(this);
        if (step != null) {
            Dialogs.askToUndo(this, step, () -> Progress.run(this, PackJob.undo(this), () -> restart(stickerPack.identifier)));
        }
    }

    /** Holding a sticker picks it, and dragging it from there moves it to another place. */
    private final androidx.recyclerview.widget.ItemTouchHelper dragging = new androidx.recyclerview.widget.ItemTouchHelper(
            new androidx.recyclerview.widget.ItemTouchHelper.SimpleCallback(androidx.recyclerview.widget.ItemTouchHelper.UP | androidx.recyclerview.widget.ItemTouchHelper.DOWN
                    | androidx.recyclerview.widget.ItemTouchHelper.START | androidx.recyclerview.widget.ItemTouchHelper.END, 0) {
                private boolean started;
                private boolean moved;

                @Override
                public void onSelectedChanged(RecyclerView.ViewHolder holder, int state) {
                    super.onSelectedChanged(holder, state);
                    if (holder != null && state == androidx.recyclerview.widget.ItemTouchHelper.ACTION_STATE_DRAG) {
                        started = stickerPreviewAdapter.picked() == null;
                        moved = false;
                        stickerPreviewAdapter.pick(holder.getAdapterPosition());
                        holder.itemView.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
                    }
                }

                @Override
                public boolean onMove(@NonNull RecyclerView view, @NonNull RecyclerView.ViewHolder from, @NonNull RecyclerView.ViewHolder to) {
                    if (!moved) { // it is a drag after all
                        moved = true;
                        if (started) {
                            stickerPreviewAdapter.setPicked(null);
                        } else {
                            stickerPreviewAdapter.pick(from.getAdapterPosition());
                        }
                    }
                    stickerPreviewAdapter.move(from.getAdapterPosition(), to.getAdapterPosition());
                    orderChanged = true;
                    return true;
                }

                @Override
                public void clearView(@NonNull RecyclerView view, @NonNull RecyclerView.ViewHolder holder) {
                    super.clearView(view, holder);
                    invalidateOptionsMenu();
                }

                @Override
                public void onSwiped(@NonNull RecyclerView.ViewHolder holder, int direction) {
                }
            });

    private final ViewTreeObserver.OnGlobalLayoutListener pageLayoutListener = new ViewTreeObserver.OnGlobalLayoutListener() {
        @Override
        public void onGlobalLayout() {
            fitStickers();
        }
    };

    /** Few stickers are shown big, and they get smaller as the pack fills up. */
    private void fitStickers() {
        int count = stickerPack.getStickers().size();
        int width = recyclerView.getWidth() - recyclerView.getPaddingLeft() - recyclerView.getPaddingRight();
        int height = recyclerView.getHeight();
        if (count == 0 || width <= 0 || height <= 0) {
            return;
        }
        int smallest = getResources().getDimensionPixelSize(R.dimen.sticker_pack_details_image_size);
        int most = Math.max(1, recyclerView.getWidth() / smallest);
        int columns = count <= 2 ? 1 : Math.min(most, (int) Math.ceil(Math.sqrt(count)));
        if (width > height) { // sideways there is room for more next to each other
            columns = Math.min(most, Math.max(columns, count <= 2 ? count : columns * 2));
        }
        int column = width / columns;
        int size = count <= 2 ? Math.max(smallest, Math.min(column, height / (columns == 1 ? count : 1))) : column;
        if (numColumns != columns) {
            layoutManager.setSpanCount(columns);
            numColumns = columns;
        }
        stickerPreviewAdapter.setCellSize(size, (column - size) / 2, Math.min(width, height));
    }

    private final RecyclerView.OnScrollListener dividerScrollListener = new RecyclerView.OnScrollListener() {
        @Override
        public void onScrollStateChanged(@NonNull final RecyclerView recyclerView, final int newState) {
            super.onScrollStateChanged(recyclerView, newState);
            updateDivider(recyclerView);
        }

        @Override
        public void onScrolled(@NonNull final RecyclerView recyclerView, final int dx, final int dy) {
            super.onScrolled(recyclerView, dx, dy);
            updateDivider(recyclerView);
        }

        private void updateDivider(RecyclerView recyclerView) {
            boolean showDivider = recyclerView.computeVerticalScrollOffset() > 0;
            if (divider != null) {
                divider.setVisibility(showDivider ? View.VISIBLE : View.INVISIBLE);
            }
        }
    };

    @Override
    protected void onResume() {
        super.onResume();
        UndoBar.offer(this, findViewById(R.id.bottom_bar));
        whiteListCheckAsyncTask = new WhiteListCheckAsyncTask(this);
        whiteListCheckAsyncTask.execute(stickerPack);
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (stickerPreviewAdapter != null) {
            stickerPreviewAdapter.stopSound();
        }
        if (whiteListCheckAsyncTask != null && !whiteListCheckAsyncTask.isCancelled()) {
            whiteListCheckAsyncTask.cancel(true);
        }
    }

    /** Into WhatsApp first, then more stickers while there is room, then making them nicer. */
    private void updateAddUI(boolean added) {
        if (added && askedFor) {
            askedFor = false;
            Burst.wanted = true;
            Burst.showIfWanted(this);
        }
        stickerPack.setIsWhitelisted(added);
        boolean room = stickerPack.getStickers().size() < PackStore.MAX;
        int label = !added ? R.string.add_to_whatsapp : room ? R.string.add_stickers : R.string.edit_pack;
        if (!added) {
            mainButton.setIconResource(R.drawable.ic_to_whatsapp);
        } else {
            mainButton.setIconResource(room ? R.drawable.ic_add_photo : R.drawable.ic_tune);
        }
        mainButton.setContentDescription(getString(label));
        mainButton.setTooltipText(getString(label));
        mainButton.setOnClickListener(v -> {
            if (!added) {
                askedFor = true;
                addStickerPackToWhatsApp(stickerPack.identifier, stickerPack.name);
            } else if (room) {
                add();
            } else {
                edit();
            }
        });
        findViewById(R.id.add_button).setVisibility(!added && room ? View.VISIBLE : View.GONE);
        findViewById(R.id.edit_button).setVisibility(added && !room ? View.GONE : View.VISIBLE);
        String size = stickerPack.getStickers().size() + "/" + PackStore.MAX + " · " + Formatter.formatShortFileSize(this, stickerPack.getTotalSize());
        sizeView.setText(added ? size + " · " + getString(R.string.in_whatsapp) : size);
    }

    static class WhiteListCheckAsyncTask extends AsyncTask<StickerPack, Void, Boolean> {
        private final WeakReference<StickerPackDetailsActivity> stickerPackDetailsActivityWeakReference;

        WhiteListCheckAsyncTask(StickerPackDetailsActivity stickerPackListActivity) {
            this.stickerPackDetailsActivityWeakReference = new WeakReference<>(stickerPackListActivity);
        }

        @Override
        protected final Boolean doInBackground(StickerPack... stickerPacks) {
            StickerPack stickerPack = stickerPacks[0];
            final StickerPackDetailsActivity stickerPackDetailsActivity = stickerPackDetailsActivityWeakReference.get();
            if (stickerPackDetailsActivity == null) {
                return false;
            }
            return WhitelistCheck.isWhitelisted(stickerPackDetailsActivity, stickerPack.identifier);
        }

        @Override
        protected void onPostExecute(Boolean isWhitelisted) {
            final StickerPackDetailsActivity stickerPackDetailsActivity = stickerPackDetailsActivityWeakReference.get();
            if (stickerPackDetailsActivity != null) {
                stickerPackDetailsActivity.updateAddUI(isWhitelisted);
            }
        }
    }
}
