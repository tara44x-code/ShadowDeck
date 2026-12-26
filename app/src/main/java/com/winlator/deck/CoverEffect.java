package com.winlator.deck;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.View;
import android.widget.FrameLayout;

import androidx.preference.PreferenceManager;

import com.winlator.R;

import java.util.ArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/** Living frame around a picture. Lies over its parent and reaches MARGIN dp beyond it on every side. */
public class CoverEffect extends View {
    private static final String PREFERENCE = "cover_effect";
    /** Three seconds per loop. */
    private static final int FRAMES = 60, FRAME_MS = 50;
    public static final int MARGIN = 16;
    private static final int[] LINES = {0xffa566ff, 0xff4cff5e, 0xffffa53a, 0xffcfeaff, 0xffe0b060, 0xff6e6860, 0xffff6a20, 0xff8f90ff, 0xff1f78e8, 0xff9b5cff};
    /** Order of the choices on the page. */
    static final int[] ORDER = {FramePainter.NONE, FramePainter.SHADOW, FramePainter.SMOKE, FramePainter.FIRE, FramePainter.ICE, FramePainter.SAND, FramePainter.STONE, FramePainter.LAVA, FramePainter.LIGHTNING, FramePainter.WATER};
    private static final ArrayList<Loop> loops = new ArrayList<>();
    private static final ExecutorService painter = Executors.newFixedThreadPool(3, (task) -> {
        Thread thread = new Thread(task, "FramePainter");
        thread.setPriority(Thread.MIN_PRIORITY + 1);
        return thread;
    });

    private static class Loop {
        int effect, width, height;
        final Bitmap[] frames = new Bitmap[FRAMES];
        final AtomicInteger next = new AtomicInteger(), done = new AtomicInteger();
        volatile boolean dropped;
    }

    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG), picture = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final RectF place = new RectF();
    private final float radius, density;
    private final Runnable nextFrame = this::invalidate;
    private int effect;
    private long shownAt;

    public CoverEffect(Context context, float radiusDp) {
        super(context);
        density = context.getResources().getDisplayMetrics().density;
        radius = radiusDp * density;
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(2 * density);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    public static int getChoice(Context context) {
        int choice = PreferenceManager.getDefaultSharedPreferences(context).getInt(PREFERENCE, FramePainter.SHADOW);
        return choice < FramePainter.NONE || choice >= FramePainter.COUNT ? FramePainter.SHADOW : choice;
    }

    public static void setChoice(Context context, int effect) {
        PreferenceManager.getDefaultSharedPreferences(context).edit().putInt(PREFERENCE, effect).apply();
    }

    static String[] names(Context context) {
        return GyroSection.strings(context, R.string.deck_effect_none, R.string.deck_effect_shadow, R.string.deck_effect_smoke, R.string.deck_effect_fire, R.string.deck_effect_ice,
            R.string.deck_effect_sand, R.string.deck_effect_stone, R.string.deck_effect_lava, R.string.deck_effect_lightning, R.string.deck_effect_water);
    }

    static int indexOf(int effect) {
        for (int i = 0; i < ORDER.length; i++) if (ORDER[i] == effect) return i;
        return 0;
    }

    /** Fills the parent and sticks out of it; the parent and its parent must not clip their children. */
    static FrameLayout.LayoutParams around(Context context) {
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT);
        int out = -DeckUi.dp(context, MARGIN);
        params.setMargins(out, out, out, out);
        return params;
    }

    public void show(int effect) {
        if (effect != this.effect) {
            this.effect = effect;
            shownAt = 0;
        }
        setVisibility(effect == FramePainter.NONE ? GONE : VISIBLE);
        invalidate();
    }

    /** Frees the pictures, for example before a game needs the memory. */
    public static void release() {
        synchronized (loops) {
            for (Loop loop : loops) loop.dropped = true;
            loops.clear();
        }
    }

    private Loop getLoop(int width, int height) {
        synchronized (loops) {
            for (Loop loop : loops) if (loop.effect == effect && loop.width == width && loop.height == height) return loop;
            // Trying out the choices should not pile up memory.
            while (loops.size() >= 2) loops.remove(0).dropped = true;
            Loop loop = new Loop();
            loop.effect = effect;
            loop.width = width;
            loop.height = height;
            loops.add(loop);
            float half = density * 0.5f;
            int margin = Math.round(MARGIN * half);
            for (int i = 0; i < 3; i++) painter.execute(() -> {
                FramePainter job = new FramePainter(loop.effect, width - margin * 2, height - margin * 2, radius * 0.5f, margin, half);
                int index;
                while (!loop.dropped && (index = loop.next.getAndIncrement()) < FRAMES) {
                    loop.frames[index] = Bitmap.createBitmap(job.paint(index, FRAMES), job.width, job.height, Bitmap.Config.ARGB_8888);
                    if (loop.done.incrementAndGet() == FRAMES) postInvalidate();
                }
            });
            return loop;
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int width = getWidth() / 2, height = getHeight() / 2;
        float margin = MARGIN * density;
        if (effect == FramePainter.NONE || width < margin * 1.5f || height < margin * 1.5f) return;
        line.setColor(LINES[effect]);
        place.set(margin, margin, getWidth() - margin, getHeight() - margin);
        canvas.drawRoundRect(place, radius, radius, line);

        Loop loop = getLoop(width, height);
        removeCallbacks(nextFrame);
        if (loop.done.get() < FRAMES) {
            // Another card of the same size may be the one that is told when it is ready.
            postDelayed(nextFrame, FRAME_MS * 2);
            return;
        }
        long now = SystemClock.uptimeMillis();
        if (shownAt == 0) shownAt = now;
        picture.setAlpha((int)Math.min(255, (now - shownAt) * 255 / 350));
        place.set(0, 0, getWidth(), getHeight());
        canvas.drawBitmap(loop.frames[(int)((now - shownAt) / FRAME_MS % FRAMES)], null, place, picture);
        postDelayed(nextFrame, FRAME_MS);
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility == VISIBLE) invalidate();
        else removeCallbacks(nextFrame);
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        removeCallbacks(nextFrame);
    }
}
