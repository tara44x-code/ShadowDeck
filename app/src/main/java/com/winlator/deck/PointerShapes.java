package com.winlator.deck;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import androidx.preference.PreferenceManager;

import com.winlator.R;
import com.winlator.xserver.Cursor;
import com.winlator.xserver.Drawable;

import java.nio.ByteBuffer;
import java.util.List;

/**
 * Sharp PC style pointers. Wine hands over its standard pointers as 20x20 black and white pictures; they are
 * recognised by their outline and drawn from deck_cursors.png or the user's own files instead. A pointer the game brought itself stays as it is.
 */
public class PointerShapes {
    public static final int WHITE = 0, BLACK = 1, NEON = 2, OLD = 3, OWN = 4;
    private static final String PREFERENCE = "pointer_style";
    static final int SOURCE = 20;
    /** Milliseconds. Every step draws the screen once more, so pointers stay below 20 per second. */
    static final int MINIMUM_DELAY = 50;
    /** Side of one picture, in pixels of the Windows desktop. */
    public static final int SIZE = 26;
    public static final int COUNT = 14;

    /** Outlines of the standard pointers, one bit per pixel, in the order of tools/cursors/make.py. */
    static final int[][] OUTLINES = {
        {0x1, 0x3, 0x7, 0xf, 0x1f, 0x3f, 0x7f, 0xff, 0x1ff, 0x3ff, 0x7ff, 0xfff, 0xfff, 0xff, 0x1ef, 0x1e7, 0x3c3, 0x3c0, 0x180, 0x0},
        {0xc0, 0x1e0, 0x1e0, 0x1e0, 0x7e0, 0x3fe0, 0xffe0, 0x1fff8, 0x3fffc, 0x3fffc, 0x3fffc, 0x3fff8, 0x3fff8, 0x3fff0, 0x1fff0, 0x1ffe0, 0x1ffe0, 0xffc0, 0xffc0, 0xffc0},
        {0xf9f0, 0xfff0, 0xfff0, 0xfff0, 0xf00, 0xf00, 0xf00, 0xf00, 0xf00, 0xf00, 0xf00, 0xf00, 0xf00, 0xf00, 0xf00, 0xf00, 0xfff0, 0xfff0, 0xfff0, 0xf9f0},
        {0x1fff0, 0x1fff0, 0x1fff0, 0xffe0, 0xffe0, 0xffe0, 0xffe0, 0x7fc0, 0x3f80, 0x1f00, 0x1f00, 0x3f80, 0x7fc0, 0xffe0, 0xffe0, 0xffe0, 0xffe0, 0x1fff0, 0x1fff0, 0x1fff0},
        {0x1, 0x3, 0x7, 0xf, 0x1f, 0x3f, 0x7f, 0xff, 0xff9ff, 0xffbff, 0x7f7ff, 0x7ffff, 0x3efff, 0x1c0ff, 0x1c1ef, 0x3e1e7, 0x7f3c3, 0x7f3c0, 0xff980, 0xff800},
        {0x0, 0x0, 0x0, 0x2040, 0x6060, 0xe070, 0x1e078, 0x3fffc, 0x7fffe, 0xfffff, 0x7fffe, 0x3fffc, 0x1e078, 0xe070, 0x6060, 0x2040, 0x0, 0x0, 0x0, 0x0},
        {0x400, 0xe00, 0x1f00, 0x3f80, 0x7fc0, 0xffe0, 0x1fff0, 0x1f00, 0x1f00, 0x1f00, 0x1f00, 0x1f00, 0x1f00, 0x1fff0, 0xffe0, 0x7fc0, 0x3f80, 0x1f00, 0xe00, 0x400},
        {0x0, 0x0, 0xffc, 0x7fc, 0x3fc, 0x1fc, 0x1fc, 0x3fc, 0x207fc, 0x30f9c, 0x39f0c, 0x3fe04, 0x3fc00, 0x3f800, 0x3f800, 0x3fc00, 0x3fe00, 0x3ff00, 0x0, 0x0},
        {0x0, 0x0, 0x3ff00, 0x3fe00, 0x3fc00, 0x3f800, 0x3f800, 0x3fc00, 0x3fe04, 0x39f0c, 0x30f9c, 0x207fc, 0x3fc, 0x1fc, 0x1fc, 0x3fc, 0x7fc, 0xffc, 0x0, 0x0},
        {0x600, 0xf00, 0x1f80, 0x3fc0, 0x3fc0, 0xf00, 0x18f18, 0x38f1c, 0x7fffe, 0xfffff, 0xfffff, 0x7fffe, 0x38f1c, 0x18f18, 0xf00, 0x3fc0, 0x3fc0, 0x1f80, 0xf00, 0x600},
        {0xf00, 0xf00, 0xf00, 0xf00, 0xf00, 0xf00, 0xf00, 0xf00, 0xfffff, 0xfffff, 0xfffff, 0xfffff, 0xf00, 0xf00, 0xf00, 0xf00, 0xf00, 0xf00, 0xf00, 0xf00},
        {0x3fc0, 0xfff0, 0x1f0f8, 0x3c03c, 0x7803e, 0x7007e, 0xe00e7, 0xe01c7, 0xc0383, 0xc0703, 0xc0e03, 0xc1c03, 0xe3807, 0xe7007, 0x7e00e, 0x7c01e, 0x3c03c, 0x1f0f8, 0xfff0, 0x3fc0},
        {0xf80, 0x1fc0, 0x3fe0, 0x7ff0, 0x78f0, 0x78f0, 0x78f0, 0x7c60, 0x3e00, 0x1f00, 0xf00, 0xf00, 0xf00, 0xf00, 0x3fc0, 0x3fc0, 0x1f80, 0xf00, 0x600, 0x0},
        {0xfffff, 0xfffff, 0xfffff, 0xfffff, 0xf0f0f, 0xf0f0f, 0xf000f, 0xf000f, 0xfc03f, 0xfc03f, 0xfc03f, 0xfc03f, 0xf000f, 0xf000f, 0xf0f0f, 0xf0f0f, 0xfffff, 0xfffff, 0xfffff, 0xfffff}
    };
    /** Where Wine puts their hot spot. */
    static final int[][] SPOTS = {{0, 0}, {6, 0}, {10, 10}, {10, 10}, {0, 0}, {10, 10}, {10, 10}, {10, 10}, {10, 10}, {10, 10}, {10, 10}, {10, 10}, {8, 8}, {10, 10}};
    private final Drawable[] pictures = new Drawable[COUNT];
    private Bitmap sheet;
    private final Own[] own = new Own[COUNT];

