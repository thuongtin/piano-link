package com.alittlewin.pianolink.learn;

public final class RhythmTest {
    private static void check(boolean ok, String failure) {
        if (!ok) throw new AssertionError(failure);
    }

    private static RhythmMixer setup(float piano, float click) {
        RhythmMixer mixer = new RhythmMixer();
        mixer.configure(137, 6, piano, click);
        return mixer;
    }

    private static double energy(RhythmMixer mixer, int frames) {
        short[] block = new short[frames];
        mixer.render(block);
        double total = 0;
        for (short value : block) total += (double) value * value;
        return total / frames;
    }

    private static void scheduler() {
        double worst = 0;
        for (int bpm = 40; bpm <= 208; bpm++) {
            long n = bpm * 60L;
            check(RhythmMixer.beatFrame(0, n, bpm) == RhythmMixer.RATE * 3600L, "hour drift");
            for (int i = 0; i < n; i++) {
                double exact = i * (60.0 * RhythmMixer.RATE) / bpm;
                worst = Math.max(worst, Math.abs(RhythmMixer.beatFrame(0, i, bpm) - exact));
            }
        }
        check(worst <= 0.500001, "frame quantization");
        short[] pcm = new short[RhythmMixer.RATE * 20];
        setup(0, 1).render(pcm);
        int found = 0;
        for (int i = 1; i < pcm.length - 1; i++) {
            if (pcm[i - 1] == 0 && pcm[i] != 0 && (i < 10 || zeroBefore(pcm, i - 1))) {
                check(i == RhythmMixer.beatFrame(0, found, 137) + 1, "rendered pulse onset");
                found++;
            }
        }
        check(found == 46, "nonintegral tempo pulse count");
        check(RhythmMixer.accent(0, 6) && RhythmMixer.accent(3, 6)
            && !RhythmMixer.accent(2, 6) && !RhythmMixer.accent(0, 1), "meter accent");
        RhythmMixer transition = setup(0, 1);
        transition.render(new short[240]);
        int next = (int) RhythmMixer.beatFrame(0, 1, 137);
        transition.configure(120, 4, 0, 1);
        short[] changed = new short[next + 24_000 + 4 - 240];
        transition.render(changed);
        check(changed[next - 240] == 0 && changed[next - 239] != 0, "anchored transition");
        check(changed[next + 24000 - 239] != 0, "new tempo interval");
        System.out.printf(java.util.Locale.ROOT,
            "PASS scheduler: 40..208 BPM, 1h endpoint exact, max error %.2f frame, %d rendered pulses, tempo transition%n", worst, found);
    }

    private static boolean zeroBefore(short[] pcm, int index) {
        return index >= 32 && pcm[index - 32] == 0 && pcm[index - 16] == 0 && pcm[index - 8] == 0;
    }

    private static void mixer() {
        RhythmMixer quiet = setup(1, 0);
        RhythmMixer loud = setup(1, 0);
        quiet.midi(0x90, 60, 35);
        loud.midi(0x90, 60, 110);
        check(energy(loud, 4096) > energy(quiet, 4096) * 4, "velocity");
        loud.midi(0x91, 64, 100);
        loud.midi(0xb1, 64, 127);
        loud.midi(0x90, 60, 0);
        loud.midi(0x81, 64, 0);
        energy(loud, 12_000);
        check(energy(loud, 4096) > 1000, "sustain persists on its channel");
        loud.midi(0xb1, 64, 0);
        energy(loud, 12_000);
        check(energy(loud, 4096) == 0, "release clears the tail");
        RhythmMixer solo = setup(1, 0);
        RhythmMixer chord = setup(1, 0);
        solo.midi(0x90, 60, 100);
        chord.midi(0x90, 60, 100);
        chord.midi(0x90, 67, 100);
        check(energy(chord, 4096) > energy(solo, 4096) * 1.5, "polyphonic energy");
        chord.midi(0x80, 60, 0);
        energy(chord, 12_000);
        check(energy(chord, 4096) > 1000, "releasing one note does not cut the chord");
        chord.clearNotes();
        check(energy(chord, 240) == 0, "all notes cleared");
        RhythmMixer click = setup(0, 1);
        RhythmMixer clickWithNote = setup(0, 1);
        clickWithNote.midi(0x90, 67, 127);
        check(energy(click, 240) == energy(clickWithNote, 240), "gain buses independent");
        check(energy(setup(0, 0), 240) == 0, "both muted");
        System.out.println("PASS mixer: velocity, chords, individual release, channel sustain, independent gains, clear");
    }

