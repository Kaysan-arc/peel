package app.peel.stickers;

import static org.junit.Assert.*;

import android.content.Context;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

@RunWith(AndroidJUnit4.class)
public class PackTest {
    private final Context app = InstrumentationRegistry.getInstrumentation().getTargetContext();
    private final Context test = InstrumentationRegistry.getInstrumentation().getContext();

    private void waitFor(PackJob job) throws Exception {
        PackJob.current = null; // keep the visible screen from attaching to this job
        long start = System.currentTimeMillis();
        while (!job.finished && System.currentTimeMillis() - start < 400000) Thread.sleep(200);
        android.util.Log.i("PackTest", "total=" + job.total + " skipped=" + job.skipped + " error=" + job.error + " ms=" + (System.currentTimeMillis() - start));
        assertTrue(job.finished);
    }

    /** Checks new packs with WhatsApp's own rules, exports them, then deletes them. */
    private void check(java.util.Set<String> before, String label, boolean animated, int stickers) throws Exception {
        int seen = 0;
        for (StickerPack pack : StickerPackLoader.fetchStickerPacks(app)) {
            if (before.contains(pack.identifier)) continue;
            StickerPackValidator.verifyStickerPackValidity(app, pack);
            assertEquals(animated, pack.animatedStickerPack);
            File out = new File(app.getExternalFilesDir(null), label);
            out.mkdirs();
            for (Sticker sticker : pack.getStickers()) {
                try (FileOutputStream o = new FileOutputStream(new File(out, pack.identifier.substring(pack.identifier.length() - 1) + sticker.imageFileName))) {
                    o.write(StickerPackLoader.fetchStickerAsset(pack.identifier, sticker.imageFileName, app.getContentResolver()));
                }
                seen++;
            }
            PackStore.delete(app, pack.identifier);
        }
        assertEquals(stickers, seen);
        assertEquals(before, ids());
    }

    private java.util.Set<String> ids() {
        java.util.Set<String> ids = new java.util.HashSet<>();
        for (StickerPack pack : StickerPackLoader.fetchStickerPacks(app)) ids.add(pack.identifier);
        return ids;
    }

    private void files(String label, boolean animated, String... names) throws Exception {
        java.util.Set<String> before = ids();
        List<PackJob.Input> inputs = new ArrayList<>();
        for (String name : names) inputs.add(new PackJob.Input(() -> {
            try (InputStream in = test.getAssets().open(name)) { return TelegramClient.readAll(in); }
        }, "\uD83D\uDE00"));
        PackJob job = new PackJob();
        job.build(app, "Test", "Me", inputs);
        assertEquals(0, job.skipped);
        check(before, label, animated, names.length);
    }

    @Test public void mixedFiles() throws Exception { files("mixed", true, "still.jpg", "anim.gif", "anim.webp", "clip.mp4", "alpha.webm", "sticker.tgs"); }
    /** Every kind of file, turned, cropped, trimmed and written on. */
    @Test public void edited() throws Exception {
        java.util.Set<String> before = ids();
        List<PackJob.Input> inputs = new ArrayList<>();
        for (String name : new String[]{"still.jpg", "anim.gif", "clip.mp4", "loud.mp4", "alpha.webm"}) {
            Edit edit = new Edit();
            edit.setCrop(new android.graphics.RectF(0.25f, 0, 1, 0.75f));
            if (name.equals("clip.mp4")) edit.turn();
            if (name.equals("anim.gif")) edit.flip();
            edit.startMs = 1000;
            edit.endMs = 2000;
            Edit.Label words = new Edit.Label();
            words.text = "Hello there";
            Edit.Label face = new Edit.Label();
            face.text = "\uD83D\uDE02";
            face.size = 0.25f;
            face.y = 0.2f;
            face.angle = 20;
            edit.labels.add(words);
            edit.labels.add(face);
            inputs.add(new PackJob.Input(() -> {
                try (InputStream in = test.getAssets().open(name)) { return TelegramClient.readAll(in); }
            }, "\uD83D\uDE00", edit));
        }
        PackJob job = new PackJob();
        job.build(app, "Test", "Me", inputs);
        assertEquals(0, job.skipped);
        for (StickerPack pack : StickerPackLoader.fetchStickerPacks(app)) {
            if (before.contains(pack.identifier)) continue;
            byte[] sound = StickerPackLoader.fetchStickerAsset(pack.identifier, pack.getStickers().get(3).soundFileName, app.getContentResolver());
            android.util.Log.i("PackTest", "trimmed sound bytes " + sound.length);
            assertTrue(sound.length < 12000); // one second, not three
        }
        check(before, "edited", true, 5);
    }

