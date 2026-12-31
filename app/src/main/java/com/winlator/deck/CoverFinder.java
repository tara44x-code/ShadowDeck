package com.winlator.deck;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;

import com.winlator.container.Shortcut;
import com.winlator.core.Callback;
import com.winlator.core.StreamUtils;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Finds box art through the public Steam store search. Only the game title is sent. */
public abstract class CoverFinder {
    private static final String SEARCH_URL = "https://store.steampowered.com/api/storesearch/?l=english&cc=US&term=";
    private static final String[] COVER_URLS = {
        "https://shared.akamai.steamstatic.com/store_item_assets/steam/apps/%s/library_600x900_2x.jpg",
        "https://shared.akamai.steamstatic.com/store_item_assets/steam/apps/%s/library_600x900.jpg",
        "https://shared.akamai.steamstatic.com/store_item_assets/steam/apps/%s/header.jpg"
    };
    private static final int MAX_BYTES = 12 * 1024 * 1024;
    private static final ExecutorService executor = Executors.newFixedThreadPool(3);
    private static final Handler handler = new Handler(Looper.getMainLooper());

    public static class Result {
        public final String id;
        public final String name;
        public final String thumbnail;

        Result(String id, String name, String thumbnail) {
            this.id = id;
            this.name = name;
            this.thumbnail = thumbnail;
        }
    }

    /** Calls back on the UI thread: null on a network error, an empty list when nothing matches. */
    public static void search(String title, Callback<List<Result>> callback) {
        executor.execute(() -> {
            List<Result> results = null;
            try {
                String query = simplify(title);
                results = parse(new String(get(SEARCH_URL+URLEncoder.encode(query, "UTF-8")), StandardCharsets.UTF_8));
                if (results.isEmpty() && query.contains(" ")) {
                    String shorter = query.substring(0, query.lastIndexOf(' '));
                    results = parse(new String(get(SEARCH_URL+URLEncoder.encode(shorter, "UTF-8")), StandardCharsets.UTF_8));
                }
            }
            catch (IOException | JSONException e) {}
            final List<Result> finalResults = results;
            handler.post(() -> callback.call(finalResults));
        });
    }

    static String simplify(String title) {
        return title.replaceAll("[™®©_]", " ").replaceAll("\\(.*?\\)|\\[.*?\\]", " ").replaceAll("\\bv?\\d+(\\.\\d+)+\\b", " ").replaceAll("\\s+", " ").trim();
    }

    static List<Result> parse(String json) throws JSONException {
        ArrayList<Result> results = new ArrayList<>();
        JSONArray items = new JSONObject(json).optJSONArray("items");
        if (items == null) return results;
        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.getJSONObject(i);
            String name = item.optString("name");
            if (name.toLowerCase(Locale.ENGLISH).matches(".*\\b(soundtrack|artbook|demo)\\b.*")) continue;
            results.add(new Result(String.valueOf(item.getLong("id")), name, item.optString("tiny_image")));
        }
        return results;
    }

    /** Only an exact title match is applied by itself; anything else is left for the user to choose. */
    static void auto(Context context, Shortcut game, Runnable onSaved, Runnable onNone) {
        search(game.name, (results) -> {
            if (results == null) return;
            for (Result result : results) {
                if (!LibraryFragment.normalize(result.name).equals(LibraryFragment.normalize(game.name))) continue;
                loadCover(result, (bitmap) -> {
                    if (bitmap == null || !game.file.isFile()) return;
                    if (GameStore.saveBitmap(bitmap, GameStore.coverFile(context, game), Bitmap.CompressFormat.JPEG)) onSaved.run();
                });
                return;
            }
            if (onNone != null) onNone.run();
        });
    }

    public static void loadCover(Result result, Callback<Bitmap> callback) {
        executor.execute(() -> {
            Bitmap bitmap = null;
            for (int i = 0; i < COVER_URLS.length && bitmap == null; i++) {
                bitmap = image(String.format(Locale.ENGLISH, COVER_URLS[i], result.id));
            }
            final Bitmap finalBitmap = bitmap;
            handler.post(() -> callback.call(finalBitmap));
        });
    }

    public static void loadThumbnail(Result result, Callback<Bitmap> callback) {
        executor.execute(() -> {
            final Bitmap bitmap = result.thumbnail.startsWith("https://") ? image(result.thumbnail) : null;
            handler.post(() -> callback.call(bitmap));
        });
    }

    private static Bitmap image(String url) {
        try {
            byte[] data = get(url);
            return BitmapFactory.decodeByteArray(data, 0, data.length);
        }
        catch (IOException e) {
            return null;
        }
    }

    private static byte[] get(String url) throws IOException {
        HttpURLConnection connection = (HttpURLConnection)new URL(url).openConnection();
        connection.setConnectTimeout(10000);
        connection.setReadTimeout(15000);
        try {
            if (connection.getResponseCode() != HttpURLConnection.HTTP_OK) throw new IOException("HTTP "+connection.getResponseCode());
            if (connection.getContentLength() > MAX_BYTES) throw new IOException("Response too large");
            try (InputStream in = connection.getInputStream()) {
                byte[] data = StreamUtils.copyToByteArray(in);
                if (data == null) throw new IOException("Empty response");
                return data;
            }
        }
        finally {
            connection.disconnect();
        }
    }
}
