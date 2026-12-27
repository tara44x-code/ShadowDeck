package com.winlator.deck;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

import com.winlator.R;

/** A field to try the mouse effects with a finger: moving leaves the trail, tapping shows the three clicks in turn. */
class EffectsPad extends View {
    private final MouseEffects.Pack pack;
    private final Bitmap[][] bitmaps;
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG), text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF place = new RectF();
    private final int[] order = {MouseEffects.LEFT, MouseEffects.RIGHT, MouseEffects.MIDDLE};
    private MouseEffects effects;
    private float startX, startY;
    private boolean moved;
    private int taps;

    EffectsPad(Context context) {
        super(context);
        pack = OwnEffects.pack(context);
        bitmaps = pack != null ? OwnEffects.bitmaps(context, pack) : null;
        setBackground(DeckUi.box(context, 0xff0a0720, DeckUi.EDGE, 12, 1));
        setClipToOutline(true);
        setContentDescription(context.getString(R.string.deck_mouse_try));
        text.setColor(DeckUi.TEXT_DIM);
        text.setTextAlign(Paint.Align.CENTER);
        text.setTextSize(DeckUi.dp(context, 14));
        reload();
    }

    boolean isReady() {
        return bitmaps != null;
    }

    void reload() {
        if (pack != null) effects = OwnEffects.movement(getContext(), pack, getResources().getDisplayMetrics().density * 0.8f);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!isReady()) return false;
        long now = SystemClock.uptimeMillis();
        float x = event.getX(), y = event.getY(), density = getResources().getDisplayMetrics().density;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                startX = x;
                startY = y;
                moved = false;
                effects.move(-10000, -10000, true, now);
                effects.move(x, y, true, now);
                break;
            case MotionEvent.ACTION_MOVE:
                if (!moved && Math.hypot(x - startX, y - startY) > 6 * density) {
                    moved = true;
                    // Going sideways it draws, and the page stays; going up or down the page scrolls as everywhere.
                    if (Math.abs(x - startX) > Math.abs(y - startY)) getParent().requestDisallowInterceptTouchEvent(true);
                }
                for (int i = 0; i < event.getHistorySize(); i++) effects.move(event.getHistoricalX(i), event.getHistoricalY(i), true, now);
                effects.move(x, y, true, now);
                break;
            case MotionEvent.ACTION_UP:
                if (!moved) effects.click(order[taps++ % order.length], x, y, now);
                break;
        }
        invalidate();
        return true;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        canvas.drawText(getContext().getString(R.string.deck_mouse_try), getWidth() / 2f, getHeight() / 2f, text);
        if (!isReady()) return;
        float scale = effects.getScale();
        boolean more = effects.paint(SystemClock.uptimeMillis(), (sequence, frame, x, y) -> {
            Bitmap bitmap = bitmaps[sequence][frame];
            float width = bitmap.getWidth() * scale / 2, height = bitmap.getHeight() * scale / 2;
            place.set(x - width, y - height, x + width, y + height);
            canvas.drawBitmap(bitmap, null, place, paint);
        });
        if (more) postInvalidateDelayed(16);
    }
}
