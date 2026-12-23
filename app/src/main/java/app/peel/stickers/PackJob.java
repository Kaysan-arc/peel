package app.peel.stickers;

import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;
import android.util.Log;

import androidx.annotation.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

/** Downloads and converts a whole pack in the background. */
final class PackJob {
    interface Source {
        byte[] read() throws IOException;
    }

    static final class Input {
        final Source source;
        final String emoji;
        @Nullable
        final Edit edit;

        Input(Source source, String emoji) {
            this(source, emoji, null);
        }

        Input(Source source, String emoji, @Nullable Edit edit) {
            this.edit = edit;
            this.source = source;
            this.emoji = emoji;
        }
    }

    private static final class Converted {
        List<WebpWriter.Frame> single;
        byte[] webp;
        byte[] readyStill;
        byte[] sound;
        Bitmap first;
        String emoji;
    }

    static volatile PackJob current;

    final AtomicInteger done = new AtomicInteger();
    volatile int total;
    volatile boolean withSound = true;
    volatile boolean finished;
    volatile String error;
    /** Something worth saying when it went well. */
    @Nullable
    volatile String message;
    volatile int skipped;
    private volatile boolean cancelled;

    void cancel() {
        cancelled = true;
    }

    static PackJob fromFiles(Context context, String name, List<Uri> uris, @Nullable List<Edit> edits, boolean withSound) {
        Context app = context.getApplicationContext();
        List<Input> inputs = inputs(app, uris, edits);
        PackJob job = new PackJob();
        job.withSound = withSound;
        job.start(() -> job.build(app, name, "Me", inputs));
        return job;
    }

    /** Puts new stickers at the end of a pack that already exists. */
    static PackJob addFiles(Context context, StickerPack pack, List<Uri> uris, @Nullable List<Edit> edits, boolean withSound) {
        Context app = context.getApplicationContext();
        List<Input> inputs = inputs(app, uris, edits);
        PackJob job = new PackJob();
        job.withSound = withSound;
        job.start(() -> change(app, app.getString(R.string.did_add, pack.name), () -> job.extend(app, pack, inputs), pack.identifier));
        return job;
    }

    private static List<Input> inputs(Context app, List<Uri> uris, @Nullable List<Edit> edits) {
        List<Input> inputs = new ArrayList<>();
        for (int i = 0; i < uris.size(); i++) {
            Uri uri = uris.get(i);
            inputs.add(new Input(() -> {
                try (InputStream in = app.getContentResolver().openInputStream(uri)) {
                    if (in == null) {
                        throw new IOException("file could not be opened");
                    }
                    return TelegramClient.readAll(in);
                } catch (SecurityException e) {
                    throw new IOException("file could not be opened", e);
                }
            }, "\uD83D\uDE00", edits == null ? null : edits.get(i)));
        }
        return inputs;
    }

    static PackJob fromTelegram(Context context, TelegramClient client, String setName) {
        Context app = context.getApplicationContext();
        PackJob job = new PackJob();
        job.start(() -> {
            TelegramClient.StickerSet set = client.fetchSet(setName);
            List<Input> inputs = new ArrayList<>();
            for (TelegramClient.Entry entry : set.entries) {
                inputs.add(new Input(() -> client.download(entry), entry.emoji));
            }
            job.build(app, set.title, "Telegram", inputs);
        });
        return job;
    }

    /** Applies changes to a pack that already exists. If anything fails, the pack stays as it was. */
    static PackJob editPack(Context context, StickerPack pack, List<Edit> edits) {
        Context app = context.getApplicationContext();
        PackJob job = new PackJob();
        job.startQuietly(() -> change(app, app.getString(R.string.did_edit, pack.name), () -> job.rebuild(app, pack, edits), pack.identifier));
        return job;
    }

    static PackJob rename(Context context, StickerPack pack, String name) {
        Context app = context.getApplicationContext();
        PackJob job = new PackJob();
        job.startQuietly(() -> change(app, app.getString(R.string.did_rename, pack.name, name), () -> PackStore.rename(app, pack, name), pack.identifier));
        return job;
    }

