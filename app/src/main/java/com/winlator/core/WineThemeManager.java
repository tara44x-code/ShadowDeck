package com.winlator.core;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;

import com.winlator.win32.MSBitmap;
import com.winlator.xenvironment.RootFS;
import com.winlator.xserver.ScreenInfo;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;

public abstract class WineThemeManager {
    public enum Theme {LIGHT, DARK, VIOLET}
    public enum BackgroundType {IMAGE, COLOR}
    public static final String DEFAULT_DESKTOP_THEME = Theme.LIGHT+","+BackgroundType.IMAGE+",#0277bd";
    public static final String DEFAULT_WALLPAPER_ID = "wallpaper-4";
    public static final String[] WALLPAPERS = {"wallpaper-4", "wallpaper-5", "wallpaper-6", "wallpaper-7", "wallpaper-8", "wallpaper-9", "wallpaper-1", "wallpaper-2", "wallpaper-3"};
    /** Raised when the pictures change, so that every environment gets its wallpaper written again. */
    public static final String REVISION = "r2";

    public static class ThemeInfo {
        public final Theme theme;
        public final BackgroundType backgroundType;
        public final int backgroundColor;
        public final String wallpaperId;

        public ThemeInfo(String value) {
            String[] values = value.split(",");
            theme = Theme.valueOf(values[0]);

            if (values.length < 3) {
                backgroundColor = Color.parseColor(values[1]);
                backgroundType = BackgroundType.IMAGE;
            }
            else {
                backgroundType = BackgroundType.valueOf(values[1]);
                backgroundColor = Color.parseColor(values[2]);
            }

            String lastValue = values[values.length-1];
            // The user's own picture is stored as its time; "0", or nothing after the colour, is the default one.
            wallpaperId = lastValue.startsWith("wallpaper-") ? lastValue : (lastValue.matches("[1-9]\\d*") ? "user-wallpaper" : DEFAULT_WALLPAPER_ID);
        }
    }

    /** Name in the registry, number in Windows, then light, dark and violet. Null is the background colour. */
    private static final Object[][] COLORS = {
        {"ActiveBorder", 10, "245 245 245", "48 48 48", "238 234 251"},
        {"ActiveTitle", 2, "96 125 139", "33 33 33", "116 48 234"},
        {"Background", 1, null, null, null},
        {"ButtonAlternateFace", 25, "245 245 245", "33 33 33", "238 234 251"},
        {"ButtonDkShadow", 21, "158 158 158", "0 0 0", "120 110 165"},
        {"ButtonFace", 15, "245 245 245", "33 33 33", "238 234 251"},
        {"ButtonHilight", 20, "224 224 224", "48 48 48", "255 255 255"},
        {"ButtonLight", 22, "255 255 255", "48 48 48", "246 243 255"},
        {"ButtonShadow", 16, "158 158 158", "0 0 0", "178 168 214"},
        {"ButtonText", 18, "0 0 0", "255 255 255", "24 18 60"},
        {"GradientActiveTitle", 27, "96 125 139", "33 33 33", "64 96 255"},
        {"GradientInactiveTitle", 28, "117 117 117", "33 33 33", "110 102 150"},
        {"GrayText", 17, "158 158 158", "117 117 117", "132 124 164"},
        {"Hilight", 13, "2 136 209", "2 136 209", "116 48 234"},
        {"HilightText", 14, "255 255 255", "255 255 255", "255 255 255"},
        {"HotTrackingColor", 26, "2 136 209", "2 136 209", "116 48 234"},
        {"InactiveBorder", 11, "255 255 255", "48 48 48", "238 234 251"},
        {"InactiveTitle", 3, "117 117 117", "33 33 33", "88 80 130"},
        {"InactiveTitleText", 19, "200 200 200", "117 117 117", "214 208 236"},
        {"InfoText", 23, "0 0 0", "255 255 255", "24 18 60"},
        {"InfoWindow", 24, "255 255 255", "255 255 255", "255 255 255"},
        {"Menu", 4, "245 245 245", "33 33 33", "248 246 255"},
        {"MenuBar", 30, "245 245 245", "48 48 48", "238 234 251"},
        {"MenuHilight", 29, "2 136 209", "2 136 209", "116 48 234"},
        {"MenuText", 7, "0 0 0", "255 255 255", "24 18 60"},
        {"Scrollbar", 0, "245 245 245", "48 48 48", "238 234 251"},
        {"TitleText", 9, "255 255 255", "255 255 255", "255 255 255"},
        {"Window", 5, "245 245 245", "48 48 48", "255 255 255"},
        {"WindowFrame", 6, "158 158 158", "0 0 0", "120 110 165"},
        {"WindowText", 8, "0 0 0", "255 255 255", "24 18 60"}
    };