    private StickerPack find(String identifier) {
        if (PackStore.isStored(app, identifier)) { // much faster than loading all of them
            for (StickerPack pack : PackStore.load(app)) if (pack.identifier.equals(identifier)) return pack;
        }
        for (StickerPack pack : StickerPackLoader.fetchStickerPacks(app)) if (pack.identifier.equals(identifier)) return pack;
        return null;
    }

    private static void deleteFolder(File folder) {
        for (File file : folder.listFiles()) file.delete();
        folder.delete();
    }

    /** Changes a finished pack: one trimmed and written on, one removed, one untouched. */
    @Test public void editFinished() throws Exception {
        java.util.Set<String> before = ids();
        List<PackJob.Input> inputs = new ArrayList<>();
        for (String name : new String[]{"loud.mp4", "anim.gif", "clip.mp4"}) inputs.add(new PackJob.Input(() -> {
            try (InputStream in = test.getAssets().open(name)) { return TelegramClient.readAll(in); }
        }, "\uD83D\uDE00"));
        new PackJob().build(app, "Test", "Me", inputs);
        java.util.Set<String> now = ids();
        now.removeAll(before);
        String id = now.iterator().next();
        StickerPack old = find(id);
        byte[] untouched = StickerPackLoader.fetchStickerAsset(id, old.getStickers().get(2).imageFileName, app.getContentResolver());
        int oldSound = StickerPackLoader.fetchStickerAsset(id, old.getStickers().get(0).soundFileName, app.getContentResolver()).length;
        List<Edit> edits = new ArrayList<>();
        for (int i = 0; i < 3; i++) edits.add(new Edit());
        edits.get(0).startMs = 1000;
        edits.get(0).endMs = 2000;
        Edit.Label words = new Edit.Label();
        words.text = "Edited";
        edits.get(0).labels.add(words);
        edits.get(1).leftOut = true;
        new PackJob().rebuild(app, old, edits);
        StickerPack fresh = find(id);
        assertEquals("2", fresh.imageDataVersion);
        assertEquals("Test", fresh.name);
        assertEquals(2, fresh.getStickers().size());
        int newSound = StickerPackLoader.fetchStickerAsset(id, fresh.getStickers().get(0).soundFileName, app.getContentResolver()).length;
        android.util.Log.i("PackTest", "sound " + oldSound + " -> " + newSound);
        assertTrue(newSound < oldSound / 2 && newSound > 2000);
        assertArrayEquals(untouched, StickerPackLoader.fetchStickerAsset(id, fresh.getStickers().get(1).imageFileName, app.getContentResolver()));
        check(before, "editfinished", true, 2);
    }

    private List<PackJob.Input> assets(String... names) {
        List<PackJob.Input> inputs = new ArrayList<>();
        for (String name : names) inputs.add(new PackJob.Input(() -> {
            try (InputStream in = test.getAssets().open(name)) { return TelegramClient.readAll(in); }
        }, "\uD83D\uDE00"));
        return inputs;
    }

    /** Adds a still, then a video with sound, to a pack of stills. */
    @Test public void addToPack() throws Exception {
        java.util.Set<String> before = ids();
        new PackJob().build(app, "Test", "Me", assets("still.jpg"));
        java.util.Set<String> now = ids();
        now.removeAll(before);
        String id = now.iterator().next();
        new PackJob().extend(app, find(id), assets("still.jpg"));
        assertEquals(2, find(id).getStickers().size());
        assertFalse(find(id).animatedStickerPack);
        new PackJob().extend(app, find(id), assets("loud.mp4"));
        StickerPack done = find(id);
        assertEquals("3", done.imageDataVersion);
        assertTrue(done.getStickers().get(2).hasSound());
        assertFalse(done.getStickers().get(0).hasSound());
        check(before, "added", true, 3);
    }

    private String make(String name, String... files) throws Exception {
        java.util.Set<String> before = ids();
        new PackJob().build(app, name, "Me", assets(files));
        java.util.Set<String> now = ids();
        now.removeAll(before);
        return now.iterator().next();
    }