    /** Moves the stickers of the other packs to the end of the first one. The others are only deleted once that is saved. */
    static PackJob combine(Context context, StickerPack first, List<StickerPack> others) {
        Context app = context.getApplicationContext();
        PackJob job = new PackJob();
        List<StickerPack> all = new ArrayList<>(others);
        all.add(first);
        job.startQuietly(() -> change(app, app.getString(R.string.did_combine, first.name), () -> job.merge(app, first, others), ids(all)));
        return job;
    }

    void merge(Context context, StickerPack first, List<StickerPack> others) throws Exception {
        List<StickerPack> all = new ArrayList<>();
        all.add(first);
        all.addAll(others);
        boolean animated = false;
        int count = 0;
        for (StickerPack pack : all) {
            animated |= pack.animatedStickerPack;
            count += pack.getStickers().size();
        }
        if (count > PackStore.MAX) {
            throw new IOException("Too many stickers for one pack: " + count);
        }
        List<PackStore.Changed> stickers = new ArrayList<>();
        for (StickerPack pack : all) {
            for (Sticker sticker : pack.getStickers()) {
                stickers.add(carry(context, pack, sticker, pack == first, animated));
            }
        }
        PackStore.replace(context, first, animated, stickers);
        for (StickerPack pack : others) {
            PackStore.delete(context, pack.identifier);
        }
    }

    /** One sticker on its way into a pack, which it may be in already. */
    private static PackStore.Changed carry(Context context, StickerPack from, Sticker sticker, boolean stays, boolean animated) throws IOException {
        boolean convert = animated && !from.animatedStickerPack; // stills can't be next to moving ones
        if (stays && !convert) {
            return new PackStore.Changed(sticker, null, null, false);
        }
        byte[] webp = StickerPackLoader.fetchStickerAsset(from.identifier, sticker.imageFileName, context.getContentResolver());
        if (convert) {
            webp = WebpWriter.writeAnimated(StickerConverter.decode(webp, context.getCacheDir(), null));
        }
        byte[] sound = sticker.hasSound() ? StickerPackLoader.fetchStickerAsset(from.identifier, sticker.soundFileName, context.getContentResolver()) : null;
        return new PackStore.Changed(sticker, webp, sound, false);
    }

    /** Puts some stickers of one pack at the end of another, and takes them out of the first unless a copy stays. */
    void transfer(Context context, StickerPack from, java.util.Set<Integer> positions, StickerPack to, boolean keepCopy) throws IOException {
        if (to.getStickers().size() + positions.size() > PackStore.MAX) {
            throw new IOException(context.getString(R.string.pack_full));
        }
        boolean animated = to.animatedStickerPack || from.animatedStickerPack;
        List<PackStore.Changed> stickers = new ArrayList<>();
        for (Sticker sticker : to.getStickers()) {
            stickers.add(carry(context, to, sticker, true, animated));
        }
        List<Sticker> staying = new ArrayList<>();
        for (int i = 0; i < from.getStickers().size(); i++) {
            Sticker sticker = from.getStickers().get(i);
            if (positions.contains(i)) {
                stickers.add(carry(context, from, sticker, false, animated));
            } else {
                staying.add(sticker);
            }
        }
        PackStore.replace(context, to, animated, stickers);
        if (keepCopy) {
            return;
        }
        if (staying.isEmpty()) {
            PackStore.delete(context, from.identifier);
        } else {
            PackStore.rearrange(context, from, staying);
        }
    }

    static PackJob move(Context context, StickerPack from, java.util.Set<Integer> positions, StickerPack to, boolean keepCopy) {
        Context app = context.getApplicationContext();
        java.util.Set<Integer> chosen = new java.util.TreeSet<>(positions);
        PackJob job = new PackJob();
        String what = app.getString(keepCopy ? R.string.did_copy : R.string.did_move, from.name, to.name);
        job.startQuietly(() -> {
            change(app, what, () -> job.transfer(app, from, chosen, to, keepCopy), from.identifier, to.identifier);
            job.message = what;
        });
        return job;
    }

