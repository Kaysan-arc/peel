package app.peel.stickers;

import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads Telegram sticker sets by link: straight from Telegram when there is a key, otherwise through fstik.app's public catalogue. */
class TelegramClient {
    private static final Pattern LINK = Pattern.compile("(?:add(?:stickers|emoji)(?:/|\\?set=))([A-Za-z0-9_]+)");
    private static final String API = "https://api.fstik.app/";
    private static final String TELEGRAM = "https://api.telegram.org/";
    private static final Pattern KEY = Pattern.compile("(?<![0-9])[0-9]{6,18}:[A-Za-z0-9_-]{30,60}");
    static final String KEY_NEEDED = "KEY_NEEDED";
    private static final int MAX_BYTES = 20 * 1024 * 1024;

    static final class Entry {
        final String fileId;
        final String emoji;

        Entry(String fileId, String emoji) {
            this.fileId = fileId;
            this.emoji = emoji;
        }
    }

    static final class StickerSet {
        String title;
        final List<Entry> entries = new ArrayList<>();
    }

    private final KeyStore keys;
    @Nullable
    private String key;

    /** Where the Telegram key is kept. */
    interface KeyStore {
        @Nullable
        String get();

        void forget();
    }

    TelegramClient(KeyStore keys) {
        this.keys = keys;
    }

    static TelegramClient with(android.content.Context context) {
        android.content.SharedPreferences saved = context.getApplicationContext().getSharedPreferences("app", android.content.Context.MODE_PRIVATE);
        return new TelegramClient(new KeyStore() {
            @Override
            public String get() {
                return saved.getString("telegram_key", null);
            }

            @Override
            public void forget() {
                saved.edit().remove("telegram_key").commit();
            }
        });
    }

    @Nullable
    static String findKey(@Nullable CharSequence text) {
        Matcher matcher = KEY.matcher(text == null ? "" : text);
        return matcher.find() ? matcher.group() : null;
    }

    @Nullable
    static String setName(String text) {
        String trimmed = text.trim();
        Matcher matcher = LINK.matcher(trimmed);
        if (matcher.find()) {
            return matcher.group(1);
        }
        return trimmed.matches("[A-Za-z0-9_]+") ? trimmed : null;
    }

    StickerSet fetchSet(String name) throws IOException {
        key = keys.get();
        if (key != null) {
            JSONObject answer = json(get(TELEGRAM + "bot" + key + "/getStickerSet?name=" + name, true));
            if (answer.optBoolean("ok")) {
                return read(answer, name);
            }
            int code = answer.optInt("error_code");
            if (code == 400) {
                throw new IOException("Telegram has no sticker pack with that link.");
            }
            if (code != 401 && code != 404) {
                throw new IOException("Telegram is busy. Try again in a minute.");
            }
            keys.forget(); // the key was cancelled or copied wrong
            key = null;
        }
        JSONObject answer;
        try {
            answer = json(request("getStickerSetByName", new JSONObject().put("name", name)));
        } catch (JSONException e) {
            throw new IOException(e);
        }
        if (answer.optBoolean("ok")) {
            return read(answer, name);
        }
        if (answer.toString().contains("NOT_PUBLIC")) {
            throw new IOException(KEY_NEEDED);
        }
        if (answer.toString().contains("NOT_FOUND")) {
            throw new IOException("Telegram has no sticker pack with that link.");
        }
        throw new IOException("The pack couldn't be looked up. Try again in a minute.");
    }

    private static JSONObject json(byte[] data) throws IOException {
        try {
            return new JSONObject(new String(data, StandardCharsets.UTF_8));
        } catch (JSONException e) {
            throw new IOException("The pack couldn't be looked up. Try again in a minute.");
        }
    }

    /** Both services describe a pack the same way. */
    static StickerSet read(JSONObject answer, String name) throws IOException {
        try {
            JSONObject result = answer.getJSONObject("result");
            StickerSet set = new StickerSet();
            set.title = result.optString("title", name);
            JSONArray stickers = result.getJSONArray("stickers");
            for (int i = 0; i < stickers.length(); i++) {
                JSONObject sticker = stickers.getJSONObject(i);
                String emoji = sticker.optString("emoji", "");
                set.entries.add(new Entry(sticker.getString("file_id"), emoji.isEmpty() ? "\uD83D\uDE00" : emoji));
            }
            return set;
        } catch (JSONException e) {
            throw new IOException("The pack couldn't be looked up. Try again in a minute.");
        }
    }

    private byte[] fetchFile(Entry entry) throws IOException {
        if (key == null) {
            return request("file/" + entry.fileId + "/sticker.webp", null);
        }
        JSONObject file = json(get(TELEGRAM + "bot" + key + "/getFile?file_id=" + entry.fileId, false)).optJSONObject("result");
        String path = file == null ? "" : file.optString("file_path");
        if (path.isEmpty()) {
            throw new IOException("a sticker couldn't be downloaded");
        }
        return get(TELEGRAM + "file/bot" + key + "/" + path, false);
    }

    byte[] download(Entry entry) throws IOException {
        for (int attempt = 0; ; attempt++) {
            try {
                return fetchFile(entry);
            } catch (IOException e) {
                if (attempt == 2) {
                    throw e;
                }
                try {
                    Thread.sleep(1500L * (attempt + 1));
                } catch (InterruptedException interrupted) {
                    throw e;
                }
            }
        }
    }

    private static byte[] request(String path, @Nullable JSONObject body) throws IOException {
        return send(API + path, body, body != null);
    }

    private static byte[] get(String address, boolean readErrors) throws IOException {
        return send(address, null, readErrors);
    }

    private static byte[] send(String address, @Nullable JSONObject body, boolean readErrors) throws IOException {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL(address).openConnection();
            connection.setConnectTimeout(20000);
            connection.setReadTimeout(30000);
            if (body != null) {
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/json");
                connection.getOutputStream().write(body.toString().getBytes(StandardCharsets.UTF_8));
            }
            int code = connection.getResponseCode();
            if (code >= 400 && !readErrors) {
                throw new IOException("a sticker couldn't be downloaded");
            }
            InputStream stream = code >= 400 ? connection.getErrorStream() : connection.getInputStream();
            if (stream == null) {
                throw new IOException("no answer from the server");
            }
            try (InputStream in = stream) {
                return readAll(in);
            }
        } catch (java.net.UnknownHostException | java.net.SocketTimeoutException | java.net.ConnectException e) {
            throw new IOException("No connection. Check your internet.");
        } catch (java.io.FileNotFoundException e) {
            throw new IOException("a sticker couldn't be downloaded");
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[16384];
        int read;
        while ((read = in.read(buffer)) != -1) {
            out.write(buffer, 0, read);
            if (out.size() > MAX_BYTES * 5) {
                throw new IOException("file is too big");
            }
        }
        return out.toByteArray();
    }
}
