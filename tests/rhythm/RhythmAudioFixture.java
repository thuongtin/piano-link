package com.alittlewin.pianolink.learn;

import java.io.DataOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import javax.sound.midi.MidiEvent;
import javax.sound.midi.MidiSystem;
import javax.sound.midi.Sequence;
import javax.sound.midi.ShortMessage;
import javax.sound.midi.Track;

/** Original repeatable MIDI input, offline PCM renderer and signal metrics. */
public final class RhythmAudioFixture {
    private static void event(Track track, long ms, int status, int key, int value) throws Exception {
        ShortMessage message = new ShortMessage();
        message.setMessage(status, key, value);
        track.add(new MidiEvent(message, ms));
    }

    private static void chord(Track track, int at, int[] notes, int vel, int duration) throws Exception {
        for (int i = 0; i < notes.length; i++) {
            event(track, at + i * 4, 0x90, notes[i], vel);
            event(track, at + duration + i * 4, 0x80, notes[i], 0);
        }
    }

    private static void writeMidi(Path path) throws Exception {
        // 500 ticks per quarter, default 120 BPM: 1 tick per millisecond.
        Sequence midi = new Sequence(Sequence.PPQ, 500);
        Track t = midi.createTrack();
        chord(t, 250, new int[]{48, 55, 60, 64}, 70, 400);
        chord(t, 750, new int[]{50, 57, 62, 65}, 103, 400);
        event(t, 1150, 0xb0, 64, 127);
        chord(t, 1250, new int[]{43, 55, 59, 62, 67}, 90, 230);
        for (int i = 0; i < 12; i++) chord(t, 1550 + 109 * i, new int[]{64 + i % 4 * 3}, 50 + 6 * i, 63);
        event(t, 3000, 0xb0, 64, 0);
        // Full-velocity cluster coincides with the metronome downbeat; pedal retains notes.
        event(t, 3999, 0xb0, 64, 127);
        for (int i = 0; i < 48; i++) {
            event(t, 4000, 0x90, 36 + i, 127);
            event(t, 4160, 0x80, 36 + i, 0);
        }
        chord(t, 4300, new int[]{48, 52, 55, 60, 64, 67, 72, 76, 79, 84}, 106, 220);
        event(t, 4750, 0xb0, 64, 0);
        chord(t, 5250, new int[]{41, 53, 60, 65, 69}, 68, 420);
        if (MidiSystem.write(midi, 0, path.toFile()) <= 0) throw new AssertionError("MIDI write");
    }

    private static void writeLevelMidi(Path path) throws Exception {
        Sequence midi = new Sequence(Sequence.PPQ, 500);
        Track t = midi.createTrack();
        chord(t, 500, new int[]{60}, 99, 1100);
        chord(t, 2500, new int[]{60}, 100, 1100);
        event(t, 3980, 0xb0, 64, 127);
        chord(t, 4000, new int[]{36, 48, 55, 60, 64, 67, 72}, 100, 370);
        chord(t, 4750, new int[]{41, 53, 60, 65, 69, 74, 77}, 100, 380);
        event(t, 5920, 0xb0, 64, 0);
        for (int channel = 0; channel < 16; channel++) {
            event(t, 7999, 0xb0 | channel, 64, 127);
            for (int i = 0; i < 3; i++) {
                event(t, 8000, 0x90 | channel, 40, 127);
                event(t, 8330, 0x80 | channel, 40, 0);
            }
            event(t, 9430, 0xb0 | channel, 64, 0);
        }
        if (MidiSystem.write(midi, 0, path.toFile()) <= 0) throw new AssertionError("MIDI write");
    }

    private static void littleInt(DataOutputStream out, int n) throws Exception { out.writeInt(Integer.reverseBytes(n)); }
    private static void littleShort(DataOutputStream out, int n) throws Exception { out.writeShort(Short.reverseBytes((short) n)); }

