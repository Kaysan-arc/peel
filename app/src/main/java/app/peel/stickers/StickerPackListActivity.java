/*
 * Copyright (c) Meta Platforms, Inc. and affiliates.
 * All rights reserved.
 *
 * This source code is licensed under the BSD-style license found in the
 * LICENSE file in the root directory of this source tree.
 */

package app.peel.stickers;

import android.os.AsyncTask;
import android.os.Bundle;
import android.content.Intent;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.Toast;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;


public class StickerPackListActivity extends AddStickerPackActivity {
    public static final String EXTRA_STICKER_PACK_LIST_DATA = "sticker_pack_list";
    private static final String SELECTED = "selected";
    private static final int STICKER_PREVIEW_DISPLAY_LIMIT = 5;
    private LinearLayoutManager packLayoutManager;
    private RecyclerView packRecyclerView;
    private StickerPackListAdapter allStickerPacksListAdapter;
    private WhiteListCheckAsyncTask whiteListCheckAsyncTask;
    private ArrayList<StickerPack> stickerPackList;
    /** Ids of the ticked packs, or null when not choosing. */
    private java.util.LinkedHashSet<String> selected;
    /** On the way to a pack's page, which then says what happened. */
    private boolean opening;
    /** The pack that was sent to WhatsApp last. */
    private volatile String askedFor;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_sticker_pack_list);
        packRecyclerView = findViewById(R.id.sticker_pack_list);
        stickerPackList = getIntent().getParcelableArrayListExtra(EXTRA_STICKER_PACK_LIST_DATA);
        stickerPackList.removeIf(pack -> !PackStore.exists(this, pack.identifier));
        sortPacks();
        if (savedInstanceState != null && savedInstanceState.getStringArrayList(SELECTED) != null) {
            selected = new java.util.LinkedHashSet<>(savedInstanceState.getStringArrayList(SELECTED));
        }
        showStickerPackList(stickerPackList);
        findViewById(R.id.new_pack_button).setOnClickListener(v -> startActivity(new Intent(this, MakePackActivity.class)));
        findViewById(R.id.telegram_button).setOnClickListener(v -> startActivity(new Intent(this, MakePackActivity.class).putExtra(MakePackActivity.EXTRA_TELEGRAM, true)));
        findViewById(R.id.open_whatsapp_button).setOnClickListener(v -> {
            Intent intent = getPackageManager().getLaunchIntentForPackage(WhitelistCheck.CONSUMER_WHATSAPP_PACKAGE_NAME);
            if (intent != null) {
                startActivity(intent);
            } else {
                Toast.makeText(this, "WhatsApp is not installed", Toast.LENGTH_SHORT).show();
            }
        });
        findViewById(R.id.pick_all).setOnClickListener(v -> pickAll());
        findViewById(R.id.pick_combine).setOnClickListener(v -> askToCombine());
        findViewById(R.id.pick_delete).setOnClickListener(v -> deleteSelected());
        showState();
        String open = savedInstanceState == null ? getIntent().getStringExtra(EntryActivity.EXTRA_OPEN_PACK) : null;
        for (StickerPack pack : stickerPackList) {
            if (pack.identifier.equals(open)) {
                opening = true;
                startActivity(new Intent(this, StickerPackDetailsActivity.class)
                        .putExtra(StickerPackDetailsActivity.EXTRA_SHOW_UP_BUTTON, true)
                        .putExtra(StickerPackDetailsActivity.EXTRA_STICKER_PACK_DATA, pack));
            }
        }
    }

    private static boolean newestFirst(android.content.Context context) {
        return context.getSharedPreferences("app", MODE_PRIVATE).getBoolean("newest_first", true);
    }

    private void sortPacks() {
        sort(this, stickerPackList);
    }

    static void sort(android.content.Context context, List<StickerPack> packs) {
        java.util.Comparator<StickerPack> oldestFirst = java.util.Comparator.<StickerPack>comparingLong(pack -> madeAt(pack.identifier))
                .thenComparingInt(pack -> pack.identifier.length())
                .thenComparing(pack -> pack.identifier);
        packs.sort(newestFirst(context) ? oldestFirst.reversed() : oldestFirst);
    }

    /** Packs made in the app carry their time in the id. Built-in ones count as the oldest. */
    private static long madeAt(String identifier) {
        java.util.regex.Matcher id = java.util.regex.Pattern.compile("u(\\d{1,15})_.*").matcher(identifier);
        long time = id.matches() ? Long.parseLong(id.group(1)) : 0;
        return time > System.currentTimeMillis() ? 0 : time;
    }

    private void showState() {
        boolean choosing = selected != null;
        boolean empty = stickerPackList.isEmpty();
        packRecyclerView.setVisibility(empty ? View.GONE : View.VISIBLE);
        findViewById(R.id.empty_view).setVisibility(empty ? View.VISIBLE : View.GONE);
        findViewById(R.id.bottom_bar).setVisibility(choosing ? View.GONE : View.VISIBLE);
        findViewById(R.id.pick_bar).setVisibility(choosing ? View.VISIBLE : View.GONE);
        if (choosing) {
            able(R.id.pick_combine, selected.size() > 1);
            able(R.id.pick_delete, !selected.isEmpty());
        }
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(choosing);
            getSupportActionBar().setHomeAsUpIndicator(choosing ? R.drawable.ic_close : 0);
            getSupportActionBar().setHomeActionContentDescription(choosing ? R.string.cancel : 0);
            getSupportActionBar().setTitle(choosing ? String.valueOf(selected.size()) : "");
        }
        int stickers = 0;
        for (StickerPack pack : stickerPackList) {
            stickers += pack.getStickers().size();
        }
        ((android.widget.TextView) findViewById(R.id.hero_line)).setText(getString(R.string.hero_line,
                getResources().getQuantityString(R.plurals.packs, stickerPackList.size(), stickerPackList.size()),
                getResources().getQuantityString(R.plurals.stickers, stickers, stickers)));
        invalidateOptionsMenu();
        allStickerPacksListAdapter.refreshSelection();
    }

    private void setSelected(java.util.LinkedHashSet<String> ids) {
        selected = ids;
        showState();
    }

    private final StickerPackListAdapter.Selection selection = new StickerPackListAdapter.Selection() {
        @Override
        public boolean isActive() {
            return selected != null;
        }

        @Override
        public boolean isSelected(StickerPack pack) {
            return selected.contains(pack.identifier);
        }

        @Override
        public void toggle(StickerPack pack) {
            if (!selected.remove(pack.identifier)) {
                selected.add(pack.identifier);
            }
            showState();
        }

        @Override
        public void onLongPress(StickerPack pack) {
            if (selected == null) {
                selected = new java.util.LinkedHashSet<>();
            }
            toggle(pack);
        }
    };

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.pack_list, menu);
        return true;
    }

    @Override
    public boolean onPrepareOptionsMenu(Menu menu) {
        menu.findItem(R.id.action_undo).setVisible(selected == null && Undo.last(this) != null);
        menu.findItem(R.id.action_settings).setVisible(selected == null);
        menu.findItem(R.id.action_delete).setVisible(selected == null && !stickerPackList.isEmpty());
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == R.id.action_delete) {
            setSelected(new java.util.LinkedHashSet<>());
            return true;
        }
        if (item.getItemId() == R.id.action_undo) {
            Undo.Step step = Undo.last(this);
            if (step != null) {
                Dialogs.askToUndo(this, step, () -> Progress.run(this, PackJob.undo(this), () -> restart(null)));
            }
            return true;
        }
        if (item.getItemId() == R.id.action_settings) {
            startActivity(new Intent(this, SettingsActivity.class).putParcelableArrayListExtra(SettingsActivity.EXTRA_PACKS, stickerPackList));
            return true;
        }
        if (item.getItemId() == android.R.id.home) {
            setSelected(null);
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private void able(int button, boolean usable) {
        View view = findViewById(button);
        view.setEnabled(usable);
        view.setAlpha(usable ? 1 : .35f);
    }

    private void pickAll() {
        java.util.LinkedHashSet<String> all = new java.util.LinkedHashSet<>();
        for (StickerPack pack : stickerPackList) {
            all.add(pack.identifier);
        }
        setSelected(all.equals(selected) ? new java.util.LinkedHashSet<>() : all);
    }

    /** The pack that was picked first takes in the others, in the order they were picked. */
    private void askToCombine() {
        List<StickerPack> packs = new ArrayList<>();
        int total = 0;
        for (String identifier : selected) {
            for (StickerPack pack : stickerPackList) {
                if (pack.identifier.equals(identifier)) {
                    packs.add(pack);
                    total += pack.getStickers().size();
                }
            }
        }
        if (packs.size() < 2) {
            return;
        }
        if (total > PackStore.MAX) {
            android.widget.Toast.makeText(this, getString(R.string.combine_too_many, total), android.widget.Toast.LENGTH_LONG).show();
            return;
        }
        StickerPack first = packs.remove(0);
        List<String> names = new ArrayList<>();
        for (StickerPack pack : packs) {
            names.add(pack.name);
        }
        androidx.appcompat.app.AlertDialog dialog = new androidx.appcompat.app.AlertDialog.Builder(this)
                .setMessage(getString(R.string.combine_question, android.text.TextUtils.join(", ", names), first.name, total))
                .setNegativeButton(" ", null)
                .setNegativeButtonIcon(getDrawable(R.drawable.ic_close))
                .setPositiveButton(" ", (d, which) -> combine(first, packs))
                .setPositiveButtonIcon(getDrawable(R.drawable.ic_combine))
                .show();
        dialog.getButton(android.content.DialogInterface.BUTTON_NEGATIVE).setContentDescription(getString(R.string.cancel));
        dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setContentDescription(getString(R.string.combine));
    }

    private void combine(StickerPack first, List<StickerPack> others) {
        Progress.run(this, PackJob.combine(this, first, others), () -> restart(first.identifier));
    }

    private void restart(String openPack) {
        startActivity(new Intent(this, EntryActivity.class).putExtra(EntryActivity.EXTRA_OPEN_PACK, openPack).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
    }

    private void deleteSelected() {
        List<StickerPack> packs = new ArrayList<>();
        for (StickerPack pack : stickerPackList) {
            if (selected.contains(pack.identifier)) {
                packs.add(pack);
            }
        }
        Progress.run(this, PackJob.delete(this, packs), () -> {
            stickerPackList.removeAll(packs);
            allStickerPacksListAdapter.notifyDataSetChanged();
            setSelected(null);
            UndoBar.offer(this, findViewById(R.id.bottom_bar));
        });
    }

    @Override
    public void onBackPressed() {
        if (selected != null) {
            setSelected(null);
        } else {
            super.onBackPressed();
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putStringArrayList(SELECTED, selected == null ? null : new ArrayList<>(selected));
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!opening) {
            UndoBar.offer(this, findViewById(R.id.bottom_bar));
            Burst.showIfWanted(this);
        }
        opening = false;
        List<StickerPack> before = new ArrayList<>(stickerPackList);
        sortPacks();
        if (!before.equals(stickerPackList)) { // the order was changed in the settings
            allStickerPacksListAdapter.notifyDataSetChanged();
            packRecyclerView.scrollToPosition(0);
        }
        whiteListCheckAsyncTask = new WhiteListCheckAsyncTask(this);
        whiteListCheckAsyncTask.execute(stickerPackList.toArray(new StickerPack[0]));
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (whiteListCheckAsyncTask != null && !whiteListCheckAsyncTask.isCancelled()) {
            whiteListCheckAsyncTask.cancel(true);
        }
    }

    private void showStickerPackList(List<StickerPack> stickerPackList) {
        allStickerPacksListAdapter = new StickerPackListAdapter(stickerPackList, onAddButtonClickedListener, selection);
        packRecyclerView.setAdapter(allStickerPacksListAdapter);
        packRecyclerView.setHasFixedSize(true);
        packRecyclerView.setItemViewCacheSize(12); // packs just out of sight stay ready
        packLayoutManager = new LinearLayoutManager(this);
        packLayoutManager.setOrientation(RecyclerView.VERTICAL);
        packRecyclerView.setLayoutManager(packLayoutManager);
        android.view.View hero = findViewById(R.id.hero);
        Look.shine(findViewById(R.id.hero_title));
        packRecyclerView.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@androidx.annotation.NonNull RecyclerView view, int dx, int dy) {
                int offset = view.computeVerticalScrollOffset();
                hero.setTranslationY(-offset * .6f);
                hero.setAlpha(Math.max(0, 1 - offset / (110 * getResources().getDisplayMetrics().density)));
                sky.setScroll(offset);
            }
        });
        packRecyclerView.getViewTreeObserver().addOnGlobalLayoutListener(this::recalculateColumnCount);
    }


    private final StickerPackListAdapter.OnAddButtonClickedListener onAddButtonClickedListener = pack -> {
        askedFor = pack.identifier;
        addStickerPackToWhatsApp(pack.identifier, pack.name);
    };


    private void recalculateColumnCount() {
        final int previewSize = getResources().getDimensionPixelSize(R.dimen.sticker_pack_list_item_preview_image_size);
        int firstVisibleItemPosition = packLayoutManager.findFirstVisibleItemPosition();
        StickerPackListItemViewHolder viewHolder = (StickerPackListItemViewHolder) packRecyclerView.findViewHolderForAdapterPosition(firstVisibleItemPosition);
        if (viewHolder != null) {
            final int widthOfImageRow = viewHolder.imageRowView.getMeasuredWidth();
            final int max = Math.max(widthOfImageRow / previewSize, 1);
            int maxNumberOfImagesInARow = Math.min(STICKER_PREVIEW_DISPLAY_LIMIT, max);
            int minMarginBetweenImages = (widthOfImageRow - maxNumberOfImagesInARow * previewSize) / (maxNumberOfImagesInARow - 1);
            allStickerPacksListAdapter.setImageRowSpec(maxNumberOfImagesInARow, minMarginBetweenImages);
        }
    }


    static class WhiteListCheckAsyncTask extends AsyncTask<StickerPack, Void, List<StickerPack>> {
        private final WeakReference<StickerPackListActivity> stickerPackListActivityWeakReference;

        WhiteListCheckAsyncTask(StickerPackListActivity stickerPackListActivity) {
            this.stickerPackListActivityWeakReference = new WeakReference<>(stickerPackListActivity);
        }

        @Override
        protected final List<StickerPack> doInBackground(StickerPack... stickerPackArray) {
            final StickerPackListActivity stickerPackListActivity = stickerPackListActivityWeakReference.get();
            if (stickerPackListActivity == null) {
                return Arrays.asList(stickerPackArray);
            }
            for (StickerPack stickerPack : stickerPackArray) {
                boolean added = WhitelistCheck.isWhitelisted(stickerPackListActivity, stickerPack.identifier);
                if (added && stickerPack.identifier.equals(stickerPackListActivity.askedFor)) {
                    stickerPackListActivity.askedFor = null;
                    Burst.wanted = true;
                }
                stickerPack.setIsWhitelisted(added);
            }
            return Arrays.asList(stickerPackArray);
        }

        @Override
        protected void onPostExecute(List<StickerPack> stickerPackList) {
            final StickerPackListActivity stickerPackListActivity = stickerPackListActivityWeakReference.get();
            if (stickerPackListActivity != null) {
                stickerPackListActivity.allStickerPacksListAdapter.refreshSelection();
                Burst.showIfWanted(stickerPackListActivity);
            }
        }
    }
}
