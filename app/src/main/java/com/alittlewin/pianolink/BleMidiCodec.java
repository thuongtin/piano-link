package com.alittlewin.pianolink;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * BLE-MIDI packet encoding. One packet is a header byte followed by one or more
 * (timestamp byte, full channel message) pairs. Running status is never used,
 * so every message carries its own status byte. SysEx travels in its own
 * packet(s), see {@link #encodeSysEx}.
 */
public final class BleMidiCodec {
    /** Payload of the default ATT MTU (23) minus the 3-byte ATT header. */
    public static final int DEFAULT_PAYLOAD = 20;
    private BleMidiCodec() { }

    public static byte[] encode(byte[] midi, long timestampMillis) {
        List<byte[]> one = new ArrayList<>(1);
        one.add(midi);
        return encodePacket(one, timestampMillis);
    }

    public static byte[] encodePacket(List<byte[]> messages, long timestampMillis) {
        if (messages == null || messages.isEmpty()) throw new IllegalArgumentException("Expected at least one message");
        int size = 1;
        for (byte[] midi : messages) { validate(midi); size += 1 + midi.length; }
        long stamp = timestampMillis & 0x1fff;
        byte[] result = new byte[size];
        result[0] = (byte) (0x80 | ((stamp >>> 7) & 0x3f));
        int p = 1;
        for (byte[] midi : messages) {
            result[p++] = (byte) (0x80 | (stamp & 0x7f));
            System.arraycopy(midi, 0, result, p, midi.length);
            p += midi.length;
        }
        return result;
    }

    /**
     * Removes the longest prefix of {@code queue} that fits in one packet of
     * {@code maxPayload} bytes. Always takes at least one message.
     */
    public static List<byte[]> takePacket(ArrayDeque<byte[]> queue, int maxPayload) {
        List<byte[]> batch = new ArrayList<>();
        int size = 1;
        while (!queue.isEmpty()) {
            if (isSysEx(queue.peekFirst())) {
                if (batch.isEmpty()) batch.add(queue.removeFirst());
                break;
            }
            int next = 1 + queue.peekFirst().length;
            if (!batch.isEmpty() && size + next > maxPayload) break;
            batch.add(queue.removeFirst());
            size += next;
        }
        return batch;
    }

    /** True for a complete System Exclusive message (F0 ... F7). */
    public static boolean isSysEx(byte[] midi) {
        return midi != null && midi.length >= 2 && (midi[0] & 0xff) == 0xf0;
    }

    /**
     * Encodes one SysEx message as one or more BLE-MIDI packets. The first packet
     * carries header, timestamp, F0; continuation packets start with a header
     * only; the closing F7 is always preceded by a timestamp in the same packet.
     */
    public static List<byte[]> encodeSysEx(byte[] sysex, long timestampMillis, int maxPayload) {
        validateSysEx(sysex);
        if (maxPayload < 5) throw new IllegalArgumentException("Payload too small");
        long stamp = timestampMillis & 0x1fff;
        byte header = (byte) (0x80 | ((stamp >>> 7) & 0x3f));
        byte ts = (byte) (0x80 | (stamp & 0x7f));
        List<byte[]> packets = new ArrayList<>();
        java.io.ByteArrayOutputStream cur = new java.io.ByteArrayOutputStream();
        cur.write(header); cur.write(ts); cur.write(0xf0);
        for (int i = 1; i < sysex.length - 1; i++) {
            if (cur.size() >= maxPayload) { packets.add(cur.toByteArray()); cur.reset(); cur.write(header); }
            cur.write(sysex[i]);
        }
        if (cur.size() + 2 > maxPayload) { packets.add(cur.toByteArray()); cur.reset(); cur.write(header); }
        cur.write(ts); cur.write(0xf7);
        packets.add(cur.toByteArray());
        return packets;
    }

    private static void validateSysEx(byte[] sysex) {
        if (!isSysEx(sysex) || (sysex[sysex.length - 1] & 0xff) != 0xf7) throw new IllegalArgumentException("Expected F0 ... F7");
        for (int i = 1; i < sysex.length - 1; i++) {
            if ((sysex[i] & 0x80) != 0) throw new IllegalArgumentException("Invalid SysEx data byte");
        }
    }

    /**
     * Stateful decoder for incoming BLE-MIDI notifications. It only reassembles
     * SysEx messages (possibly split across packets); channel messages, running
     * status and real-time bytes are skipped. Oversized or broken SysEx is dropped.
     */
    public static final class SysExAssembler {
        public static final int MAX_SYSEX = 512;
        private final java.io.ByteArrayOutputStream buffer = new java.io.ByteArrayOutputStream();
        private boolean inSysEx;
        private boolean overflow;

        public List<byte[]> accept(byte[] packet) {
            List<byte[]> done = new ArrayList<>();
            if (packet == null || packet.length < 2 || (packet[0] & 0xc0) != 0x80) { reset(); return done; }
            int i = 1;
            i = data(packet, i);
            while (i < packet.length) {
                int b = packet[i] & 0xff;
                if ((b & 0x80) == 0) { i = data(packet, i); continue; }
                i++; // timestamp byte
                if (i >= packet.length) break;
                int s = packet[i] & 0xff;
                if (s < 0x80) { i = data(packet, i); continue; } // running status after a timestamp
                i++;
                if (s >= 0xf8) { i = data(packet, i); continue; } // real-time, may interrupt SysEx
                if (s == 0xf7) {
                    if (inSysEx && !overflow) { buffer.write(0xf7); done.add(buffer.toByteArray()); }
                    reset();
                } else if (s == 0xf0) {
                    reset(); inSysEx = true; buffer.write(0xf0);
                } else {
                    reset(); // channel or system common status ends any SysEx
                }
                i = data(packet, i);
            }
            return done;
        }

        private int data(byte[] packet, int i) {
            while (i < packet.length && (packet[i] & 0x80) == 0) {
                if (inSysEx) {
                    if (buffer.size() >= MAX_SYSEX) overflow = true; else buffer.write(packet[i]);
                }
                i++;
            }
            return i;
        }

        private void reset() { buffer.reset(); inSysEx = false; overflow = false; }
    }

    /**
     * Stateful decoder for the channel messages in incoming BLE-MIDI notifications
     * (what the player plays on the piano). Handles several messages per packet,
     * running status with or without a new timestamp, real-time bytes and SysEx
     * (skipped, also when split across packets). Each complete message is passed
     * to the sink as (status, data1, data2); data2 is 0 for two-byte messages.
     */
    public static final class ChannelDecoder {
        public interface Sink { void message(int status, int data1, int data2); }
        private int status;
        private int data1 = -1;
        private boolean inSysEx;

        public void accept(byte[] packet, Sink sink) {
            if (packet == null || packet.length < 2 || (packet[0] & 0xc0) != 0x80) { reset(); return; }
            // A byte with bit 7 set is a timestamp unless it directly follows a timestamp, then it is a status.
            boolean afterTimestamp = false;
            for (int i = 1; i < packet.length; i++) {
                int b = packet[i] & 0xff;
                if ((b & 0x80) != 0) {
                    if (!afterTimestamp) { afterTimestamp = true; continue; }
                    afterTimestamp = false;
                    status(b);
                    continue;
                }
                afterTimestamp = false;
                if (inSysEx || status == 0) continue;
                if (data1 < 0 && length(status) == 3) { data1 = b; continue; }
                if (length(status) == 2) sink.message(status, b, 0);
                else sink.message(status, data1, b);
                data1 = -1; // running status: the next data byte starts a new message
            }
        }

        private void status(int b) {
            if (b >= 0xf8) return; // real-time: does not touch running status or SysEx
            data1 = -1;
            if (b == 0xf0) { inSysEx = true; status = 0; return; }
            inSysEx = false;
            status = b < 0xf0 ? b : 0; // F7 and system common end running status
        }

        private static int length(int status) { return (status & 0xe0) == 0xc0 ? 2 : 3; }

        public void reset() { status = 0; data1 = -1; inSysEx = false; }
    }

    private static void validate(byte[] midi) {
        if (midi == null || midi.length < 2 || midi.length > 3) {
            throw new IllegalArgumentException("Expected one channel MIDI message");
        }
        int status = midi[0] & 0xff;
        if (status < 0x80 || status >= 0xf0) throw new IllegalArgumentException("Invalid channel status");
        int length = (status & 0xe0) == 0xc0 ? 2 : 3;
        if (midi.length != length) throw new IllegalArgumentException("Invalid channel message length");
        for (int i = 1; i < midi.length; i++) {
            if ((midi[i] & 0x80) != 0) throw new IllegalArgumentException("Invalid MIDI data byte");
        }
    }
}
