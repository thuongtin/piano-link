package com.alittlewin.pianolink.practice;

import java.util.function.LongUnaryOperator;

/**
 * Pedal lessons: was the sustain pedal changed at each new bar? A bar counts when the player
 * presses the pedal down (after lifting it) from just before the bar starts until a quarter
 * note into it, the "legato pedal": new keys first, then up and down again.
 *
 * <p>Only reads the player's own pedal; nothing here sends MIDI. Called on the MIDI thread.
 */
public final class PedalCheck {
    /** A press this much score time before the bar still counts (the player is a little early). */
    public static final long EARLY_US = 150_000;

    private final long[] barUs;
    private final long[] windowEndUs;
    private final boolean[] ok;
    private boolean down;
    private long reachedUs = -1;

    /** @param quarterAt length of a quarter note around a score position */
    public PedalCheck(long[] measureUs, long durationUs, LongUnaryOperator quarterAt) {
        barUs = measureUs.clone();
        windowEndUs = new long[barUs.length];
        for (int m = 0; m < barUs.length; m++) {
            long end = m + 1 < barUs.length ? barUs[m + 1] : durationUs;
            long quarter = Math.max(1, quarterAt.applyAsLong(barUs[m]));
            windowEndUs[m] = barUs[m] + Math.max(1, Math.min(quarter, (end - barUs[m]) / 2));
        }
        ok = new boolean[barUs.length];
    }

    /** The pedal moved; [positionUs] the score position it was felt at. */
    public synchronized void pedal(boolean pressed, long positionUs) {
        boolean press = pressed && !down;
        down = pressed;
        if (!press) return;
        reach(positionUs);
        for (int m = 0; m < barUs.length; m++) {
            if (positionUs >= barUs[m] - EARLY_US && positionUs <= windowEndUs[m]) { ok[m] = true; return; }
        }
    }

    /** The run got as far as [positionUs]: the bars started by then are counted. */
    public synchronized void reach(long positionUs) { reachedUs = Math.max(reachedUs, positionUs); }

    /** {bars with the pedal changed in time, bars reached}. */
    public synchronized int[] counts() {
        int bars = 0, good = 0;
        for (int m = 0; m < barUs.length; m++) {
            if (barUs[m] > reachedUs) break;
            bars++;
            if (ok[m]) good++;
        }
        return new int[]{good, bars};
    }

    /** A new run: forgets the bars, keeps whether the pedal is down now. */
    public synchronized void reset() {
        java.util.Arrays.fill(ok, false);
        reachedUs = -1;
    }
}
