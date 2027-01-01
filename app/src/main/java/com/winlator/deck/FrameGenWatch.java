package com.winlator.deck;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import com.winlator.R;
import com.winlator.container.Shortcut;
import com.winlator.core.AppUtils;
import com.winlator.core.Callback;

/** Tells the player and the log how frame generation goes, and remembers a start that went wrong. */
public class FrameGenWatch implements Runnable {
    private static final int INTERVAL = 2000, LONG_ENOUGH = 60000;
    private final Context context;
    private final Shortcut shortcut;
    private final FrameGenState state;
    private final Callback<String> log;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private long workingSince;
    private int failedFor;
    private boolean told;

    public FrameGenWatch(Context context, Shortcut shortcut, FrameGenState state, Callback<String> log) {
        this.context = context;
        this.shortcut = shortcut;
        this.state = state;
        this.log = log;
        handler.postDelayed(this, INTERVAL);
    }

    @Override
    public void run() {
        int now = state.state();
        if (state.isActive(System.nanoTime())) {
            failedFor = 0;
            if (workingSince == 0) {
                workingSince = SystemClock.elapsedRealtime();
                write("Frame generation 2x works");
            }
            else if (SystemClock.elapsedRealtime() - workingSince > LONG_ENOUGH) FrameGen.endTrial(shortcut);
        }
        // A launcher before the game may fail while the game itself does not, so give it a moment.
        else if (now == FrameGenState.FAILED && !told && ++failedFor >= 3) {
            told = true;
            String reason = state.reason();
            write("Frame generation is off, the game runs without it: "+reason);
            FrameGen.endTrial(shortcut);
            FrameGen.note(shortcut, reason);
            AppUtils.showToast(context, context.getString(R.string.deck_framegen_failed, reason));
        }
        handler.postDelayed(this, INTERVAL);
    }

    private void write(String text) {
        if (log != null) log.call(text);
    }

    /** The player left the game for now: whatever happens to the app from here on is not the game's fault. */
    public void onLeft() {
        FrameGen.endTrial(shortcut);
    }

    public void stop(boolean fault) {
        handler.removeCallbacks(this);
        if (fault && FrameGen.isOnTrial(shortcut) && state.hasBegun()) {
            write("Frame generation: the game ended by an error within its first minute, switched off for next time");
            FrameGen.giveUp(shortcut, context.getString(R.string.deck_framegen_ended_badly));
        }
        else FrameGen.endTrial(shortcut);
    }

    /** One line for the quick menu. */
    public String describe() {
        if (state.isActive(System.nanoTime())) return context.getString(R.string.deck_framegen_works);
        return state.state() == FrameGenState.FAILED ? context.getString(R.string.deck_framegen_failed, state.reason()) : context.getString(R.string.deck_framegen_waits);
    }
}
