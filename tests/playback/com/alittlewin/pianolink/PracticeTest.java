package com.alittlewin.pianolink;

import com.alittlewin.pianolink.practice.PracticeSession;
import com.alittlewin.pianolink.score.Performance;
import com.alittlewin.pianolink.score.PlnFile;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Practice grading: wait mode gate, rhythm windows, loop passes and the echo guard. */
public final class PracticeTest {
    private static int checks;
    private static void check(boolean value, String name) { if (!value) throw new AssertionError(name); checks++; }

    private static final class Session {
        final BluetoothMidiTransport transport = new BluetoothMidiTransport();
        final List<String> states = new ArrayList<>();
        final List<PracticeSession.Stats> passes = new ArrayList<>();
        boolean waiting;
        int practiceEvents;
        final PlaybackController player = new PlaybackController(transport, new PlaybackController.Listener() {
            @Override public void onPlayback(String state, boolean playing, long position, long duration) { states.add(state); }
            @Override public void onPractice(PracticeSession s, boolean wait, long position) { waiting = wait; practiceEvents++; }
            @Override public void onPracticePass(PracticeSession.Stats pass) { passes.add(pass); }
        });
        Session() { transport.clock.advanceTo(0); }
        void at(long ms) { transport.clock.advanceTo(ms); }
        void key(int pitch) { player.keyPlayed(pitch, ms() * 1_000_000L); transport.clock.advanceTo(ms()); }
        long ms() { return android.os.SystemClock.elapsedRealtime(); }
        /** Wall time (ms) of the first Note On for pitch, or -1. */
        long sentAt(int pitch) {
            for (int i = 0; i < transport.submitted.size(); i++) {
                byte[] m = transport.submitted.get(i);
                if ((m[0] & 0xf0) == 0x90 && m[1] == pitch && m[2] != 0) return transport.submittedAt.get(i);
            }
            return -1;
        }
        boolean ended() { return !states.isEmpty() && states.get(states.size() - 1).equals("Đã phát xong"); }
    }

    /** Minimal PLN1 encoder (same layout as ScorePlaybackTest). */
    private static final class Pln {
        final List<int[]> notes = new ArrayList<>();
        long duration;
        Pln note(int on, int dur, int pitch, int hand) {
            notes.add(new int[]{on, dur, pitch, hand}); duration = Math.max(duration, on + dur); return this;
        }
        Performance performance() throws IOException {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            DataOutputStream out = new DataOutputStream(bytes);
            notes.sort((a, b) -> a[0] != b[0] ? Integer.compare(a[0], b[0]) : Integer.compare(a[2], b[2]));
            out.writeBytes("PLN1");
            out.writeInt(notes.size() + 1);
            for (int i = 0; i <= notes.size(); i++) {
                byte[] s = (i < notes.size() ? "note-" + i : "measure-L1").getBytes(StandardCharsets.UTF_8);
                out.writeShort(s.length); out.write(s);
            }
            out.writeByte(1);
            out.writeByte(6); out.writeBytes("repeat");
            out.writeInt((int) duration);
            out.writeInt(notes.size());
            for (int i = 0; i < notes.size(); i++) {
                int[] n = notes.get(i);
                out.writeInt(n[0]); out.writeInt(n[1]); out.writeInt(n[1]);
                out.writeByte(n[2]); out.writeByte(64); out.writeByte(n[3]); out.writeByte(0); out.writeInt(i);
            }
            out.writeInt(1); out.writeInt(0); out.writeInt(notes.size()); out.writeShort(1);
            return Performance.fromVariant(PlnFile.parse(bytes.toByteArray()).variants.get(0));
        }
    }

    /** Right hand (part 0) on even beats, left hand (part 1) on odd ones; 500 ms apart. */
    private static Performance alternating() throws IOException {
        Pln pln = new Pln();
        for (int i = 0; i < 8; i++) pln.note(i * 500, 400, 60 + i, i % 2);
        return pln.performance();
    }

