package app.peel.stickers;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/** Saves packs to one zip file, and loads them back without touching packs that are already here. */
final class Backup {
    private static final String CONTENTS = "contents.json";
    private static final Pattern ENTRY = Pattern.compile("packs/(u[0-9]{1,18}_[a-z]|[0-9]{1,3})/([A-Za-z0-9_-]{1,60}\\.(?:json|webp|opus|png))");
    private static final int MAX_FILE = 2 * 1024 * 1024;
    private static final int MAX_FILES = PackStore.MAX * 2 + 2;

    private Backup() {
    }

    static void write(Context context, List<String> packs, OutputStream out) throws IOException {
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            zip.setLevel(Deflater.NO_COMPRESSION); // stickers are compressed already
            for (String pack : packs) {
                File[] files = PackStore.folder(context, pack).listFiles();
                if (files == null) {
                    continue;
                }
                for (File file : files) {
                    zip.putNextEntry(new ZipEntry("packs/" + pack + "/" + file.getName()));
                    Files.copy(file.toPath(), zip);
                    zip.closeEntry();
                }
            }
        }
    }

    /** Returns how many packs were added. */
    static int read(Context context, InputStream in) throws IOException {
        int added = 0;
        boolean known = false;
        try (ZipInputStream zip = new ZipInputStream(in)) {
            String current = null;
            Map<String, byte[]> files = new HashMap<>();
            Map<String, Boolean> seen = new TreeMap<>();
            for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
                Matcher name = ENTRY.matcher(entry.getName());
                if (!name.matches()) {
                    continue;
                }
                known = true;
                String pack = name.group(1);
                if (!pack.equals(current)) {
                    added += add(context, current, files);
                    files.clear();
                    current = seen.put(pack, true) == null ? pack : null; // the files of one pack are always together
                }
                if (current != null && files.size() < MAX_FILES) {
                    files.put(name.group(2), bytes(zip));
                }
            }
            added += add(context, current, files);
        }
        if (!known) {
            throw new IOException(context.getString(R.string.not_a_backup));
        }
        StickerContentProvider.reload();
        return added;
    }

    private static byte[] bytes(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] part = new byte[16384];
        for (int n = in.read(part); n != -1; n = in.read(part)) {
            out.write(part, 0, n);
            if (out.size() > MAX_FILE) {
                throw new IOException("file too big");
            }
        }
        return out.toByteArray();
    }

    private static int add(Context context, String pack, Map<String, byte[]> files) throws IOException {
        byte[] contents = files.get(CONTENTS);
        if (pack == null || contents == null) {
            return 0;
        }
        try {
            JSONObject whole = new JSONObject(new String(contents, StandardCharsets.UTF_8));
            JSONArray packs = whole.getJSONArray("sticker_packs");
            JSONObject info = packs.getJSONObject(0);
            JSONArray stickers = info.getJSONArray("stickers");
            boolean complete = packs.length() == 1 && info.getString("identifier").equals(pack) && files.containsKey(info.getString("tray_image_file"))
                    && stickers.length() > 0 && stickers.length() <= PackStore.MAX;
            for (int i = 0; i < stickers.length() && complete; i++) {
                JSONObject sticker = stickers.getJSONObject(i);
                complete = files.containsKey(sticker.getString("image_file")) && (!sticker.has("sound_file") || files.containsKey(sticker.getString("sound_file")));
            }
            if (!complete) {
                return 0;
            }
            String target = pack;
            if (PackStore.isStored(context, pack)) {
                if (Arrays.equals(contents, Files.readAllBytes(PackStore.file(context, pack, CONTENTS).toPath()))) {
                    return 0; // already here
                }
                // It was changed since. Both are kept, so nothing gets lost.
                long stamp = System.currentTimeMillis();
                do {
                    target = "u" + stamp++ + "_a";
                } while (PackStore.isStored(context, target));
                info.put("identifier", target).put("image_data_version", "1").put("name", context.getString(R.string.from_backup, info.getString("name")));
                files.put(CONTENTS, whole.toString().getBytes(StandardCharsets.UTF_8));
            }
            PackStore.put(context, target, files);
            return 1;
        } catch (JSONException e) {
            return 0;
        }
    }
}
