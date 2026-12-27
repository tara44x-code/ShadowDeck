package com.winlator.deck;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import androidx.preference.PreferenceManager;

import com.winlator.core.FileUtils;
import com.winlator.xserver.Drawable;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** The mouse effects of the user's pointer pack: kept in files/pointer-effects, with the player's own settings. */
public class OwnEffects {
    private static final int LARGEST_SIDE = 256;
    private static final float[] DENSITY = {0.55f, 1, 1.8f}, SIZE = {0.7f, 1, 1.5f};
    static final String TRAIL = "mouse_trail", CLICKS = "mouse_clicks", EVERY = "mouse_every_pointer", AMOUNT = "mouse_trail_amount", BIG = "mouse_effect_size";

    /** Pictures as the renderer wants them. */
    public final Drawable[][] pictures;
    private final MouseEffects effects;

    private OwnEffects(MouseEffects effects, Drawable[][] pictures) {
        this.effects = effects;
        this.pictures = pictures;
    }

    private static File folder(Context context) {
        return new File(context.getFilesDir(), "pointer-effects");
    }

    static MouseEffects.Pack pack(Context context) {
        File script = new File(folder(context), "script.txt");
        return script.isFile() ? MouseEffects.read(FileUtils.readString(script)) : null;
    }

    /** Takes the effects out of an opened pack. Returns the names of the pictures that belong to them; empty without effects. */
    static Set<String> add(Context context, Map<String, byte[]> files) throws IOException {
        for (Map.Entry<String, byte[]> entry : files.entrySet()) {
            if (!entry.getKey().toLowerCase(Locale.ENGLISH).endsWith(".ahk")) continue;
            String script = text(entry.getValue());
            MouseEffects.Pack pack = MouseEffects.read(script);
            if (pack == null) continue;
            LinkedHashMap<String, String> found = find(pack, entry.getKey(), files.keySet());
            if (found == null) continue;

            File folder = folder(context), fresh = new File(folder.getPath()+".new");
            FileUtils.delete(fresh);
            if (!fresh.mkdirs()) throw new IOException("No folder");
            for (Map.Entry<String, String> picture : found.entrySet()) {
                Bitmap bitmap = decode(files.get(picture.getValue()));
                if (bitmap == null) throw new IOException("Not a picture: "+picture.getKey());
                try (FileOutputStream out = new FileOutputStream(new File(fresh, picture.getKey()))) {
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
                }
            }
            if (!FileUtils.writeString(new File(fresh, "script.txt"), script)) throw new IOException("Not saved");
            FileUtils.delete(folder);
            if (!fresh.renameTo(folder)) throw new IOException("Not saved");
            preferences(context).edit().putBoolean(TRAIL, pack.trailOn).putBoolean(CLICKS, true).putBoolean(EVERY, !pack.onlyArrow).apply();
            return new HashSet<>(found.values());
        }
        return new HashSet<>();
    }

    private static String text(byte[] data) {
        String text = new String(data, data.length > 1 && data[0] == (byte)0xff && data[1] == (byte)0xfe ? StandardCharsets.UTF_16 : StandardCharsets.UTF_8);
        return text.replace("\ufeff", "").replace("\r", "");
    }

    /** Picture name to its place in the pack. Null when one is missing. */
    static LinkedHashMap<String, String> find(MouseEffects.Pack pack, String script, Set<String> files) {
        int slash = script.replace('\\', '/').lastIndexOf('/');
        String near = ((slash >= 0 ? script.substring(0, slash + 1) : "")+pack.folder+"/").replace('\\', '/').toLowerCase(Locale.ENGLISH);
        LinkedHashMap<String, String> known = new LinkedHashMap<>();
        for (String file : files) {
            String name = file.replace('\\', '/').toLowerCase(Locale.ENGLISH);
            if (name.startsWith(near)) known.put(name.substring(near.length()), file);
            else if (name.indexOf('/') < 0) known.putIfAbsent(name, file);
        }
        LinkedHashMap<String, String> found = new LinkedHashMap<>();
        for (MouseEffects.Sequence sequence : pack.sequences) for (int i = 0; i < sequence.count; i++) {
            String file = known.get(sequence.file(i).toLowerCase(Locale.ENGLISH));
            if (file == null) return null;
            found.put(sequence.file(i), file);
        }
        return found;
    }