    private byte[] bytes(String id, String file) throws Exception {
        return StickerPackLoader.fetchStickerAsset(id, file, app.getContentResolver());
    }

    /** A pack of stills takes in a pack with a gif and a video with sound. */
    @Test public void combine() throws Exception {
        java.util.Set<String> before = ids();
        String first = make("Test", "still.jpg"), second = make("Test2", "anim.gif", "loud.mp4");
        List<Sticker> moved = find(second).getStickers();
        byte[] gif = bytes(second, moved.get(0).imageFileName), video = bytes(second, moved.get(1).imageFileName), sound = bytes(second, moved.get(1).soundFileName);
        new PackJob().merge(app, find(first), java.util.Collections.singletonList(find(second)));
        assertNull(find(second));
        StickerPack done = find(first);
        assertEquals("Test", done.name);
        assertEquals("2", done.imageDataVersion);
        assertEquals(3, done.getStickers().size());
        assertArrayEquals(gif, bytes(first, done.getStickers().get(1).imageFileName));
        assertArrayEquals(video, bytes(first, done.getStickers().get(2).imageFileName));
        assertArrayEquals(sound, bytes(first, done.getStickers().get(2).soundFileName));
        check(before, "combined", true, 3);
    }

    private static void await(PackJob job) throws Exception {
        while (!job.finished) Thread.sleep(50);
        assertNull(job.error);
    }

    private static java.util.Set<Integer> at(Integer... positions) {
        return new java.util.TreeSet<>(java.util.Arrays.asList(positions));
    }

    /** Move, copy, order, emoji, icon, rename and delete, then take all of it back. */
    @Test public void organise() throws Exception {
        java.util.Set<String> before = ids();
        assertNull("a step to undo is there already", Undo.last(app));
        String one = make("TestOne", "loud.mp4", "anim.gif"), two = make("TestTwo", "still.jpg");
        byte[] video = bytes(one, "01.webp"), sound = bytes(one, "01.opus"), still = bytes(two, "01.webp");
        await(PackJob.move(app, find(one), at(0), find(two), false));
        StickerPack to = find(two), from = find(one);
        assertEquals(1, from.getStickers().size());
        assertEquals(2, to.getStickers().size());
        assertTrue(to.animatedStickerPack);
        assertArrayEquals(video, bytes(two, to.getStickers().get(1).imageFileName));
        assertArrayEquals(sound, bytes(two, to.getStickers().get(1).soundFileName));
        assertFalse(from.trayImageFile.equals("icon.png")); // the first sticker left
        await(PackJob.move(app, from, at(0), to, true));
        assertEquals(1, find(one).getStickers().size());
        assertEquals(3, find(two).getStickers().size());
        await(PackJob.emojis(app, find(two), at(1, 2), java.util.Arrays.asList("\uD83D\uDD25", "\uD83D\uDC80")));
        assertEquals(java.util.Arrays.asList("\uD83D\uDD25", "\uD83D\uDC80"), find(two).getStickers().get(2).emojis);
        assertEquals(1, find(two).getStickers().get(0).emojis.size());
        await(PackJob.icon(app, find(two), find(two).getStickers().get(1)));
        assertTrue(find(two).trayImageFile.startsWith("own"));
        StickerPack order = find(two);
        order.getStickers().add(order.getStickers().remove(0));
        String first = order.getStickers().get(0).imageFileName;
        await(PackJob.order(app, order));
        assertEquals(first, find(two).getStickers().get(0).imageFileName);
        assertTrue(find(two).trayImageFile.startsWith("own")); // stays
        await(PackJob.rename(app, find(two), "Other"));
        long version = Long.parseLong(find(two).imageDataVersion);
        await(PackJob.delete(app, java.util.Arrays.asList(find(one), find(two))));
        assertEquals(before, ids());
        await(PackJob.undo(app)); // delete
        assertEquals("Other", find(two).name);
        assertEquals("TestOne", find(one).name);
        for (int i = 0; i < 6; i++) await(PackJob.undo(app));
        assertNull(Undo.last(app));
        assertEquals("TestTwo", find(two).name);
        assertTrue(Long.parseLong(find(two).imageDataVersion) > version);
        assertFalse(find(two).animatedStickerPack);
        assertArrayEquals(still, bytes(two, find(two).getStickers().get(0).imageFileName));
        assertEquals(2, find(one).getStickers().size());
        assertArrayEquals(sound, bytes(one, find(one).getStickers().get(0).soundFileName));
        PackStore.delete(app, one);
        PackStore.delete(app, two);
    }

