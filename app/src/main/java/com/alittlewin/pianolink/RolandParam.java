package com.alittlewin.pianolink;

/**
 * Roland address-map SysEx (DT1 write / RQ1 read) for the FP-30, limited to a
 * whitelist. Frame: F0 41 10 00 00 00 28 cmd addr[4] data cs F7, where
 * cs = (128 - sum(addr, data) % 128) & 0x7f.
 */
public final class RolandParam {
    public static final int MASTER_VOLUME = 0x01000213;
    public static final int MASTER_VOLUME_LIMIT = 0x01000214;
    /** Command-only address: "an app is connected" (Roland Piano App sends 1 right after connecting). */
    public static final int CONNECTION = 0x01000306;
    public static final int VOLUME_MAX = 100;
    /** Built-in metronome: 0 stopped, 1 running (read-only). */
    public static final int METRONOME_STATUS = 0x0100010F;
    /** Tempo the piano's metronome uses, two 7-bit bytes (read-only). */
    public static final int TEMPO = 0x01000108;
    /** Metronome click level as the piano stores it. */
    public static final int METRONOME_VOLUME = 0x01000221;
    /** Command-only: new tempo, two 7-bit bytes. */
    public static final int TEMPO_SET = 0x01000309;
    /** Command-only: same as pressing the piano's Metronome button once. */
    public static final int METRONOME_TOGGLE = 0x01000509;
    public static final int TEMPO_MIN = 40;
    public static final int TEMPO_MAX = 208;
    public static final int METRONOME_VOLUME_MAX = 10;
    static final byte CMD_RQ1 = 0x11;
    static final byte CMD_DT1 = 0x12;
    private static final byte[] PREFIX = { (byte) 0xf0, 0x41, 0x10, 0x00, 0x00, 0x00, 0x28 };
    private RolandParam() { }

    /** A parameter value the piano reported (DT1 from the piano). */
    public static final class Reply {
        public final int address;
        public final byte[] data;
        Reply(int address, byte[] data) { this.address = address; this.data = data; }
        public int firstValue() { return data.length == 0 ? -1 : data[0] & 0x7f; }
        /** The value in the size this address uses; -1 when the reply is too short. */
        public int value() {
            int size = sizeOf(address);
            if (data.length < size) return -1;
            int v = 0;
            for (int i = 0; i < size; i++) v = v * 128 + (data[i] & 0x7f);
            return v;
        }
    }

    /** Addresses this app reads, and the only ones whose replies it passes on. */
    public static boolean isReadable(int address) {
        return address == MASTER_VOLUME || address == MASTER_VOLUME_LIMIT || address == METRONOME_STATUS
                || address == TEMPO || address == METRONOME_VOLUME;
    }

    static int sizeOf(int address) { return address == TEMPO || address == TEMPO_SET ? 2 : 1; }

    /** Master volume 0..100, on explicit user input. */
    public static byte[] writeMasterVolume(int value) {
        if (value < 0 || value > VOLUME_MAX) throw new IllegalArgumentException("Volume out of range");
        return frame(CMD_DT1, MASTER_VOLUME, new byte[] { (byte) value });
    }

    /**
     * DT1 connection = 1, as Roland Piano App sends before it controls the piano. A command,
     * not a stored setting; sent only right before the first user-initiated volume write.
     */
    public static byte[] announceConnection() {
        return frame(CMD_DT1, CONNECTION, new byte[] { 1 });
    }

    /** Metronome tempo 40..208, sent when the user asks for it. */
    public static byte[] writeTempo(int bpm) {
        if (bpm < TEMPO_MIN || bpm > TEMPO_MAX) throw new IllegalArgumentException("Tempo out of range");
        return frame(CMD_DT1, TEMPO_SET, new byte[] { (byte) (bpm / 128), (byte) (bpm % 128) });
    }

    /** Starts or stops the piano's own metronome, like its Metronome button; on explicit user input. */
    public static byte[] toggleMetronome() {
        return frame(CMD_DT1, METRONOME_TOGGLE, new byte[] { 0 });
    }

    /** Metronome click level 0..10, on explicit user input. */
    public static byte[] writeMetronomeVolume(int value) {
        if (value < 0 || value > METRONOME_VOLUME_MAX) throw new IllegalArgumentException("Metronome volume out of range");
        return frame(CMD_DT1, METRONOME_VOLUME, new byte[] { (byte) value });
    }

