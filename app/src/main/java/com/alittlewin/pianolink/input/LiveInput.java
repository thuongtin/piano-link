package com.alittlewin.pianolink.input;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * What the player is doing on the piano right now, built from the channel messages the
 * FP-30 sends: keys held, keys still sounding under the damper pedal, pedal positions and
 * a short history of played notes for the rising-notes view. All channels are merged.
 * Methods are synchronized; the MIDI thread feeds it and any thread may take a snapshot.
 */
public final class LiveInput {
    public static final int KEY_UP = 0;
    public static final int KEY_HELD = 1;
    /** Released but still sounding because the damper (or sostenuto) pedal is down. */
    public static final int KEY_SUSTAINED = 2;
    /** History kept for the rising-notes view. */
    public static final long HISTORY_NANOS = 12_000_000_000L;
    public static final int MAX_HISTORY = 600;

    /** One played note; [offNanos] is 0 while the key is held. Immutable. */
    public static final class Note {
        public final int pitch;
        public final int velocity;
        public final long onNanos;
        public final long offNanos;
        Note(int pitch, int velocity, long onNanos, long offNanos) {
            this.pitch = pitch; this.velocity = velocity; this.onNanos = onNanos; this.offNanos = offNanos;
        }
        public boolean held() { return offNanos == 0; }
    }

    /** Immutable view handed to the UI. */
    public static final class Snapshot {
        public static final Snapshot EMPTY = new Snapshot(new byte[128], new byte[128], 0, 0, 0,
                Collections.emptyList(), 0, 0, 0, 0, 0);
        private final byte[] state;
        private final byte[] velocity;
        public final int sustain;
        public final int sostenuto;
        public final int soft;
        /** Oldest first. */
        public final List<Note> notes;
        public final long noteCount;
        public final long firstNanos;
        public final long lastNanos;
        public final int lastVelocity;
        public final long version;

        Snapshot(byte[] state, byte[] velocity, int sustain, int sostenuto, int soft, List<Note> notes,
                 long noteCount, long firstNanos, long lastNanos, int lastVelocity, long version) {
            this.state = state; this.velocity = velocity; this.sustain = sustain; this.sostenuto = sostenuto;
            this.soft = soft; this.notes = notes; this.noteCount = noteCount; this.firstNanos = firstNanos;
            this.lastNanos = lastNanos; this.lastVelocity = lastVelocity; this.version = version;
        }
        public int state(int pitch) { return pitch < 0 || pitch > 127 ? KEY_UP : state[pitch]; }
        public int velocity(int pitch) { return pitch < 0 || pitch > 127 ? 0 : velocity[pitch]; }
        public boolean anySounding() {
            for (byte b : state) if (b != KEY_UP) return true;
            return false;
        }
        /** Pitches in the given state, ascending. */
        public int[] pitches(int wanted) {
            int n = 0;
            for (byte b : state) if (b == wanted) n++;
            int[] out = new int[n];
            n = 0;
            for (int p = 0; p < 128; p++) if (state[p] == wanted) out[n++] = p;
            return out;
        }
    }

    private final byte[] state = new byte[128];
    private final byte[] velocity = new byte[128];
    /** Keys caught by the sostenuto pedal when it went down. */
    private final boolean[] caught = new boolean[128];
    private final ArrayList<Note> history = new ArrayList<>();
    private int sustain;
    private int sostenuto;
    private int soft;
    private long noteCount;
    private long firstNanos;
    private long lastNanos;
    private int lastVelocity;
    private long version;

    /** Applies one channel message. Returns true when something visible changed. */
    public synchronized boolean accept(int status, int data1, int data2, long nowNanos) {
        int type = status & 0xf0;
        if (data1 < 0 || data1 > 127) return false;
        boolean changed;
        if (type == 0x90 && data2 > 0) changed = noteOn(data1, data2, nowNanos);
        else if (type == 0x80 || type == 0x90) changed = noteOff(data1, nowNanos);
        else if (type == 0xb0) changed = control(data1, data2, nowNanos);
        else return false;
        if (changed) version++;
        return changed;
    }