    private static Bitmap decode(byte[] data) {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, data.length, options);
        options.inJustDecodeBounds = false;
        options.inSampleSize = 1;
        while (Math.max(options.outWidth, options.outHeight) / options.inSampleSize > LARGEST_SIDE) options.inSampleSize *= 2;
        return BitmapFactory.decodeByteArray(data, 0, data.length, options);
    }

    static SharedPreferences preferences(Context context) {
        return PreferenceManager.getDefaultSharedPreferences(context);
    }

    static long changed(Context context) {
        return new File(folder(context), "script.txt").lastModified();
    }

    static boolean exist(Context context) {
        return new File(folder(context), "script.txt").isFile();
    }

    /** pointerScale: size of the pointer, 1 for 32 pixels. */
    static MouseEffects movement(Context context, MouseEffects.Pack pack, float pointerScale) {
        SharedPreferences preferences = preferences(context);
        int amount = Math.max(0, Math.min(2, preferences.getInt(AMOUNT, 1))), size = Math.max(0, Math.min(2, preferences.getInt(BIG, 1)));
        return new MouseEffects(pack, preferences.getBoolean(TRAIL, true), preferences.getBoolean(CLICKS, true), preferences.getBoolean(EVERY, false), DENSITY[amount], SIZE[size] * pointerScale);
    }

    static Bitmap[][] bitmaps(Context context, MouseEffects.Pack pack) {
        Bitmap[][] bitmaps = new Bitmap[pack.sequences.size()][];
        for (int i = 0; i < bitmaps.length; i++) {
            MouseEffects.Sequence sequence = pack.sequences.get(i);
            bitmaps[i] = new Bitmap[sequence.count];
            for (int k = 0; k < sequence.count; k++) {
                bitmaps[i][k] = BitmapFactory.decodeFile(new File(folder(context), sequence.file(k)).getPath());
                if (bitmaps[i][k] == null) return null;
            }
        }
        return bitmaps;
    }

    /** For a running game; null without a pack or with everything turned off. */
    public static OwnEffects load(Context context, float pointerScale) {
        MouseEffects.Pack pack = pack(context);
        SharedPreferences preferences = preferences(context);
        if (pack == null || !preferences.getBoolean(TRAIL, true) && !preferences.getBoolean(CLICKS, true)) return null;
        Bitmap[][] bitmaps = bitmaps(context, pack);
        if (bitmaps == null) return null;
        Drawable[][] pictures = new Drawable[bitmaps.length][];
        for (int i = 0; i < bitmaps.length; i++) {
            pictures[i] = new Drawable[bitmaps[i].length];
            for (int k = 0; k < bitmaps[i].length; k++) {
                Bitmap bitmap = bitmaps[i][k];
                int width = bitmap.getWidth(), height = bitmap.getHeight();
                int[] argb = new int[width * height];
                bitmap.getPixels(argb, 0, width, 0, 0, width, height);
                pictures[i][k] = new Drawable(0, width, height, null);
                pictures[i][k].getData().asIntBuffer().put(argb);
                bitmap.recycle();
            }
        }
        return new OwnEffects(movement(context, pack, pointerScale), pictures);
    }

    public interface Painter {
        void paint(Drawable picture, float x, float y, float width, float height);
    }

    public void move(float x, float y, boolean arrow, long now) {
        effects.move(x, y, arrow, now);
    }

    public void click(int button, float x, float y, long now) {
        effects.click(button, x, y, now);
    }

    public void clear() {
        effects.clear();
    }

    public boolean paint(long now, Painter painter) {
        float scale = effects.getScale();
        return effects.paint(now, (sequence, frame, x, y) -> {
            Drawable picture = pictures[sequence][frame];
            painter.paint(picture, x - picture.width * scale / 2, y - picture.height * scale / 2, picture.width * scale, picture.height * scale);
        });
    }
}