    /** A pointer the user brought. It is as big as Windows would draw it: 32 pixels high. */
    public static class Own {
        public final Drawable[] frames;
        public final float width, height, spotX, spotY;
        private final int[] ends;

        Own(List<PointerFiles.Picture> pictures) {
            PointerFiles.Picture first = pictures.get(0);
            float scale = 32f / first.height;
            width = first.width * scale;
            height = 32;
            spotX = first.hotX * scale;
            spotY = first.hotY * scale;
            frames = new Drawable[pictures.size()];
            ends = new int[frames.length];
            int end = 0;
            for (int i = 0; i < frames.length; i++) {
                PointerFiles.Picture picture = pictures.get(i);
                frames[i] = new Drawable(0, picture.width, picture.height, null);
                // Blue first in memory, like every picture of the X server.
                frames[i].getData().asIntBuffer().put(picture.argb);
                ends[i] = end += Math.max(MINIMUM_DELAY, picture.delay);
            }
        }

        public Drawable frame(long time) {
            if (frames.length == 1) return frames[0];
            int now = (int)(time % ends[ends.length - 1]), i = 0;
            while (ends[i] <= now) i++;
            return frames[i];
        }

        public int untilNext(long time) {
            int now = (int)(time % ends[ends.length - 1]), i = 0;
            while (ends[i] <= now) i++;
            return ends[i] - now;
        }
    }

