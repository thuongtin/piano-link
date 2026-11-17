package com.alittlewin.pianolink.practice;

import com.alittlewin.pianolink.score.Performance;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Grades what the player plays on the FP-30 against the notes of the practised parts.
 *
 * <p>{@link #MODE_WAIT}: the notes are grouped into chords (onsets closer than
 * {@link #CHORD_US}); the player's clock must not pass the next unfinished chord
 * ({@link #gateUs()}), so the piece only moves on once every key of it was struck.
 * Keys may be struck early, in any order.
 *
 * <p>{@link #MODE_RHYTHM}: the clock runs freely; a key matches the nearest unplayed
 * note of that pitch within the timing window, notes the cursor leaves behind unplayed
 * count as missed.
 *
 * <p>Not thread-safe: the playback controller drives it from its MIDI thread.
 */
public final class PracticeSession {
    public static final int MODE_WAIT = 1;
    public static final int MODE_RHYTHM = 2;
    /** Onsets closer than this to the previous one join its chord (rolled MIDI chords included). */
    public static final long CHORD_US = 60_000;
    /** A rolled chord ends this long after its first onset, however tightly its notes follow each other. */
    public static final long CHORD_SPAN_US = 160_000;
    /** Rhythm mode: the same key struck again this soon (wall clock) after it matched a note is a bounce, not a mistake. */
    public static final long RESTRIKE_WALL_US = 150_000;
    /** A key counts as on time when it lands within this wall-clock distance of its note. */
    public static final long ON_TIME_WALL_US = 120_000;
    /** Rhythm mode accepts a key this far (wall clock) before or after its note. */
    public static final long WINDOW_WALL_US = 350_000;
    /** A wait shorter than this (wall clock) still counts as on time. */
    public static final long WAIT_GRACE_NANOS = 150_000_000L;

    /** Counters of one run or one loop pass. */
    public static final class Stats {
        public int correct;
        public int wrong;
        public int missed;
        public int onTime;
        public long offsetSumUs;
        /** Sum of signed offsets, positive when late. */
        public long signedOffsetSumUs;
        public long waitNanos;
        public int chordsDone;

        public int graded() { return correct + wrong + missed; }
        /** 0..100; 100 before anything was played. */
        public int accuracy() { int g = graded(); return g == 0 ? 100 : (int) Math.round(correct * 100.0 / g); }
        /** 0..100 share of correct notes (wait mode: chords) that were on time. */
        public int onTimePercent(int mode) {
            int base = mode == MODE_WAIT ? chordsDone : correct;
            return base == 0 ? 100 : (int) Math.round(onTime * 100.0 / base);
        }
        public long meanOffsetUs() { return correct == 0 ? 0 : offsetSumUs / correct; }
        /** Mean signed offset: positive means the player tends to be late, negative early. */
        public long meanSignedOffsetUs() { return correct == 0 ? 0 : signedOffsetSumUs / correct; }
        Stats copy() {
            Stats s = new Stats();
            s.correct = correct; s.wrong = wrong; s.missed = missed; s.onTime = onTime;
            s.offsetSumUs = offsetSumUs; s.signedOffsetSumUs = signedOffsetSumUs; s.waitNanos = waitNanos; s.chordsDone = chordsDone;
            return s;
        }
        void clear() { correct = wrong = missed = onTime = chordsDone = 0; offsetSumUs = 0; signedOffsetSumUs = 0; waitNanos = 0; }
    }

    /** Result of one {@link #accept} call. */
    public static final int IGNORED = 0;
    public static final int CORRECT = 1;
    public static final int WRONG = 2;
    /** Correct, and it completed the chord the clock was waiting for (wait mode). */
    public static final int ADVANCED = 3;

    public final int mode;
    public final int partMask;
    private final long[] time;
    private final int[] pitch;
    private final boolean[] played;
    /** Wait mode: first target index of each chord, plus a sentinel. */
    private final int[] chordStart;
    private final long durationUs;
    private int chord;
    private int cursor;
    private final Stats total = new Stats();
    private final Stats pass = new Stats();

    /**
     * @param partMask bit n selects performance part n as practised. Notes of the other
     *                 parts are left to the player.
     */
    public PracticeSession(Performance performance, int partMask, int mode) {
        if (mode != MODE_WAIT && mode != MODE_RHYTHM) throw new IllegalArgumentException("mode " + mode);
        this.mode = mode;
        this.partMask = partMask;
        this.durationUs = performance.durationUs;
        List<long[]> rows = new ArrayList<>();
        // Last onset per pitch: a unison of two parts (or a doubled MIDI note) is one key press.
        long[] lastOn = new long[128];
        Arrays.fill(lastOn, Long.MIN_VALUE / 2);
        for (int i = 0; i < performance.size(); i++) {
            if (performance.kind[i] != Performance.NOTE_ON) continue;
            if ((partMask & (1 << performance.part[i])) == 0) continue;
            int p = performance.data1[i] & 127;
            long t = performance.timeUs[i];
            if (t - lastOn[p] < CHORD_US) continue;
            lastOn[p] = t;
            rows.add(new long[]{t, p});
        }
        int n = rows.size();
        time = new long[n]; pitch = new int[n]; played = new boolean[n];
        for (int i = 0; i < n; i++) { time[i] = rows.get(i)[0]; pitch[i] = (int) rows.get(i)[1]; }
        List<Integer> starts = new ArrayList<>();
        // Chained: a rolled chord written 0/40/80 ms apart stays one chord, up to CHORD_SPAN_US long.
        for (int i = 0; i < n; i++) {
            if (i == 0 || time[i] - time[i - 1] >= CHORD_US || time[i] - time[starts.get(starts.size() - 1)] >= CHORD_SPAN_US) starts.add(i);
        }
        chordStart = new int[starts.size() + 1];
        for (int i = 0; i < starts.size(); i++) chordStart[i] = starts.get(i);
        chordStart[starts.size()] = n;
    }

    public int noteCount() { return time.length; }
    public int chordCount() { return chordStart.length - 1; }
    public Stats total() { return total.copy(); }
    public Stats pass() { return pass.copy(); }
    /** True once every chord was played (wait mode) or the cursor passed every note (rhythm mode). */
    public boolean complete() { return mode == MODE_WAIT ? chord >= chordCount() : cursor >= time.length; }

    /** Wait mode: the clock may not pass this score position; -1 when nothing blocks it. */
    public long gateUs() {
        if (mode != MODE_WAIT || chord >= chordCount()) return -1;
        return time[chordStart[chord]];
    }

    /**
     * Keys to play next, ascending. Wait mode: the unplayed keys of the current chord.
     * Rhythm mode: unplayed notes whose onset lies in [positionUs, positionUs + aheadUs].
     */
    public int[] expected(long positionUs, long aheadUs) {
        int from, to;
        if (mode == MODE_WAIT) {
            if (chord >= chordCount()) return new int[0];
            from = chordStart[chord]; to = chordStart[chord + 1];
        } else {
            from = cursor; to = cursor;
            while (to < time.length && time[to] <= positionUs + aheadUs) to++;
        }
        boolean[] keys = new boolean[128];
        int count = 0;
        for (int i = from; i < to; i++) {
            if (played[i] || (mode == MODE_RHYTHM && time[i] < positionUs - aheadUs)) continue;
            if (!keys[pitch[i]]) { keys[pitch[i]] = true; count++; }
        }
        int[] out = new int[count];
        count = 0;
        for (int p = 0; p < 128; p++) if (keys[p]) out[count++] = p;
        return out;
    }

    /**
     * One key struck on the piano.
     *
     * @param positionUs score position when it arrived
     * @param scorePerWallPermille playback speed, to turn wall-clock tolerances into score time
     * @param waitedNanos wait mode: how long the clock has been held at the gate (0 if not held)
     */
    public int accept(int key, long positionUs, int scorePerWallPermille, long waitedNanos) {
        if (key < 0 || key > 127) return IGNORED;
        return mode == MODE_WAIT ? acceptWait(key, waitedNanos) : acceptRhythm(key, positionUs, scorePerWallPermille);
    }

    private int acceptWait(int key, long waitedNanos) {
        if (chord >= chordCount()) return IGNORED;
        int from = chordStart[chord], to = chordStart[chord + 1];
        for (int i = from; i < to; i++) {
            if (pitch[i] != key) continue;
            if (played[i]) return IGNORED; // struck again: harmless
            played[i] = true;
            count(c -> c.correct++);
            for (int j = from; j < to; j++) if (!played[j]) return CORRECT;
            boolean onTime = waitedNanos < WAIT_GRACE_NANOS;
            count(c -> { c.chordsDone++; if (onTime) c.onTime++; c.waitNanos += waitedNanos; });
            chord++;
            return ADVANCED;
        }
        // A key of the chord just finished, struck again (bounce or re-strike), is not a mistake.
        if (chord > 0) for (int i = chordStart[chord - 1]; i < from; i++) if (pitch[i] == key) return IGNORED;
        count(c -> c.wrong++);
        return WRONG;
    }

    private int acceptRhythm(int key, long positionUs, int permille) {
        long window = WINDOW_WALL_US * permille / 1000;
        long onTime = ON_TIME_WALL_US * permille / 1000;
        int best = -1;
        long bestDistance = Long.MAX_VALUE;
        // Notes before the cursor are already graded as missed; never resurrect them.
        for (int i = cursor; i < time.length && time[i] <= positionUs + window; i++) {
            if (played[i] || pitch[i] != key) continue;
            long d = Math.abs(time[i] - positionUs);
            if (d <= window && d < bestDistance) { best = i; bestDistance = d; }
        }
        if (best < 0) {
            long restrike = RESTRIKE_WALL_US * permille / 1000;
            for (int i = Math.max(0, cursor - 8); i < time.length && time[i] <= positionUs; i++) {
                if (played[i] && pitch[i] == key && positionUs - time[i] <= restrike) return IGNORED;
            }
            count(c -> c.wrong++);
            return WRONG;
        }
        played[best] = true;
        long offset = bestDistance;
        long signedWall = (positionUs - time[best]) * 1000 / Math.max(1, permille);
        boolean inTime = offset <= onTime;
        // Offsets are kept in wall-clock microseconds so they read the same at any speed.
        long wallOffset = offset * 1000 / Math.max(1, permille);
        count(c -> { c.correct++; c.offsetSumUs += wallOffset; c.signedOffsetSumUs += signedWall; if (inTime) c.onTime++; });
        return CORRECT;
    }

    /** Rhythm mode: grades notes the cursor left behind. Returns true when a note was counted missed. */
    public boolean advance(long positionUs, int scorePerWallPermille) {
        if (mode != MODE_RHYTHM) return false;
        long window = WINDOW_WALL_US * scorePerWallPermille / 1000;
        boolean changed = false;
        while (cursor < time.length && time[cursor] < positionUs - window) {
            if (!played[cursor]) { count(c -> c.missed++); changed = true; }
            cursor++;
        }
        return changed;
    }

    /**
     * Rhythm mode: the run or loop pass ends at {@code endUs}; unplayed notes before it are missed
     * even though their late window has not passed yet.
     */
    public void closeBefore(long endUs) {
        if (mode != MODE_RHYTHM) return;
        while (cursor < time.length && time[cursor] < endUs) {
            if (!played[cursor]) count(c -> c.missed++);
            cursor++;
        }
    }

    /** The clock jumped (seek, loop wrap, restart): notes from {@code positionUs} on are open again. */
    public void seek(long positionUs) {
        for (int i = 0; i < time.length; i++) if (time[i] >= positionUs) played[i] = false;
        cursor = lowerBound(positionUs);
        chord = 0;
        while (chord < chordCount() && time[chordStart[chord]] < positionUs) chord++;
    }

    /** Forgets every key and counter, for the next run of the same piece. */
    public void reset() {
        Arrays.fill(played, false);
        chord = 0;
        cursor = 0;
        total.clear();
        pass.clear();
    }

    /** Ends a loop pass: returns its counters and starts the next pass. */
    public Stats endPass() {
        Stats done = pass.copy();
        pass.clear();
        return done;
    }

    public long durationUs() { return durationUs; }

    private int lowerBound(long us) {
        int lo = 0, hi = time.length;
        while (lo < hi) { int mid = (lo + hi) >>> 1; if (time[mid] < us) lo = mid + 1; else hi = mid; }
        return lo;
    }

    private interface Change { void apply(Stats s); }
    private void count(Change change) { change.apply(total); change.apply(pass); }
}
