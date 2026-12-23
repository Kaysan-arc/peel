package app.peel.stickers;

import android.content.Context;
import android.graphics.Bitmap;
import android.util.Log;

import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Keeps the packs made on this phone, and remembers which built-in packs were deleted. */
final class PackStore {
    private static final String CONTENTS = "contents.json";
    private static final String HIDDEN = "hidden_packs";
    static final int MAX = 30;

    static final class Item {
        final byte[] webp;
        final String emoji;
        @Nullable
        final byte[] sound;

        Item(byte[] webp, String emoji, @Nullable byte[] sound) {
            this.sound = sound;
            this.webp = webp;
            this.emoji = emoji;
        }
    }

    private PackStore() {
    }

    private static File root(Context context) {
        return new File(context.getFilesDir(), "packs");
    }

    static File folder(Context context, String identifier) {
        return new File(root(context), identifier);
    }

    static File file(Context context, String identifier, String name) {
        return new File(new File(root(context), identifier), name);
    }

    static List<StickerPack> load(Context context) {
        List<StickerPack> packs = new ArrayList<>();
        File[] folders = root(context).listFiles();
        if (folders == null) {
            return packs;
        }
        java.util.Arrays.sort(folders);
        for (File folder : folders) {
            if (folder.getName().startsWith("tmp")) {
                continue;
            }
            try (InputStream in = new FileInputStream(new File(folder, CONTENTS))) {
                packs.addAll(ContentFileParser.parseStickerPacks(in));
            } catch (IOException | IllegalStateException e) {
                Log.e("PackStore", "skipping broken pack " + folder.getName(), e);
            }
        }
        return packs;
    }

    static Set<String> hidden(Context context) {
        return new HashSet<>(context.getSharedPreferences("app", Context.MODE_PRIVATE).getStringSet(HIDDEN, new HashSet<>()));
    }

    static boolean isStored(Context context, String identifier) {
        return new File(root(context), identifier).isDirectory();
    }

    static boolean exists(Context context, String identifier) {
        return new File(root(context), identifier).isDirectory() || !identifier.startsWith("u") && !hidden(context).contains(identifier);
    }

    static void delete(Context context, String identifier) {
        File folder = new File(root(context), identifier);
        if (folder.isDirectory()) {
            deleteFolder(folder);
        }
        if (!identifier.startsWith("u")) {
            hide(context, identifier, true);
        }
        StickerContentProvider.reload();
    }

    private static void hide(Context context, String identifier, boolean hide) {
        Set<String> hidden = hidden(context);
        if (hide ? hidden.add(identifier) : hidden.remove(identifier)) {
            context.getSharedPreferences("app", Context.MODE_PRIVATE).edit().putStringSet(HIDDEN, hidden).commit();
        }
    }

    /** The version WhatsApp compares, or 0 for a pack that isn't stored here. */
    private static long storedVersion(Context context, String identifier) {
        try {
            return Long.parseLong(info(file(context, identifier, CONTENTS)).getJSONArray("sticker_packs").getJSONObject(0).getString("image_data_version"));
        } catch (IOException | JSONException | NumberFormatException e) {
            return 0;
        }
    }

    private static JSONObject info(File contents) throws IOException, JSONException {
        return new JSONObject(new String(java.nio.file.Files.readAllBytes(contents.toPath()), StandardCharsets.UTF_8));
    }

    /** Puts an earlier state of a pack back. Without an earlier folder, the pack wasn't stored here at the time. */
    static void putBack(Context context, String identifier, File earlier, boolean wasHidden) throws IOException {
        if (earlier.isDirectory()) {
            try { // a higher version, so WhatsApp notices
                File contents = new File(earlier, CONTENTS);
                JSONObject whole = info(contents);
                JSONObject pack = whole.getJSONArray("sticker_packs").getJSONObject(0);
                long version = Math.max(storedVersion(context, identifier), pack.getLong("image_data_version")) + 1;
                pack.put("image_data_version", String.valueOf(version));
                write(contents, whole.toString().getBytes(StandardCharsets.UTF_8));
            } catch (JSONException e) {
                throw new IOException("could not undo", e);
            }
        }
        File folder = folder(context, identifier);
        File old = new File(root(context), "tmpold" + identifier);
        deleteFolder(old);
        if (folder.isDirectory() && !folder.renameTo(old)) {
            throw new IOException("could not undo");
        }
        if (earlier.isDirectory() && !earlier.renameTo(folder)) {
            old.renameTo(folder);
            throw new IOException("could not undo");
        }
        deleteFolder(old);
        hide(context, identifier, wasHidden);
    }

