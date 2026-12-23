package com.winlator.deck;

import android.app.Dialog;
import android.content.Context;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import com.winlator.R;

/** Centered neon panel with a title row, a scrolling body and an optional fixed footer. */
public class DeckDialog extends Dialog {
    protected final Context context;
    protected final LinearLayout panel;
    protected final LinearLayout body;
    protected final ScrollView scroll;

    public DeckDialog(Context context, CharSequence title) {
        super(context, R.style.DeckDialog);
        this.context = context;

        FrameLayout root = new FrameLayout(context);
        int margin = DeckUi.dp(context, 16);
        root.setPadding(margin, margin, margin, margin);
        root.setOnClickListener((v) -> cancel());

        panel = DeckUi.column(context);
        panel.setBackground(DeckUi.box(context, DeckUi.SURFACE, 0xff1f7a30, 18, 1.5f));
        panel.setClickable(true);
        int padding = DeckUi.dp(context, 18);
        panel.setPadding(padding, DeckUi.dp(context, 12), padding, padding);

        int maxWidth = DeckUi.dp(context, 720);
        int screenWidth = context.getResources().getDisplayMetrics().widthPixels;
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(Math.min(maxWidth, screenWidth - margin * 2), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
        root.addView(panel, params);

        LinearLayout header = new LinearLayout(context);
        header.setGravity(Gravity.CENTER_VERTICAL);
        android.widget.TextView titleView = DeckUi.text(context, title, 20, DeckUi.TEXT, true);
        titleView.setMaxLines(2);
        android.widget.TextView close = DeckUi.text(context, "✕", 20, DeckUi.TEXT_DIM, false);
        close.setGravity(Gravity.CENTER);
        close.setContentDescription(context.getString(R.string.deck_close));
        close.setFocusable(true);
        close.setBackground(DeckUi.pressable(context, DeckUi.box(context, 0, 0, 12, 0), DeckUi.box(context, 0, DeckUi.NEON, 12, 2), 12));
        close.setOnClickListener((v) -> dismiss());
        int closeSize = DeckUi.dp(context, 48);
        if (DeckUi.isArabic(context)) {
            header.addView(close, new LinearLayout.LayoutParams(closeSize, closeSize));
            header.addView(titleView, DeckUi.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        }
        else {
            header.addView(titleView, DeckUi.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            header.addView(close, new LinearLayout.LayoutParams(closeSize, closeSize));
        }
        panel.addView(header);

        scroll = new ScrollView(context);
        scroll.setFillViewport(false);
        body = DeckUi.column(context);
        scroll.addView(body);
        // Weighted so a tall body shrinks and scrolls instead of pushing the footer off screen.
        panel.addView(scroll, DeckUi.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        setContentView(root);
        Window window = getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(0xcc000000));
            window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        }
    }

    protected void section(int titleResId, int hintResId, View content) {
        android.widget.TextView label = DeckUi.text(context, context.getString(titleResId), 15, DeckUi.NEON, true);
        body.addView(label, DeckUi.fill(context, 20));
        if (hintResId != 0) body.addView(DeckUi.text(context, context.getString(hintResId), 13, DeckUi.TEXT_DIM, false), DeckUi.fill(context, 2));
        body.addView(content, DeckUi.fill(context, 8));
    }

    protected LinearLayout buttonRow(View... buttons) {
        LinearLayout row = new LinearLayout(context);
        for (int i = 0; i < buttons.length; i++) {
            LinearLayout.LayoutParams params = DeckUi.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            // First button sits where reading starts: at the right in Arabic.
            boolean arabic = DeckUi.isArabic(context);
            if (arabic ? i < buttons.length - 1 : i > 0) params.leftMargin = DeckUi.dp(context, 8);
            row.addView(buttons[i], arabic ? 0 : i, params);
        }
        return row;
    }
}
