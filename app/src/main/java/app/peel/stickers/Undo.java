package app.peel.stickers;

import android.content.Context;

import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

/** Keeps the packs as they were before the last few changes, so those can be taken back, newest first. */
final class Undo {
    private static final int KEEP = 10;
    private static final String INFO = "info.json";

    static final class Step {
        final File folder;
        final String what;
        final List<String> packs = new ArrayList<>();
        final List<String> hidden = new ArrayList<>();

        private Step(File folder) throws IOException, JSONException {
            this.folder = folder;
            JSONObject info = new JSONObject(new String(Files.readAllBytes(new File(folder, INFO).toPath()), StandardCharsets.UTF_8));
            what = info.getString("what");
            read(info.getJSONArray("packs"), packs);
            read(info.getJSONArray("hidden"), hidden);
        }

        private static void read(JSONArray from, List<String> to) throws JSONException {
            for (int i = 0; i < from.length(); i++) {
                to.add(from.getString(i));
            }
        }
    }

    private Undo() {
    }

    /** The step of the change that was made just now, until it has been offered for undoing. */
    static volatile File fresh;

    private static File root(Context context) {
        return new File(context.getFilesDir(), "undo");
    }

    /** Copies the packs that are about to change. */
    static File remember(Context context, String what, List<String> packs) throws IOException {
        long stamp = System.currentTimeMillis();
        File folder = new File(root(context), String.valueOf(stamp));
        while (folder.exists()) {
            folder = new File(root(context), String.valueOf(++stamp));
        }
        if (!folder.mkdirs()) {
            throw new IOException("no room to save the pack");
        }
        try {
            Set<String> hidden = PackStore.hidden(context);
            hidden.retainAll(packs);
            for (String pack : packs) {
                if (PackStore.isStored(context, pack)) {
                    copy(PackStore.folder(context, pack), new File(folder, pack));
                }
            }
            JSONObject info = new JSONObject().put("what", what).put("packs", new JSONArray(packs)).put("hidden", new JSONArray(hidden));
            Files.write(new File(folder, INFO).toPath(), info.toString().getBytes(StandardCharsets.UTF_8));
        } catch (IOException | JSONException e) {
            forget(folder);
            throw new IOException("no room to save the pack", e);
        }
        File[] all = folders(context);
        for (int i = 0; i < all.length - KEEP; i++) {
            forget(all[i]);
        }
        fresh = folder;
        return folder;
    }

    private static File[] folders(Context context) {
        File[] all = root(context).listFiles();
        if (all == null) {
            return new File[0];
        }
        Arrays.sort(all);
        return all;
    }

    private static void copy(File from, File to) throws IOException {
        File[] files = from.listFiles();
        if (files == null || !to.mkdirs()) {
            throw new IOException("could not copy " + from.getName());
        }
        for (File file : files) {
            Files.copy(file.toPath(), new File(to, file.getName()).toPath());
        }
    }

    static void forget(File folder) {
        File[] files = folder.listFiles();
        if (files != null) {
            for (File file : files) {
                forget(file);
            }
        }
        folder.delete();
    }

    @Nullable
    static Step last(Context context) {
        File[] all = folders(context);
        for (int i = all.length - 1; i >= 0; i--) {
            try {
                return new Step(all[i]);
            } catch (IOException | JSONException e) {
                // a step that was never finished
            }
        }
        return null;
    }

    static void undo(Context context) throws IOException {
        Step step = last(context);
        if (step == null) {
            return;
        }
        for (String pack : step.packs) {
            PackStore.putBack(context, pack, new File(step.folder, pack), step.hidden.contains(pack));
        }
        forget(step.folder);
        StickerContentProvider.reload();
    }
}
