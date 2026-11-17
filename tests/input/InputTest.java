package com.alittlewin.pianolink;

import com.alittlewin.pianolink.input.ChordName;
import com.alittlewin.pianolink.input.LiveInput;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Incoming BLE-MIDI decoding, the live key tracker and chord naming. */
public final class InputTest {
    private static int checks;

    public static void main(String[] args) {
        decoder();
        decoderRoundTrip();
        tracker();
        chords();
        System.out.println("PASS " + checks + " assertions; BLE-MIDI RX decoder, live input tracker, chord names");
    }

    private static List<String> decode(BleMidiCodec.ChannelDecoder d, int... bytes) {
        byte[] packet = new byte[bytes.length];
        for (int i = 0; i < bytes.length; i++) packet[i] = (byte) bytes[i];
        List<String> out = new ArrayList<>();
        d.accept(packet, (s, a, b) -> out.add(Integer.toHexString(s) + " " + a + " " + b));
        return out;
    }

    private static void decoder() {
        BleMidiCodec.ChannelDecoder d = new BleMidiCodec.ChannelDecoder();
        eq(List.of("90 60 100"), decode(d, 0x80, 0x81, 0x90, 60, 100), "single note on");
        // Two messages, each with its own timestamp and status.
        eq(List.of("90 60 100", "80 64 0"), decode(d, 0x80, 0x81, 0x90, 60, 100, 0x82, 0x80, 64, 0), "two messages");
        // Running status without a new timestamp, then with a new timestamp.
        eq(List.of("90 60 90", "90 64 80", "90 67 70"), decode(d, 0x80, 0x81, 0x90, 60, 90, 64, 80, 0x83, 67, 70), "running status");
        // Running status continues into the next packet.
        eq(List.of("90 72 50"), decode(d, 0x80, 0x84, 72, 50), "running status across packets");
        // Control change and a two-byte message (channel pressure).
        eq(List.of("b0 64 127", "d0 40 0"), decode(d, 0x80, 0x81, 0xb0, 64, 127, 0x81, 0xd0, 40), "cc and 2-byte");
        // Real-time byte between messages keeps running status.
        eq(List.of("d0 40 0", "d0 41 0"), decode(d, 0x80, 0x81, 0xd0, 40, 0x82, 0xf8, 0x83, 41), "real-time keeps status");
        // SysEx in one packet, followed by a note.
        eq(List.of("90 61 33"), decode(d, 0x80, 0x81, 0xf0, 0x41, 0x10, 0x00, 0x82, 0xf7, 0x83, 0x90, 61, 33), "sysex then note");
        // SysEx split across packets: continuation data must not be read as notes.
        eq(List.of(), decode(d, 0x80, 0x81, 0xf0, 0x41, 0x10), "sysex start");
        eq(List.of(), decode(d, 0x80, 0x12, 0x01, 0x00, 0x02, 0x13, 0x40), "sysex continuation");
        eq(List.of("80 61 0"), decode(d, 0x80, 0x01, 0x82, 0xf7, 0x83, 0x80, 61, 0), "sysex end then note");
        // After F7 there is no running status.
        eq(List.of(), decode(d, 0x80, 0x81, 0xf0, 0x41, 0x82, 0xf7), "sysex only");
        eq(List.of(), decode(d, 0x80, 0x81, 60, 70), "no status after sysex");
        // Broken packets are ignored and reset the state.
        eq(List.of(), decode(d, 0x00, 0x90, 60, 1), "bad header");
        eq(List.of(), decode(d, 0x80), "too short");
        // Timestamp at the end of a packet with nothing after it.
        eq(List.of("90 62 5"), decode(d, 0x80, 0x81, 0x90, 62, 5, 0x82), "trailing timestamp");
        // Other channels are passed through as-is.
        eq(List.of("93 50 20"), decode(d, 0x80, 0x81, 0x93, 50, 20), "channel 4");
    }

