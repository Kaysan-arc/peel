package app.peel.stickers;

import android.content.Context;
import android.content.pm.PackageManager;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;

/**
 * Remembers which packs were read and found to be good. Doing that again for every sticker each time
 * the packs are shown takes over a second, and it is only needed when a file has changed.
 */
final class Checked {
    private final Context context;
    private final File file;
    private JSONObject known;
    private final JSONObject used = new JSONObject();
    private boolean changed;

    Checked(Context context) {
        this.context = context;
        file = new File(context.getCacheDir(), "checked.json");
        try {
            known = new JSONObject(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8));
        } catch (IOException | JSONException e) {
            known = new JSONObject();
        }
    }

    /** Gives the pack its stickers if nothing about it has changed. */
    boolean fill(StickerPack pack) {
        JSONObject before = known.optJSONObject(pack.identifier);
        if (before == null || !print(pack).equals(before.optString("print"))) {
            return false;
        }
        List<Sticker> stickers = StickerPackLoader.fetchFromContentProviderForStickers(pack.identifier, context.getContentResolver());
        JSONObject sizes = before.optJSONObject("sizes");
        for (Sticker sticker : stickers) {
            long size = sizes == null ? 0 : sizes.optLong(sticker.imageFileName);
            if (size <= 0) {
                return false;
            }
            sticker.setSize(size);
        }
        pack.setStickers(stickers);
        try {
            used.put(pack.identifier, before);
        } catch (JSONException e) {
            return false;
        }
        return true;
    }

    void remember(StickerPack pack) {
        try {
            JSONObject sizes = new JSONObject();
            for (Sticker sticker : pack.getStickers()) {
                sizes.put(sticker.imageFileName, sticker.size);
            }
            used.put(pack.identifier, new JSONObject().put("print", print(pack)).put("sizes", sizes));
            changed = true;
        } catch (JSONException e) {
            // it is read again next time
        }
    }

    void save() {
        if (!changed && used.length() == known.length()) {
            return;
        }
        try {
            File next = File.createTempFile("checked", null, context.getCacheDir());
            Files.write(next.toPath(), used.toString().getBytes(StandardCharsets.UTF_8));
            if (!next.renameTo(file)) {
                next.delete();
            }
        } catch (IOException e) {
            // the packs are read again next time
        }
    }

    /** Changes with any file of the pack. The built-in ones only change with the app. */
    private String print(StickerPack pack) {
        try {
            long app = context.getPackageManager().getPackageInfo(context.getPackageName(), 0).lastUpdateTime;
            if (!PackStore.isStored(context, pack.identifier)) {
                return "app " + app;
            }
        } catch (PackageManager.NameNotFoundException e) {
            return "";
        }
        File[] files = PackStore.folder(context, pack.identifier).listFiles();
        if (files == null) {
            return "";
        }
        Arrays.sort(files);
        StringBuilder print = new StringBuilder();
        for (File one : files) {
            print.append(one.getName()).append(' ').append(one.length()).append(' ').append(one.lastModified()).append('\n');
        }
        return print.toString();
    }
}
