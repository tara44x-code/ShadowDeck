package com.winlator.deck;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;

import androidx.core.content.FileProvider;
import androidx.preference.PreferenceManager;

import com.winlator.R;
import com.winlator.core.AppUtils;
import com.winlator.core.HttpUtils;
import com.winlator.core.StreamUtils;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Offers newer GitHub releases. Nothing is downloaded or installed without a tap. */
public abstract class Updater {
    private static final String RELEASES_URL = "https://api.github.com/repos/tara44x-code/ShadowDeck/releases?per_page=10";
    private static final String DOWNLOAD_PREFIX = "https://github.com/tara44x-code/ShadowDeck/releases/download/";
    private static final long PAUSE = 60 * 60 * 1000L;

    static class Release {
        String version;
        String notes;
        String url;
        String sha256;
        long size;
    }

    public static void checkOnStart(Activity activity) {
        SharedPreferences preferences = PreferenceManager.getDefaultSharedPreferences(activity);
        if (System.currentTimeMillis() - preferences.getLong("last_update_check", 0) < PAUSE) return;
        check(activity, false);
    }

    public static void check(Activity activity, boolean manual) {
        if (manual) AppUtils.showToast(activity, R.string.deck_update_checking);
        HttpUtils.download(RELEASES_URL, (json) -> activity.runOnUiThread(() -> {
            if (activity.isFinishing() || activity.isDestroyed()) return;
            Release release = null;
            boolean failed = json == null;
            try {
                if (json != null) release = newest(json, installedVersion(activity));
            }
            catch (JSONException e) {
                failed = true;
            }

            if (!failed) PreferenceManager.getDefaultSharedPreferences(activity).edit().putLong("last_update_check", System.currentTimeMillis()).apply();
            if (release != null) offer(activity, release);
            else if (manual) AppUtils.showToast(activity, failed ? activity.getString(R.string.deck_update_failed) : activity.getString(R.string.deck_update_none, installedVersion(activity)));
        }));
    }

    private static String installedVersion(Context context) {
        try {
            return context.getPackageManager().getPackageInfo(context.getPackageName(), 0).versionName;
        }
        catch (PackageManager.NameNotFoundException e) {
            return "0";
        }
    }

    /** Newest published release above the installed one that has an APK with a known checksum. */
    static Release newest(String json, String installed) throws JSONException {
        JSONArray releases = new JSONArray(json);
        Release best = null;
        for (int i = 0; i < releases.length(); i++) {
            JSONObject item = releases.getJSONObject(i);
            String version = item.optString("tag_name").replaceFirst("^v", "");
            if (item.optBoolean("draft") || compare(version, best != null ? best.version : installed) <= 0) continue;

            JSONArray assets = item.optJSONArray("assets");
            for (int j = 0; assets != null && j < assets.length(); j++) {
                JSONObject asset = assets.getJSONObject(j);
                String digest = asset.optString("digest");
                String url = asset.optString("browser_download_url");
                if (!asset.optString("name").equals("ShadowDeck.apk") || !digest.startsWith("sha256:") || !url.startsWith(DOWNLOAD_PREFIX)) continue;
                best = new Release();
                best.version = version;
                best.notes = item.isNull("body") ? "" : item.optString("body").trim();
                best.url = url;
                best.sha256 = digest.substring(7).toLowerCase(Locale.ENGLISH);
                best.size = asset.optLong("size");
            }
        }
        return best;
    }

    /** 1.1.0-beta2 comes before 1.1.0, and 1.10 after 1.9. */
    static int compare(String a, String b) {
        long[] x = parse(a), y = parse(b);
        for (int i = 0; i < x.length; i++) if (x[i] != y[i]) return Long.compare(x[i], y[i]);
        return 0;
    }

    private static long[] parse(String version) {
        long[] result = {0, 0, 0, Long.MAX_VALUE};
        Matcher matcher = Pattern.compile("^(\\d{1,6})(?:\\.(\\d{1,6}))?(?:\\.(\\d{1,6}))?(-.*)?$").matcher(version);
        if (!matcher.find()) return new long[]{-1, 0, 0, 0};
        for (int i = 0; i < 3; i++) if (matcher.group(i + 1) != null) result[i] = Long.parseLong(matcher.group(i + 1));
        if (matcher.group(4) != null) {
            String digits = matcher.group(4).replaceAll("[^0-9]", "");
            result[3] = digits.isEmpty() || digits.length() > 9 ? 0 : Long.parseLong(digits);
        }
        return result;
    }

    private static void offer(Activity activity, Release release) {
        DeckDialog dialog = new DeckDialog(activity, activity.getString(R.string.deck_update_title, release.version));
        String size = String.format(Locale.ENGLISH, "%d MB", release.size / 1000000);
        dialog.body.addView(DeckUi.text(activity, activity.getString(R.string.deck_update_hint, size), 14, DeckUi.TEXT_DIM, false), DeckUi.fill(activity, 6));
        if (!release.notes.isEmpty()) dialog.body.addView(DeckUi.text(activity, release.notes, 15, DeckUi.TEXT, false), DeckUi.fill(activity, 14));
        dialog.panel.addView(dialog.buttonRow(
            DeckUi.button(activity, activity.getString(R.string.deck_update_now), true, () -> {
                dialog.dismiss();
                download(activity, release);
            }),
            DeckUi.button(activity, activity.getString(R.string.deck_update_later), false, dialog::dismiss)
        ), DeckUi.fill(activity, 14));
        dialog.show();
    }

    private static void download(Activity activity, Release release) {
        File dir = new File(activity.getFilesDir(), "update");
        dir.mkdirs();
        File apk = new File(dir, "ShadowDeck.apk");
        apk.delete();
        HttpUtils.download(activity, release.url, apk, (success) -> {
            if (!success) {
                AppUtils.showToast(activity, R.string.deck_update_failed);
                return;
            }
            Executors.newSingleThreadExecutor().execute(() -> {
                boolean valid = release.sha256.equals(sha256(apk)) && isNewerBuild(activity, apk);
                activity.runOnUiThread(() -> {
                    if (valid) install(activity, apk);
                    else {
                        apk.delete();
                        AppUtils.showToast(activity, R.string.deck_update_damaged);
                    }
                });
            });
        });
    }

    private static boolean isNewerBuild(Context context, File apk) {
        PackageInfo info = context.getPackageManager().getPackageArchiveInfo(apk.getPath(), 0);
        return info != null && info.packageName.equals(context.getPackageName()) && info.versionCode > AppUtils.getVersionCode(context);
    }

    static String sha256(File file) {
        try (InputStream in = new FileInputStream(file)) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[StreamUtils.BUFFER_SIZE];
            DigestInputStream stream = new DigestInputStream(in, digest);
            while (stream.read(buffer) != -1);
            StringBuilder text = new StringBuilder();
            for (byte value : digest.digest()) text.append(String.format(Locale.ENGLISH, "%02x", value & 0xff));
            return text.toString();
        }
        catch (IOException | NoSuchAlgorithmException e) {
            return "";
        }
    }

    /** Android shows its own confirmation and refuses a build signed by anyone else. */
    private static void install(Activity activity, File apk) {
        Intent intent = new Intent(Intent.ACTION_VIEW);
        intent.setDataAndType(FileProvider.getUriForFile(activity, "com.shadowdk.FileProvider", apk), "application/vnd.android.package-archive");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            activity.startActivity(intent);
        }
        catch (ActivityNotFoundException e) {
            AppUtils.showToast(activity, R.string.deck_update_failed);
        }
    }
}
