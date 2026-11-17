package com.alittlewin.pianolink;

import android.os.SystemClock;
import com.alittlewin.pianolink.practice.LatencyEstimate;
import java.util.ArrayList;
import java.util.List;

/** Delay test: the estimate from click and key times, and the clicks the controller sends. */
public final class LatencyTest {
    private static int checks;
    private static void check(boolean value, String name) { if (!value) throw new AssertionError(name); checks++; }
    private static final long MS = 1_000_000L;

    public static void main(String[] args) {
        long[] beats = new long[12];
        for (int i = 0; i < beats.length; i++) beats[i] = (1000 + i * 750L) * MS;
        // Keys 90 ms after each click, a little uneven; the first four clicks are warm-up.
        int[] jitter = {40, -60, 200, 10, 5, -8, 12, 0, -5, 9, -3, 7};
        long[] keys = new long[beats.length];
        for (int i = 0; i < beats.length; i++) keys[i] = beats[i] + (90 + jitter[i]) * MS;
        LatencyEstimate.Result r = LatencyEstimate.estimate(beats, keys, 4);
        check(r.samples == 8, "warm-up skipped");
        check(Math.abs(r.ms - 92) <= 3, "median delay " + r.ms);
        check(r.usable(), "steady keys usable");

        LatencyEstimate.Result few = LatencyEstimate.estimate(beats, new long[]{keys[5], keys[6]}, 4);
        check(few.ms == -1 && !few.usable(), "too few keys");

        long[] doubled = new long[beats.length * 2];
        for (int i = 0; i < beats.length; i++) { doubled[2 * i] = keys[i]; doubled[2 * i + 1] = keys[i] + 30 * MS; }
        check(LatencyEstimate.estimate(beats, doubled, 4).samples == 8, "one key per click");

        long[] early = new long[beats.length];
        for (int i = 0; i < beats.length; i++) early[i] = beats[i] - 30 * MS;
        check(LatencyEstimate.estimate(beats, early, 4).ms == 0, "anticipation clamps to 0");

        long[] erratic = new long[beats.length];
        for (int i = 0; i < beats.length; i++) erratic[i] = beats[i] + ((i % 2 == 0) ? 0 : 300) * MS;
        check(!LatencyEstimate.estimate(beats, erratic, 4).usable(), "erratic keys not usable");

        // The controller: 6 clicks of C6 every 500 ms, keys struck 80 ms after each.
        BluetoothMidiTransport transport = new BluetoothMidiTransport();
        transport.clock.advanceTo(0);
        PlaybackController player = new PlaybackController(transport, (s, p, pos, d) -> { });
        List<long[]> done = new ArrayList<>();
        int[] progress = new int[1];
        player.startProbe(84, 6, 500, new PlaybackController.ProbeListener() {
            @Override public void onProbeBeat(int beat, int beatsTotal, int keyCount) { progress[0] = beat; }
            @Override public void onProbeDone(long[] b, long[] k, boolean completed) { if (completed) { done.add(b); done.add(k); } }
        });
        transport.clock.advanceTo(1);
        for (int i = 0; i < 6; i++) {
            long click = 600 + i * 500L;
            transport.clock.advanceTo(click + 5);
            player.keyPlayed(84, (click + 5) * MS); // echo of the click
            transport.clock.advanceTo(click + 80);
            player.keyPlayed(60, (click + 80) * MS);
        }
        transport.clock.advanceTo(6000);
        check(progress[0] == 6, "six clicks sent");
        check(done.size() == 2 && done.get(0).length == 6 && done.get(1).length == 6, "echoes ignored, keys kept");
        int ons = 0, offs = 0;
        for (byte[] m : transport.acknowledged) {
            if ((m[0] & 0xf0) == 0x90 && m[1] == 84) ons++;
            if ((m[0] & 0xf0) == 0x80 && m[1] == 84) offs++;
        }
        check(ons == 6 && offs >= 6, "every click released");
        check(LatencyEstimate.estimate(done.get(0), done.get(1), 0).ms == 80, "controller times give 80 ms");
        System.out.println("LatencyTest: " + checks + " checks passed");
    }
}
