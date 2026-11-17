package com.alittlewin.pianolink.midi;

import java.io.IOException;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** Strict, bounded SMF reader. SysEx and metadata are never sent to the instrument. */
public final class MidiFile {
    private static final int MAX_BYTES = 2 * 1024 * 1024;
    private static final int MAX_EVENTS = 100_000;
    private static final long MAX_MICROS = 30L * 60 * 1_000_000;
    private MidiFile() {}

    public static final class Song {
        public final List<Event> events;
        public final long durationMicros;
        public final int format;
        public final int ppq;
        private Song(List<Event> events, long durationMicros, int format, int ppq) {
            this.events = Collections.unmodifiableList(events);
            this.durationMicros = durationMicros;
            this.format = format;
            this.ppq = ppq;
        }
    }

    public static final class Event {
        public final long timeMicros;
        public final byte[] message;
        /** Zero-based MTrk index the event came from. */
        public final int track;
        private Event(long timeMicros, byte[] message, int track) {
            this.timeMicros = timeMicros;
            this.message = message;
            this.track = track;
        }
    }

    private static final class Raw {
        final long tick;
        final int track, order, tempo;
        final byte[] message;
        Raw(long tick, int track, int order, int tempo, byte[] message) {
            this.tick = tick; this.track = track; this.order = order;
            this.tempo = tempo; this.message = message;
        }
    }

    public static Song parse(byte[] data) throws IOException {
        if (data == null || data.length > MAX_BYTES) throw bad("File exceeds 2 MiB or is null");
        Reader in = new Reader(data, 0, data.length);
        in.magic("MThd");
        int headerLength = in.length();
        if (headerLength < 6) throw bad("Invalid header length");
        int headerEnd = in.position + headerLength;
        int format = in.u16(), tracks = in.u16(), ppq = in.u16();
        if (format != 0 && format != 1) throw bad("Only SMF format 0 and 1 are supported");
        if (tracks < 1 || tracks > 64 || (format == 0 && tracks != 1)) throw bad("Invalid track count");
        if ((ppq & 0x8000) != 0) throw bad("SMPTE timing is unsupported");
        if (ppq == 0) throw bad("PPQ must be positive");
        in.position = headerEnd;
        List<Raw> raw = new ArrayList<>();
        int count = 0;
        for (int track = 0; track < tracks; track++) {
            in.magic("MTrk");
            int size = in.length();
            Reader tr = new Reader(data, in.position, in.position + size);
            in.position += size;
            long tick = 0;
            int running = 0, order = 0;
            boolean ended = false;
            while (tr.position < tr.end) {
                if (++count > MAX_EVENTS) throw bad("Event limit exceeded");
                tick += tr.vlq();
                int first = tr.u8();
                int status;
                if (first < 0x80) {
                    if (running == 0) throw bad("Running status without channel status");
                    status = running;
                    tr.position--;
                } else status = first;
                if (status < 0xf0) {
                    running = status;
                    int length = ((status & 0xf0) == 0xc0 || (status & 0xf0) == 0xd0) ? 2 : 3;
                    byte[] message = new byte[length];
                    message[0] = (byte) status;
                    for (int i = 1; i < length; i++) {
                        int value = tr.u8();
                        if (value >= 128) throw bad("Channel data must be 7-bit");
                        message[i] = (byte) value;
                    }
                    raw.add(new Raw(tick, track, order++, 0, message));
                } else {
                    running = 0;
                    if (status == 0xff) {
                        int type = tr.u8(), length = tr.vlq();
                        if (type > 127) throw bad("Invalid meta type");
                        tr.require(length);
                        if (type == 0x51) {
                            if (length != 3) throw bad("Invalid tempo length");
                            int tempo = (tr.u8() << 16) | (tr.u8() << 8) | tr.u8();
                            if (tempo == 0) throw bad("Tempo must be positive");
                            raw.add(new Raw(tick, track, order++, tempo, null));
                        } else if (type == 0x2f) {
                            if (length != 0 || tr.position != tr.end) throw bad("Invalid end of track");
                            raw.add(new Raw(tick, track, order++, 0, null));
                            ended = true;
                        } else tr.position += length;
                    } else if (status == 0xf0 || status == 0xf7) {
                        // Explicitly skip SysEx packets, including resets and manufacturer messages.
                        int length = tr.vlq();
                        tr.require(length);
                        tr.position += length;
                    } else throw bad("Unsupported system status");
                }
            }
            if (!ended) throw bad("Missing end of track");
        }
        if (in.position != in.end) throw bad("Trailing bytes after tracks");
        raw.sort(Comparator.comparingLong((Raw r) -> r.tick)
                .thenComparingInt(r -> r.track).thenComparingInt(r -> r.order));
        BigInteger numerator = BigInteger.ZERO;
        BigInteger divisor = BigInteger.valueOf(ppq);
        BigInteger maximum = BigInteger.valueOf(MAX_MICROS).multiply(divisor);
        long previous = 0, duration = 0;
        int tempo = 500_000;
        List<Event> events = new ArrayList<>();
        for (Raw event : raw) {
            numerator = numerator.add(BigInteger.valueOf(event.tick - previous)
                    .multiply(BigInteger.valueOf(tempo)));
            if (numerator.compareTo(maximum) > 0) throw bad("Duration exceeds 30 minutes");
            duration = numerator.divide(divisor).longValueExact();
            previous = event.tick;
            if (event.tempo != 0) tempo = event.tempo;
            if (event.message != null) events.add(new Event(duration, event.message, event.track));
        }
        return new Song(events, duration, format, ppq);
    }

    private static IOException bad(String message) { return new IOException(message); }
    private static final class Reader {
        final byte[] data;
        final int end;
        int position;
        Reader(byte[] data, int position, int end) {
            this.data = data; this.position = position; this.end = end;
        }
        void require(int n) throws IOException {
            if (n < 0 || n > end - position) throw bad("Truncated MIDI data");
        }
        int u8() throws IOException { require(1); return data[position++] & 255; }
        int u16() throws IOException { return (u8() << 8) | u8(); }
        void magic(String expected) throws IOException {
            for (int i = 0; i < expected.length(); i++) if (u8() != expected.charAt(i)) throw bad("Invalid chunk identifier");
        }
        int length() throws IOException {
            long n = ((long) u8() << 24) | ((long) u8() << 16) | (u8() << 8) | u8();
            if (n > Integer.MAX_VALUE) throw bad("Invalid chunk length");
            require((int) n);
            return (int) n;
        }
        int vlq() throws IOException {
            int value = 0;
            for (int i = 0; i < 4; i++) {
                int b = u8();
                value = (value << 7) | (b & 127);
                if ((b & 128) == 0) return value;
            }
            throw bad("VLQ exceeds four bytes");
        }
    }
}