    /** Read-only request for a whitelisted parameter. */
    public static byte[] read(int address) {
        if (!isReadable(address)) throw new IllegalArgumentException("Address not allowed");
        return frame(CMD_RQ1, address, new byte[] { 0, 0, 0, (byte) sizeOf(address) });
    }

    static byte[] frame(byte command, int address, byte[] data) {
        byte[] out = new byte[PREFIX.length + 1 + 4 + data.length + 2];
        System.arraycopy(PREFIX, 0, out, 0, PREFIX.length);
        int p = PREFIX.length;
        out[p++] = command;
        int sum = 0;
        for (int shift = 24; shift >= 0; shift -= 8) {
            int b = (address >>> shift) & 0xff;
            if (b > 0x7f) throw new IllegalArgumentException("Invalid address");
            out[p++] = (byte) b; sum += b;
        }
        for (byte d : data) {
            if ((d & 0x80) != 0) throw new IllegalArgumentException("Invalid data byte");
            out[p++] = d; sum += d;
        }
        out[p++] = (byte) ((128 - (sum % 128)) & 0x7f);
        out[p] = (byte) 0xf7;
        return out;
    }

    /** Parses a DT1 sent by the piano; null for anything else or a bad checksum. */
    public static Reply parse(byte[] sysex) {
        int min = PREFIX.length + 1 + 4 + 1 + 1 + 1;
        if (sysex == null || sysex.length < min || (sysex[sysex.length - 1] & 0xff) != 0xf7) return null;
        for (int i = 0; i < PREFIX.length; i++) {
            // Device ID (index 2) may be any value the piano uses for replies.
            if (i != 2 && sysex[i] != PREFIX[i]) return null;
        }
        int p = PREFIX.length;
        if (sysex[p++] != CMD_DT1) return null;
        int address = 0, sum = 0;
        for (int k = 0; k < 4; k++) { int b = sysex[p++] & 0xff; address = (address << 8) | b; sum += b; }
        int dataLen = sysex.length - p - 2;
        byte[] data = new byte[dataLen];
        for (int k = 0; k < dataLen; k++) { data[k] = sysex[p++]; sum += data[k] & 0xff; }
        int cs = sysex[p] & 0xff;
        if (((128 - (sum % 128)) & 0x7f) != cs) return null;
        return new Reply(address, data);
    }

    /**
     * Parses a DT1 reply from the piano and extracts every whitelisted readable
     * parameter inside it. Handles both single-parameter replies (e.g. RQ1 01000213)
     * and multi-byte block replies (e.g. 01000200.. containing master volume and limit).
     */
    public static java.util.List<Reply> parseReadable(byte[] sysex) {
        Reply root = parse(sysex);
        if (root == null) return java.util.Collections.emptyList();
        java.util.List<Reply> out = new java.util.ArrayList<>(2);
        int i = 0;
        while (i < root.data.length) {
            int addr = offsetAddress(root.address, i);
            if (addr < 0) break;
            if (isReadable(addr)) {
                int size = sizeOf(addr);
                if (i + size > root.data.length) break;
                byte[] slice = new byte[size];
                System.arraycopy(root.data, i, slice, 0, size);
                out.add(new Reply(addr, slice));
                i += size;
            } else {
                i++;
            }
        }
        return out;
    }

    /** Advances a 4-byte 7-bit Roland address by {@code offset} bytes; -1 on overflow. */
    private static int offsetAddress(int base, int offset) {
        if (offset == 0) return base;
        int b0 = (base & 0x7f) + offset;
        int c0 = b0 >>> 7;
        b0 &= 0x7f;
        int b1 = ((base >>> 8) & 0x7f) + c0;
        int c1 = b1 >>> 7;
        b1 &= 0x7f;
        int b2 = ((base >>> 16) & 0x7f) + c1;
        int c2 = b2 >>> 7;
        b2 &= 0x7f;
        int b3 = ((base >>> 24) & 0x7f) + c2;
        if (b3 > 0x7f) return -1;
        return (b3 << 24) | (b2 << 16) | (b1 << 8) | b0;
    }

    /** Identity Reply check: F0 7E dev 06 02 41 ... F7 (manufacturer Roland). */
    public static boolean isRolandIdentityReply(byte[] sysex) {
        return sysex != null && sysex.length >= 7 && (sysex[0] & 0xff) == 0xf0 && sysex[1] == 0x7e
                && sysex[3] == 0x06 && sysex[4] == 0x02 && sysex[5] == 0x41;
    }
}
