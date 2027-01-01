package com.winlator.deck;

/**
 * A generated frame and the real one after it leave the game at the same moment. Shown like that nobody would see the
 * first, so each frame is given half of the time between two real ones.
 */
public class FramePacer {
    private static final long LONGEST_WAIT = 50000000L, PAUSE = 500000000L;
    private long last, beforeLast, shown, spacing;

    /** @return when the frame that arrives now is to be shown, all in nanoseconds */
    public long next(long now) {
        long sinceTwo = now - beforeLast;
        if (beforeLast == 0 || sinceTwo > PAUSE) spacing = 0;
        else if (spacing == 0) spacing = sinceTwo / 2;
        else spacing += (sinceTwo / 2 - spacing) / 8;
        beforeLast = last;
        last = now;
        // A little less than measured, otherwise one late frame would hold up all that follow.
        long time = Math.max(now, Math.min(shown + spacing * 95 / 100, now + LONGEST_WAIT));
        return shown = time;
    }
}