    /** Saves the given order. */
    static PackJob order(Context context, StickerPack pack) {
        List<Sticker> order = new ArrayList<>(pack.getStickers());
        return small(context, R.string.did_order, pack, app -> PackStore.rearrange(app, pack, order));
    }

    static PackJob emojis(Context context, StickerPack pack, java.util.Set<Integer> positions, List<String> emojis) {
        List<Sticker> stickers = new ArrayList<>(pack.getStickers());
        for (int i : positions) {
            Sticker old = stickers.get(i);
            stickers.set(i, new Sticker(old.imageFileName, emojis, old.accessibilityText, old.soundFileName));
        }
        return small(context, R.string.did_emoji, pack, app -> PackStore.rearrange(app, pack, stickers));
    }

    static PackJob icon(Context context, StickerPack pack, Sticker sticker) {
        return small(context, R.string.did_icon, pack, app -> PackStore.setIcon(app, pack, StickerPackLoader.fetchStickerAsset(pack.identifier, sticker.imageFileName, app.getContentResolver())));
    }

    private interface Small {
        void run(Context app) throws Exception;
    }

    private static PackJob small(Context context, int what, StickerPack pack, Small work) {
        Context app = context.getApplicationContext();
        PackJob job = new PackJob();
        job.startQuietly(() -> change(app, app.getString(what, pack.name), () -> work.run(app), pack.identifier));
        return job;
    }

    static PackJob delete(Context context, List<StickerPack> packs) {
        Context app = context.getApplicationContext();
        List<String> names = new ArrayList<>();
        for (StickerPack pack : packs) {
            names.add(pack.name);
        }
        PackJob job = new PackJob();
        String[] ids = ids(packs);
        job.startQuietly(() -> change(app, app.getString(R.string.did_delete, android.text.TextUtils.join(", ", names)), () -> {
            for (String id : ids) {
                PackStore.delete(app, id);
            }
        }, ids));
        return job;
    }

    static PackJob undo(Context context) {
        Context app = context.getApplicationContext();
        PackJob job = new PackJob();
        job.startQuietly(() -> {
            synchronized (PackStore.class) {
                Undo.undo(app);
            }
            job.message = app.getString(R.string.undone);
        });
        return job;
    }

    static PackJob saveBackup(Context context, Uri file) {
        Context app = context.getApplicationContext();
        PackJob job = new PackJob();
        job.startQuietly(() -> {
            synchronized (PackStore.class) {
                String[] ids = ids(PackStore.load(app));
                try (java.io.OutputStream out = app.getContentResolver().openOutputStream(file)) {
                    Backup.write(app, java.util.Arrays.asList(ids), out);
                }
                job.message = app.getResources().getQuantityString(R.plurals.backup_saved, ids.length, ids.length);
            }
        });
        return job;
    }

    static PackJob loadBackup(Context context, Uri file) {
        Context app = context.getApplicationContext();
        PackJob job = new PackJob();
        job.startQuietly(() -> {
            synchronized (PackStore.class) {
                try (InputStream in = app.getContentResolver().openInputStream(file)) {
                    int added = Backup.read(app, in);
                    job.message = added == 0 ? app.getString(R.string.backup_same) : app.getResources().getQuantityString(R.plurals.backup_loaded, added, added);
                }
            }
        });
        return job;
    }

    private static String[] ids(List<StickerPack> packs) {
        String[] ids = new String[packs.size()];
        for (int i = 0; i < ids.length; i++) {
            ids[i] = packs.get(i).identifier;
        }
        return ids;
    }

    /** Remembers the packs as they are, then changes them. One change at a time, so none gets lost. */
    private static void change(Context context, String what, Work work, String... packs) throws Exception {
        synchronized (PackStore.class) {
            java.io.File step = Undo.remember(context, what, java.util.Arrays.asList(packs));
            try {
                work.run();
            } catch (Exception | OutOfMemoryError e) {
                Undo.forget(step);
                throw e;
            }
        }
    }