    private static void lifecycle() {
        RhythmInput old = new RhythmInput();
        RhythmMixer mixer = setup(1, 0);
        check(old.offer(0x90, 60, 127), "offer before stop");
        old.close();
        check(!old.offer(0x90, 64, 127), "late callbacks fenced");
        old.drain(mixer);
        check(energy(mixer, 240) == 0, "queued events discarded on stop");
        RhythmInput fresh = new RhythmInput();
        fresh.offer(0xb0, 7, 127);
        fresh.offer(0x90, 60, 127);
        fresh.drain(mixer);
        check(energy(mixer, 240) > 0, "fresh session can play");
        for (int i = 0; i < 256; i++) check(fresh.offer(0x90, 60, 100), "mailbox capacity");
        check(!fresh.offer(0x80, 60, 0) && fresh.isClosed(), "overflow aborts whole session");
        System.out.println("PASS mailbox lifecycle: stop, stale input, restart and overflow");
    }

    private static void connectionGating() {
        RhythmGate gate = new RhythmGate();
        check(RhythmGate.link(false, false, false) == RhythmGate.Link.OFFLINE, "offline offers connect");
        check(RhythmGate.canStart(true, false), "offline click can start");
        check(!gate.updateMidiReady(false) && !gate.acceptsMidi(), "offline rejects MIDI without stopping click");
        check(RhythmGate.link(false, true, false) == RhythmGate.Link.CONNECTING, "connecting status");
        check(!gate.updateMidiReady(false) && !gate.acceptsMidi(), "connecting leaves click running");
        check(RhythmGate.link(true, false, false) == RhythmGate.Link.READY, "ready status");
        check(!gate.updateMidiReady(true) && gate.acceptsMidi(), "ready adds MIDI to an active click");
        check(gate.updateMidiReady(false) && !gate.acceptsMidi(), "loss stops session and rejects stale MIDI");
        check(RhythmGate.link(false, false, true) == RhythmGate.Link.LOST, "lost offers reconnect");
        check(!gate.updateMidiReady(false) && RhythmGate.canStart(true, false), "restart click after loss; duplicate errors do not stop it");
        check(!gate.updateMidiReady(true) && gate.acceptsMidi(), "reconnect is not a stop or start event");
        check(!RhythmGate.canStart(false, false), "active or paused score owns playback");
        check(!RhythmGate.canStart(true, true), "count-in owns local click");
        System.out.println("PASS connection gating: offline, connecting, ready, lost, duplicate error, reconnect, playback conflict");
    }

    private static void continuityAndRate() {
        check(RhythmAudioFixture.stealInstantError() <= 1, "voice replacement does not jump");
        RhythmMixer muted = setup(1, 0);
        RhythmMixer reference = setup(1, 0);
        for (RhythmMixer mixer : new RhythmMixer[] {muted, reference}) {
            mixer.midi(0x90, 48, 127);
            mixer.render(new short[830]);
        }
        muted.configure(137, 6, 0, 0);
        short[] a = new short[1], b = new short[1];
        muted.render(a);
        reference.render(b);
        check(Math.abs(a[0] - b[0]) <= Math.ceil(Math.abs((int) b[0]) / 192.0) + 1,
            "gain change is ramped, first sample moves at most one ramp step");
        muted.render(new short[192]);
        check(energy(muted, 240) == 0, "gain reaches mute after its 4 ms ramp");
        RhythmMixer at441 = new RhythmMixer(44_100);
        at441.configure(137, 4, 0, 1);
        at441.render(new short[19_500]);
        check(at441.lastBeat() == 2 && at441.lastBeatFrame() == RhythmMixer.beatFrame(0, 1, 137, 44_100),
            "44.1 kHz uses actual frame clock");
        System.out.println("PASS audio continuity: steal tail, gain slew, full mute, 44.1 kHz beat clock");
    }

