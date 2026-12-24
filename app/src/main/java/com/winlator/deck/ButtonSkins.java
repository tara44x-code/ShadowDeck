package com.winlator.deck;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.View;
import android.widget.LinearLayout;

import androidx.preference.PreferenceManager;

import com.winlator.R;

import java.util.HashMap;
import java.util.HashSet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Chosen look of the on-screen buttons, and the painted pictures behind it. */
public class ButtonSkins {
    private static final String PREFERENCE = "button_skin";
    /** Every button follows the general choice unless it has its own. */
    public static final int SAME_AS_ALL = -1;
    private static final String MOTION = "button_skin_motion";
    /** One loop takes 1.6 seconds. 15 pictures a second look alive and cost a game next to nothing. */
    private static final int FRAMES = 24, FRAME_MS = 66;
    private final HashMap<String, Bitmap> pictures = new HashMap<>();
    private final HashMap<String, Bitmap[]> loops = new HashMap<>();
    private final HashSet<String> pending = new HashSet<>();
    private static final ExecutorService painter = Executors.newFixedThreadPool(3, (task) -> {
        Thread thread = new Thread(task, "ButtonPainter");
        thread.setPriority(Thread.MIN_PRIORITY + 1);
        return thread;
    });
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final RectF place = new RectF();
    private final View view;
    private final Runnable nextFrame;
    private boolean motion, moved;

    public ButtonSkins(View view) {
        this.view = view;
        nextFrame = view::invalidate;
        readMotion();
    }

    /** Called again whenever the choice may have changed. */
    public void readMotion() {
        motion = isMoving(view.getContext());
    }

    public static boolean isMoving(Context context) {
        return PreferenceManager.getDefaultSharedPreferences(context).getBoolean(MOTION, true);
    }

    static View motionChips(Context context, Runnable onChange) {
        return DeckUi.chips(context, GyroSection.strings(context, R.string.deck_skin_moving, R.string.deck_skin_still), isMoving(context) ? 0 : 1, (index) -> {
            PreferenceManager.getDefaultSharedPreferences(context).edit().putBoolean(MOTION, index == 0).apply();
            onChange.run();
        });
    }

    /** At the end of the view's onDraw: comes back for the next picture only while something on it moves. */
    public void finishDrawing() {
        view.removeCallbacks(nextFrame);
        if (moved) view.postDelayed(nextFrame, FRAME_MS);
        moved = false;
    }

    public static int getChoice(Context context) {
        return clamp(PreferenceManager.getDefaultSharedPreferences(context).getInt(PREFERENCE, SkinPainter.CLASSIC));
    }

    public static void setChoice(Context context, int skin) {
        SharedPreferences.Editor editor = PreferenceManager.getDefaultSharedPreferences(context).edit();
        editor.putInt(PREFERENCE, clamp(skin)).apply();
    }

    public static int clamp(int skin) {
        return skin < SkinPainter.CLASSIC || skin > SkinPainter.SHADOW ? SkinPainter.CLASSIC : skin;
    }

    public static String[] names(Context context) {
        return GyroSection.strings(context, R.string.deck_skin_classic, R.string.deck_skin_fire, R.string.deck_skin_ice, R.string.deck_skin_fire_ice, R.string.deck_skin_shadow);
    }

    /** Text and symbols sit on dark glass, so they stay readable at any overlay strength. */
    public static float strength(float opacity) {
        return Math.max(0, Math.min(1, 0.5f + 0.5f * opacity)) * Math.min(1, opacity * 5);
    }

    /** False until the picture is ready; painting happens in the background and redraws the view. */
    public boolean draw(Canvas canvas, int skin, int shape, float centreX, float centreY, int width, int height, boolean pressed, int seed, float strength) {
        if (width < 4 || height < 4) return false;
        Bitmap picture = get(skin, shape, width, height, pressed, seed);
        // The first press may come before its picture: the calm one is better than nothing.
        if (picture == null && pressed) picture = get(skin, shape, width, height, false, seed);
        if (picture == null) return false;
        paint.setAlpha(Math.round(strength * 255));
        float left = centreX - picture.getWidth() * 0.5f, top = centreY - picture.getHeight() * 0.5f;
        canvas.drawBitmap(picture, left, top, paint);
        if (motion) {
            moved = true;
            Bitmap[] loop = getLoop(skin, shape, width, height, seed);
            if (loop != null) {
                // Neighbours burn out of step.
                Bitmap frame = loop[(int)((SystemClock.uptimeMillis() / FRAME_MS + seed * 7 + (int)centreX) % FRAMES)];
                place.set(left, top, left + frame.getWidth() * 2, top + frame.getHeight() * 2);
                canvas.drawBitmap(frame, null, place, paint);
            }
        }
        return true;
    }

