package com.winlator.deck;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

/** Minimal wrapping row. Lines start at the right in Arabic. */
public class FlowLayout extends ViewGroup {
    private final int gap;

    public FlowLayout(Context context, int gap) {
        super(context);
        this.gap = gap;
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        boolean bounded = MeasureSpec.getMode(widthMeasureSpec) != MeasureSpec.UNSPECIFIED;
        int maxWidth = bounded ? MeasureSpec.getSize(widthMeasureSpec) : Integer.MAX_VALUE;
        int childSpec = bounded ? MeasureSpec.makeMeasureSpec(maxWidth, MeasureSpec.AT_MOST) : MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
        int x = 0, y = 0, lineHeight = 0, widest = 0;

        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            child.measure(childSpec, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            if (x > 0 && x + child.getMeasuredWidth() > maxWidth) {
                x = 0;
                y += lineHeight + gap;
                lineHeight = 0;
            }
            x += child.getMeasuredWidth();
            widest = Math.max(widest, x);
            x += gap;
            lineHeight = Math.max(lineHeight, child.getMeasuredHeight());
        }

        int width = MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.EXACTLY ? maxWidth : widest;
        setMeasuredDimension(width, y + lineHeight);
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        boolean fromRight = DeckUi.isArabic(getContext());
        int width = right - left;
        int x = 0, y = 0, lineHeight = 0;

        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            int childWidth = child.getMeasuredWidth();
            if (x > 0 && x + childWidth > width) {
                x = 0;
                y += lineHeight + gap;
                lineHeight = 0;
            }
            int childX = fromRight ? width - x - childWidth : x;
            child.layout(childX, y, childX + childWidth, y + child.getMeasuredHeight());
            x += childWidth + gap;
            lineHeight = Math.max(lineHeight, child.getMeasuredHeight());
        }
    }
}
