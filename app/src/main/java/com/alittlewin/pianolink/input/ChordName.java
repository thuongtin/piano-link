package com.alittlewin.pianolink.input;

/**
 * Names what is being held: a note, an interval or a chord ("Cmaj7", "Am/C", "G7").
 * Chords are matched on pitch classes; the lowest note is the bass. When a set fits
 * several roots (C6 = Am7/C), the reading whose root is the bass wins, then the
 * simpler chord.
 */
public final class ChordName {
    private ChordName() { }

    private static final String[] LETTER = {"C", "C♯", "D", "E♭", "E", "F", "F♯", "G", "A♭", "A", "B♭", "B"};
    private static final String[] SOLFEGE = {"Đô", "Đô♯", "Rê", "Mi♭", "Mi", "Fa", "Fa♯", "Sol", "La♭", "La", "Si♭", "Si"};
    private static final String[] INTERVAL = {
        "Quãng 8 đúng", "Quãng 2 thứ", "Quãng 2 trưởng", "Quãng 3 thứ", "Quãng 3 trưởng", "Quãng 4 đúng",
        "Quãng 4 tăng", "Quãng 5 đúng", "Quãng 6 thứ", "Quãng 6 trưởng", "Quãng 7 thứ", "Quãng 7 trưởng",
    };

    /** Interval sets (bit i = i semitones above the root) and suffixes, simplest first. */
    private static final int[][] SHAPES;
    private static final String[] SUFFIX;
    static {
        Object[][] table = {
            {new int[]{0, 4, 7}, ""}, {new int[]{0, 3, 7}, "m"},
            {new int[]{0, 4, 7, 10}, "7"}, {new int[]{0, 4, 7, 11}, "maj7"}, {new int[]{0, 3, 7, 10}, "m7"},
            {new int[]{0, 3, 6}, "dim"}, {new int[]{0, 4, 8}, "aug"},
            {new int[]{0, 5, 7}, "sus4"}, {new int[]{0, 2, 7}, "sus2"},
            {new int[]{0, 4, 7, 9}, "6"}, {new int[]{0, 3, 7, 9}, "m6"},
            {new int[]{0, 3, 6, 10}, "m7♭5"}, {new int[]{0, 3, 6, 9}, "dim7"}, {new int[]{0, 3, 7, 11}, "m(maj7)"},
            {new int[]{0, 5, 7, 10}, "7sus4"}, {new int[]{0, 2, 4, 7}, "add9"}, {new int[]{0, 2, 3, 7}, "m(add9)"},
            {new int[]{0, 2, 4, 7, 10}, "9"}, {new int[]{0, 2, 4, 7, 11}, "maj9"}, {new int[]{0, 2, 3, 7, 10}, "m9"},
            {new int[]{0, 4, 10}, "7"}, {new int[]{0, 4, 11}, "maj7"}, {new int[]{0, 3, 10}, "m7"},
            {new int[]{0, 2, 4, 10}, "9"}, {new int[]{0, 7}, "5"},
        };
        SHAPES = new int[table.length][];
        SUFFIX = new String[table.length];
        for (int i = 0; i < table.length; i++) { SHAPES[i] = (int[]) table[i][0]; SUFFIX[i] = (String) table[i][1]; }
    }

    public static String letter(int pitch) { return LETTER[Math.floorMod(pitch, 12)]; }
    /** MIDI 60 = "C4". */
    public static String noteName(int pitch) { return letter(pitch) + (Math.floorDiv(pitch, 12) - 1); }
    public static String solfege(int pitch) { return SOLFEGE[Math.floorMod(pitch, 12)]; }

    /** Chord symbol for the pitches, or null when they do not form a known chord. */
    public static String chord(int[] pitches) {
        if (pitches == null || pitches.length < 2) return null;
        int bass = Integer.MAX_VALUE, set = 0;
        for (int p : pitches) { bass = Math.min(bass, p); set |= 1 << Math.floorMod(p, 12); }
        int bassPc = Math.floorMod(bass, 12);
        if (Integer.bitCount(set) < 2) return null;
        int bestRoot = -1, bestShape = -1, bestScore = Integer.MAX_VALUE;
        for (int root = 0; root < 12; root++) {
            if ((set & (1 << root)) == 0) continue;
            int rel = ((set >>> root) | (set << (12 - root))) & 0xfff; // rotate within 12 bits
            for (int s = 0; s < SHAPES.length; s++) {
                if (mask(SHAPES[s]) != rel) continue;
                int score = (root == bassPc ? 0 : 100) + s;
                if (score < bestScore) { bestScore = score; bestRoot = root; bestShape = s; }
            }
        }
        if (bestRoot < 0) return null;
        String name = LETTER[bestRoot] + SUFFIX[bestShape];
        return bestRoot == bassPc ? name : name + "/" + LETTER[bassPc];
    }

    /**
     * Short label for what is held: one note "C4", two notes their interval
     * ("Quãng 5 đúng"), more notes the chord symbol; null when unknown.
     */
    public static String describe(int[] pitches) {
        if (pitches == null || pitches.length == 0) return null;
        if (pitches.length == 1) return noteName(pitches[0]);
        if (pitches.length == 2) {
            int d = Math.abs(pitches[1] - pitches[0]);
            String base = INTERVAL[d % 12];
            if (d == 0) return noteName(pitches[0]);
            if (d % 12 == 0) return d == 12 ? "Quãng 8 đúng" : "Quãng 8 (" + d / 12 + " quãng tám)";
            return d > 12 ? base + " (kép)" : base;
        }
        return chord(pitches);
    }

    private static int mask(int[] shape) {
        int m = 0;
        for (int i : shape) m |= 1 << i;
        return m;
    }
}