    public static void main(String[] args) throws Exception {
        grouping();
        waitMode();
        waitEarlyAndChords();
        echoGuard();
        rhythmMode();
        loopPasses();
        rolledAndRestrike();
        System.out.println("PASS " + checks + " assertions; practice wait/rhythm grading, gate, loop passes, echo guard");
    }

    private static void grouping() throws IOException {
        Pln pln = new Pln()
                .note(0, 400, 60, 0).note(20, 400, 64, 0).note(0, 400, 48, 1)   // rolled chord + left hand
                .note(0, 400, 72, 0).note(0, 400, 72, 1)                          // unison of both hands
                .note(1000, 400, 62, 0);
        Performance p = pln.performance();
        PracticeSession right = new PracticeSession(p, 1, PracticeSession.MODE_WAIT);
        check(right.noteCount() == 4 && right.chordCount() == 2, "Right hand: 4 notes in 2 chords");
        PracticeSession both = new PracticeSession(p, 3, PracticeSession.MODE_WAIT);
        check(both.noteCount() == 5, "Unison of both hands is one key");
        check(both.chordCount() == 2, "Onsets within 60 ms form one chord");
        int[] first = both.expected(0, 0);
        check(first.length == 4 && first[0] == 48 && first[3] == 72, "Expected keys of the first chord, ascending");
        check(both.gateUs() == 0, "Gate at the first chord");
    }

    /** A rolled chord from a MIDI file and a key bounce in rhythm mode. */
    private static void rolledAndRestrike() throws IOException {
        Pln rolled = new Pln().note(0, 400, 60, 0).note(40, 400, 64, 0).note(80, 400, 67, 0).note(1000, 400, 72, 0);
        PracticeSession wait = new PracticeSession(rolled.performance(), 1, PracticeSession.MODE_WAIT);
        check(wait.chordCount() == 2, "Onsets 40 ms apart chain into one rolled chord");
        check(wait.expected(0, 0).length == 3, "The rolled chord waits for all three keys");
        Pln far = new Pln().note(0, 400, 60, 0).note(50, 400, 62, 0).note(100, 400, 64, 0).note(150, 400, 65, 0).note(200, 400, 67, 0);
        check(new PracticeSession(far.performance(), 1, PracticeSession.MODE_WAIT).chordCount() == 2,
                "A chain longer than 160 ms starts a new chord");

        Pln line = new Pln().note(0, 400, 60, 0).note(500, 400, 62, 0);
        Performance p = line.performance();
        PracticeSession practice = new PracticeSession(p, 1, PracticeSession.MODE_RHYTHM);
        Session s = new Session();
        s.player.setMutedParts(1);
        s.player.setPractice(practice);
        s.player.play(p, 0);
        s.at(0); s.key(60);
        s.at(80); s.key(60);   // bounce of the same key
        s.at(400); s.key(62);  // 100 ms early
        s.at(3000);
        PracticeSession.Stats t = practice.total();
        check(t.wrong == 0 && t.correct == 2, "A bounce right after a correct key is not a mistake");
        check(t.meanSignedOffsetUs() == -50_000, "Signed mean offset: early is negative");
    }

    private static void waitMode() throws IOException {
        Session s = new Session();
        Performance p = alternating();
        s.player.setMutedParts(1); // the app leaves the practised right hand to the player
        s.player.setPractice(new PracticeSession(p, 1, PracticeSession.MODE_WAIT));
        s.player.play(p, 0);
        s.at(1000);
        check(s.waiting, "Waits at the first right-hand note");
        check(s.sentAt(61) < 0, "Left hand does not run ahead while waiting");
        s.key(60);
        check(!s.waiting, "Released by the right key");
        s.at(1499);
        check(s.sentAt(61) < 0, "Clock continues from the gate, not from where it would have been");
        s.at(1500);
        check(s.sentAt(61) == 1500, "Left hand 500 ms after the release");
        s.at(2100);
        check(s.waiting, "Waits at the next right-hand note (score 1.0 s)");
        s.key(70);
        check(s.waiting, "A wrong key does not release");
        s.at(2400);
        s.key(62);
        s.at(2899);
        check(s.sentAt(63) < 0, "Left note waits for the score time after the release");
        s.at(2900);
        check(s.sentAt(63) == 2900, "Left note at release + 500 ms");
        // The remaining right-hand notes: one after a wait, one early.
        for (int pitch = 64; pitch <= 66; pitch += 2) {
            long due = s.ms() + 600;
            s.at(due);
            s.key(pitch);
        }
        s.at(s.ms() + 3000);
        check(s.ended(), "Piece completes after the last chord");
        check(s.sentAt(60) < 0 && s.sentAt(62) < 0, "Practised hand is never sent");
    }

