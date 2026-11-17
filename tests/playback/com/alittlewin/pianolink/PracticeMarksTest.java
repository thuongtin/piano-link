package com.alittlewin.pianolink;

import com.alittlewin.pianolink.practice.PracticeMarks;

/** Sheet marks: which written note a key is drawn at, held lengths in quarters, runs and targets. */
public final class PracticeMarksTest {
    private static int checks;
    private static void check(boolean value, String name) { if (!value) throw new AssertionError(name); checks++; }

    public static void main(String[] args) {
        // 4/4 at 120 bpm: quarter = 500 ms. Right hand C4 D4 E4 F4 (quarters), left hand C3 whole note.
        long[] on = {0, 0, 500_000, 1_000_000, 1_500_000, 2_000_000};
        byte[] pitch = {48, 60, 62, 64, 65, 67};
        byte[] hand = {1, 0, 0, 0, 0, 0};
        int[] ids = {0, 1, 2, 3, 4, -1};
        long[] measures = {0, 2_000_000};
        PracticeMarks marks = new PracticeMarks(on, pitch, hand, ids, measures, 4_000_000, PracticeMarks.quartersPerBar("4/4"));
        marks.setHands(0b01);

        check(PracticeMarks.quartersPerBar("6/8") == 3.0, "6/8 bar holds 3 quarters");
        check(PracticeMarks.quartersPerBar("3/4") == 3.0, "3/4");
        check(PracticeMarks.quartersPerBar("C") == 4.0, "unknown meter");
        check(marks.quarterAt(100_000) == 500_000, "quarter length");

        // Waiting at the gate of D4: a wrong E4 is drawn at D4, the target.
        marks.setTargets(500_000, new int[]{62}, true);
        PracticeMarks.Snapshot s = marks.snapshot();
        check(s.waiting && s.targets.length == 1 && s.targets[0] == 2, "target is D4");
        marks.key(64, false, 500_000, 1_000_000_000L);
        s = marks.snapshot();
        check(s.marks.size() == 1 && !s.marks.get(0).correct && s.marks.get(0).note == 2, "wrong key anchored at target");
        check(s.marks.get(0).quarters < 0, "still held");
        // Held 1 s at 50% speed: 500 ms of score time = 1 quarter.
        check(marks.release(64, 2_000_000_000L, 500), "release stored");
        check(Math.abs(marks.snapshot().marks.get(0).quarters - 1f) < 0.01, "one quarter held");
        check(!marks.release(64, 2_100_000_000L, 1000), "second release ignored");

        // Correct D4 struck a little early is matched to the written D4.
        marks.key(62, true, 450_000, 3_000_000_000L);
        s = marks.snapshot();
        check(s.marks.get(1).correct && s.marks.get(1).note == 2, "correct key matched by pitch");

        // Left hand is not practised: a C3 is never anchored to the left-hand note.
        marks.setTargets(-1, new int[0], false);
        marks.key(48, false, 0, 4_000_000_000L);
        check(marks.snapshot().marks.get(2).note == 1, "wrong key anchored to a practised note (C4), nearest in time");

        // A note without notation is never an anchor.
        marks.key(67, true, 2_000_000, 5_000_000_000L);
        check(marks.snapshot().marks.get(3).note == -1, "no notation, no anchor");

        // Rhythm mode, no targets: nearest in time wins over nearest in pitch.
        marks.key(70, false, 1_480_000, 6_000_000_000L);
        check(marks.snapshot().marks.get(4).note == 4, "rhythm: F4 nearest in time");

        int run = marks.snapshot().run;
        marks.reset();
        s = marks.snapshot();
        check(s.run == run + 1 && s.marks.isEmpty() && s.targets.length == 0 && !s.waiting, "reset clears");
        check(!marks.release(70, 7_000_000_000L, 1000), "reset forgets held keys");

        for (int i = 0; i < PracticeMarks.MAX_MARKS + 5; i++) marks.key(60, true, 0, i);
        check(marks.snapshot().marks.size() == PracticeMarks.MAX_MARKS, "capped");

        // Pickup bar shorter than the typical bar is timed by the typical bar.
        PracticeMarks pickup = new PracticeMarks(new long[]{0}, new byte[]{60}, new byte[]{0}, new int[]{0},
            new long[]{0, 500_000, 2_500_000}, 4_500_000, 4);
        check(pickup.quarterAt(0) == 500_000, "pickup bar uses typical quarter");
        System.out.println("PracticeMarksTest: " + checks + " checks passed");
    }
}