    private PointerShapes(Bitmap sheet) {
        this.sheet = sheet;
    }

    public static int getStyle(Context context) {
        int style = PreferenceManager.getDefaultSharedPreferences(context).getInt(PREFERENCE, WHITE);
        return style < WHITE || style > OWN ? WHITE : style;
    }

    public static void setStyle(Context context, int style) {
        PreferenceManager.getDefaultSharedPreferences(context).edit().putInt(PREFERENCE, style).apply();
    }

    /** Null keeps the original pointers. */
    public static PointerShapes load(Context context) {
        if (getStyle(context) == OLD) return null;
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inScaled = false;
        // The shader blends plain colours itself.
        options.inPremultiplied = false;
        Bitmap sheet = BitmapFactory.decodeResource(context.getResources(), R.drawable.deck_cursors, options);
        if (sheet == null) return null;
        PointerShapes shapes = new PointerShapes(sheet);
        if (getStyle(context) == OWN) for (int i = 0; i < COUNT; i++) {
            List<PointerFiles.Picture> pictures = OwnPointers.load(context, i);
            if (pictures != null) shapes.own[i] = new Own(pictures);
        }
        return shapes;
    }

    /** White keeps the colour chosen in the settings. */
    public static int color(int style, int chosen) {
        return style == BLACK ? 0x000000 : style == NEON ? 0x4cff5e : chosen;
    }

    /** Hot spot inside the picture. */
    public static float spotX(int shape) {
        return shape == 0 || shape == 4 || shape == 12 ? 1.6f : shape == 1 ? 9 : 13;
    }

    public static float spotY(int shape) {
        return shape == 0 || shape == 4 || shape == 12 ? 2.6f : shape == 1 ? 2.4f : 13;
    }

    /** Called while drawing. The outline is looked at once per pointer. */
    public int shapeOf(Cursor cursor) {
        if (cursor.shape == Cursor.SHAPE_UNSEEN) {
            Drawable image = cursor.cursorImage;
            ByteBuffer data = image.getData();
            cursor.shape = Cursor.SHAPE_OWN;
            if (image.width == SOURCE && image.height == SOURCE && data != null && data.capacity() >= SOURCE * SOURCE * 4) {
                int[] rows = new int[SOURCE];
                for (int y = 0; y < SOURCE; y++) for (int x = 0; x < SOURCE; x++) if (data.get((y * SOURCE + x) * 4 + 3) != 0) rows[y] |= 1 << x;
                cursor.shape = recognise(rows, cursor.hotSpotX, cursor.hotSpotY);
            }
        }
        return cursor.shape;
    }

    /** The standard pointer with this outline, or -1. The edge may differ a little: it was soft before Wine cut it out. */
    static int recognise(int[] rows, int spotX, int spotY) {
        int best = -1;
        float likeness = 0.74f;
        for (int i = 0; i < OUTLINES.length; i++) {
            if (SPOTS[i][0] != spotX || SPOTS[i][1] != spotY) continue;
            int both = 0, any = 0;
            for (int y = 0; y < SOURCE; y++) {
                both += Integer.bitCount(rows[y] & OUTLINES[i][y]);
                any += Integer.bitCount(rows[y] | OUTLINES[i][y]);
            }
            float like = any > 0 ? (float)both / any : 0;
            if (like > likeness) {
                likeness = like;
                best = i;
            }
        }
        return best;
    }

    /** Null where the built-in picture is to be used. */
    public Own own(int shape) {
        return own[shape];
    }

    public Drawable picture(int shape) {
        if (pictures[shape] == null) {
            int side = sheet.getHeight();
            int[] pixels = new int[side * side];
            sheet.getPixels(pixels, 0, side, shape * side, 0, side, side);
            Bitmap picture = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888);
            picture.setPremultiplied(false);
            picture.setPixels(pixels, 0, side, 0, 0, side, side);
            pictures[shape] = Drawable.fromBitmap(picture);
        }
        return pictures[shape];
    }
}