    /** Whatever the app's own encoder produces must decode back to the same messages. */
    private static void decoderRoundTrip() {
        Random r = new Random(7);
        BleMidiCodec.ChannelDecoder d = new BleMidiCodec.ChannelDecoder();
        for (int round = 0; round < 3000; round++) {
            java.util.ArrayDeque<byte[]> queue = new java.util.ArrayDeque<>();
            List<String> expected = new ArrayList<>();
            int count = 1 + r.nextInt(8);
            for (int i = 0; i < count; i++) {
                int kind = r.nextInt(3);
                int ch = r.nextInt(16);
                byte[] m = kind == 0 ? new byte[]{(byte) (0x90 | ch), (byte) r.nextInt(128), (byte) (1 + r.nextInt(127))}
                    : kind == 1 ? new byte[]{(byte) (0x80 | ch), (byte) r.nextInt(128), 0}
                    : new byte[]{(byte) (0xb0 | ch), (byte) (64 + r.nextInt(4)), (byte) r.nextInt(128)};
                queue.add(m);
                expected.add(Integer.toHexString(m[0] & 0xff) + " " + m[1] + " " + m[2]);
            }
            List<String> got = new ArrayList<>();
            while (!queue.isEmpty()) {
                List<byte[]> batch = BleMidiCodec.takePacket(queue, BleMidiCodec.DEFAULT_PAYLOAD);
                d.accept(BleMidiCodec.encodePacket(batch, r.nextInt(1 << 20)), (s, a, b) -> got.add(Integer.toHexString(s) + " " + a + " " + b));
            }
            eq(expected, got, "round trip " + round);
        }
    }

    private static void tracker() {
        LiveInput in = new LiveInput();
        eq(LiveInput.KEY_UP, in.snapshot().state(60), "starts up");
        check(in.accept(0x90, 60, 100, 1_000), "note on changes");
        LiveInput.Snapshot s = in.snapshot();
        eq(LiveInput.KEY_HELD, s.state(60), "held");
        eq(100, s.velocity(60), "velocity");
        eq(1L, s.noteCount, "count");
        eq(1, s.notes.size(), "history");
        check(s.notes.get(0).held(), "history open");
        // Note On with velocity 0 is a Note Off.
        check(in.accept(0x90, 60, 0, 2_000), "vel0 off");
        s = in.snapshot();
        eq(LiveInput.KEY_UP, s.state(60), "released");
        eq(2_000L, s.notes.get(0).offNanos, "history closed");
        check(!in.accept(0x80, 60, 0, 2_500), "double off ignored");

        // Damper pedal keeps released keys sounding until it goes up.
        in.accept(0xb0, 64, 127, 3_000);
        in.accept(0x90, 64, 80, 3_100);
        in.accept(0x80, 64, 0, 3_200);
        s = in.snapshot();
        eq(LiveInput.KEY_SUSTAINED, s.state(64), "sustained");
        eq(80, s.velocity(64), "sustained velocity kept");
        eq(127, s.sustain, "sustain value");
        // Half pedal (FP-30 sends continuous values): below 64 is up.
        in.accept(0xb0, 64, 40, 3_300);
        eq(LiveInput.KEY_UP, in.snapshot().state(64), "damped");
        eq(40, in.snapshot().sustain, "half pedal value");
        check(!in.accept(0xb0, 64, 40, 3_400), "same pedal value ignored");

        // Sostenuto keeps only the keys down when it was pressed.
        in.accept(0xb0, 64, 0, 3_500);
        in.accept(0x90, 48, 70, 4_000);
        in.accept(0xb0, 66, 127, 4_100);
        in.accept(0x90, 72, 70, 4_200);
        in.accept(0x80, 48, 0, 4_300);
        in.accept(0x80, 72, 0, 4_400);
        s = in.snapshot();
        eq(LiveInput.KEY_SUSTAINED, s.state(48), "sostenuto caught");
        eq(LiveInput.KEY_UP, s.state(72), "sostenuto not caught");
        in.accept(0xb0, 66, 0, 4_500);
        eq(LiveInput.KEY_UP, in.snapshot().state(48), "sostenuto released");

        // Soft pedal is only displayed.
        in.accept(0xb0, 67, 127, 4_600);
        eq(127, in.snapshot().soft, "soft");

        // Repeated Note On closes the previous history entry.
        in.accept(0x90, 50, 60, 5_000);
        in.accept(0x90, 50, 70, 5_100);
        s = in.snapshot();
        int open = 0;
        for (LiveInput.Note n : s.notes) if (n.pitch == 50 && n.held()) open++;
        eq(1, open, "one open note per key");
        eq(70, s.velocity(50), "latest velocity");

        // Chord helpers.
        in.accept(0x90, 54, 60, 5_200);
        int[] held = in.snapshot().pitches(LiveInput.KEY_HELD);
        eq("[50, 54]", java.util.Arrays.toString(held), "held pitches");

        // All Notes Off and connection loss release everything.
        in.accept(0xb0, 123, 0, 5_300);
        s = in.snapshot();
        check(!s.anySounding(), "all notes off");
        for (LiveInput.Note n : s.notes) check(!n.held(), "history closed on release");
        eq(0, s.soft, "pedals reset");

        // Old history is pruned; the cap holds.
        LiveInput big = new LiveInput();
        long t = 0;
        for (int i = 0; i < 2000; i++) {
            big.accept(0x90, 40 + i % 40, 64, t);
            big.accept(0x80, 40 + i % 40, 0, t + 1_000);
            t += 10_000_000; // 10 ms
        }
        s = big.snapshot();
        check(s.notes.size() <= LiveInput.MAX_HISTORY, "history cap");
        eq(2000L, s.noteCount, "count survives pruning");
        LiveInput gap = new LiveInput();
        gap.accept(0x90, 60, 64, 0);
        gap.accept(0x80, 60, 0, 1);
        gap.accept(0x90, 62, 64, LiveInput.HISTORY_NANOS + 10);
        eq(1, gap.snapshot().notes.size(), "old note pruned");
        // A held note is never pruned by age.
        LiveInput hold = new LiveInput();
        hold.accept(0x90, 60, 64, 0);
        hold.accept(0x90, 62, 64, LiveInput.HISTORY_NANOS * 3);
        eq(2, hold.snapshot().notes.size(), "held note kept");
        hold.clearHistory();
        s = hold.snapshot();
        eq(2, s.notes.size(), "clear keeps held");
        eq(0L, s.noteCount, "clear resets count");
        // Out-of-range data is ignored; program change is not tracked.
        check(!hold.accept(0x90, 200, 10, 1), "bad pitch");
        check(!hold.accept(0xc0, 5, 0, 1), "program change ignored");
    }