    private static void waitEarlyAndChords() throws IOException {
        Pln pln = new Pln().note(0, 300, 60, 0).note(0, 300, 64, 0).note(0, 300, 67, 0).note(1000, 300, 72, 0).note(1000, 300, 48, 1);
        Performance p = pln.performance();
        PracticeSession practice = new PracticeSession(p, 1, PracticeSession.MODE_WAIT);
        Session s = new Session();
        s.player.setMutedParts(1);
        s.player.setPractice(practice);
        s.player.play(p, 0);
        s.at(300);
        s.key(67); s.key(60);
        check(s.waiting, "Chord needs every key");
        s.key(60);
        check(practice.total().wrong == 0 && practice.total().correct == 2, "Re-striking a key of the chord is ignored");
        s.key(64);
        check(!s.waiting, "Any order releases the chord");
        s.key(64);
        check(practice.total().wrong == 0, "A bounce on the finished chord is not a mistake");
        s.at(600);
        s.key(72); // early: score 300 ms, the chord is due at 1.0 s
        check(practice.total().correct == 4, "Early key counts for the next chord");
        check(!s.waiting && practice.gateUs() < 0, "Nothing left to wait for");
        s.at(1299);
        check(s.sentAt(48) < 0, "Left hand keeps score time");
        s.at(1301);
        check(s.sentAt(48) == 1300, "Left note of the early chord at release (300 ms) + 1.0 s");
        s.at(5000);
        check(s.ended(), "Completes");
        PracticeSession.Stats total = practice.total();
        check(total.chordsDone == 2 && total.accuracy() == 100, "Two chords, 100%");
        check(total.onTime == 1, "The early chord was on time, the 300 ms wait was not");
        check(total.onTimePercent(PracticeSession.MODE_WAIT) == 50, "Wait mode on-time share counts chords");
    }

    private static void echoGuard() throws IOException {
        Session s = new Session();
        Performance p = alternating();
        PracticeSession practice = new PracticeSession(p, 1, PracticeSession.MODE_WAIT);
        s.player.setMutedParts(1);
        s.player.setPractice(practice);
        s.player.play(p, 0);
        s.at(10);
        s.key(60);
        s.at(510);
        check(s.sentAt(61) == 510, "Left note sent");
        s.at(520);
        s.key(61); // the piano echoing the note the app just sent
        check(practice.total().wrong == 0, "Echo of a sent note is not a wrong key");
        s.at(700);
        s.key(61);
        check(practice.total().wrong == 1, "The same key later is the player's");
        s.player.stop();
        s.at(1000);
        silent(s.transport.submitted, "Stop while practising");
    }

    /** Replays submitted messages and requires every key and pedal released. */
    private static void silent(List<byte[]> messages, String name) {
        int[] notes = new int[128];
        for (byte[] m : messages) {
            int k = m[0] & 0xf0;
            if (k == 0x90 && m[2] != 0) notes[m[1]] = 1;
            else if (k == 0x80 || k == 0x90) notes[m[1]] = 0;
        }
        for (int n = 0; n < 128; n++) check(notes[n] == 0, name + ": note released " + n);
    }

