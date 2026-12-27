package com.winlator.deck;

import android.content.Context;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.provider.OpenableColumns;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** The user's own pointers. One file per shape under files/pointers; shapes without one come from the built-in set. */
public abstract class OwnPointers {
    private static final int LARGEST_SIDE = 96, LARGEST_FILE = 8 << 20, MOST_FILES = 500;

    /** Thrown for packs that cannot be opened here (RAR, 7z). */
    static class UnknownArchive extends IOException {}

    private static File folder(Context context) {
        return new File(context.getFilesDir(), "pointers");
    }

    private static File file(Context context, int shape) {
        return new File(folder(context), shape+".pointer");
    }

    static boolean exist(Context context) {
        for (int i = 0; i < PointerShapes.COUNT; i++) if (file(context, i).isFile()) return true;
        return false;
    }

    /** Null where there is none. */
    static List<PointerFiles.Picture> load(Context context, int shape) {
        File file = file(context, shape);
        if (!file.isFile()) return null;
        try (InputStream in = new FileInputStream(file)) {
            return PointerFiles.load(in);
        }
        catch (IOException e) {
            return null;
        }
    }

    static void remove(Context context, int shape) {
        file(context, shape).delete();
    }

    /** Takes over a ZIP or single files. Returns how many shapes now have a pointer of their own. */
    static int add(Context context, List<Uri> uris) throws IOException {
        LinkedHashMap<String, byte[]> files = new LinkedHashMap<>();
        for (Uri uri : uris) {
            byte[] data;
            try (InputStream in = context.getContentResolver().openInputStream(uri)) {
                data = in != null ? read(in, 64 << 20) : new byte[0];
            }
            if (data.length > 4 && data[0] == 'P' && data[1] == 'K') unzip(data, files);
            else if (data.length > 4 && (data[0] == 'R' && data[1] == 'a' && data[2] == 'r' || data[0] == '7' && data[1] == 'z')) throw new UnknownArchive();
            else files.put(name(context, uri), data);
        }
        // The pictures of the effects are no pointers.
        for (String used : OwnEffects.add(context, files)) files.remove(used);
        HashMap<String, Integer> known = new HashMap<>();
        for (Map.Entry<String, byte[]> entry : files.entrySet()) if (entry.getKey().toLowerCase(Locale.ENGLISH).endsWith(".inf")) known.putAll(PointerFiles.readInf(entry.getValue()));

        HashMap<Integer, List<PointerFiles.Picture>> found = new HashMap<>();
        List<PointerFiles.Picture> unnamed = null;
        for (Map.Entry<String, byte[]> entry : files.entrySet()) {
            if (entry.getKey().toLowerCase(Locale.ENGLISH).endsWith(".ahk")) continue;
            List<PointerFiles.Picture> pictures = decode(PointerFiles.read(entry.getValue()));
            if (pictures.isEmpty()) continue;
            Integer shape = known.get(PointerFiles.baseName(entry.getKey()));
            if (shape == null) shape = PointerFiles.shapeOf(entry.getKey());
            if (shape < 0) {
                if (unnamed == null) unnamed = pictures;
            }
            else if (!found.containsKey(shape)) found.put(shape, pictures);
        }
        // Nobody says what it is: most likely the arrow.
        if (unnamed != null && found.isEmpty()) found.put(0, unnamed);
        for (Map.Entry<Integer, List<PointerFiles.Picture>> entry : found.entrySet()) save(context, entry.getKey(), entry.getValue());
        return found.size();
    }

    /** Takes over one file for one shape. */
    static boolean set(Context context, int shape, Uri uri) throws IOException {
        try (InputStream in = context.getContentResolver().openInputStream(uri)) {
            List<PointerFiles.Picture> pictures = in != null ? decode(PointerFiles.read(read(in, LARGEST_FILE))) : new ArrayList<>();
            if (pictures.isEmpty()) return false;
            save(context, shape, pictures);
            return true;
        }
    }

    private static void save(Context context, int shape, List<PointerFiles.Picture> pictures) throws IOException {
        for (PointerFiles.Picture picture : pictures) if (picture.hotX < 0) guessHotSpot(picture, shape);
        File file = file(context, shape), temp = new File(file.getPath()+".tmp");
        if (!folder(context).isDirectory() && !folder(context).mkdirs()) throw new IOException("No folder");
        PointerFiles.write(pictures, new FileOutputStream(temp));
        if (!temp.renameTo(file)) throw new IOException("Not saved");
    }