    private static void chords() {
        eq("C4", ChordName.noteName(60), "middle C");
        eq("A0", ChordName.noteName(21), "A0");
        eq("C8", ChordName.noteName(108), "C8");
        eq("Đô", ChordName.solfege(60), "solfege");
        eq("C4", ChordName.describe(new int[]{60}), "one note");
        eq("Quãng 5 đúng", ChordName.describe(new int[]{60, 67}), "fifth");
        eq("Quãng 3 trưởng", ChordName.describe(new int[]{60, 64}), "third");
        eq("Quãng 8 đúng", ChordName.describe(new int[]{48, 60}), "octave");
        eq("Quãng 3 thứ (kép)", ChordName.describe(new int[]{48, 63}), "compound");
        eq("C", ChordName.chord(new int[]{60, 64, 67}), "C major");
        eq("C", ChordName.chord(new int[]{48, 60, 64, 67, 72}), "C doubled");
        eq("Am", ChordName.chord(new int[]{57, 60, 64}), "A minor");
        eq("C/E", ChordName.chord(new int[]{52, 60, 67}), "first inversion");
        eq("C/G", ChordName.chord(new int[]{55, 60, 64}), "second inversion");
        eq("G7", ChordName.chord(new int[]{43, 59, 62, 65}), "G7");
        eq("G7", ChordName.chord(new int[]{43, 59, 65}), "G7 no fifth");
        eq("Cmaj7", ChordName.chord(new int[]{60, 64, 67, 71}), "Cmaj7");
        eq("Dm7", ChordName.chord(new int[]{50, 57, 60, 65}), "Dm7");
        eq("C6", ChordName.chord(new int[]{48, 64, 67, 69}), "C6 with C bass");
        eq("Am7", ChordName.chord(new int[]{45, 60, 64, 67}), "Am7 with A bass");
        eq("Bm7♭5", ChordName.chord(new int[]{47, 62, 65, 69}), "half diminished");
        eq("Bdim", ChordName.chord(new int[]{59, 62, 65}), "diminished");
        eq("Csus4", ChordName.chord(new int[]{60, 65, 67}), "sus4");
        eq("C5", ChordName.chord(new int[]{48, 55, 60}), "power chord");
        eq("E♭", ChordName.chord(new int[]{51, 55, 58}), "E flat");
        eq("F♯m", ChordName.chord(new int[]{54, 57, 61}), "F sharp minor");
        eq(null, ChordName.chord(new int[]{60, 61, 62}), "cluster");
        eq(null, ChordName.describe(new int[]{}), "nothing held");
    }

    private static void check(boolean ok, String what) {
        checks++;
        if (!ok) throw new AssertionError(what);
    }

    private static void eq(Object expected, Object actual, String what) {
        checks++;
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError(what + ": expected " + expected + " got " + actual);
        }
    }
}
