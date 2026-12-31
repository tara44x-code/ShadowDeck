package com.winlator.deck;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.winlator.R;
import com.winlator.winhandler.OnGetProcessInfoListener;
import com.winlator.winhandler.ProcessInfo;
import com.winlator.winhandler.WinHandler;

import java.util.ArrayList;
import java.util.Locale;
import java.util.Map;

/** The programs that run now, without Windows' own ones. One touch ends one of them, also when it no longer answers. */
class StuckDialog extends DeckDialog {
    private static final int PATIENCE = 4000;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final WinHandler winHandler;
    /** Program name to window title. */
    private final Map<String, String> titles;
    private final Runnable restart;
    private final OnGetProcessInfoListener former;
    private ArrayList<ProcessInfo> incoming = new ArrayList<>();
    private boolean answered;

    static boolean isSystem(String name) {
        return name.toLowerCase(Locale.ENGLISH).matches("(winhandler|desk|sdsync|explorer|services|svchost|plugplay|rpcss|winedevice|wineboot|conhost|start|tabtip|winemenubuilder|winedbg|system)(\\.exe)?|");
    }

    StuckDialog(Context context, WinHandler winHandler, Map<String, String> titles, Runnable restart) {
        super(context, context.getString(R.string.deck_desk_stuck_title));
        this.winHandler = winHandler;
        this.titles = titles;
        this.restart = restart;
        note(R.string.deck_desk_stuck_wait);
        former = winHandler.getOnGetProcessInfoListener();
        winHandler.setOnGetProcessInfoListener((index, count, info) -> handler.post(() -> receive(index, count, info)));
        setOnDismissListener((dialog) -> {
            handler.removeCallbacksAndMessages(null);
            winHandler.setOnGetProcessInfoListener(former);
        });
        ask();
    }

    private void ask() {
        answered = false;
        winHandler.listProcesses();
        handler.postDelayed(() -> {
            if (answered) return;
            body.removeAllViews();
            note(R.string.deck_desk_stuck_silent);
            body.addView(DeckUi.button(context, context.getString(R.string.deck_desk_restart), true, () -> {
                dismiss();
                restart.run();
            }), DeckUi.fill(context, 14));
        }, PATIENCE);
    }

    private void note(int textResId) {
        body.addView(DeckUi.text(context, context.getString(textResId), 15, DeckUi.TEXT_DIM, false), DeckUi.fill(context, 8));
    }

    private void receive(int index, int count, ProcessInfo info) {
        if (index == 0) incoming = new ArrayList<>();
        if (info != null) incoming.add(info);
        if (index < count - 1) return;
        answered = true;
        body.removeAllViews();
        boolean any = false;
        for (ProcessInfo process : incoming) {
            if (isSystem(process.name)) continue;
            row(process);
            any = true;
        }
        if (!any) note(R.string.deck_desk_stuck_none);
    }

    private void row(ProcessInfo process) {
        LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        String title = titles.get(process.name.toLowerCase(Locale.ENGLISH));
        LinearLayout texts = DeckUi.column(context);
        TextView name = DeckUi.text(context, title != null ? title : process.name, 16, DeckUi.TEXT, true);
        name.setMaxLines(1);
        texts.addView(name);
        texts.addView(DeckUi.text(context, "\u2066"+process.name+"\u2069 · \u2066"+process.getFormattedMemoryUsage()+"\u2069", 13, DeckUi.TEXT_DIM, false));
        View end = DeckUi.button(context, context.getString(R.string.deck_desk_end), false, () -> {
            winHandler.killProcess(null, process.pid);
            handler.postDelayed(this::ask, 900);
        });
        LinearLayout.LayoutParams params = DeckUi.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        params.leftMargin = params.rightMargin = DeckUi.dp(context, 8);
        boolean arabic = DeckUi.isArabic(context);
        if (arabic) row.addView(end);
        row.addView(texts, params);
        if (!arabic) row.addView(end);
        body.addView(row, DeckUi.fill(context, 8));
    }
}
