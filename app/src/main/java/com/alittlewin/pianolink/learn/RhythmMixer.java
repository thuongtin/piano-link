package com.alittlewin.pianolink.learn;

import java.util.Arrays;

/** Single render thread; original, band-limited piano synthesis. No external assets. */
final class RhythmMixer {
    static final int RATE = LocalClick.RATE;
    static final int POLYPHONY = 48;
    private static final double PIANO_GAIN = .34; // +6.02 dB versus .17, below the knee.
    private static final double PIANO_KNEE = .48;
    private static final double PIANO_ABOVE_KNEE = .14;
    private static final double CLICK_GAIN = .18;
    private static final int HARMONICS = 6;
    private static final int SIZE = 2048;
    private static final int MASK = SIZE - 1;
    private static final float[][] BODY = new float[HARMONICS + 1][SIZE];
    private static final float[][] HAMMER = new float[HARMONICS + 1][SIZE];

    static {
        double[] body = {0, .68, .19, .085, .028, .012, .005};
        double[] hammer = {0, 0, .12, .16, .12, .085, .06};
        for (int h = 1; h <= HARMONICS; h++) {
            for (int i = 0; i < SIZE; i++) {
                double phase = i * 2 * Math.PI / SIZE * h;
                BODY[h][i] = BODY[h - 1][i] + (float) (Math.sin(phase) * body[h]);
                HAMMER[h][i] = HAMMER[h - 1][i] + (float) (Math.sin(phase + (h % 2 == 0 ? .18 : -.12)) * hammer[h]);
            }
        }
    }

    private final Voice[] voices = new Voice[POLYPHONY];
    private final Voice[] tails = new Voice[POLYPHONY];
    private final boolean[] sustain = new boolean[16];
    private final int rate;
    private final int tailFrames;
    private final double gainStep;
    private final short[] weak, strong;
    private short[] click;
    private int clickPos;
    private long frame, origin, tick, next;
    private long lastBeatFrame = -1;
    private int bpm, beats, lastBeat;
    private double pianoGain, clickGain, targetPiano, targetClick;

    RhythmMixer() { this(RATE); }

    RhythmMixer(int rate) {
        this.rate = rate;
        tailFrames = Math.max(1, rate * 6 / 1000);
        gainStep = 1.0 / (rate * .004);
        weak = LocalClick.samples(false, rate);
        strong = LocalClick.samples(true, rate);
        click = weak;
        clickPos = weak.length;
        for (int i = 0; i < voices.length; i++) {
            voices[i] = new Voice();
            tails[i] = new Voice();
        }
    }

    void configure(int tempo, int meter, float piano, float metronome) {
        if (bpm == 0) { pianoGain = piano; clickGain = metronome; }
        if (tempo != bpm || meter != beats) {
            origin = next;
            tick = 0;
            bpm = tempo;
            beats = meter;
        }
        targetPiano = piano;
        targetClick = metronome;
    }

    static long beatFrame(long origin, long n, int bpm) { return beatFrame(origin, n, bpm, RATE); }

    static long beatFrame(long origin, long n, int bpm, int rate) {
        return origin + (n * (60L * rate) + bpm / 2) / bpm;
    }

    static boolean accent(int beat, int beats) {
        return beats > 1 && (beat == 0 || (beats == 6 && beat == 3));
    }

    long lastBeatFrame() { return lastBeatFrame; }
    int lastBeat() { return lastBeat; }

    void midi(int status, int pitch, int value) {
        int channel = status & 15;
        switch (status & 240) {
            case 0x90:
                if (value > 0) {
                    int selected = -1;
                    int rank = Integer.MAX_VALUE;
                    for (int i = 0; i < voices.length; i++) {
                        Voice v = voices[i];
                        if (v.active && v.channel == channel && v.pitch == pitch && v.held) v.held = false;
                        // Do not overwrite an audible steal tail during a burst if another slot is available.
                        int candidate = (v.active ? (v.held ? 2 : 1) : 0) + (tails[i].active ? 4 : 0);
                        if (candidate < rank || (candidate == rank && v.level() < voices[selected].level())) {
                            rank = candidate;
                            selected = i;
                        }
                    }
                    Voice voice = voices[selected];
                    if (voice.active && voice.age > 0 && !tails[selected].active) {
                        Voice tail = tails[selected];
                        tail.copyFrom(voice);
                        tail.fade = tailFrames;
                    }
                    voice.start(channel, pitch, value, rate);
                    return;
                }
                // Velocity-zero Note On is Note Off.
            case 0x80:
                for (Voice v : voices) if (v.channel == channel && v.pitch == pitch) v.held = false;
                break;
            case 0xb0:
                if (pitch == 64) sustain[channel] = value >= 64;
                break;
            default:
                break;
        }
    }