    @Test public void backup() throws Exception {
        java.util.Set<String> before = ids();
        String one = make("TestOne", "loud.mp4"), two = make("TestTwo", "still.jpg");
        byte[] video = bytes(one, "01.webp"), sound = bytes(one, "01.opus");
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        Backup.write(app, java.util.Arrays.asList(one, two), out);
        assertEquals(0, Backup.read(app, new java.io.ByteArrayInputStream(out.toByteArray()))); // all here
        PackStore.delete(app, one);
        PackStore.rename(app, find(two), "Changed");
        assertEquals(2, Backup.read(app, new java.io.ByteArrayInputStream(out.toByteArray())));
        assertArrayEquals(video, bytes(one, "01.webp"));
        assertArrayEquals(sound, bytes(one, "01.opus"));
        assertEquals("Changed", find(two).name);
        java.util.Set<String> added = ids();
        added.removeAll(before);
        assertEquals(3, added.size());
        added.remove(one);
        added.remove(two);
        String copy = added.iterator().next();
        assertEquals("TestTwo (backup)", find(copy).name);
        for (String id : new String[]{one, two, copy}) PackStore.delete(app, id);
        // files that would land somewhere else are left out, and other zips are refused
        java.io.ByteArrayOutputStream bad = new java.io.ByteArrayOutputStream();
        try (java.util.zip.ZipOutputStream zip = new java.util.zip.ZipOutputStream(bad)) {
            zip.putNextEntry(new java.util.zip.ZipEntry("packs/u1_a/../../../shared_prefs/app.xml"));
            zip.write(1);
            zip.closeEntry();
        }
        try {
            Backup.read(app, new java.io.ByteArrayInputStream(bad.toByteArray()));
            fail();
        } catch (IOException expected) {
            assertEquals(app.getString(R.string.not_a_backup), expected.getMessage());
        }
        assertEquals(before, ids());
    }

    /** An edited built-in pack replaces the original, and only once. The original is put back afterwards. */
    @Test public void editBuiltIn() throws Exception {
        java.util.Set<String> before = ids();
        StickerPack old = find("4");
        org.junit.Assume.assumeTrue(old != null && !PackStore.isStored(app, "4"));
        try {
            List<Edit> edits = new ArrayList<>();
            for (int i = 0; i < old.getStickers().size(); i++) edits.add(new Edit());
            edits.get(0).flip();
            edits.get(1).leftOut = true;
            new PackJob().rebuild(app, old, edits);
            assertEquals(before, ids());
            assertEquals(old.getStickers().size() - 1, find("4").getStickers().size());
        } finally {
            deleteFolder(PackStore.file(app, "4", "x").getParentFile());
            StickerContentProvider.reload();
        }
        assertEquals(old.getStickers().size(), find("4").getStickers().size());
    }

    @Test public void stillFiles() throws Exception { files("still", false, "still.jpg", "still.jpg", "still.jpg"); }

    /** Only the video with sound gets one, and the switch turns it off. */
    @Test public void sounds() throws Exception {
        for (boolean on : new boolean[]{true, false}) {
            java.util.Set<String> before = ids();
            List<PackJob.Input> inputs = new ArrayList<>();
            for (String name : new String[]{"loud.mp4", "clip.mp4", "anim.gif"}) inputs.add(new PackJob.Input(() -> {
                try (InputStream in = test.getAssets().open(name)) { return TelegramClient.readAll(in); }
            }, "\uD83D\uDE00"));
            PackJob job = new PackJob();
            job.withSound = on;
            job.build(app, "Test", "Me", inputs);
            for (StickerPack pack : StickerPackLoader.fetchStickerPacks(app)) {
                if (before.contains(pack.identifier)) continue;
                assertEquals(on, pack.getStickers().get(0).hasSound());
                assertEquals(false, pack.getStickers().get(1).hasSound() || pack.getStickers().get(2).hasSound());
                if (on) {
                    File out = new File(app.getExternalFilesDir(null), "sound");
                    out.mkdirs();
                    try (FileOutputStream o = new FileOutputStream(new File(out, "loud.opus"))) {
                        o.write(StickerPackLoader.fetchStickerAsset(pack.identifier, pack.getStickers().get(0).soundFileName, app.getContentResolver()));
                    }
                }
            }
            check(before, "sound", true, 3);
        }
    }

