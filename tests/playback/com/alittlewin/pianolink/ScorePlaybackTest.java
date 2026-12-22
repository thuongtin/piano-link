package com.alittlewin.pianolink;

import android.os.SystemClock;
import com.alittlewin.pianolink.midi.MidiFile;
import com.alittlewin.pianolink.score.Performance;
import com.alittlewin.pianolink.score.PlnFile;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

/** PLN reader, message policy and transport features of the generalized player. */
public final class ScorePlaybackTest {
    private static int checks;
    private static void check(boolean value, String name) { if (!value) throw new AssertionError(name); checks++; }
    private static byte[] b(int... values) { byte[] r = new byte[values.length]; for (int i = 0; i < values.length; i++) r[i] = (byte) values[i]; return r; }

    private static final class Session {
        final BluetoothMidiTransport transport = new BluetoothMidiTransport();
        final List<String> states = new ArrayList<>();
        final List<Long> positions = new ArrayList<>();
        long pausedAt = -1;
        boolean ended;
        final PlaybackController player = new PlaybackController(transport, new PlaybackController.Listener() {
            @Override public void onPlayback(String state, boolean playing, long position, long duration) {
                states.add(state); positions.add(position);
                if (!playing && !state.equals("Tạm dừng")) ended = true;
            }
            @Override public void onPaused(long position, long duration) { pausedAt = position; }
        });
        Session() { transport.clock.advanceTo(0); }
        void at(long time) { transport.clock.advanceTo(time); }
        List<byte[]> sent() { return transport.submitted; }
        List<Long> sentAt() { return transport.submittedAt; }
    }

    /** Minimal PLN1 encoder mirroring tools/score-pipeline/lib.mjs. */
    private static final class Pln {
        final List<String> ids = new ArrayList<>();
        final List<int[]> notes = new ArrayList<>(); // on, dur, sound, pitch, vel, hand, flags, id
        long duration;
        Pln note(int on, int dur, int pitch, int vel, int hand) { return note(on, dur, dur, pitch, vel, hand, 0); }
        Pln note(int on, int dur, int sound, int pitch, int vel, int hand, int flags) {
            ids.add("note-" + ids.size()); notes.add(new int[]{on, dur, sound, pitch, vel, hand, flags, ids.size() - 1});
            duration = Math.max(duration, on + Math.max(dur, sound)); return this;
        }
        byte[] bytes() throws IOException {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            DataOutputStream out = new DataOutputStream(bytes);
            out.writeBytes("PLN1");
            List<String> all = new ArrayList<>(ids); all.add("measure-L1");
            out.writeInt(all.size());
            for (String id : all) { byte[] s = id.getBytes(StandardCharsets.UTF_8); out.writeShort(s.length); out.write(s); }
            out.writeByte(1);
            out.writeByte(6); out.writeBytes("repeat");
            out.writeInt((int) duration);
            out.writeInt(notes.size());
            for (int[] n : notes) {
                out.writeInt(n[0]); out.writeInt(n[1]); out.writeInt(n[2]);
                out.writeByte(n[3]); out.writeByte(n[4]); out.writeByte(n[5]); out.writeByte(n[6]); out.writeInt(n[7]);
            }
            out.writeInt(1); out.writeInt(0); out.writeInt(all.size() - 1); out.writeShort(1);
            return bytes.toByteArray();
        }
        Performance performance() throws IOException { return Performance.fromVariant(PlnFile.parse(bytes()).variants.get(0)); }
    }

