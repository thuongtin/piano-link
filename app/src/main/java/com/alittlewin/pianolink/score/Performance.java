package com.alittlewin.pianolink.score;

import com.alittlewin.pianolink.midi.MidiFile;
import java.util.ArrayList;
import java.util.List;

/**
 * Immutable, sorted list of the only messages the player may send: note on,
 * note off, and the pedal controllers 64/66/67. Channel is assigned at send
 * time, so a performance never carries Program Change, volume, bank select,
 * SysEx or any other setting that would silently change the instrument.
 */
public final class Performance {
    public static final int NOTE_OFF = 0;
    public static final int CONTROL = 1;
    public static final int NOTE_ON = 2;
    public static final int MAX_PARTS = 16;

    public final long[] timeUs;
    public final byte[] kind;
    public final byte[] data1;
    public final byte[] data2;
    /** Part index: hand for scores (0 right, 1 left), MTrk index for MIDI files. */
    public final byte[] part;
    public final long durationUs;
    public final int partCount;
    /** Counts of messages removed by the safety policy (MIDI files only). */
    public final int droppedMessages;

    private Performance(List<long[]> rows, long durationUs, int partCount, int dropped) {
        rows.sort((a, b) -> a[0] != b[0] ? Long.compare(a[0], b[0])
                : a[1] != b[1] ? Long.compare(a[1], b[1]) : Long.compare(a[5], b[5]));
        int n = rows.size();
        timeUs = new long[n]; kind = new byte[n]; data1 = new byte[n]; data2 = new byte[n]; part = new byte[n];
        for (int i = 0; i < n; i++) {
            long[] r = rows.get(i);
            timeUs[i] = r[0]; kind[i] = (byte) r[1]; data1[i] = (byte) r[2]; data2[i] = (byte) r[3]; part[i] = (byte) r[4];
        }
        this.durationUs = durationUs;
        this.partCount = partCount;
        this.droppedMessages = dropped;
    }

    public int size() { return timeUs.length; }

    /** First event index whose time is at or after {@code us}. */
    public int indexAt(long us) {
        int lo = 0, hi = timeUs.length;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (timeUs[mid] < us) lo = mid + 1; else hi = mid;
        }
        return lo;
    }

    /** Sounding notes of one PLN variant. Tie continuations only drive the highlight. */
    public static Performance fromVariant(PlnFile.Variant v) {
        List<long[]> rows = new ArrayList<>(v.noteCount() * 2);
        long end = v.durationMs * 1000L;
        for (int i = 0; i < v.noteCount(); i++) {
            if (!v.sounds(i)) continue;
            long on = v.onMs[i] * 1000L, off = (v.onMs[i] + (long) v.soundMs[i]) * 1000L;
            rows.add(new long[]{on, NOTE_ON, v.pitch[i], v.velocity[i], v.hand[i], i});
            rows.add(new long[]{off, NOTE_OFF, v.pitch[i], 0, v.hand[i], i});
            end = Math.max(end, off);
        }
        return new Performance(rows, end, 2, 0);
    }

    /** Applies the playback policy to a parsed SMF. Channels are merged at send time. */
    public static Performance fromSong(MidiFile.Song song) {
        List<long[]> rows = new ArrayList<>(song.events.size());
        int dropped = 0, maxTrack = 0;
        long order = 0;
        for (MidiFile.Event e : song.events) {
            int status = e.message[0] & 0xf0;
            int track = Math.min(e.track, MAX_PARTS - 1);
            if (status == 0x90 && e.message[2] != 0) {
                rows.add(new long[]{e.timeMicros, NOTE_ON, e.message[1], e.message[2], track, order++});
            } else if (status == 0x80 || status == 0x90) {
                rows.add(new long[]{e.timeMicros, NOTE_OFF, e.message[1], 0, track, order++});
            } else if (status == 0xb0 && isPedal(e.message[1])) {
                rows.add(new long[]{e.timeMicros, CONTROL, e.message[1], e.message[2], track, order++});
            } else {
                dropped++;
                continue;
            }
            maxTrack = Math.max(maxTrack, track);
        }
        return new Performance(rows, song.durationMicros, maxTrack + 1, dropped);
    }

    public static boolean isPedal(int controller) { return controller == 64 || controller == 66 || controller == 67; }

    /** Latest value of each pedal controller (slots 64, 66, 67) strictly before {@code index}; -1 if never set. */
    public int[] pedalValuesBefore(int index) {
        int[] state = {-1, -1, -1};
        int found = 0;
        for (int i = Math.min(index, timeUs.length) - 1; i >= 0 && found < 3; i--) {
            if (kind[i] != CONTROL) continue;
            int slot = pedalSlot(data1[i]);
            if (state[slot] < 0) { state[slot] = data2[i]; found++; }
        }
        return state;
    }

    public static int pedalSlot(int controller) { return controller == 64 ? 0 : controller == 66 ? 1 : 2; }
    public static int pedalController(int slot) { return slot == 0 ? 64 : slot == 1 ? 66 : 67; }
}