    @Test public void oneStill() throws Exception { files("one", false, "still.jpg"); }
    @Test public void oneMoving() throws Exception { files("onemoving", true, "sticker.tgs"); }
    @Test public void two() throws Exception { files("two", true, "still.jpg", "anim.gif"); }

    @Test public void telegramAnimated() throws Exception {
        java.util.Set<String> before = ids();
        PackJob job = PackJob.fromTelegram(app, TelegramClient.with(app), TelegramClient.setName("https://t.me/addstickers/HotCherry"));
        waitFor(job);
        assertNull(job.error);
        assertEquals(0, job.skipped);
        check(before, "telegram", true, job.total);
    }

    @Test public void timing() throws Exception {
        android.util.Log.i("PackTest", "cpuset " + new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("/proc/self/cpuset"))).trim() + " cores " + Runtime.getRuntime().availableProcessors());
        for (String name : new String[]{"sticker.tgs", "anim.webp", "alpha.webm", "clip.mp4"}) {
            byte[] data;
            try (InputStream in = test.getAssets().open(name)) { data = TelegramClient.readAll(in); }
            long a = System.currentTimeMillis();
            List<WebpWriter.Frame> frames = StickerConverter.decode(data, app.getCacheDir(), null);
            long b = System.currentTimeMillis();
            java.io.ByteArrayOutputStream one = new java.io.ByteArrayOutputStream();
            frames.get(0).bitmap.compress(android.graphics.Bitmap.CompressFormat.WEBP_LOSSY, 75, one);
            long c = System.currentTimeMillis();
            byte[] out = WebpWriter.writeAnimated(frames);
            android.util.Log.i("PackTest", name + " frames=" + frames.size() + " decode=" + (b - a) + " oneFrame=" + (c - b) + " write=" + (System.currentTimeMillis() - c) + " kb=" + out.length / 1024);
        }
    }

    @Test public void pickedFiles() throws Exception {
        java.util.Set<String> before = ids();
        List<android.net.Uri> uris = new ArrayList<>();
        for (int i = 1; i <= 4; i++) uris.add(StickerPackLoader.getStickerAssetUri("1", "0" + i + ".webp"));
        PackJob job = PackJob.fromFiles(app, "Picked", uris, null, true);
        waitFor(job);
        assertNull(job.error);
        check(before, "picked", true, 4);
    }

    private static TelegramClient client(String[] key) {
        return new TelegramClient(new TelegramClient.KeyStore() {
            @Override public String get() { return key[0]; }
            @Override public void forget() { key[0] = null; }
        });
    }

    @Test public void telegramKeys() throws Exception {
        String fake = "123456789:AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA";
        assertEquals(fake, TelegramClient.findKey("Use this token:\n" + fake + "\nKeep it safe"));
        assertNull(TelegramClient.findKey("https://t.me/addstickers/HotCherry"));
        String[] bad = {fake}; // Telegram must reject it, and the app must fall back
        assertEquals(34, client(bad).fetchSet("HotCherry").entries.size());
        assertNull(bad[0]);
    }

    @Test public void telegramMissing() throws Exception {
        PackJob job = PackJob.fromTelegram(app, TelegramClient.with(app), "xyz_not_a_pack_991");
        waitFor(job);
        assertEquals("Telegram has no sticker pack with that link.", job.error);
    }

    @Test public void linksAndSplits() {
        assertEquals("Abc_by_bot", TelegramClient.setName(" https://t.me/addstickers/Abc_by_bot?x=1 "));
        assertEquals("Abc", TelegramClient.setName("tg://addstickers?set=Abc"));
        assertEquals("Abc", TelegramClient.setName("t.me/addemoji/Abc"));
        assertNull(TelegramClient.setName("https://example.com/hi"));
        assertArrayEquals(new int[]{30, 1}, PackStore.split(31));
        assertArrayEquals(new int[]{30, 30}, PackStore.split(60));
        assertArrayEquals(new int[]{1}, PackStore.split(1));
    }
}
