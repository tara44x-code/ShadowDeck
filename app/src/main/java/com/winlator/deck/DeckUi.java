package com.winlator.deck;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.winlator.core.Callback;

/** ShadowDeck look: black surfaces, neon green edges. */
public abstract class DeckUi {
    public static final int NEON = 0xff4cff5e;
    public static final int BACKGROUND = 0xff070a08;
    public static final int SURFACE = 0xff101713;
    public static final int SURFACE_HIGH = 0xff18211b;
    public static final int EDGE = 0xff2a3d30;
    public static final int TEXT = 0xffeaf6ec;
    public static final int TEXT_DIM = 0xff9db3a3;
    public static final int ON_NEON = 0xff04140a;
    public static final int DANGER = 0xffff6b6b;

    public static int dp(Context context, float value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    public static boolean isArabic(Context context) {
        return context.getResources().getConfiguration().getLocales().get(0).getLanguage().equals("ar");
    }

    /** Legacy layouts are left-to-right only, so text is aligned by hand on ShadowDeck screens. */
    public static int startGravity(Context context) {
        return isArabic(context) ? Gravity.RIGHT : Gravity.LEFT;
    }

    public static GradientDrawable box(Context context, int color, int edge, float radius, float stroke) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(context, radius));
        if (stroke > 0) drawable.setStroke(Math.max(1, dp(context, stroke)), edge);
        return drawable;
    }

    /** A neon tube: soft halo, then the bright line on top. */
    public static Drawable neonFrame(Context context, float radius) {
        GradientDrawable halo = box(context, 0x00000000, 0x334cff5e, radius + 3, 6);
        GradientDrawable mid = box(context, 0x00000000, 0x664cff5e, radius + 1.5f, 3.5f);
        GradientDrawable line = box(context, 0x00000000, NEON, radius, 1.5f);
        LayerDrawable layers = new LayerDrawable(new Drawable[]{halo, mid, line});
        int inset = dp(context, 1);
        layers.setLayerInset(1, inset, inset, inset, inset);
        layers.setLayerInset(2, inset * 2, inset * 2, inset * 2, inset * 2);
        return layers;
    }

    public static Drawable pressable(Context context, Drawable normal, Drawable focused, float radius) {
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_focused}, focused);
        states.addState(new int[]{}, normal);
        return new RippleDrawable(ColorStateList.valueOf(0x334cff5e), states, box(context, 0xffffffff, 0, radius, 0));
    }

    public static TextView text(Context context, CharSequence value, float size, int color, boolean bold) {
        TextView view = new TextView(context);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setGravity(startGravity(context));
        if (bold) view.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        return view;
    }

    public static TextView button(Context context, CharSequence label, boolean primary, Runnable action) {
        TextView view = text(context, label, 15, primary ? ON_NEON : TEXT, true);
        view.setGravity(Gravity.CENTER);
        view.setMaxLines(1);
        view.setEllipsize(TextUtils.TruncateAt.END);
        view.setMinHeight(dp(context, 46));
        view.setPadding(dp(context, 18), dp(context, 8), dp(context, 18), dp(context, 8));
        Drawable normal = box(context, primary ? NEON : SURFACE_HIGH, primary ? NEON : EDGE, 12, 1);
        Drawable focused = box(context, primary ? 0xffb9ffc0 : SURFACE_HIGH, primary ? 0xffffffff : NEON, 12, 2);
        view.setBackground(pressable(context, normal, focused, 12));
        view.setFocusable(true);
        view.setClickable(true);
        if (action != null) view.setOnClickListener((v) -> action.run());
        return view;
    }

    /** Label, minus, value, plus. */
    public static View stepper(Context context, String label, int value, int min, int max, Callback<Integer> onChange) {
        LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        final int[] current = {value};
        TextView name = text(context, label, 14, TEXT, false);
        TextView number = text(context, String.valueOf(value), 16, NEON, true);
        number.setGravity(Gravity.CENTER);
        TextView[] buttons = new TextView[2];
        for (int i = 0; i < 2; i++) {
            final int step = i == 0 ? -1 : 1;
            buttons[i] = button(context, i == 0 ? "−" : "+", false, () -> {
                int next = Math.max(min, Math.min(max, current[0] + step));
                if (next == current[0]) return;
                current[0] = next;
                number.setText(String.valueOf(next));
                onChange.call(next);
            });
            buttons[i].setPadding(0, 0, 0, 0);
            buttons[i].setContentDescription(label+(i == 0 ? " −" : " +"));
        }
        LinearLayout.LayoutParams nameParams = lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        int size = dp(context, 46);
        if (!isArabic(context)) row.addView(name, nameParams);
        row.addView(buttons[0], new LinearLayout.LayoutParams(size, size));
        row.addView(number, new LinearLayout.LayoutParams(size, size));
        row.addView(buttons[1], new LinearLayout.LayoutParams(size, size));
        if (isArabic(context)) row.addView(name, nameParams);
        return row;
    }

    public static LinearLayout column(Context context) {
        LinearLayout layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    public static LinearLayout.LayoutParams lp(int width, int height, float weight) {
        return new LinearLayout.LayoutParams(width, height, weight);
    }

    public static LinearLayout.LayoutParams fill(Context context, int top) {
        LinearLayout.LayoutParams params = lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0);
        params.topMargin = dp(context, top);
        return params;
    }

    /** Row of mutually exclusive choices that wraps to as many lines as it needs. */
    public static View chips(Context context, String[] labels, int selected, Callback<Integer> onSelect) {
        FlowLayout flow = new FlowLayout(context, dp(context, 8));
        flow.setTag(selected);
        for (int i = 0; i < labels.length; i++) {
            final int index = i;
            TextView chip = text(context, labels[i], 14, TEXT, false);
            chip.setGravity(Gravity.CENTER);
            chip.setMinHeight(dp(context, 44));
            chip.setMinWidth(dp(context, 56));
            chip.setPadding(dp(context, 14), dp(context, 6), dp(context, 14), dp(context, 6));
            chip.setFocusable(true);
            chip.setClickable(true);
            chip.setOnClickListener((v) -> {
                selectChip(flow, index);
                onSelect.call(index);
            });
            flow.addView(chip);
        }
        selectChip(flow, selected);
        return flow;
    }

    public static void selectChip(ViewGroup chips, int selected) {
        Context context = chips.getContext();
        for (int i = 0; i < chips.getChildCount(); i++) {
            TextView chip = (TextView)chips.getChildAt(i);
            boolean active = i == selected;
            chip.setTextColor(active ? NEON : TEXT_DIM);
            chip.setSelected(active);
            Drawable normal = box(context, active ? 0xff13301a : SURFACE_HIGH, active ? NEON : EDGE, 11, active ? 1.5f : 1);
            chip.setBackground(pressable(context, normal, box(context, active ? 0xff13301a : SURFACE_HIGH, 0xffffffff, 11, 2), 11));
        }
    }
}