    private static String value(ThemeInfo info, Object[] color) {
        String value = (String)color[2 + info.theme.ordinal()];
        return value != null ? value : Color.red(info.backgroundColor)+" "+Color.green(info.backgroundColor)+" "+Color.blue(info.backgroundColor);
    }

    /** The same look for a desktop that is already open, see tools/desk: wallpaper first, then the colours, which only programs started afterwards take over. */
    public static String prepareLook(Context context, ThemeInfo info, ScreenInfo screenInfo) {
        boolean image = info.backgroundType == BackgroundType.IMAGE;
        // Windows' own desktop keeps the background colour it started with, so a plain one is handed over as a picture.
        if (image) createWallpaperBMPFile(context, info.wallpaperId, screenInfo);
        else {
            Bitmap plain = Bitmap.createBitmap(screenInfo.width, screenInfo.height, Bitmap.Config.ARGB_8888);
            plain.eraseColor(info.backgroundColor);
            MSBitmap.create(plain, new File(RootFS.find(context).getRootDir(), RootFS.USER_CACHE_PATH+"/plain.bmp"));
        }
        StringBuilder look = new StringBuilder(RootFS.getDosUserCachePath()).append(image ? "\\wallpaper.bmp" : "\\plain.bmp").append('\n');
        for (Object[] color : COLORS) look.append(color[1]).append(' ').append(value(info, color)).append('\n');
        return look.toString();
    }

    public static void apply(Context context, ThemeInfo themeInfo, ScreenInfo screenInfo) {
        File rootDir = RootFS.find(context).getRootDir();
        File userRegFile = new File(rootDir, RootFS.WINEPREFIX+"/user.reg");
        if (themeInfo.backgroundType == BackgroundType.IMAGE) createWallpaperBMPFile(context, themeInfo.wallpaperId, screenInfo);

        try (WineRegistryEditor registryEditor = new WineRegistryEditor(userRegFile)) {
            if (themeInfo.backgroundType == BackgroundType.IMAGE) {
                registryEditor.setStringValue("Control Panel\\Desktop", "Wallpaper", RootFS.getDosUserCachePath()+"\\wallpaper.bmp");
            }
            else registryEditor.removeValue("Control Panel\\Desktop", "Wallpaper");

            for (Object[] color : COLORS) registryEditor.setStringValue("Control Panel\\Colors", (String)color[0], value(themeInfo, color));
        }
    }

