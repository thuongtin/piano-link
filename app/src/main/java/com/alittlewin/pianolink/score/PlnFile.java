package com.alittlewin.pianolink.score;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Strict reader for the PLN1 note timeline (docs/FORMAT-PLN.md). */
public final class PlnFile {
    public static final int FLAG_TIE_CONTINUATION = 1;
    public static final int FLAG_GRACE = 2;
    public static final int FLAG_CROSS_STAFF = 4;
    public static final int HAND_RIGHT = 0;
    public static final int HAND_LEFT = 1;
    private static final int MAX_BYTES = 8 * 1024 * 1024;
    private static final int MAX_NOTES = 200_000;
    private static final long MAX_MS = 60L * 60 * 1000;

    public final List<String> ids;
    public final List<Variant> variants;

    private PlnFile(List<String> ids, List<Variant> variants) {
        this.ids = Collections.unmodifiableList(ids);
        this.variants = Collections.unmodifiableList(variants);
    }

    public static final class Variant {
        public final String name;
        public final long durationMs;
        /** Parallel arrays, sorted by onMs. */
        public final int[] onMs, durMs, soundMs, idIndex;
        public final byte[] pitch, velocity, hand, flags;
        public final int[] measureMs, measureIdIndex, measureNumber;

        Variant(String name, long durationMs, int noteCount, int measureCount) {
            this.name = name; this.durationMs = durationMs;
            onMs = new int[noteCount]; durMs = new int[noteCount]; soundMs = new int[noteCount]; idIndex = new int[noteCount];
            pitch = new byte[noteCount]; velocity = new byte[noteCount]; hand = new byte[noteCount]; flags = new byte[noteCount];
            measureMs = new int[measureCount]; measureIdIndex = new int[measureCount]; measureNumber = new int[measureCount];
        }
        public int noteCount() { return onMs.length; }
        public int measureCount() { return measureMs.length; }
        public boolean sounds(int i) { return (flags[i] & FLAG_TIE_CONTINUATION) == 0; }
    }

    public Variant variant(String name) {
        for (Variant v : variants) if (v.name.equals(name)) return v;
        return null;
    }

    public static PlnFile parse(byte[] data) throws IOException {
        if (data == null || data.length > MAX_BYTES) throw bad("PLN missing or larger than 8 MiB");
        Reader in = new Reader(data);
        if (in.u8() != 'P' || in.u8() != 'L' || in.u8() != 'N' || in.u8() != '1') throw bad("Bad PLN magic");
        long idCount = in.u32();
        if (idCount > MAX_NOTES * 2L) throw bad("Too many ids");
        List<String> ids = new ArrayList<>((int) idCount);
        for (int i = 0; i < idCount; i++) {
            int len = in.u16();
            in.require(len);
            ids.add(new String(data, in.position, len, StandardCharsets.UTF_8));
            in.position += len;
        }
        int variantCount = in.u8();
        if (variantCount < 1 || variantCount > 2) throw bad("Variant count must be 1 or 2");
        List<Variant> variants = new ArrayList<>(variantCount);
        for (int v = 0; v < variantCount; v++) {
            int nameLen = in.u8();
            in.require(nameLen);
            String name = new String(data, in.position, nameLen, StandardCharsets.US_ASCII);
            in.position += nameLen;
            if (!name.equals("repeat") && !name.equals("norep")) throw bad("Unknown variant " + name);
            for (Variant existing : variants) if (existing.name.equals(name)) throw bad("Duplicate variant");
            long durationMs = in.u32();
            if (durationMs > MAX_MS) throw bad("Duration exceeds 60 minutes");
            long noteCount = in.u32();
            if (noteCount > MAX_NOTES) throw bad("Too many notes");
            in.require((int) noteCount * 20);
            int[] on = new int[(int) noteCount], dur = new int[(int) noteCount], sound = new int[(int) noteCount], idx = new int[(int) noteCount];
            byte[] pitch = new byte[(int) noteCount], vel = new byte[(int) noteCount], hand = new byte[(int) noteCount], flags = new byte[(int) noteCount];
            long previous = 0;
            for (int i = 0; i < noteCount; i++) {
                long o = in.u32(), d = in.u32(), s = in.u32();
                int p = in.u8(), ve = in.u8(), h = in.u8(), f = in.u8();
                long id = in.u32();
                if (o < previous) throw bad("Notes not sorted");
                if (o + Math.max(d, s) > MAX_MS) throw bad("Note beyond 60 minutes");
                if (p > 127 || ve < 1 || ve > 127 || h > 1 || (f & ~7) != 0 || d == 0) throw bad("Note field out of range");
                boolean continuation = (f & FLAG_TIE_CONTINUATION) != 0;
                if (continuation ? s != 0 : s == 0) throw bad("Sounding duration inconsistent with tie flag");
                if (id >= ids.size()) throw bad("Note id index out of range");
                previous = o;
                on[i] = (int) o; dur[i] = (int) d; sound[i] = (int) s; idx[i] = (int) id;
                pitch[i] = (byte) p; vel[i] = (byte) ve; hand[i] = (byte) h; flags[i] = (byte) f;
            }
            long measureCount = in.u32();
            if (measureCount > MAX_NOTES) throw bad("Too many measures");
            in.require((int) measureCount * 10);
            Variant variant = new Variant(name, durationMs, (int) noteCount, (int) measureCount);
            System.arraycopy(on, 0, variant.onMs, 0, on.length);
            System.arraycopy(dur, 0, variant.durMs, 0, dur.length);
            System.arraycopy(sound, 0, variant.soundMs, 0, sound.length);
            System.arraycopy(idx, 0, variant.idIndex, 0, idx.length);
            System.arraycopy(pitch, 0, variant.pitch, 0, pitch.length);
            System.arraycopy(vel, 0, variant.velocity, 0, vel.length);
            System.arraycopy(hand, 0, variant.hand, 0, hand.length);
            System.arraycopy(flags, 0, variant.flags, 0, flags.length);
            long previousMeasure = 0;
            for (int i = 0; i < measureCount; i++) {
                long ms = in.u32(), id = in.u32();
                int number = in.u16();
                if (ms < previousMeasure || ms > durationMs) throw bad("Measure time out of order");
                if (id >= ids.size()) throw bad("Measure id index out of range");
                previousMeasure = ms;
                variant.measureMs[i] = (int) ms; variant.measureIdIndex[i] = (int) id; variant.measureNumber[i] = number;
            }
            variants.add(variant);
        }
        if (in.position != data.length) throw bad("Trailing bytes after PLN");
        return new PlnFile(ids, variants);
    }

    private static IOException bad(String message) { return new IOException(message); }

    private static final class Reader {
        final byte[] data;
        int position;
        Reader(byte[] data) { this.data = data; }
        void require(int n) throws IOException {
            if (n < 0 || n > data.length - position) throw bad("Truncated PLN");
        }
        int u8() throws IOException { require(1); return data[position++] & 255; }
        int u16() throws IOException { return (u8() << 8) | u8(); }
        long u32() throws IOException { return ((long) u8() << 24) | ((long) u8() << 16) | ((long) u8() << 8) | u8(); }
    }
}
