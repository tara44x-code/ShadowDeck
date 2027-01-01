package com.winlator.deck;

/**
 * Where on the time line frames belong. The game hands over a real frame; the generated one before it is shown as soon
 * as it is ready, and the real one half the distance between two real frames later. Everything in nanoseconds.
 */
public class FramePacer {
    private static final long LONGEST_WAIT = 50000000L, PAUSE = 250000000L, LEAST = 1000000L;
    private long last, spacing;

    /** A real frame has come. Call it for every one, also for those shown without a generated one. */
    public void arrived(long now) {
        long distance = now - last;
        if (last == 0 || distance > PAUSE) spacing = 0;
        else if (spacing == 0) spacing = distance;
        else spacing += (distance - spacing) / 8;
        last = now;
    }

    /** @return when to show the real frame that came at arrival, given when the generated one was shown */
    public long realTime(long arrival, long generatedShown) {
        // A little less than half, and never so late that it runs into the next frame: a late one would hold up all that follow.
        long half = spacing * 95 / 200, time = Math.min(generatedShown + half, arrival + spacing * 90 / 100);
        return Math.min(Math.max(time, generatedShown + LEAST), generatedShown + LONGEST_WAIT);
    }
}