    /** Adds a pack that comes from a backup. */
    static void put(Context context, String identifier, java.util.Map<String, byte[]> files) throws IOException {
        File temp = new File(root(context), "tmp" + identifier);
        deleteFolder(temp);
        if (!temp.mkdirs()) {
            throw new IOException("no room to save the pack");
        }
        try {
            for (java.util.Map.Entry<String, byte[]> file : files.entrySet()) {
                write(new File(temp, file.getKey()), file.getValue());
            }
        } catch (IOException e) {
            deleteFolder(temp);
            throw e;
        }
        if (!temp.renameTo(folder(context, identifier))) {
            deleteFolder(temp);
            throw new IOException("could not save the pack");
        }
        hide(context, identifier, false);
    }

    /** WhatsApp takes up to 30 stickers per pack, so bigger sets become several packs. */
    static int[] split(int count) {
        int packs = (count + MAX - 1) / MAX;
        int[] sizes = new int[packs];
        for (int i = 0; i < packs; i++) {
            sizes[i] = Math.min(MAX, count - i * MAX);
        }
        return sizes;
    }

    static void save(Context context, String name, String publisher, boolean animated, Bitmap icon, List<Item> items) throws IOException {
        long stamp = System.currentTimeMillis();
        int[] sizes = split(items.size());
        int from = 0;
        for (int p = 0; p < sizes.length; p++) {
            String identifier = "u" + stamp + "_" + (char) ('a' + p);
            File temp = new File(root(context), "tmp" + identifier);
            if (!temp.mkdirs()) {
                throw new IOException("no room to save the pack");
            }
            try {
                JSONArray stickers = new JSONArray();
                for (int i = 0; i < sizes[p]; i++) {
                    Item item = items.get(from + i);
                    String fileName = (i < 9 ? "0" : "") + (i + 1) + ".webp";
                    write(new File(temp, fileName), item.webp);
                    JSONObject sticker = new JSONObject().put("image_file", fileName).put("emojis", new JSONArray().put(item.emoji)).put("accessibility_text", "Sticker " + (i + 1));
                    if (item.sound != null) {
                        String soundName = fileName.replace(".webp", ".opus");
                        write(new File(temp, soundName), item.sound);
                        sticker.put("sound_file", soundName);
                    }
                    stickers.put(sticker);
                }
                from += sizes[p];
                try (FileOutputStream out = new FileOutputStream(new File(temp, "icon.png"))) {
                    Bitmap.createScaledBitmap(icon, 96, 96, true).compress(Bitmap.CompressFormat.PNG, 100, out);
                }
                String suffix = sizes.length > 1 ? " " + (p + 1) : "";
                String shortName = name.length() > 120 ? name.substring(0, 120) : name;
                JSONObject pack = new JSONObject().put("identifier", identifier).put("name", shortName + suffix).put("publisher", publisher)
                        .put("tray_image_file", "icon.png").put("image_data_version", "1").put("avoid_cache", false)
                        .put("publisher_email", "").put("publisher_website", "").put("privacy_policy_website", "").put("license_agreement_website", "")
                        .put("animated_sticker_pack", animated).put("stickers", stickers);
                write(new File(temp, CONTENTS), new JSONObject().put("sticker_packs", new JSONArray().put(pack)).toString().getBytes(StandardCharsets.UTF_8));
            } catch (JSONException e) {
                deleteFolder(temp);
                throw new IOException(e);
            } catch (IOException e) {
                deleteFolder(temp);
                throw e;
            }
            if (!temp.renameTo(new File(root(context), identifier))) {
                deleteFolder(temp);
                throw new IOException("could not save the pack");
            }
        }
        StickerContentProvider.reload();
    }

    /** One sticker of an edited pack: null parts are taken over from the old one unchanged. */
    static final class Changed {
        final Sticker old;
        @Nullable
        final byte[] webp;
        @Nullable
        final byte[] sound;
        final boolean silent;

        Changed(Sticker old, @Nullable byte[] webp, @Nullable byte[] sound, boolean silent) {
            this.old = old;
            this.webp = webp;
            this.sound = sound;
            this.silent = silent;
        }
    }

    /** Saves an edited pack in place of the old one. The old one stays until the new one is complete. */
    static void replace(Context context, StickerPack pack, boolean animated, List<Changed> stickers) throws IOException {
        replace(context, pack, pack.name, animated, stickers, null);
    }

    static void rename(Context context, StickerPack pack, String name) throws IOException {
        replace(context, pack, name, pack.animatedStickerPack, same(pack.getStickers()), null);
    }

    /** Saves another order or other emoji. */
    static void rearrange(Context context, StickerPack pack, List<Sticker> stickers) throws IOException {
        replace(context, pack, pack.name, pack.animatedStickerPack, same(stickers), null);
    }

    static void setIcon(Context context, StickerPack pack, byte[] webp) throws IOException {
        replace(context, pack, pack.name, pack.animatedStickerPack, same(pack.getStickers()), webp);
    }