    void rebuild(Context context, StickerPack pack, List<Edit> edits) throws Exception {
        List<Sticker> stickers = pack.getStickers();
        ExecutorService pool = Executors.newFixedThreadPool(3); // finished stickers can have many frames in memory
        List<Future<PackStore.Changed>> futures = new ArrayList<>();
        for (int i = 0; i < stickers.size(); i++) {
            Sticker sticker = stickers.get(i);
            Edit edit = edits.get(i);
            if (!edit.leftOut) {
                total += edit.changesPicture() ? 1 : 0;
                futures.add(pool.submit(() -> change(context, pack, sticker, edit)));
            }
        }
        List<PackStore.Changed> changed = new ArrayList<>();
        try {
            for (Future<PackStore.Changed> future : futures) {
                changed.add(future.get());
            }
        } catch (java.util.concurrent.ExecutionException e) {
            throw new IOException("Nothing was changed: " + (e.getCause() == null ? "" : e.getCause().getMessage()), e);
        } finally {
            pool.shutdownNow();
        }
        PackStore.replace(context, pack, pack.animatedStickerPack, changed);
    }

    private PackStore.Changed change(Context context, StickerPack pack, Sticker sticker, Edit edit) throws IOException {
        if (!edit.changesPicture()) {
            return new PackStore.Changed(sticker, null, null, edit.muted);
        }
        byte[] old = StickerPackLoader.fetchStickerAsset(pack.identifier, sticker.imageFileName, context.getContentResolver());
        List<WebpWriter.Frame> frames = StickerConverter.decode(old, context.getCacheDir(), edit);
        byte[] webp = pack.animatedStickerPack ? WebpWriter.writeAnimated(frames) : WebpWriter.writeStatic(frames.get(0).bitmap);
        byte[] sound = null;
        boolean silent = edit.muted;
        if (sticker.hasSound() && !silent && (edit.startMs > 0 || edit.endMs > 0)) {
            byte[] whole = StickerPackLoader.fetchStickerAsset(pack.identifier, sticker.soundFileName, context.getContentResolver());
            sound = StickerSound.fromVideo(whole, context.getCacheDir(), edit.startMs, edit.lengthMs());
            silent = sound == null; // that part has no sound
        }
        done.incrementAndGet();
        return new PackStore.Changed(sticker, webp, sound, silent);
    }

    private interface Work {
        void run() throws Exception;
    }

    /** For small changes, which the screen for new packs shouldn't show as its own. */
    private void startQuietly(Work work) {
        PackJob before = current;
        start(work);
        current = before;
    }

    private void start(Work work) {
        current = this;
        new Thread(() -> {
            try {
                work.run();
            } catch (Exception | OutOfMemoryError e) {
                Log.e("PackJob", "pack failed", e);
                error = e.getMessage() == null ? "Something went wrong" : e.getMessage();
            }
            finished = true;
        }).start();
    }

    private List<Converted> convertAll(Context context, List<Input> inputs) throws Exception {
        if (inputs.isEmpty()) {
            throw new IOException("That pack is empty.");
        }
        total = inputs.size();
        ExecutorService pool = Executors.newFixedThreadPool(Math.max(2, Math.min(8, Runtime.getRuntime().availableProcessors())));
        List<Converted> converted = new ArrayList<>();
        try {
            List<Future<Converted>> futures = new ArrayList<>();
            for (Input input : inputs) {
                futures.add(pool.submit(() -> convert(context, input)));
            }
            IOException last = null;
            for (Future<Converted> future : futures) {
                try {
                    converted.add(future.get());
                } catch (java.util.concurrent.ExecutionException e) {
                    Log.w("PackJob", "sticker skipped", e.getCause());
                    skipped++;
                    last = new IOException(e.getCause() == null ? null : e.getCause().getMessage());
                }
                if (cancelled) {
                    throw new IOException("Cancelled");
                }
            }
            if (converted.isEmpty()) {
                throw new IOException("No stickers could be read" + (last == null || last.getMessage() == null ? "." : ": " + last.getMessage()));
            }
        } finally {
            pool.shutdownNow();
        }
        return converted;
    }