    /** Plain pictures do not say where they point: arrows with their upper left, hands with the finger, others in the middle. */
    private static void guessHotSpot(PointerFiles.Picture picture, int shape) {
        picture.hotX = picture.width / 2;
        picture.hotY = picture.height / 2;
        boolean arrow = shape == 0 || shape == 4 || shape == 12;
        if (!arrow && shape != 1) return;
        int best = Integer.MAX_VALUE;
        for (int y = 0; y < picture.height; y++) for (int x = 0; x < picture.width; x++) {
            if (picture.argb[y * picture.width + x] >>> 24 < 128) continue;
            int far = arrow ? x + y : y * picture.width + Math.abs(x - picture.width / 3);
            if (far >= best) continue;
            best = far;
            picture.hotX = x;
            picture.hotY = y;
        }
    }

    /** PNG inside is decoded here, and everything is made small enough to be drawn at once. */
    private static List<PointerFiles.Picture> decode(List<PointerFiles.Picture> pictures) {
        ArrayList<PointerFiles.Picture> done = new ArrayList<>();
        for (PointerFiles.Picture picture : pictures) {
            if (picture.png != null) {
                BitmapFactory.Options options = new BitmapFactory.Options();
                options.inJustDecodeBounds = true;
                BitmapFactory.decodeByteArray(picture.png, 0, picture.png.length, options);
                options.inJustDecodeBounds = false;
                options.inSampleSize = 1;
                int whole = Math.max(options.outWidth, options.outHeight);
                while (whole / (options.inSampleSize * 2) >= LARGEST_SIDE) options.inSampleSize *= 2;
                Bitmap bitmap = BitmapFactory.decodeByteArray(picture.png, 0, picture.png.length, options);
                if (bitmap == null) continue;
                picture = take(picture, bitmap, whole);
            }
            else if (Math.max(picture.width, picture.height) > LARGEST_SIDE) picture = take(picture, Bitmap.createBitmap(picture.argb, picture.width, picture.height, Bitmap.Config.ARGB_8888), Math.max(picture.width, picture.height));
            done.add(picture);
        }
        return done;
    }

    /** whole: longer side of the picture the hot spot was meant for. */
    private static PointerFiles.Picture take(PointerFiles.Picture from, Bitmap bitmap, int whole) {
        float shrink = Math.min(1, (float)LARGEST_SIDE / Math.max(bitmap.getWidth(), bitmap.getHeight()));
        if (shrink < 1) bitmap = Bitmap.createScaledBitmap(bitmap, Math.max(1, Math.round(bitmap.getWidth() * shrink)), Math.max(1, Math.round(bitmap.getHeight() * shrink)), true);
        float scale = (float)Math.max(bitmap.getWidth(), bitmap.getHeight()) / whole;
        PointerFiles.Picture picture = new PointerFiles.Picture();
        picture.width = bitmap.getWidth();
        picture.height = bitmap.getHeight();
        picture.argb = new int[picture.width * picture.height];
        bitmap.getPixels(picture.argb, 0, picture.width, 0, 0, picture.width, picture.height);
        picture.delay = from.delay;
        if (from.hotX >= 0) {
            picture.hotX = Math.round(from.hotX * scale);
            picture.hotY = Math.round(from.hotY * scale);
        }
        return picture;
    }

    private static void unzip(byte[] data, Map<String, byte[]> files) throws IOException {
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(data))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null && files.size() < MOST_FILES) {
                String name = entry.getName().toLowerCase(Locale.ENGLISH);
                if (!entry.isDirectory() && !name.contains("__macosx") && name.matches("(?s).*\\.(cur|ani|png|ico|inf|ahk)")) files.put(entry.getName(), read(zip, LARGEST_FILE));
            }
        }
        catch (IllegalArgumentException e) {
            throw new IOException(e);
        }
    }

    private static byte[] read(InputStream in, int limit) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[1 << 16];
        for (int count; (count = in.read(buffer)) > 0;) {
            out.write(buffer, 0, count);
            if (out.size() > limit) throw new IOException("Too large");
        }
        return out.toByteArray();
    }

    private static String name(Context context, Uri uri) {
        try (Cursor cursor = context.getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst() && cursor.getString(0) != null) return cursor.getString(0);
        }
        catch (RuntimeException e) {}
        String last = uri.getLastPathSegment();
        return last != null ? last : "";
    }
}
