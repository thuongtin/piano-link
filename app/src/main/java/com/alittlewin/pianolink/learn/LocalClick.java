package com.alittlewin.pianolink.learn;

/** The same synthesized click for static lesson playback and the live audio stream. */
final class LocalClick {
    static final int RATE = 48_000;

    static short[] samples(boolean accent) {
        return samples(accent, RATE);
    }

    static short[] samples(boolean accent, int rate) {
        double hz = accent ? 1760.0 : 1175.0;
        double gain = accent ? 0.9 : 0.6;
        short[] pcm = new short[rate * 45 / 1000];
        for (int i = 0; i < pcm.length; i++) {
            double t = i / (double) rate;
            double attack = Math.min(1.0, i / (rate * 0.001));
            pcm[i] = (short) (Math.sin(2 * Math.PI * hz * t) * Math.exp(-t * 90)
                    * attack * gain * Short.MAX_VALUE);
        }
        return pcm;
    }
}