    private static void render(Path midi, Path wave, boolean level) throws Exception {
        Track events = MidiSystem.getSequence(midi.toFile()).getTracks()[0];
        RhythmMixer mixer = new RhythmMixer();
        mixer.configure(120, 4, 1, level ? 0 : 1);
        int pos = 0, event = 0, peak = 0, clipped = 0, stressPeak = 0, delta = 0, last = 0;
        final int rate = RhythmMixer.RATE, frames = rate * (level ? 11 : 7);
        try (DataOutputStream out = new DataOutputStream(Files.newOutputStream(wave))) {
            out.writeBytes("RIFF"); littleInt(out, 36 + frames * 2); out.writeBytes("WAVEfmt ");
            littleInt(out, 16); littleShort(out, 1); littleShort(out, 1);
            littleInt(out, rate); littleInt(out, rate * 2); littleShort(out, 2); littleShort(out, 16);
            out.writeBytes("data"); littleInt(out, frames * 2);
            while (pos < frames) {
                // Mute click for the two solo windows; enable at 3.75 s before the chord.
                if (level && pos == rate * 15 / 4) mixer.configure(120, 4, 1, 1);
                while (event < events.size() && events.get(event).getTick() * rate / 1000 == pos) {
                    if (events.get(event++).getMessage() instanceof ShortMessage m) {
                        mixer.midi(m.getStatus(), m.getData1(), m.getData2());
                    }
                }
                int next = event >= events.size() ? frames : (int) (events.get(event).getTick() * rate / 1000);
                if (level && pos < rate * 15 / 4) next = Math.min(next, rate * 15 / 4);
                short[] block = new short[Math.min(240, Math.min(next, frames) - pos)];
                mixer.render(block);
                for (short s : block) {
                    int abs = Math.abs((int) s);
                    peak = Math.max(peak, abs);
                    if (s == Short.MIN_VALUE || s == Short.MAX_VALUE) clipped++;
                    if (pos / (double) rate >= 4 && pos / (double) rate < 4.75) {
                        stressPeak = Math.max(stressPeak, abs);
                        delta = Math.max(delta, Math.abs(s - last));
                    }
                    littleShort(out, s);
                    last = s;
                    pos++;
                }
            }
        }
        System.out.printf(Locale.ROOT, "rate=%d frames=%d peak=%d peakDbFS=%.2f clipped=%d denseChordPeak=%d maxStressDelta=%d%n",
            rate, frames, peak, 20 * Math.log10(peak / 32768.0), clipped, stressPeak, delta);
        System.out.printf(Locale.ROOT, "stealInstantError=%d (PCM units, same state with vs without replacement)%n",
            stealInstantError());
    }

    static int stealInstantError() {
        RhythmMixer tested = new RhythmMixer();
        RhythmMixer control = new RhythmMixer();
        for (RhythmMixer mixer : new RhythmMixer[]{tested, control}) {
            mixer.configure(80, 4, 1, 0);
            for (int i = 0; i < RhythmMixer.POLYPHONY; i++) mixer.midi(0x90, 40 + i, i == 0 ? 55 : 103);
            mixer.midi(0xb0, 64, 127);
            mixer.midi(0x80, 40, 0);
            mixer.render(new short[3_456]);
        }
        tested.midi(0x90, 96, 127);
        short[] replaced = new short[1], unchanged = new short[1];
        tested.render(replaced);
        control.render(unchanged);
        return Math.abs(replaced[0] - unchanged[0]);
    }

    public static void main(String[] args) throws Exception {
        switch (args[0]) {
            case "midi" -> writeMidi(Path.of(args[1]));
            case "level-midi" -> writeLevelMidi(Path.of(args[1]));
            case "render", "level-render" -> render(Path.of(args[1]), Path.of(args[2]), args[0].equals("level-render"));
            default -> throw new IllegalArgumentException(args[0]);
        }
    }
}
