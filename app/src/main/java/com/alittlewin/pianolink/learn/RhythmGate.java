package com.alittlewin.pianolink.learn;

/** Local audio ownership and MIDI availability are separate. The caller serializes link changes. */
public final class RhythmGate {
    public enum Link { OFFLINE, CONNECTING, READY, LOST }

    private boolean midiReady;

    public static boolean canStart(boolean playerIdle, boolean countingIn) {
        return playerIdle && !countingIn;
    }

    public static Link link(boolean ready, boolean connecting, boolean lost) {
        if (ready) return Link.READY;
        if (connecting) return Link.CONNECTING;
        return lost ? Link.LOST : Link.OFFLINE;
    }

    /** True only on a ready-to-not-ready edge; duplicate scan/error callbacks do not stop click-only sessions. */
    boolean updateMidiReady(boolean ready) {
        boolean lost = midiReady && !ready;
        midiReady = ready;
        return lost;
    }

    boolean acceptsMidi() { return midiReady; }
}