    private static void rhythmMode() throws IOException {
        Pln pln = new Pln();
        for (int i = 0; i < 6; i++) pln.note(i * 500, 400, 60 + i, 0);
        Performance p = pln.performance();
        PracticeSession practice = new PracticeSession(p, 1, PracticeSession.MODE_RHYTHM);
        Session s = new Session();
        s.player.setMutedParts(1);
        s.player.setPractice(practice);
        s.player.play(p, 0);
        s.at(0); s.key(60);           // exact
        s.at(560); s.key(61);         // 60 ms late: on time
        s.at(1250); s.key(62);        // 250 ms late: correct, not on time
        s.at(1300); s.key(70);        // wrong
        // 63 at 1.5 s is skipped
        s.at(2000); s.key(64);
        s.at(2400); s.key(65);        // 100 ms early
        s.at(6000);
        PracticeSession.Stats t = practice.total();
        check(t.correct == 5, "Five notes hit");
        check(t.wrong == 1, "One wrong key");
        check(t.missed == 1, "Skipped note counted missed");
        check(t.onTime == 4, "Four within 120 ms");
        check(t.accuracy() == 71, "5 of 7 graded = 71%");
        check(t.meanOffsetUs() == (0 + 60_000 + 250_000 + 0 + 100_000) / 5, "Mean offset in wall time");
        check(s.ended(), "Rhythm mode never holds the clock");

        // Half speed: windows follow the wall clock.
        PracticeSession slow = new PracticeSession(p, 1, PracticeSession.MODE_RHYTHM);
        Session h = new Session();
        h.player.setSpeed(500);
        h.player.setMutedParts(1);
        h.player.setPractice(slow);
        h.player.play(p, 0);
        h.at(1100); h.key(61); // note at score 0.5 s = wall 1.0 s; 100 ms late
        check(slow.total().onTime == 1, "Half speed: 100 ms late is still on time");
        check(slow.total().meanOffsetUs() == 100_000, "Offset reported in wall time at half speed");
    }

    private static void loopPasses() throws IOException {
        Pln pln = new Pln();
        for (int i = 0; i < 8; i++) pln.note(i * 500, 400, 60 + i, 0);
        Performance p = pln.performance();
        PracticeSession practice = new PracticeSession(p, 1, PracticeSession.MODE_RHYTHM);
        Session s = new Session();
        s.player.setMutedParts(1);
        s.player.setLoop(0, 1_000_000);
        s.player.setPractice(practice);
        s.player.play(p, 0);
        s.at(0); s.key(60);
        s.at(500); s.key(61);
        s.at(1100);
        check(s.passes.size() == 1, "Loop wrap ends a pass");
        check(s.passes.get(0).correct == 2 && s.passes.get(0).accuracy() == 100, "First pass perfect");
        s.at(1100); s.key(60); // second pass, 100 ms late
        s.at(2200);
        check(s.passes.size() == 2, "Second pass");
        PracticeSession.Stats second = s.passes.get(1);
        check(second.correct == 1 && second.missed == 1 && second.accuracy() == 50, "Second pass: one played, one missed");
        check(practice.total().correct == 3, "Totals keep counting across passes");
        s.player.stop();
        s.at(4000);

        // A note just before the loop end is graded in its own pass, not lost by the wrap.
        Performance edge = new Pln().note(0, 300, 60, 0).note(900, 100, 62, 0).note(1500, 300, 64, 0).performance();
        PracticeSession closing = new PracticeSession(edge, 1, PracticeSession.MODE_RHYTHM);
        Session e = new Session();
        e.player.setMutedParts(1);
        e.player.setLoop(0, 1_000_000);
        e.player.setPractice(closing);
        e.player.play(edge, 0);
        e.at(0); e.key(60);
        e.at(1050);
        check(e.passes.size() == 1 && e.passes.get(0).missed == 1 && e.passes.get(0).accuracy() == 50, "Unplayed note at 0.9 s missed in its pass");
        e.player.stop();
        e.at(2000);

        // End of the piece: closing the run grades the last notes too.
        PracticeSession last = new PracticeSession(edge, 1, PracticeSession.MODE_RHYTHM);
        Session f = new Session();
        f.player.setMutedParts(1);
        f.player.setPractice(last);
        f.player.play(edge, 0);
        f.at(0); f.key(60);
        f.at(900); f.key(62);
        f.at(3000);
        check(f.ended() && last.total().missed == 0, "Window of the last note outlives the piece");
        last.closeBefore(Long.MAX_VALUE);
        check(last.total().missed == 1 && last.complete(), "Closing the run counts the last note missed");
    }
}