    private static MidiFile.Song smf(byte[]... tracks) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        out.writeBytes("MThd"); out.writeInt(6); out.writeShort(tracks.length == 1 ? 0 : 1); out.writeShort(tracks.length); out.writeShort(480);
        for (byte[] t : tracks) { out.writeBytes("MTrk"); out.writeInt(t.length); out.write(t); }
        return MidiFile.parse(bytes.toByteArray());
    }

    private static boolean is(byte[] m, int status, int d1) { return (m[0] & 0xff) == status && (m[1] & 127) == d1; }
    private static long count(List<byte[]> messages, int status, int d1) { return messages.stream().filter(m -> is(m, status, d1)).count(); }
    private static int firstIndex(List<byte[]> messages, int status, int d1, int from) {
        for (int i = from; i < messages.size(); i++) if (is(messages.get(i), status, d1)) return i;
        return -1;
    }
    /** Replays acknowledged messages and requires every key and pedal released. */
    private static void silent(List<byte[]> messages, String name) {
        int[] notes = new int[128];
        boolean[] pedal = new boolean[128];
        for (byte[] m : messages) {
            int k = m[0] & 0xf0;
            check((m[0] & 15) == 0, name + ": channel 1 only");
            if (k == 0x90 && m[2] != 0) notes[m[1]] = 1;
            else if (k == 0x80 || k == 0x90) notes[m[1]] = 0;
            else if (k == 0xb0) pedal[m[1]] = m[2] >= 64;
            else throw new AssertionError(name + ": unexpected status " + (m[0] & 0xff));
        }
        for (int n = 0; n < 128; n++) { check(notes[n] == 0, name + ": note released " + n); check(!pedal[n], name + ": pedal released " + n); }
    }

    public static void main(String[] args) throws Exception {
        packets();
        plnReader();
        policy();
        pauseResume();
        seek();
        speed();
        loop();
        muteAndUnison();
        velocityScale();
        pedalChase();
        switchPiece();
        stopThenImmediatePlaySuppressesStaleIdle();
        pausedSeekUpdatesPractice();
        corpusThroughput();
        System.out.println("PASS " + checks + " assertions; PLN reader, policy and 13 player scenarios");
    }

    private static void packets() {
        List<byte[]> chord = List.of(b(0x90, 60, 70), b(0x90, 64, 70), b(0xb0, 64, 127));
        check(Arrays.equals(BleMidiCodec.encodePacket(chord, 8192 + 130),
                b(0x81, 0x82, 0x90, 60, 70, 0x82, 0x90, 64, 70, 0x82, 0xb0, 64, 127)), "Multi-message packet, one timestamp per message");
        java.util.ArrayDeque<byte[]> queue = new java.util.ArrayDeque<>();
        for (int i = 0; i < 6; i++) queue.add(b(0x90, 60 + i, 70));
        queue.add(b(0xc0, 1));
        List<byte[]> first = BleMidiCodec.takePacket(queue, BleMidiCodec.DEFAULT_PAYLOAD);
        check(first.size() == 4 && first.get(0)[1] == 60 && queue.size() == 3, "Four 3-byte messages fit the default MTU");
        check(BleMidiCodec.encodePacket(first, 0).length == 17, "Packet length 1 + 4 x 4");
        List<byte[]> second = BleMidiCodec.takePacket(queue, BleMidiCodec.DEFAULT_PAYLOAD);
        check(second.size() == 3 && BleMidiCodec.encodePacket(second, 0).length == 12, "Mixed lengths pack in order");
        queue.add(b(0x90, 1, 1));
        check(BleMidiCodec.takePacket(queue, 2).size() == 1, "At least one message per packet");
        try { BleMidiCodec.encodePacket(new ArrayList<>(), 0); throw new AssertionError("empty packet"); } catch (IllegalArgumentException expected) { checks++; }
        try { BleMidiCodec.encodePacket(List.of(b(0x90, 60, 70), b(0xf8, 0)), 0); throw new AssertionError("system message"); } catch (IllegalArgumentException expected) { checks++; }
    }

    private static void plnReader() throws Exception {
        byte[] good = new Pln().note(0, 500, 60, 70, 0).note(0, 500, 1000, 48, 52, 1, 4).note(500, 500, 0, 48, 52, 1, 1).bytes();
        PlnFile pln = PlnFile.parse(good);
        PlnFile.Variant v = pln.variants.get(0);
        check(v.name.equals("repeat") && v.noteCount() == 3 && v.measureCount() == 1, "PLN counts");
        check(v.soundMs[1] == 1000 && !v.sounds(2) && pln.ids.get(v.idIndex[2]).equals("note-2"), "PLN fields");
        check(pln.ids.get(v.measureIdIndex[0]).equals("measure-L1") && v.measureNumber[0] == 1, "PLN measures");
        for (int n = 0; n < good.length; n++) {
            try { PlnFile.parse(Arrays.copyOf(good, n)); throw new AssertionError("truncation accepted " + n); }
            catch (IOException expected) { checks++; }
        }
        byte[] trailing = Arrays.copyOf(good, good.length + 1);
        rejects(trailing, "trailing");
        byte[] magic = good.clone(); magic[3] = '2'; rejects(magic, "magic");
        rejects(new Pln().note(10, 5, 60, 70, 0).note(0, 5, 61, 70, 0).bytes(), "unsorted");
        rejects(new Pln().note(0, 5, 5, 60, 0, 0, 0).bytes(), "zero velocity");
        rejects(new Pln().note(0, 5, 5, 60, 70, 2, 0).bytes(), "bad hand");
        rejects(new Pln().note(0, 5, 0, 60, 70, 0, 0).bytes(), "silent non-continuation");
        rejects(new Pln().note(0, 5, 5, 60, 70, 0, 1).bytes(), "sounding continuation");
        rejects(new Pln().note(0, 5, 5, 60, 70, 0, 8).bytes(), "unknown flag");
        Random random = new Random(20261114);
        for (int i = 0; i < 3000; i++) {
            byte[] mutated = good.clone();
            for (int j = 0; j < 3; j++) mutated[random.nextInt(mutated.length)] = (byte) random.nextInt(256);
            try { PlnFile.parse(mutated); } catch (IOException expected) { }
        }
        checks++;
    }
    private static void rejects(byte[] data, String name) {
        try { PlnFile.parse(data); throw new AssertionError("PLN accepted: " + name); } catch (IOException expected) { checks++; }
    }

    private static void policy() throws Exception {
        // Program change, volume, bank select, expression and pitch bend never reach the piano.
        MidiFile.Song song = smf(
                b(0, 0xc0, 5, 0, 0xb0, 7, 20, 0, 0xb0, 0, 1, 0, 0xb0, 11, 30, 0, 0xe0, 0, 64, 0, 0xb0, 64, 127, 0, 0x99, 60, 90, 0x83, 0x60, 0x89, 60, 0, 0, 0xb0, 64, 0, 0, 255, 47, 0),
                b(0, 0x91, 40, 50, 0x83, 0x60, 0x91, 40, 0, 0, 255, 47, 0));
        Performance p = Performance.fromSong(song);
        check(p.droppedMessages == 5, "Policy drops five non-note, non-pedal messages");
        check(p.size() == 6 && p.partCount == 2, "Policy keeps notes and pedal across two tracks");
        check(p.kind[0] == Performance.CONTROL && p.kind[1] == Performance.NOTE_ON, "Pedal before note at equal time");
        Session s = new Session();
        s.player.play(song); s.at(2000);
        check(s.ended, "Policy song completes");
        for (byte[] m : s.transport.acknowledged) {
            int k = m[0] & 0xf0;
            check(k == 0x80 || k == 0x90 || (k == 0xb0 && Performance.isPedal(m[1])), "Only notes and pedals sent");
            check((m[0] & 15) == 0, "Drum channel remapped to channel 1");
        }
        silent(s.transport.acknowledged, "policy");

        // Offs sort before ons at the same instant, so a repeated key re-strikes.
        Performance repeated = new Pln().note(0, 500, 60, 70, 0).note(500, 500, 60, 70, 0).performance();
        check(repeated.size() == 4 && repeated.kind[1] == Performance.NOTE_OFF && repeated.kind[2] == Performance.NOTE_ON, "Off before on at equal time");
        // Tie continuations are highlight-only.
        Performance tied = new Pln().note(0, 500, 1000, 60, 70, 0, 0).note(500, 500, 0, 60, 70, 0, 1).performance();
        check(tied.size() == 2 && tied.timeUs[1] == 1_000_000, "Tie continuation does not sound");
    }

    private static Performance scale() throws IOException {
        Pln pln = new Pln();
        for (int i = 0; i < 8; i++) pln.note(i * 500, 400, 60 + i, 64, i % 2);
        return pln.performance();
    }

    private static void pauseResume() throws Exception {
        Session s = new Session();
        s.player.play(scale(), 0);
        s.at(1200);
        int before = s.sent().size();
        check(before == 5, "Three notes on and two off by 1.2 s");
        s.player.pause(); s.at(1200);
        check(s.pausedAt == 1_200_000, "Pause reports score position");
        s.at(5000);
        check(count(s.sent(), 0x80, 62) == 1, "Pause releases the held note");
        check(s.transport.isDrained(), "Pause cleanup drained");
        int afterPause = s.sent().size();
        s.player.resume(); s.at(5000);
        s.at(5299);
        check(s.sent().size() == afterPause, "Nothing new before the next note");
        s.at(5300);
        check(is(s.sent().get(afterPause), 0x90, 63) && s.sentAt().get(afterPause) == 5300, "Resume keeps score timing (1.5 s note at 5.3 s)");
        s.at(20000);
        check(s.ended, "Resumed piece completes");
        silent(s.transport.acknowledged, "pause");
    }

    private static void seek() throws Exception {
        Session s = new Session();
        s.player.play(scale(), 0);
        s.at(100);
        s.player.seek(2_250_000); s.at(100);
        check(count(s.sent(), 0x80, 60) == 1, "Seek releases the sounding note");
        s.at(200); // cleanup sustain-off follows one write later
        check(count(s.sent(), 0xb0, 64) == 1, "Seek releases the pedal");
        int mark = s.sent().size();
        s.at(349);
        check(s.sent().size() == mark, "Seek skips the note at 1.0..2.0 s");
        s.at(350);
        check(is(s.sent().get(mark), 0x90, 65) && s.sentAt().get(mark) == 350, "Seek target 2.25 s, next note 2.5 s");
        s.at(10000);
        check(count(s.sent(), 0x90, 61) == 0 && count(s.sent(), 0x90, 64) == 0, "Skipped notes never sent");
        silent(s.transport.acknowledged, "seek");

        Session paused = new Session();
        paused.player.play(scale(), 0); paused.at(600); paused.player.pause(); paused.at(1000);
        paused.player.seek(3_000_000); paused.at(1000);
        check(paused.pausedAt == 3_000_000, "Seek while paused moves the resume point");
        int mark2 = paused.sent().size();
        paused.player.resume(); paused.at(1000);
        check(is(paused.sent().get(mark2), 0x90, 66) && paused.sentAt().get(mark2) == 1000, "Resume at 3.0 s plays the 3.0 s note immediately");
        paused.at(10000);
        silent(paused.transport.acknowledged, "paused seek");

        // Pairing suspends MIDI writes: the held note must be released before it may begin.
        Session pair = new Session();
        pair.player.play(scale(), 0); pair.at(1200);
        boolean[] ran = {false};
        pair.player.pauseAndDrain(() -> {
            ran[0] = true;
            check(pair.transport.isDrained(), "Drained before the follow-up runs");
            check(count(pair.sent(), 0x80, 62) == 1, "Held note released before the follow-up runs");
        });
        pair.at(5000);
        check(ran[0] && pair.pausedAt == 1_200_000, "Pauses in place, then runs the follow-up");
        silent(pair.transport.acknowledged, "pause and drain");

        // Play pressed just before pairing, still waiting for an earlier write to be acknowledged.
        Session early = new Session();
        early.transport.callbackDelay = 106;
        early.transport.send(b(0x80, 60, 0));
        early.player.play(scale(), 0); early.at(10);
        boolean[] began = {false};
        early.player.pauseAndDrain(() -> began[0] = true);
        early.at(5000);
        check(began[0], "The follow-up runs after a pending start is dropped");
        check(early.sent().stream().noneMatch(m -> (m[0] & 0xF0) == 0x90), "A pending start never plays into the pairing");
        check(early.states.get(early.states.size() - 1).equals("Đã dừng"), "The dropped start is reported as stopped");
    }

    private static void speed() throws Exception {
        Session s = new Session();
        s.player.setSpeed(2000);
        s.player.play(scale(), 0);
        s.at(10000);
        for (int i = 0; i < 8; i++) {
            int on = firstIndex(s.sent(), 0x90, 60 + i, 0);
            check(s.sentAt().get(on) == i * 250L, "2x note " + i + " at " + i * 250 + " ms");
        }
        Session change = new Session();
        change.player.play(scale(), 0);
        change.at(1000);
        change.player.setSpeed(500); change.at(1000);
        change.at(10000);
        int on = firstIndex(change.sent(), 0x90, 63, 0);
        check(change.sentAt().get(on) == 2000, "Speed change re-anchors: 1.5 s note at 1 s + 0.5 s / 0.5");
        silent(change.transport.acknowledged, "speed");
    }

    private static void loop() throws Exception {
        Session s = new Session();
        s.player.setLoop(1_000_000, 2_000_000);
        s.player.play(scale(), 1_000_000);
        s.at(5200);
        check(count(s.sent(), 0x90, 62) == 6 && count(s.sent(), 0x90, 63) == 5, "Loop A-B repeats its two notes every second");
        check(count(s.sent(), 0x90, 64) == 0 && !s.ended, "Loop never passes B");
        s.player.setLoop(-1, -1); s.at(5200);
        s.at(20000);
        check(s.ended && count(s.sent(), 0x90, 67) == 1, "Clearing the loop lets the piece finish");
        silent(s.transport.acknowledged, "loop");
    }

    private static void muteAndUnison() throws Exception {
        // Right hand holds C4 0..2 s; left hand strikes C4 at 0.5 s for 0.5 s.
        Performance unison = new Pln().note(0, 2000, 60, 70, 0).note(500, 500, 60, 70, 1).note(3000, 100, 50, 70, 1).performance();
        Session s = new Session();
        s.player.play(unison, 0);
        s.at(1500);
        check(count(s.sent(), 0x90, 60) == 2 && count(s.sent(), 0x80, 60) == 0, "Unison re-strikes and keeps the key held");
        s.at(2100);
        check(count(s.sent(), 0x80, 60) == 1 && s.sentAt().get(firstIndex(s.sent(), 0x80, 60, 0)) == 2000, "Unison key released once, by the last voice");
        s.at(5000);
        silent(s.transport.acknowledged, "unison");

        Session muted = new Session();
        muted.player.setMutedParts(2);
        muted.player.play(scale(), 0);
        muted.at(10000);
        for (int i = 0; i < 8; i++) check(count(muted.sent(), 0x90, 60 + i) == (i % 2 == 0 ? 1 : 0), "Left hand muted note " + i);
        check(muted.sent().stream().noneMatch(m -> (m[0] & 0xf0) == 0x80 && m[1] % 2 == 1), "No Note Off for muted notes");
        silent(muted.transport.acknowledged, "mute");

        Session live = new Session();
        live.player.play(unison, 0);
        live.at(700);
        live.player.setMutedParts(1); live.at(700);
        check(count(live.sent(), 0x80, 60) == 0, "Muting the right hand keeps the left-hand unison sounding");
        live.at(1000);
        check(count(live.sent(), 0x80, 60) == 1 && live.sentAt().get(firstIndex(live.sent(), 0x80, 60, 0)) == 1000, "Key released when the left voice ends");
        live.player.setMutedParts(0); live.at(5000);
        check(count(live.sent(), 0x90, 50) == 1, "Unmuted part plays again");
        silent(live.transport.acknowledged, "live mute");
    }

    private static void velocityScale() throws Exception {
        Session s = new Session();
        s.player.setVelocityPercent(150);
        s.player.play(new Pln().note(0, 100, 60, 64, 0).note(200, 100, 61, 100, 0).performance(), 0);
        s.at(1000);
        check(s.sent().get(0)[2] == 96 && s.sent().get(2)[2] == 127, "Velocity scaled and clamped");
    }

    private static void pedalChase() throws Exception {
        // Pedal down at 0, note at 1 s, pedal up at 2 s, note at 3 s.
        MidiFile.Song song = smf(b(0, 0xb0, 64, 127, 0x87, 0x40, 0x90, 60, 70, 0x83, 0x60, 0x80, 60, 0, 0x83, 0x60, 0xb0, 64, 0,
                0x87, 0x40, 0x90, 62, 70, 0x83, 0x60, 0x80, 62, 0, 0, 255, 47, 0));
        Session s = new Session();
        s.player.play(Performance.fromSong(song), 1_500_000);
        s.at(0);
        check(is(s.sent().get(0), 0xb0, 64) && s.sent().get(0)[2] == 127, "Start inside a pedalled passage restores the pedal");
        s.at(400);
        s.player.seek(3_100_000); s.at(400);
        s.at(6000);
        check(s.sent().stream().filter(m -> is(m, 0xb0, 64) && m[2] == 127).count() == 1, "No pedal chase after pedal-up");
        silent(s.transport.acknowledged, "pedal chase");
    }

    private static void switchPiece() throws Exception {
        Session s = new Session();
        s.transport.callbackDelay = 50;
        s.player.play(scale(), 0);
        s.at(600);
        s.player.play(new Pln().note(0, 300, 72, 70, 0).performance(), 0);
        s.at(600);
        s.at(2000);
        check(count(s.sent(), 0x80, 61) == 1, "Switching releases the previous piece");
        int release = firstIndex(s.sent(), 0x80, 61, 0), next = firstIndex(s.sent(), 0x90, 72, 0);
        check(next > release, "New piece starts after cleanup drained");
        check(count(s.sent(), 0x90, 62) == 0, "Old piece stops scheduling");
        silent(s.transport.acknowledged, "switch");
    }

    private static void stopThenImmediatePlaySuppressesStaleIdle() throws Exception {
        Session s = new Session();
        s.transport.callbackDelay = 50;
        s.player.play(scale(), 0);
        s.at(600);
        // Stop begins async cleanup drain; before drain completes, play a new piece (like load(autoplay=true) or Stop->Play).
        s.player.stop();
        s.at(605);
        int statesBeforePlay = s.states.size();
        s.player.play(new Pln().note(0, 300, 74, 70, 0).performance(), 0);
        s.at(610);
        s.at(2000);
        boolean sawStaleStopAfterPlay = false;
        for (int i = statesBeforePlay; i < s.states.size(); i++) {
            if ("Đã dừng".equals(s.states.get(i))) sawStaleStopAfterPlay = true;
        }
        check(!sawStaleStopAfterPlay, "Stale stop IDLE must not fire after new play took ownership");
        int release = firstIndex(s.sent(), 0x80, 61, 0), next = firstIndex(s.sent(), 0x90, 74, 0);
        check(release >= 0 && next > release, "New piece starts after stop cleanup drained");
        silent(s.transport.acknowledged, "stopThenImmediatePlay");
    }

    private static void pausedSeekUpdatesPractice() throws Exception {
        Performance perf = scale();
        com.alittlewin.pianolink.practice.PracticeSession ps =
                new com.alittlewin.pianolink.practice.PracticeSession(perf, 1, com.alittlewin.pianolink.practice.PracticeSession.MODE_WAIT);
        Session s = new Session();
        s.player.setPractice(ps);
        s.player.play(perf, 0);
        s.at(200);
        s.player.pause();
        s.at(250);
        // Seek while paused to 2.0 s (note index 4 = pitch 64 on part 0 at t=2.0s)
        s.player.seek(2_000_000);
        s.at(260);
        check(ps.gateUs() == 2_000_000L, "Paused seek advances practice gate to 2.0s");
        s.player.stop();
        s.at(1000);
    }

    /**
     * Plays every bundled score at 1.0x on the virtual BLE link (12 ms per write) and
     * records how late each message is submitted versus its score time.
     */
    private static void corpusThroughput() throws Exception {
        Path dir = Path.of("app/src/main/assets/library/notes");
        if (!Files.isDirectory(dir)) { System.out.println("SKIP corpus throughput: no library"); return; }
        long worst = 0; String worstId = ""; int pieces = 0; long late20 = 0, total = 0;
        List<String> report = new ArrayList<>();
        try (DirectoryStream<Path> files = Files.newDirectoryStream(dir, "*.pln")) {
            for (Path file : files) {
                PlnFile pln = PlnFile.parse(Files.readAllBytes(file));
                Performance p = Performance.fromVariant(pln.variants.get(0));
                Session s = new Session();
                s.player.play(p, 0);
                s.at(p.durationUs / 1000 + 5000);
                check(s.ended && s.states.get(s.states.size() - 1).equals("Đã phát xong"), "Corpus piece completes: " + file.getFileName());
                // Every scheduled Note On is sent exactly once, in order per pitch: match them exactly.
                List<List<Long>> scheduled = new ArrayList<>();
                for (int n = 0; n < 128; n++) scheduled.add(new ArrayList<>());
                for (int i = 0; i < p.size(); i++) if (p.kind[i] == Performance.NOTE_ON) scheduled.get(p.data1[i]).add(p.timeUs[i] / 1000);
                int[] seen = new int[128];
                long pieceWorst = 0;
                for (int k = 0; k < s.sent().size(); k++) {
                    byte[] m = s.sent().get(k);
                    if ((m[0] & 0xf0) != 0x90) continue;
                    long lateness = s.sentAt().get(k) - scheduled.get(m[1]).get(seen[m[1]]++);
                    check(lateness >= 0, "Never early");
                    pieceWorst = Math.max(pieceWorst, lateness);
                    if (lateness > 20) late20++;
                    total++;
                }
                for (int n = 0; n < 128; n++) check(seen[n] == scheduled.get(n).size(), "Every Note On sent once");
                silent(s.transport.acknowledged, file.getFileName().toString());
                pieces++;
                if (pieceWorst > worst) { worst = pieceWorst; worstId = file.getFileName().toString(); }
                report.add(pieceWorst + " " + file.getFileName());
            }
        }
        report.sort((a, c) -> Long.compare(Long.parseLong(c.split(" ")[0]), Long.parseLong(a.split(" ")[0])));
        System.out.println("CORPUS pieces=" + pieces + " noteOns=" + total + " late>20ms=" + late20
                + " worst=" + worst + "ms (" + worstId + ") top=" + report.subList(0, Math.min(5, report.size())));
    }
}
