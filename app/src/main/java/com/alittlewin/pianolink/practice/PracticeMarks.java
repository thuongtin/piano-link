package com.alittlewin.pianolink.practice;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * What the sheet shows while practising: every key the player struck on the FP-30, the
 * written note it belongs to (or, for a wrong key, the note it was meant to be), how long
 * it was held in score time, and the notes to play next.
 *
 * <p>Only reads what the piano sends; nothing here produces MIDI. Safe to call from any
 * thread: the MIDI thread records keys, the UI reads {@link #snapshot()}.
 */
public final class PracticeMarks {
    /** Keys kept for the sheet; older ones have faded out there anyway. */
    public static final int MAX_MARKS = 24;
    /** Timeline notes closer than this to the gate belong to the chord being waited for. */
    public static final long CHORD_US = 100_000;
    /** A correct key is matched to a written note of its pitch within this score distance. */
    public static final long MATCH_US = 2_000_000;
    /** A wrong key is shown next to a written note at most this far before or after it. */
    public static final long WRONG_BEFORE_US = 1_000_000;
    public static final long WRONG_AFTER_US = 1_500_000;
    /** Notes written at least this many quarters long have their held length checked. */
    public static final double LENGTH_MIN_QUARTERS = 0.95;
    /** A checked note let go before this share of its written length was released too soon. */
    public static final double LENGTH_SHORT_RATIO = 0.6;

    /** One key struck by the player. */
    public static final class Mark {
        public final int seq;
        public final int pitch;
        public final boolean correct;
        /** Timeline index of the written note it is drawn at, -1 when none is near. */
        public final int note;
        /** Held length in quarter notes of score time, or -1 while the key is still down. */
        public final float quarters;

        Mark(int seq, int pitch, boolean correct, int note, float quarters) {
            this.seq = seq; this.pitch = pitch; this.correct = correct; this.note = note; this.quarters = quarters;
        }
        Mark released(float q) { return new Mark(seq, pitch, correct, note, q); }
    }

    /** Immutable view for the UI. */
    public static final class Snapshot {
        public static final Snapshot EMPTY = new Snapshot(0, Collections.emptyList(), new int[0], false);
        /** Changes when the run restarts (new run, loop pass, seek): earlier marks no longer apply. */
        public final int run;
        public final List<Mark> marks;
        /** Timeline indices of the notes to play next (wait mode), ascending by pitch. */
        public final int[] targets;
        /** The clock is held at {@link #targets} until they are played. */
        public final boolean waiting;

        Snapshot(int run, List<Mark> marks, int[] targets, boolean waiting) {
            this.run = run; this.marks = marks; this.targets = targets; this.waiting = waiting;
        }
    }

    private final long[] onUs;
    /** Written end of each note (its notated length), or null when unknown. */
    private final long[] endUs;
    private boolean countLengths;
    private int heldOk, heldShort;
    private final byte[] pitch;
    private final byte[] hand;
    private final int[] idIndex;
    private final long[] measureUs;
    private final long[] quarterUs;
    private int handMask = ~0;
    private int run;
    private int seq;
    private final ArrayList<Mark> marks = new ArrayList<>();
    private final int[] openSeq = new int[128];
    private final long[] downNanos = new long[128];
    private int[] targets = new int[0];
    private boolean waiting;

    /**
     * @param hand timeline hand per note (0 right, 1 left, 2 unknown)
     * @param idIndex notation id per note, -1 without notation; such notes are never drawn at
     * @param quartersPerBar quarter notes in a full bar (4/4: 4, 6/8: 3); measures shorter than the
     *                       typical one (pickups) are timed by the typical bar
     */
    public PracticeMarks(long[] onUs, byte[] pitch, byte[] hand, int[] idIndex, long[] measureUs, long durationUs,
                         double quartersPerBar) {
        this(onUs, null, pitch, hand, idIndex, measureUs, durationUs, quartersPerBar);
    }

    /** @param endUs written end of each note; enables {@link #lengthCounts()} */
    public PracticeMarks(long[] onUs, long[] endUs, byte[] pitch, byte[] hand, int[] idIndex, long[] measureUs, long durationUs,
                         double quartersPerBar) {
        this.endUs = endUs != null && endUs.length == onUs.length ? endUs : null;
        this.onUs = onUs; this.pitch = pitch; this.hand = hand; this.idIndex = idIndex; this.measureUs = measureUs;
        int bars = measureUs.length;
        long[] length = new long[bars];
        for (int m = 0; m < bars; m++) length[m] = (m + 1 < bars ? measureUs[m + 1] : durationUs) - measureUs[m];
        long[] sorted = Arrays.stream(length).filter(l -> l > 0).sorted().toArray();
        long typical = sorted.length == 0 ? 0 : sorted[sorted.length / 2];
        double q = quartersPerBar > 0 ? quartersPerBar : 4;
        quarterUs = new long[bars];
        for (int m = 0; m < bars; m++) {
            long bar = length[m] >= typical * 9 / 10 ? length[m] : typical;
            quarterUs[m] = Math.max(1, Math.round(bar / q));
        }
        Arrays.fill(openSeq, -1);
    }

    /** Quarter notes in a bar of [meter] ("3/4" gives 3, "6/8" gives 3); 4 when unknown. */
    public static double quartersPerBar(String meter) {
        if (meter == null) return 4;
        String[] parts = meter.split("/");
        if (parts.length != 2) return 4;
        try {
            int count = Integer.parseInt(parts[0].trim()), unit = Integer.parseInt(parts[1].trim());
            if (count < 1 || count > 32 || unit < 1 || unit > 64 || Integer.bitCount(unit) != 1) return 4;
            return count * 4.0 / unit;
        } catch (NumberFormatException e) {
            return 4;
        }
    }

    /** Bit 0 right hand, bit 1 left hand: the hands the player is practising. Notes of unknown hand always count. */
    public synchronized void setHands(int mask) { handMask = mask; }

    /** Whether released keys are compared with their written length (playing in time). */
    public synchronized void setCountLengths(boolean on) { countLengths = on; }

    /** {notes held long enough, notes let go too soon} since {@link #clearLengths()}. */
    public synchronized int[] lengthCounts() { return new int[]{heldOk, heldShort}; }

    public synchronized void clearLengths() { heldOk = 0; heldShort = 0; }

    /** Forgets every mark: a new run, a loop pass or a jump. */
    public synchronized void reset() {
        run++;
        marks.clear();
        Arrays.fill(openSeq, -1);
        targets = new int[0];
        waiting = false;
    }

    /** Wait mode: the chord at [gateUs] is next; [expected] are its unplayed keys. */
    public synchronized void setTargets(long gateUs, int[] expected, boolean holding) {
        waiting = holding && expected.length > 0;
        if (gateUs < 0 || expected.length == 0) { targets = new int[0]; return; }
        ArrayList<Integer> found = new ArrayList<>();
        for (int i = lowerBound(gateUs - CHORD_US); i < onUs.length && onUs[i] <= gateUs + CHORD_US; i++) {
            if (idIndex[i] < 0 || !practised(i)) continue;
            int p = pitch[i];
            for (int e : expected) if (e == p) { found.add(i); break; }
        }
        found.sort((a, b) -> Integer.compare(pitch[a], pitch[b]));
        int[] out = new int[found.size()];
        for (int k = 0; k < out.length; k++) out[k] = found.get(k);
        targets = out;
    }

    /** A graded key. [positionUs]: score position it was graded at (the gate while the clock waits). */
    public synchronized void key(int key, boolean correct, long positionUs, long nanos) {
        if (key < 0 || key > 127) return;
        int note = correct ? matchCorrect(key, positionUs) : matchWrong(key, positionUs);
        Mark mark = new Mark(++seq, key, correct, note, -1f);
        marks.add(mark);
        while (marks.size() > MAX_MARKS) marks.remove(0);
        openSeq[key] = mark.seq;
        downNanos[key] = nanos;
    }

    /**
     * The key came up: stores how long it was held, in quarter notes of score time at [speedPermille].
     * Returns true when a mark changed.
     */
    public synchronized boolean release(int key, long nanos, int speedPermille) {
        if (key < 0 || key > 127 || openSeq[key] < 0) return false;
        int s = openSeq[key];
        openSeq[key] = -1;
        for (int k = marks.size() - 1; k >= 0; k--) {
            Mark m = marks.get(k);
            if (m.seq != s) continue;
            long heldScoreUs = Math.max(0, nanos - downNanos[key]) / 1000L * speedPermille / 1000L;
            long anchor = m.note >= 0 ? onUs[m.note] : 0;
            long quarter = quarterAt(anchor);
            if (quarter <= 0) return false;
            marks.set(k, m.released((float) ((double) heldScoreUs / quarter)));
            if (countLengths && m.correct && m.note >= 0 && endUs != null) {
                long written = endUs[m.note] - onUs[m.note];
                if (written >= LENGTH_MIN_QUARTERS * quarter) {
                    if (heldScoreUs < LENGTH_SHORT_RATIO * written) heldShort++; else heldOk++;
                }
            }
            return true;
        }
        return false;
    }

    /** Keys can no longer be known to be held (link lost): drop the pending lengths. */
    public synchronized void releaseAll() { Arrays.fill(openSeq, -1); }

    public synchronized Snapshot snapshot() {
        return new Snapshot(run, Collections.unmodifiableList(new ArrayList<>(marks)), targets.clone(), waiting);
    }

    /** Score length of a quarter note around [us]; 0 without measures. */
    public long quarterAt(long us) {
        if (quarterUs.length == 0) return 0;
        int lo = 0, hi = measureUs.length;
        while (lo < hi) { int mid = (lo + hi) >>> 1; if (measureUs[mid] <= us) lo = mid + 1; else hi = mid; }
        return quarterUs[Math.max(0, lo - 1)];
    }

    private boolean practised(int i) {
        int h = hand[i];
        return h < 0 || h > 1 || (handMask & (1 << h)) != 0;
    }

    private int matchCorrect(int key, long at) {
        int best = -1;
        long bestDistance = Long.MAX_VALUE;
        for (int i = lowerBound(at - MATCH_US); i < onUs.length && onUs[i] <= at + MATCH_US; i++) {
            if (pitch[i] != key || idIndex[i] < 0 || !practised(i)) continue;
            long d = Math.abs(onUs[i] - at);
            if (d < bestDistance) { best = i; bestDistance = d; }
        }
        return best;
    }

    /** The written note a wrong key stands for: the waited-for note nearest in pitch, else the nearest note in time. */
    private int matchWrong(int key, long at) {
        int best = -1;
        long bestCost = Long.MAX_VALUE;
        for (int t : targets) {
            long cost = Math.abs(pitch[t] - key);
            if (cost < bestCost) { best = t; bestCost = cost; }
        }
        if (best >= 0) return best;
        for (int i = lowerBound(at - WRONG_BEFORE_US); i < onUs.length && onUs[i] <= at + WRONG_AFTER_US; i++) {
            if (idIndex[i] < 0 || !practised(i)) continue;
            // 1 ms of distance weighs like 1/15 semitone: time first, then the staff the key belongs on.
            long cost = Math.abs(onUs[i] - at) / 1000 + 15L * Math.abs(pitch[i] - key);
            if (cost < bestCost) { best = i; bestCost = cost; }
        }
        return best;
    }

    private int lowerBound(long us) {
        int lo = 0, hi = onUs.length;
        while (lo < hi) { int mid = (lo + hi) >>> 1; if (onUs[mid] < us) lo = mid + 1; else hi = mid; }
        return lo;
    }
}