    private Bitmap get(int skin, int shape, int width, int height, boolean pressed, int seed) {
        final boolean base = motion;
        String key = skin+"/"+shape+"/"+width+"x"+height+"/"+pressed+"/"+seed+"/"+base;
        synchronized (pictures) {
            Bitmap picture = pictures.get(key);
            if (picture != null || !pending.add(key)) return picture;
            // Resizing in the editor leaves many sizes behind.
            if (pictures.size() > 160) pictures.clear();
        }
        painter.execute(() -> {
            SkinPainter job = new SkinPainter(skin, shape, width, height, pressed, seed);
            Bitmap picture = Bitmap.createBitmap(base ? job.paintBase() : job.paint(), job.width, job.height, Bitmap.Config.ARGB_8888);
            synchronized (pictures) {
                pictures.put(key, picture);
                pending.remove(key);
            }
            view.postInvalidate();
        });
        return null;
    }

    private Bitmap[] getLoop(int skin, int shape, int width, int height, int seed) {
        String key = skin+"/"+shape+"/"+width+"x"+height+"/"+seed;
        synchronized (pictures) {
            Bitmap[] loop = loops.get(key);
            if (loop != null || !pending.add(key)) return loop;
            if (loops.size() > 48) loops.clear();
        }
        painter.execute(() -> {
            SkinPainter job = new SkinPainter(skin, shape, width, height, false, seed);
            Bitmap[] loop = new Bitmap[FRAMES];
            for (int i = 0; i < FRAMES; i++) loop[i] = Bitmap.createBitmap(job.paintFrame(i, FRAMES), SkinPainter.frameSize(job.width), SkinPainter.frameSize(job.height), Bitmap.Config.ARGB_8888);
            synchronized (pictures) {
                loops.put(key, loop);
                pending.remove(key);
            }
            view.postInvalidate();
        });
        return null;
    }

    /** Choice chips with a live sample underneath. */
    public static View chooser(Context context) {
        LinearLayout column = DeckUi.column(context);
        Preview preview = new Preview(context);
        column.addView(DeckUi.text(context, context.getString(R.string.deck_skin), 15, DeckUi.NEON, true), DeckUi.fill(context, 12));
        column.addView(DeckUi.chips(context, names(context), getChoice(context), (index) -> {
            setChoice(context, index);
            preview.show(index);
        }), DeckUi.fill(context, 8));
        column.addView(motionChips(context, () -> preview.show(getChoice(context))), DeckUi.fill(context, 8));
        LinearLayout.LayoutParams params = DeckUi.fill(context, 8);
        params.height = DeckUi.dp(context, 170);
        column.addView(preview, params);
        column.addView(DeckUi.text(context, context.getString(R.string.deck_skin_hint), 13, DeckUi.TEXT_DIM, false), DeckUi.fill(context, 6));
        return column;
    }

    private static class Preview extends View {
        private final ButtonSkins skins = new ButtonSkins(this);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int skin;

        Preview(Context context) {
            super(context);
            skin = getChoice(context);
            text.setTextAlign(Paint.Align.CENTER);
            text.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
            show(skin);
        }

        void show(int skin) {
            this.skin = skin;
            skins.readMotion();
            setVisibility(skin == SkinPainter.CLASSIC ? GONE : VISIBLE);
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (skin == SkinPainter.CLASSIC) return;
            float cell = getWidth() / 5f, y = getHeight() * 0.52f;
            int size = (int)Math.min(cell * 0.62f, getHeight() * 0.56f);
            text.setTextSize(size * 0.36f);
            text.setColor(0xffffffff);
            int[] shapes = {SkinPainter.D_PAD, SkinPainter.STICK, SkinPainter.CIRCLE, SkinPainter.CIRCLE, SkinPainter.PLATE};
            String[] labels = {"", "", "A", "B", "R1"};
            for (int i = 0; i < 5; i++) {
                int side = i < 2 ? (int)Math.min(cell * 0.8f, getHeight() * 0.74f) : size;
                float x = cell * (i + 0.5f);
                skins.draw(canvas, skin, shapes[i], x, y, i == 4 ? Math.round(size * 1.35f) : side, i == 4 ? Math.round(size * 0.68f) : side, i == 3, 1 + i % 3, 1);
                if (i == 1) skins.draw(canvas, skin, SkinPainter.THUMB, x, y, side * 7 / 12, side * 7 / 12, false, 2, 1);
                canvas.drawText(labels[i], x, y - (text.descent() + text.ascent()) * 0.5f, text);
            }
            skins.finishDrawing();
        }
    }
}