    private boolean noteOn(int pitch, int vel, long now) {
        close(pitch, now); // a repeated Note On without Note Off ends the previous one
        state[pitch] = KEY_HELD;
        velocity[pitch] = (byte) vel;
        history.add(new Note(pitch, vel, now, 0));
        if (noteCount == 0) firstNanos = now;
        noteCount++;
        lastNanos = now;
        lastVelocity = vel;
        prune(now);
        return true;
    }

    private boolean noteOff(int pitch, long now) {
        if (state[pitch] != KEY_HELD) return false;
        close(pitch, now);
        state[pitch] = (byte) (sustain >= 64 || (sostenuto >= 64 && caught[pitch]) ? KEY_SUSTAINED : KEY_UP);
        if (state[pitch] == KEY_UP) velocity[pitch] = 0;
        lastNanos = now;
        return true;
    }

    private boolean control(int controller, int value, long now) {
        switch (controller) {
            case 64:
                if (value == sustain) return false;
                sustain = value;
                if (sustain < 64) damp();
                return true;
            case 66:
                if (value == sostenuto) return false;
                boolean wasDown = sostenuto >= 64;
                sostenuto = value;
                if (!wasDown && value >= 64) {
                    for (int p = 0; p < 128; p++) caught[p] = state[p] != KEY_UP;
                } else if (wasDown && value < 64) {
                    Arrays.fill(caught, false);
                    damp();
                }
                return true;
            case 67:
                if (value == soft) return false;
                soft = value;
                return true;
            case 120: case 123: // all sound off / all notes off
                releaseAll(now);
                return true;
            default:
                return false;
        }
    }

    /** Lifts the dampers: keys not held (and not kept by sostenuto) stop sounding. */
    private void damp() {
        for (int p = 0; p < 128; p++) {
            if (state[p] != KEY_SUSTAINED) continue;
            if (sustain >= 64 || (sostenuto >= 64 && caught[p])) continue;
            state[p] = KEY_UP;
            velocity[p] = 0;
        }
    }

    private void close(int pitch, long now) {
        for (int i = history.size() - 1; i >= 0; i--) {
            Note n = history.get(i);
            if (n.pitch == pitch && n.held()) {
                history.set(i, new Note(n.pitch, n.velocity, n.onNanos, Math.max(now, n.onNanos + 1)));
                return;
            }
        }
    }

    private void prune(long now) {
        int drop = 0;
        while (drop < history.size()) {
            Note n = history.get(drop);
            boolean old = !n.held() && now - n.offNanos > HISTORY_NANOS;
            if (!old && history.size() - drop <= MAX_HISTORY) break;
            drop++;
        }
        if (drop > 0) history.subList(0, drop).clear();
    }

    /** Connection lost or All Notes Off: nothing is known to be held any more. */
    public synchronized void releaseAll(long now) {
        for (int p = 0; p < 128; p++) if (state[p] == KEY_HELD) close(p, now);
        Arrays.fill(state, (byte) KEY_UP);
        Arrays.fill(velocity, (byte) 0);
        Arrays.fill(caught, false);
        sustain = 0; sostenuto = 0; soft = 0;
        version++;
    }

    /** "Xóa": forget the history and the counters; keys still held stay lit. */
    public synchronized void clearHistory() {
        ArrayList<Note> open = new ArrayList<>();
        for (Note n : history) if (n.held()) open.add(n);
        history.clear();
        history.addAll(open);
        noteCount = 0; firstNanos = 0; lastNanos = 0; lastVelocity = 0;
        version++;
    }

    public synchronized Snapshot snapshot() {
        return new Snapshot(state.clone(), velocity.clone(), sustain, sostenuto, soft,
                Collections.unmodifiableList(new ArrayList<>(history)), noteCount, firstNanos, lastNanos, lastVelocity, version);
    }
}
