package com.winlator.deck;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.View;

import com.winlator.R;

/** The controller of the empty library and the side menu: its lights breathe, a bright band runs over them, and three guests make trouble around it. */
public class LivingPadView extends View {
    private static final int FRAME_MS = 33, SPARKS = 18;
    /** Middle and radius of the light rings on both sticks, as parts of the picture. */
    private static final float[][] STICKS = {{0.3455f, 0.514f, 0.067f}, {0.6545f, 0.514f, 0.067f}};
    private final Bitmap body, lights;
    private final Paint picture = new Paint(Paint.FILTER_BITMAP_FLAG), light = new Paint(Paint.FILTER_BITMAP_FLAG), band = new Paint(), halo = new Paint(), ring = new Paint(Paint.ANTI_ALIAS_FLAG), spark = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final LinearGradient sweep = new LinearGradient(0, 0, 1, 0.45f, new int[]{0x00000000, 0xff000000, 0x00000000}, null, Shader.TileMode.CLAMP);
    private final RadialGradient glow = new RadialGradient(0, 0, 1, new int[]{0xccffffff, 0x55ffffff, 0x00ffffff}, new float[]{0, 0.4f, 1}, Shader.TileMode.CLAMP);
    private final Matrix move = new Matrix();
    private final RectF place = new RectF(), circle = new RectF();
    private final float[] hsv = new float[3];
    private final Runnable nextFrame = this::invalidate;
    private final PadScene scene = new PadScene();
    private long sceneStart;