    private static void pianoLevelAndHeadroom() {
        int loudestSolo = 0;
        for (int note = 21; note <= 108; note++) {
            RhythmMixer full = setup(1, 0);
            RhythmMixer half = setup(.5f, 0);
            full.midi(0x90, note, 127);
            half.midi(0x90, note, 127);
            short[] a = new short[4800], b = new short[4800];
            full.render(a);
            half.render(b);
            for (int i = 0; i < a.length; i++) {
                loudestSolo = Math.max(loudestSolo, Math.abs((int) a[i]));
                check(Math.abs(a[i] - 2 * b[i]) <= 1, "full-scale solo stays linear across piano range");
            }
        }
        RhythmMixer piano = setup(1, 0);
        RhythmMixer click = setup(0, 1);
        RhythmMixer mix = setup(1, 1);
        for (RhythmMixer m : new RhythmMixer[]{piano, mix}) {
            for (int ch = 0; ch < 16; ch++) {
                m.midi(0xb0 | ch, 64, 127);
                for (int i = 0; i < 3; i++) m.midi(0x90 | ch, 40, 127);
            }
        }
        short[] a = new short[48000], b = new short[48000], c = new short[48000];
        piano.render(a);
        click.render(b);
        mix.render(c);
        int peak = 0;
        for (int i = 0; i < a.length; i++) {
            peak = Math.max(peak, Math.abs((int) c[i]));
            check(Math.abs(c[i] - a[i] - b[i]) <= 1, "click does not duck piano");
        }
        check(peak <= Math.round(.80 * Short.MAX_VALUE), "worst phase-aligned voices plus click reserve headroom");
        System.out.printf("PASS piano level: linear solo keys 21..108, solo peak=%d, phase-aligned 48 voices+click peak=%d, independent buses%n",
            loudestSolo, peak);
    }

    private static void benchmark() {
        RhythmMixer mixer = setup(1, 1);
        short[] block = new short[240];
        for (int i = 0; i < 500; i++) {
            if (i % 10 == 0) for (int j = 0; j < RhythmMixer.POLYPHONY; j++) mixer.midi(0x90, 36 + j, 127);
            mixer.render(block);
        }
        long[] times = new long[1000];
        long start = System.nanoTime();
        for (int i = 0; i < times.length; i++) {
            if (i % 10 == 0) for (int j = 0; j < RhythmMixer.POLYPHONY; j++) mixer.midi(0x90, 36 + j, 127);
            long blockStart = System.nanoTime();
            mixer.render(block);
            times[i] = System.nanoTime() - blockStart;
            for (short sample : block) check(Math.abs((int) sample) < Short.MAX_VALUE, "mixer clips");
        }
        double elapsedMs = (System.nanoTime() - start) / 1e6;
        java.util.Arrays.sort(times);
        System.out.printf(java.util.Locale.ROOT,
            "PASS host render: 48 voices, 5 s PCM in %.1f ms, block p95 %.3f ms, max %.3f ms (5 ms budget)%n",
            elapsedMs, times[949] / 1e6, times[999] / 1e6);
    }

    public static void main(String[] args) {
        scheduler();
        mixer();
        lifecycle();
        connectionGating();
        continuityAndRate();
        pianoLevelAndHeadroom();
        benchmark();
    }
}
