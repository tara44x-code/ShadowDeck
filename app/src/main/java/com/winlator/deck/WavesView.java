package com.winlator.deck;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.View;

import androidx.preference.PreferenceManager;

/** Slow violet waves behind the whole app. The waves are painted once; moving them costs next to nothing. */
public class WavesView extends View {
    private static final String PREFERENCE = "background_still";
    private static final int FRAME_MS = 33, SPARKS = 22;
    private static final float SCALE = 0.4f;
    private final Paint ground = new Paint(), picture = new Paint(Paint.FILTER_BITMAP_FLAG), spark = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF place = new RectF();
    private final Runnable nextFrame = this::invalidate;
    private volatile Bitmap[] waves;
    private int job;
    private long readyAt;
    private boolean still, dim;

    public WavesView(Context context, AttributeSet attributes) {
        super(context, attributes);
        still = isStill(context);
        spark.setShader(new RadialGradient(0, 0, 1, new int[]{0xffd9c8ff, 0x668a5cff, 0x00000000}, new float[]{0, 0.35f, 1}, Shader.TileMode.CLAMP));
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    public static boolean isStill(Context context) {
        return PreferenceManager.getDefaultSharedPreferences(context).getBoolean(PREFERENCE, false);
    }

    public void setStill(boolean still) {
        PreferenceManager.getDefaultSharedPreferences(getContext()).edit().putBoolean(PREFERENCE, still).apply();
        this.still = still;
        invalidate();
    }

    /** Quieter behind pages that are mostly text. */
    public void setDim(boolean dim) {
        this.dim = dim;
        invalidate();
    }

    @Override
    protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        if (width == 0 || height == 0) return;
        ground.setShader(new LinearGradient(0, 0, width * 0.35f, height, new int[]{0xff080420, 0xff030210, 0xff05031a}, null, Shader.TileMode.CLAMP));
        final int mine = ++job, wide = Math.max(8, (int)(Math.max(width, height * 0.6f) * WavePainter.WIDE * SCALE)), screen = (int)(height * SCALE), tall = Math.max(8, (int)(screen * WavePainter.TALL));
        Thread thread = new Thread(() -> {
            Bitmap[] painted = new Bitmap[WavePainter.WAVES.length];
            for (int i = 0; i < painted.length; i++) {
                if (mine != job) return;
                painted[i] = Bitmap.createBitmap(WavePainter.paint(i, wide, tall, screen), wide, tall, Bitmap.Config.ARGB_8888);
            }
            post(() -> {
                if (mine != job) return;
                if (waves == null) readyAt = SystemClock.uptimeMillis();
                waves = painted;
                invalidate();
            });
        }, "WavePainter");
        thread.setPriority(Thread.MIN_PRIORITY + 1);
        thread.start();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int width = getWidth(), height = getHeight();
        canvas.drawRect(0, 0, width, height, ground);
        Bitmap[] waves = this.waves;
        if (waves == null) return;
        long now = SystemClock.uptimeMillis();
        float shown = Math.min(1, (now - readyAt) / 500f), seconds = still ? 7 : (now % 3600000) / 1000f;
        float strength = shown * (dim ? 0.45f : 1);
        picture.setAlpha((int)(255 * strength));
        for (int i = 0; i < waves.length; i++) {
            float wide = waves[i].getWidth() / SCALE, tall = height * WavePainter.TALL;
            float left = (WavePainter.slide(i, seconds) - 1) * wide;
            float top = (WavePainter.WAVES[i][0] + WavePainter.lift(i, seconds)) * height - tall * WavePainter.CREST;
            for (; left < width; left += wide) {
                if (left + wide <= 0) continue;
                // Half a pixel of overlap hides the joint.
                place.set(left, top, left + wide + 0.5f, top + tall);
                canvas.drawBitmap(waves[i], null, place, picture);
            }
        }
        drawSparks(canvas, width, height, seconds, strength);

        removeCallbacks(nextFrame);
        if (!still || shown < 1) postDelayed(nextFrame, FRAME_MS);
    }

    /** A few lights that rise from the waves and go out. */
    private void drawSparks(Canvas canvas, int width, int height, float seconds, float strength) {
        float density = getResources().getDisplayMetrics().density;
        for (int i = 0; i < SPARKS; i++) {
            float life = seconds / (11 + i % 5 * 2) + i * 0.618f;
            int round = (int)life;
            life -= round;
            float x = ((i * 0.381f + round * 0.247f) % 1) * width + (float)Math.sin(life * 5 + i) * 12 * density;
            float y = height * (0.98f - life * (0.25f + 0.05f * (i % 6)));
            float bright = Math.min(1, life * 6) * (1 - life) * (0.6f + 0.4f * (float)Math.sin(seconds * 2.2f + i));
            spark.setAlpha((int)(200 * bright * strength));
            canvas.save();
            canvas.translate(x, y);
            float size = (1.6f + i % 3) * density;
            canvas.scale(size, size);
            canvas.drawCircle(0, 0, 1, spark);
            canvas.restore();
        }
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
        job++;
        removeCallbacks(nextFrame);
    }
}