    public LivingPadView(Context context, AttributeSet attributes) {
        super(context, attributes);
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inScaled = false;
        body = BitmapFactory.decodeResource(getResources(), R.drawable.deck_pad_body, options);
        lights = BitmapFactory.decodeResource(getResources(), R.drawable.deck_pad_lights, options);
        band.setShader(sweep);
        band.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
        halo.setShader(glow);
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeCap(Paint.Cap.ROUND);
        spark.setShader(glow);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /** From violet through blue and back. */
    private int colour(float seconds, float saturation) {
        hsv[0] = 246 + 34 * (float)Math.sin(seconds * 0.7f);
        hsv[1] = saturation;
        hsv[2] = 1;
        return Color.HSVToColor(hsv);
    }

    /** The picture of the lights says how white (red) and how coloured (green) each spot is. */
    private static ColorMatrixColorFilter tint(int colour, float power) {
        float r = Color.red(colour) / 255f, g = Color.green(colour) / 255f, b = Color.blue(colour) / 255f;
        return new ColorMatrixColorFilter(new ColorMatrix(new float[]{
            1, r, 0, 0, 0,
            1, g, 0, 0, 0,
            1, b, 0, 0, 0,
            0, 0, 0, power, 0}));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float seconds = (SystemClock.uptimeMillis() % 3600000) / 1000f, density = getResources().getDisplayMetrics().density;
        if (sceneStart == 0) sceneStart = SystemClock.uptimeMillis();
        float time = (SystemClock.uptimeMillis() - sceneStart) % (long)(PadScene.LOOP * 1000) / 1000f, tall = PadScene.ABOVE + PadScene.HIGH + PadScene.BELOW;
        float unit = Math.min(getWidth() / (PadScene.WIDE + PadScene.SIDE * 2), (getHeight() - getPaddingTop() - 8 * density) / tall);
        float width = PadScene.WIDE * unit, height = PadScene.HIGH * unit;
        float middleX = getWidth() * 0.5f, middleY = (getHeight() + getPaddingTop()) * 0.5f + (PadScene.ABOVE - PadScene.BELOW) * 0.5f * unit + (float)Math.sin(seconds * 1.5f) * 4 * density + PadScene.jolt(time) * unit;
        float breath = 0.5f + 0.5f * (float)Math.sin(seconds * 2.3f);
        int colour = colour(seconds, 0.72f);

        halo.setColorFilter(new android.graphics.PorterDuffColorFilter(colour(seconds, 0.85f), PorterDuff.Mode.SRC_IN));
        halo.setAlpha((int)(70 + 50 * breath));
        canvas.save();
        canvas.translate(middleX, middleY);
        canvas.scale(width * 0.62f, height * 0.66f);
        canvas.drawRect(-1, -1, 1, 1, halo);
        canvas.restore();
        drawSparks(canvas, middleX, middleY, width, height, seconds, density, colour);

        canvas.save();
        canvas.rotate((float)Math.sin(seconds * 1.1f) * 1.6f + PadScene.tilt(time), middleX, middleY);
        place.set(middleX - width / 2, middleY - height / 2, middleX + width / 2, middleY + height / 2);
        canvas.save();
        canvas.translate(place.left, place.top);
        canvas.scale(unit, unit);
        scene.drawBehind(canvas, time);
        canvas.restore();
        canvas.drawBitmap(body, null, place, picture);
        light.setColorFilter(tint(colour, 0.95f + 0.35f * breath));
        canvas.drawBitmap(lights, null, place, light);

        // The band: the lights once more at full power, kept only where it passes.
        float at = seconds * 0.55f % 1 * 1.9f - 0.7f;
        int layer = canvas.saveLayer(place, null);
        light.setColorFilter(tint(colour(seconds, 0.25f), 1.6f));
        canvas.drawBitmap(lights, null, place, light);
        canvas.drawBitmap(lights, null, place, light);
        move.setScale(width * 0.45f, width * 0.45f);
        move.postTranslate(place.left + at * width, place.top);
        sweep.setLocalMatrix(move);
        band.setShader(sweep);
        canvas.drawRect(place, band);
        canvas.restoreToCount(layer);

        for (int i = 0; i < STICKS.length; i++) {
            float x = place.left + STICKS[i][0] * width, y = place.top + STICKS[i][1] * height, radius = STICKS[i][2] * width;
            circle.set(x - radius, y - radius, x + radius, y + radius);
            float turn = seconds * 200 * (i == 0 ? 1 : -1);
            for (int k = 0; k < 7; k++) {
                ring.setColor(colour(seconds, 0.15f + 0.08f * k));
                ring.setAlpha(255 - k * 34);
                ring.setStrokeWidth(width * (0.013f - 0.0012f * k));
                float start = turn - (i == 0 ? k : -k) * 14;
                canvas.drawArc(circle, start, 13, false, ring);
                canvas.drawArc(circle, start + 180, 13, false, ring);
            }
        }
        canvas.translate(place.left, place.top);
        canvas.scale(unit, unit);
        scene.drawBefore(canvas, time);
        canvas.restore();

        removeCallbacks(nextFrame);
        if (isShown()) postDelayed(nextFrame, FRAME_MS);
    }

    private void drawSparks(Canvas canvas, float x, float y, float width, float height, float seconds, float density, int colour) {
        spark.setColorFilter(new android.graphics.PorterDuffColorFilter(colour, PorterDuff.Mode.SRC_IN));
        for (int i = 0; i < SPARKS; i++) {
            float life = seconds / (2.4f + i % 4 * 0.6f) + i * 0.618f;
            life -= (float)Math.floor(life);
            double way = i * 2.399 + seconds * 0.15;
            float far = 0.40f + 0.30f * life, size = (1.4f + i % 3 * 0.8f) * density;
            canvas.save();
            canvas.translate(x + (float)Math.cos(way) * far * width, y + (float)Math.sin(way) * far * height - life * 8 * density);
            canvas.scale(size, size);
            spark.setAlpha((int)(255 * Math.min(1, life * 5) * (1 - life)));
            canvas.drawCircle(0, 0, 1, spark);
            canvas.restore();
        }
    }

    @Override
    public void onVisibilityAggregated(boolean visible) {
        super.onVisibilityAggregated(visible);
        // The scene is told from its beginning each time.
        sceneStart = 0;
        if (visible) invalidate();
        else removeCallbacks(nextFrame);
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        removeCallbacks(nextFrame);
    }
}