    private static List<Changed> same(List<Sticker> stickers) {
        List<Changed> same = new ArrayList<>();
        for (Sticker sticker : stickers) {
            same.add(new Changed(sticker, null, null, false));
        }
        return same;
    }

    private static void replace(Context context, StickerPack pack, String name, boolean animated, List<Changed> stickers, @Nullable byte[] chosenIcon) throws IOException {
        File temp = new File(root(context), "tmp" + pack.identifier);
        deleteFolder(temp);
        if (!temp.mkdirs()) {
            throw new IOException("no room to save the pack");
        }
        long version;
        try {
            version = Math.max(storedVersion(context, pack.identifier), Long.parseLong(pack.imageDataVersion)) + 1;
        } catch (NumberFormatException e) {
            version = System.currentTimeMillis() / 1000;
        }
        try {
            JSONArray list = new JSONArray();
            for (int i = 0; i < stickers.size(); i++) {
                Changed sticker = stickers.get(i);
                // New names, so nothing shows an old picture it remembers.
                String fresh = "v" + version + "_" + (i + 1);
                String image = sticker.webp == null ? sticker.old.imageFileName : fresh + ".webp";
                write(new File(temp, image), sticker.webp == null ? asset(context, pack, image) : sticker.webp);
                JSONObject json = new JSONObject().put("image_file", image).put("emojis", new JSONArray(sticker.old.emojis)).put("accessibility_text", sticker.old.accessibilityText);
                if (!sticker.silent && (sticker.sound != null || sticker.old.hasSound())) {
                    String sound = sticker.sound == null ? sticker.old.soundFileName : fresh + ".opus";
                    write(new File(temp, sound), sticker.sound == null ? asset(context, pack, sound) : sticker.sound);
                    json.put("sound_file", sound);
                }
                list.put(json);
            }
            String icon = pack.trayImageFile;
            Changed first = stickers.get(0);
            boolean own = chosenIcon != null || icon.startsWith("own"); // picked by hand, so it stays when the first sticker changes
            byte[] source = chosenIcon;
            if (!own) {
                List<Sticker> before = StickerPackLoader.fetchFromContentProviderForStickers(pack.identifier, context.getContentResolver());
                if (first.webp != null || before.isEmpty() || !first.old.imageFileName.equals(before.get(0).imageFileName)) { // another first sticker, another icon
                    source = first.webp == null ? asset(context, pack, first.old.imageFileName) : first.webp;
                }
            }
            Bitmap picture = source == null ? null : android.graphics.BitmapFactory.decodeByteArray(source, 0, source.length);
            if (picture == null) {
                write(new File(temp, icon), asset(context, pack, icon));
            } else {
                icon = (own ? "own" : "icon") + version + ".png";
                try (FileOutputStream out = new FileOutputStream(new File(temp, icon))) {
                    Bitmap.createScaledBitmap(picture, 96, 96, true).compress(Bitmap.CompressFormat.PNG, 100, out);
                }
            }
            JSONObject json = new JSONObject().put("identifier", pack.identifier).put("name", name).put("publisher", pack.publisher)
                    .put("tray_image_file", icon).put("image_data_version", String.valueOf(version)).put("avoid_cache", pack.avoidCache)
                    .put("publisher_email", text(pack.publisherEmail)).put("publisher_website", text(pack.publisherWebsite))
                    .put("privacy_policy_website", text(pack.privacyPolicyWebsite)).put("license_agreement_website", text(pack.licenseAgreementWebsite))
                    .put("animated_sticker_pack", animated).put("stickers", list);
            write(new File(temp, CONTENTS), new JSONObject().put("sticker_packs", new JSONArray().put(json)).toString().getBytes(StandardCharsets.UTF_8));
        } catch (JSONException | IOException | RuntimeException e) {
            deleteFolder(temp);
            throw new IOException("could not save the pack", e);
        }
        File folder = new File(root(context), pack.identifier);
        File old = new File(root(context), "tmpold" + pack.identifier);
        deleteFolder(old);
        if (folder.isDirectory() && !folder.renameTo(old)) {
            deleteFolder(temp);
            throw new IOException("could not save the pack");
        }
        if (!temp.renameTo(folder)) {
            old.renameTo(folder);
            throw new IOException("could not save the pack");
        }
        deleteFolder(old);
        StickerContentProvider.reload();
    }

    private static byte[] asset(Context context, StickerPack pack, String name) throws IOException {
        return StickerPackLoader.fetchStickerAsset(pack.identifier, name, context.getContentResolver());
    }

    private static String text(@Nullable String text) {
        return text == null ? "" : text;
    }

    private static void write(File file, byte[] data) throws IOException {
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write(data);
        }
    }

    private static void deleteFolder(File folder) {
        File[] files = folder.listFiles();
        if (files != null) {
            for (File file : files) {
                file.delete();
            }
        }
        folder.delete();
    }
}