    private static void createWallpaperBMPFile(Context context, String wallpaperId, ScreenInfo screenInfo) {
        final int outputHeight = Math.min(screenInfo.height, 1200);
        int outputWidth = (int)Math.ceil(((float)outputHeight / screenInfo.height) * screenInfo.width);

        Bitmap outputBitmap = Bitmap.createBitmap(outputWidth, outputHeight, Bitmap.Config.ARGB_8888);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        Canvas canvas = new Canvas(outputBitmap);

        File userWallpaperFile = getUserWallpaperFile(context);
        if (wallpaperId.equals("user-wallpaper") && !userWallpaperFile.isFile()) wallpaperId = DEFAULT_WALLPAPER_ID;
        if (wallpaperId.equals("user-wallpaper") && userWallpaperFile.isFile()) {
            Bitmap image = BitmapFactory.decodeFile(userWallpaperFile.getPath());
            if (image == null) return;
            drawFilling(canvas, image, outputWidth, outputHeight, paint);
        }
        else if (isPhoto(wallpaperId)) {
            Bitmap image = loadWallpaper(context, wallpaperId, outputWidth);
            if (image == null) return;
            drawFilling(canvas, image, outputWidth, outputHeight, paint);
        }
        else if (wallpaperId.startsWith("wallpaper-")) {
            String wallpaperDir = "wallpapers/"+wallpaperId;
            JSONObject config;
            try {
                config = new JSONObject(FileUtils.readString(context, wallpaperDir+"/config.json"));
            }
            catch (JSONException e) {
                return;
            }

            int primaryColor = Color.parseColor(config.optString("primaryColor", "#ffffff"));
            int secondaryColor = Color.parseColor(config.optString("secondaryColor", "#ffffff"));
            String orientation = config.optString("orientation", "none");
            float scale = (float)config.optDouble("scale", 1.0);
            Bitmap wallpaperBitmap = ImageUtils.getBitmapFromAsset(context, wallpaperDir+"/image.png");
            paint.setStyle(Paint.Style.FILL);

            if (orientation.equals("horizontal")) {
                paint.setColor(primaryColor);
                canvas.drawRect(0, 0, outputWidth * 0.5f, outputHeight, paint);
                paint.setColor(secondaryColor);
                canvas.drawRect(outputWidth * 0.5f, 0, outputWidth, outputHeight, paint);
            }
            else if (orientation.equals("vertical")) {
                paint.setColor(primaryColor);
                canvas.drawRect(0, 0, outputWidth, outputHeight * 0.5f, paint);
                paint.setColor(secondaryColor);
                canvas.drawRect(0, outputHeight * 0.5f, outputWidth, outputHeight, paint);
            }

            float targetSize = outputHeight * scale;
            float centerX = (outputWidth - targetSize) * 0.5f;
            float centerY = (outputHeight - targetSize) * 0.5f;
            Rect srcRect = new Rect(0, 0, wallpaperBitmap.getWidth(), wallpaperBitmap.getHeight());
            RectF dstRect = new RectF(centerX, centerY, centerX + targetSize, centerY + targetSize);
            canvas.drawBitmap(wallpaperBitmap, srcRect, dstRect, paint);
        }

        RootFS rootFS = RootFS.find(context);
        MSBitmap.create(outputBitmap, new File(rootFS.getRootDir(), RootFS.USER_CACHE_PATH +"/wallpaper.bmp"));
    }

    private static void drawFilling(Canvas canvas, Bitmap image, int width, int height, Paint paint) {
        paint.setFilterBitmap(true);
        float scale = Math.max((float)width / image.getWidth(), (float)height / image.getHeight());
        float halfWidth = image.getWidth() * scale * 0.5f, halfHeight = image.getHeight() * scale * 0.5f;
        canvas.drawBitmap(image, null, new RectF(width * 0.5f - halfWidth, height * 0.5f - halfHeight, width * 0.5f + halfWidth, height * 0.5f + halfHeight), paint);
    }

    /** The newer wallpapers fill the desktop; the first three are a small picture on plain colours. */
    private static boolean isPhoto(String wallpaperId) {
        return wallpaperId.startsWith("wallpaper-") && wallpaperId.compareTo("wallpaper-4") >= 0;
    }

    /** At least as wide as asked for, where the picture is that big. */
    public static Bitmap loadWallpaper(Context context, String wallpaperId, int width) {
        String path = "wallpapers/"+wallpaperId+"/image."+(isPhoto(wallpaperId) ? "jpg" : "png");
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        ImageUtils.getBitmapFromAsset(context, path, null, options);
        options.inJustDecodeBounds = false;
        options.inSampleSize = 1;
        while (options.outWidth / (options.inSampleSize * 2) >= width) options.inSampleSize *= 2;
        return ImageUtils.getBitmapFromAsset(context, path, null, options);
    }

    /** The same theme with another wallpaper. */
    public static String withWallpaper(Context context, String theme, String wallpaperId) {
        ThemeInfo info = new ThemeInfo(theme);
        String value = wallpaperId.equals("user-wallpaper") ? String.valueOf(Math.max(1, getUserWallpaperFile(context).lastModified())) : wallpaperId;
        return info.theme+","+BackgroundType.IMAGE+","+String.format(java.util.Locale.ENGLISH, "#%06x", info.backgroundColor & 0xffffff)+","+value;
    }

    public static File getUserWallpaperFile(Context context) {
        // Not in the user folder: that is a link to one environment, and before the first start it does not exist.
        File file = new File(context.getFilesDir(), "user-wallpaper.png");
        File old = new File(RootFS.find(context).getRootDir(), RootFS.USER_CONFIG_PATH+"/user-wallpaper.png");
        if (!file.isFile() && old.isFile()) old.renameTo(file);
        return file;
    }
}