    void build(Context context, String name, String publisher, List<Input> inputs) throws Exception {
        List<Converted> converted = convertAll(context, inputs);
        boolean animated = false;
        for (Converted sticker : converted) {
            animated |= sticker.webp != null;
        }
        List<PackStore.Item> items = new ArrayList<>();
        for (Converted sticker : converted) {
            items.add(new PackStore.Item(finished(sticker, animated), sticker.emoji, sticker.sound));
        }
        if (cancelled) {
            throw new IOException("Cancelled");
        }
        PackStore.save(context, name, publisher, animated, converted.get(0).first, items);
    }

    /** WhatsApp doesn't mix still and moving stickers, so in moving packs stills become two-frame animations. */
    private static byte[] finished(Converted sticker, boolean animated) throws IOException {
        if (sticker.webp != null) {
            return sticker.webp;
        }
        return animated ? WebpWriter.writeAnimated(sticker.single) : sticker.readyStill != null ? sticker.readyStill : WebpWriter.writeStatic(sticker.single.get(0).bitmap);
    }

    void extend(Context context, StickerPack pack, List<Input> inputs) throws Exception {
        List<Converted> converted = convertAll(context, inputs);
        boolean animated = pack.animatedStickerPack;
        for (Converted sticker : converted) {
            animated |= sticker.webp != null;
        }
        List<PackStore.Changed> stickers = new ArrayList<>();
        for (Sticker old : pack.getStickers()) {
            byte[] moving = null;
            if (animated && !pack.animatedStickerPack) {
                byte[] still = StickerPackLoader.fetchStickerAsset(pack.identifier, old.imageFileName, context.getContentResolver());
                moving = WebpWriter.writeAnimated(StickerConverter.decode(still, context.getCacheDir(), null));
            }
            stickers.add(new PackStore.Changed(old, moving, null, false));
        }
        for (Converted sticker : converted) {
            Sticker fresh = new Sticker("", java.util.Collections.singletonList(sticker.emoji), "Sticker " + (stickers.size() + 1));
            stickers.add(new PackStore.Changed(fresh, finished(sticker, animated), sticker.sound, false));
        }
        if (cancelled) {
            throw new IOException("Cancelled");
        }
        PackStore.replace(context, pack, animated, stickers);
    }

    private Converted convert(Context context, Input input) throws IOException {
        if (cancelled) {
            throw new IOException("Cancelled");
        }
        try {
            byte[] data = input.source.read();
            Edit edit = input.edit != null && input.edit.changesPicture() ? input.edit : null;
            List<WebpWriter.Frame> frames = StickerConverter.decode(data, context.getCacheDir(), edit);
            boolean ready = edit == null && WebpWriter.isReady(data, frames);
            Converted result = new Converted();
            result.emoji = input.emoji;
            result.first = Bitmap.createScaledBitmap(frames.get(frames.size() / 2).bitmap, 96, 96, true);
            if (frames.size() > 1) {
                result.webp = ready ? data : WebpWriter.writeAnimated(frames);
            } else {
                result.single = frames;
                result.readyStill = ready ? data : null;
            }
            if (withSound && (input.edit == null || !input.edit.muted) && StickerSound.mayHaveSound(data)) {
                try {
                    result.sound = StickerSound.fromVideo(data, context.getCacheDir(), edit == null ? 0 : edit.startMs, edit == null ? Edit.MAX_MS : edit.lengthMs());
                } catch (IOException | RuntimeException e) {
                    Log.w("PackJob", "sticker kept without its sound", e);
                }
            }
            return result;
        } catch (RuntimeException e) {
            throw new IOException("unsupported file", e);
        } finally {
            done.incrementAndGet();
        }
    }
}