    void clearNotes() {
        Arrays.fill(sustain, false);
        for (Voice voice : voices) voice.active = false;
        for (Voice tail : tails) tail.active = false;
    }

    private double approach(double from, double to) {
        if (from < to) return Math.min(to, from + gainStep);
        return Math.max(to, from - gainStep);
    }

    void render(short[] out) {
        for (int i = 0; i < out.length; i++, frame++) {
            if (frame == next) {
                int beat = (int) (tick % beats);
                click = accent(beat, beats) ? strong : weak;
                clickPos = 0;
                lastBeat = beat + 1;
                lastBeatFrame = frame;
                next = beatFrame(origin, ++tick, bpm, rate);
            }
            double piano = 0.0;
            for (Voice v : voices) if (v.active) piano += v.sample(sustain[v.channel]);
            for (Voice v : tails) if (v.active) {
                piano += v.sample(sustain[v.channel]) * v.fade / tailFrames;
                if (--v.fade == 0) v.active = false;
            }
            double pulse = clickPos < click.length ? click[clickPos++] / 32768.0 : 0.0;
            pianoGain = approach(pianoGain, targetPiano);
            clickGain = approach(clickGain, targetClick);
            double body = piano * pianoGain * PIANO_GAIN;
            double excess = Math.abs(body) - PIANO_KNEE;
            // Static and linear below the knee; no lookahead, gain follower or click-side pumping.
            // For any polyphony, piano stays below .62 and click is at most .18.
            if (excess > 0) body = Math.copySign(
                PIANO_KNEE + excess * PIANO_ABOVE_KNEE / (PIANO_ABOVE_KNEE + excess), body);
            out[i] = (short) Math.round((body + pulse * clickGain * CLICK_GAIN) * Short.MAX_VALUE);
        }
    }

    private static final class Voice {
        int channel, pitch, age, fade;
        boolean active, held, releasing;
        double inc, detunedInc, phase, detuned, level, bright, decay, brightDecay, release, releaseDecay, attackStep;
        float[] body, hammer;

        void start(int ch, int key, int velocity, int rate) {
            channel = ch; pitch = key; age = 0; phase = 0; detuned = 0;
            double hz = 440.0 * Math.pow(2, (key - 69) / 12.0);
            inc = hz * SIZE / rate;
            detunedInc = inc * (1.0008 + Math.max(0, key - 48) * .000048);
            int harmonics = Math.min(HARMONICS, Math.max(1, (int) (SIZE * .46 / detunedInc)));
            body = BODY[harmonics]; hammer = HAMMER[harmonics];
            double speed = velocity / 127.0;
            level = Math.pow(speed, 1.48);
            bright = .16 + .66 * speed;
            decay = Math.exp(-1.0 / (rate * Math.max(.31, 2.75 - (key - 21) * .025)));
            brightDecay = Math.exp(-1.0 / (rate * Math.max(.028, .19 - (key - 36) * .0014)));
            releaseDecay = Math.exp(-1.0 / (rate * .024));
            attackStep = 1 / (rate * (.004 - speed * .0015));
            release = 1.0;
            active = held = true;
            releasing = false;
        }

        void copyFrom(Voice v) {
            channel = v.channel; pitch = v.pitch; age = v.age;
            active = v.active; held = v.held; releasing = v.releasing;
            inc = v.inc; detunedInc = v.detunedInc; phase = v.phase; detuned = v.detuned;
            level = v.level; bright = v.bright; decay = v.decay; brightDecay = v.brightDecay;
            release = v.release; releaseDecay = v.releaseDecay; attackStep = v.attackStep;
            body = v.body; hammer = v.hammer;
        }

        double level() { return active ? level * release : 0; }

        double sample(boolean pedal) {
            double attack = Math.min(1, age++ * attackStep);
            attack *= 2 - attack;
            double signal = .76 * wave(body, phase) + .24 * wave(body, detuned) + bright * wave(hammer, detuned);
            double out = signal * level() * attack;
            phase += inc;
            if (phase >= SIZE) phase -= SIZE;
            detuned += detunedInc;
            if (detuned >= SIZE) detuned -= SIZE;
            level *= decay;
            bright *= brightDecay;
            if (!held && !pedal) releasing = true;
            if (releasing) release *= releaseDecay;
            if (level() < .000035) active = false;
            return out;
        }

        static double wave(float[] table, double position) {
            int index = (int) position;
            double lo = table[index & MASK];
            return lo + (table[(index + 1) & MASK] - lo) * (position - index);
        }
    }
}
