package com.winlator.deck;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;

import androidx.core.graphics.PathParser;

/** A line drawing on a 24 by 24 grid. */
class LineIcon extends Drawable {
    static final String START = "M4 3 L11 10 L4 12Z M13 11 L21 12 L4 21 L4 15Z";
    static final String INSTALL = "M12 3 V15 M7 10 L12 15 L17 10 M4 20 H20";
    static final String KEYBOARD = "M3 6 H21 V18 H3Z M7 10 H7.1 M11 10 H11.1 M15 10 H15.1 M8 14 H16";
    static final String RIGHT_CLICK = "M7 9 A5 5 0 0 1 17 9 V15 A5 5 0 0 1 7 15Z M12 4 V10 M12 10 H17";
    static final String COPY = "M9 9 H20 V20 H9Z M5 15 H4 V4 H15 V5";
    static final String PASTE = "M6 5 H18 V21 H6Z M9 3 H15 V7 H9Z M9 12 H15 M9 16 H13";
    static final String ZOOM = "M10.5 4 A6.5 6.5 0 1 1 10.4 4Z M15.5 15.5 L21 21 M10.5 8 V13 M8 10.5 H13";
    static final String STUCK = "M12 3 A9 9 0 1 1 11.9 3Z M9 9 L15 15 M15 9 L9 15";
    static final String FILES = "M3 6 H10 L12 8 H21 V19 H3Z";
    static final String TASKS = "M3 12 H7 L10 5 L14 19 L17 12 H21";
    static final String COMMAND = "M3 5 H21 V19 H3Z M7 10 L10 12.5 L7 15 M12.5 15 H16";
    static final String REGISTRY = "M12 3 L20 7.5 V16.5 L12 21 L4 16.5 V7.5Z M4 7.5 L12 12 L20 7.5 M12 12 V21";
    static final String SLIDERS = "M4 7 H13 M17 7 H20 M15 5 V9 M4 12 H7 M11 12 H20 M9 10 V14 M4 17 H14 M18 17 H20 M16 15 V19";
    static final String CARD = "M3 7 H21 V16 H3Z M9 11.5 A2.5 2.5 0 1 1 8.9 11.5 M14 10 H18 M14 13 H18 M6 16 V19 M10 16 V19";
    static final String ARCHIVE = "M4 4 H20 V9 H4Z M5 9 V20 H19 V9 M10 13 H14";
    static final String NOTE = "M6 3 H14 L19 8 V21 H6Z M14 3 V8 H19 M9 13 H16 M9 17 H14";
    private final Path source, path = new Path();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int size;

    LineIcon(Context context, String data, int color, int size) {
        source = PathParser.createPathFromPathData(data);
        paint.setColor(color);
        paint.setStyle(data.equals(START) ? Paint.Style.FILL_AND_STROKE : Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        this.size = DeckUi.dp(context, size);
        paint.setStrokeWidth(this.size / 12f);
        setBounds(0, 0, this.size, this.size);
    }

    @Override
    public int getIntrinsicWidth() {
        return size;
    }

    @Override
    public int getIntrinsicHeight() {
        return size;
    }

    @Override
    public void draw(Canvas canvas) {
        Matrix matrix = new Matrix();
        matrix.setScale(getBounds().width() / 24f, getBounds().height() / 24f);
        matrix.postTranslate(getBounds().left, getBounds().top);
        source.transform(matrix, path);
        canvas.drawPath(path, paint);
    }

    @Override
    public void setAlpha(int alpha) {}

    @Override
    public void setColorFilter(ColorFilter filter) {}

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
