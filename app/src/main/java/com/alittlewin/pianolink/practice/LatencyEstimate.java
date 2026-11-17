package com.alittlewin.pianolink.practice;

import java.util.Arrays;

/**
 * Bluetooth delay between a note the app sends and the key the player strikes with it.
 * The app plays a steady click on the piano; the player strikes a key with each click.
 * Once the first beats are skipped (the player is still finding the pulse), the median
 * distance from each click to the key struck with it is what grading should allow for:
 * the way out to the piano plus the way back, plus the player's own habit.
 *
 * <p>Pure arithmetic on nanosecond times; nothing here sends MIDI.
 */
public final class LatencyEstimate {
    /** Largest delay the app accepts; more than this is not a Bluetooth delay. */
    public static final int MAX_MS = 250;
    /** Fewest usable keys for a result. */
    public static final int MIN_SAMPLES = 5;
    /** Keys further than this before or after their click belong to no click. */
    static final long EARLY_NANOS = 200_000_000L, LATE_NANOS = 400_000_000L;
    /** Above this spread the keys were not steady enough to trust the median. */
    public static final int MAX_SPREAD_MS = 70;

    /** [ms] the delay (clamped to 0..MAX_MS), -1 when too few keys; [spreadMs] the median absolute deviation. */
    public static final class Result {
        public final int ms, samples, spreadMs;
        Result(int ms, int samples, int spreadMs) { this.ms = ms; this.samples = samples; this.spreadMs = spreadMs; }
        public boolean usable() { return ms >= 0 && spreadMs <= MAX_SPREAD_MS; }
    }

    private LatencyEstimate() { }

    /**
     * @param beats send time of each click, ascending
     * @param keys arrival time of each key the player struck, ascending
     * @param warmup clicks at the start that are not counted
     */
    public static Result estimate(long[] beats, long[] keys, int warmup) {
        long[] offsets = new long[beats.length];
        boolean[] used = new boolean[beats.length];
        int n = 0;
        for (long key : keys) {
            int best = -1;
            long bestDistance = Long.MAX_VALUE;
            for (int i = 0; i < beats.length; i++) {
                long d = Math.abs(key - beats[i]);
                if (d < bestDistance) { best = i; bestDistance = d; }
            }
            if (best < warmup || best < 0 || used[best]) continue;
            long offset = key - beats[best];
            if (offset < -EARLY_NANOS || offset > LATE_NANOS) continue;
            used[best] = true;
            offsets[n++] = offset;
        }
        if (n < MIN_SAMPLES) return new Result(-1, n, 0);
        long[] sorted = Arrays.copyOf(offsets, n);
        Arrays.sort(sorted);
        long median = median(sorted);
        long[] deviation = new long[n];
        for (int i = 0; i < n; i++) deviation[i] = Math.abs(sorted[i] - median);
        Arrays.sort(deviation);
        int ms = (int) Math.max(0, Math.min(MAX_MS, Math.round(median / 1e6)));
        return new Result(ms, n, (int) Math.round(median(deviation) / 1e6));
    }

    private static long median(long[] sorted) {
        int n = sorted.length;
        return n % 2 == 1 ? sorted[n / 2] : (sorted[n / 2 - 1] + sorted[n / 2]) / 2;
    }
}
