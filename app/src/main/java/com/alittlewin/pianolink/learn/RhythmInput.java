package com.alittlewin.pianolink.learn;

/** Bounded, per-session mailbox; overflow fails closed rather than dropping a possible Note Off. */
final class RhythmInput {
    private final int[] events = new int[256];
    private int size;
    private volatile boolean closed;

    synchronized boolean offer(int status, int key, int value) {
        if (closed) return false;
        int type = status & 240;
        if (type != 0x80 && type != 0x90 && !(type == 0xb0 && key == 64)) return true;
        if (size == events.length) {
            close();
            return false;
        }
        events[size++] = status << 16 | key << 8 | value;
        return true;
    }

    synchronized void drain(RhythmMixer mixer) {
        for (int i = 0; i < size; i++) {
            int packed = events[i];
            mixer.midi(packed >>> 16, (packed >>> 8) & 255, packed & 255);
        }
        size = 0;
    }

    synchronized void close() {
        closed = true;
        size = 0;
    }

    boolean isClosed() { return closed; }
}
