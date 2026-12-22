package com.alittlewin.pianolink;

import java.util.*;

public final class SysExTest {
    static int checks;
    static void ok(boolean c, String what) { checks++; if (!c) throw new AssertionError(what); }
    static String hex(byte[] b) { StringBuilder s = new StringBuilder(); for (byte x : b) s.append(String.format("%02X", x & 0xff)); return s.toString(); }
    static boolean throwsIae(Runnable r) { try { r.run(); return false; } catch (IllegalArgumentException e) { return true; } }

    public static void main(String[] args) {
        // Frames match the Roland app's generateSysExMessage + checkSum.
        ok(hex(RolandParam.writeMasterVolume(80)).equals("F041100000002812010002135" + "01AF7"), "DT1 80");
        ok(hex(RolandParam.writeMasterVolume(0)).equals("F04110000000281201000213006AF7"), "DT1 0");
        ok(hex(RolandParam.writeMasterVolume(100)).equals("F041100000002812010002136406F7"), "DT1 100");
        ok(hex(RolandParam.read(RolandParam.MASTER_VOLUME)).equals("F0411000000028110100021300000001" + "69F7"), "RQ1");
        ok(hex(RolandParam.announceConnection()).equals("F041100000002812010003060175F7"), "DT1 connection 1");
        ok(throwsIae(() -> RolandParam.writeMasterVolume(101)), "reject 101");
        ok(throwsIae(() -> RolandParam.writeMasterVolume(-1)), "reject -1");
        ok(throwsIae(() -> RolandParam.read(0x01000100)), "reject other address");

        // Metronome: toggle command, two-byte tempo, click level; reads only for whitelisted addresses.
        ok(hex(RolandParam.toggleMetronome()).equals("F041100000002812010005090071F7"), "DT1 metronome toggle");
        ok(hex(RolandParam.writeTempo(120)).equals("F04110000000281201000309" + "00787BF7"), "DT1 tempo 120");
        ok(hex(RolandParam.writeTempo(208)).equals("F04110000000281201000309" + "015022F7"), "DT1 tempo 208");
        ok(hex(RolandParam.read(RolandParam.TEMPO)).equals("F0411000000028110100010800000002" + "74F7"), "RQ1 tempo, two bytes");
        ok(hex(RolandParam.read(RolandParam.METRONOME_STATUS)).equals("F0411000000028110100010F00000001" + "6EF7"), "RQ1 metronome status");
        ok(throwsIae(() -> RolandParam.writeTempo(39)) && throwsIae(() -> RolandParam.writeTempo(209)), "tempo range");
        ok(throwsIae(() -> RolandParam.writeMetronomeVolume(11)) && throwsIae(() -> RolandParam.writeMetronomeVolume(-1)), "metronome volume range");
        ok(throwsIae(() -> RolandParam.read(RolandParam.TEMPO_SET)) && throwsIae(() -> RolandParam.read(RolandParam.METRONOME_TOGGLE)), "commands are not readable");
        for (int bpm = RolandParam.TEMPO_MIN; bpm <= RolandParam.TEMPO_MAX; bpm++) {
            byte[] sent = RolandParam.writeTempo(bpm);
            ok(((sent[12] & 0xff) * 128 + (sent[13] & 0xff)) == bpm, "tempo bytes " + bpm);
            RolandParam.Reply r = RolandParam.parse(RolandParam.frame(RolandParam.CMD_DT1, RolandParam.TEMPO, new byte[] { (byte) (bpm / 128), (byte) (bpm % 128) }));
            ok(r != null && r.value() == bpm, "tempo reply " + bpm);
        }
        ok(RolandParam.parse(RolandParam.frame(RolandParam.CMD_DT1, RolandParam.TEMPO, new byte[] { 1 })).value() == -1, "short tempo reply");
        ok(RolandParam.parse(RolandParam.frame(RolandParam.CMD_DT1, RolandParam.METRONOME_STATUS, new byte[] { 1 })).value() == 1, "status reply");
        ok(!RolandParam.isReadable(0x01000207) && !RolandParam.isReadable(RolandParam.CONNECTION), "tone and commands stay off the whitelist");

        // Replies: the piano answers with DT1 frames.
        for (int v = 0; v <= 127; v++) {
            byte[] reply = RolandParam.frame(RolandParam.CMD_DT1, RolandParam.MASTER_VOLUME, new byte[] { (byte) v });
            RolandParam.Reply r = RolandParam.parse(reply);
            ok(r != null && r.address == RolandParam.MASTER_VOLUME && r.firstValue() == v, "parse " + v);
            byte[] bad = reply.clone(); bad[bad.length - 2] ^= 1;
            ok(RolandParam.parse(bad) == null, "bad checksum " + v);
        }
        ok(RolandParam.parse(RolandParam.read(RolandParam.MASTER_VOLUME)) == null, "RQ1 is not a reply");
        ok(RolandParam.parse(new byte[] { (byte) 0xf0, 0x7e, 0x10, 0x06, 0x02, 0x41, (byte) 0xf7 }) == null, "identity is not DT1");
        ok(RolandParam.isRolandIdentityReply(new byte[] { (byte) 0xf0, 0x7e, 0x10, 0x06, 0x02, 0x41, 0, (byte) 0xf7 }), "identity");

        // Packetisation and reassembly for every payload size and many lengths.
        Random rnd = new Random(7);
        for (int payload = 5; payload <= 40; payload++) {
            for (int len = 2; len <= 300; len += (len < 40 ? 1 : 17)) {
                byte[] sx = new byte[len];
                sx[0] = (byte) 0xf0; sx[len - 1] = (byte) 0xf7;
                for (int i = 1; i < len - 1; i++) sx[i] = (byte) rnd.nextInt(128);
                List<byte[]> packets = BleMidiCodec.encodeSysEx(sx, 123456, payload);
                for (byte[] p : packets) {
                    ok(p.length <= payload && (p[0] & 0xc0) == 0x80, "packet size/header");
                }
                byte[] last = packets.get(packets.size() - 1);
                ok((last[last.length - 1] & 0xff) == 0xf7 && (last[last.length - 2] & 0x80) != 0, "ts before F7 in same packet");
                BleMidiCodec.SysExAssembler a = new BleMidiCodec.SysExAssembler();
                List<byte[]> out = new ArrayList<>();
                for (byte[] p : packets) out.addAll(a.accept(p));
                ok(out.size() == 1 && Arrays.equals(out.get(0), sx), "roundtrip payload=" + payload + " len=" + len);
            }
        }
        ok(BleMidiCodec.encodeSysEx(RolandParam.writeMasterVolume(50), 0, 20).size() == 1, "DT1 fits one packet");
        ok(BleMidiCodec.encodeSysEx(RolandParam.read(RolandParam.MASTER_VOLUME), 0, 20).size() == 2, "RQ1 needs two packets");

        // Interleaved traffic: note on, SysEx with real-time clock inside, running status, then another SysEx.
        BleMidiCodec.SysExAssembler a = new BleMidiCodec.SysExAssembler();
        byte[] dt1 = RolandParam.frame(RolandParam.CMD_DT1, RolandParam.MASTER_VOLUME, new byte[] { 42 });
        List<byte[]> got = new ArrayList<>();
        got.addAll(a.accept(new byte[] { (byte) 0x80, (byte) 0x81, (byte) 0x90, 60, 100, 61, 90 }));
        byte[] p1 = new byte[] { (byte) 0x80, (byte) 0x82, (byte) 0xf0, 0x41, 0x10, (byte) 0x83, (byte) 0xf8, 0x00, 0x00, 0x00, 0x28 };
        got.addAll(a.accept(p1));
        byte[] rest = Arrays.copyOfRange(dt1, 7, dt1.length - 1);
        byte[] p2 = new byte[1 + rest.length + 2];
        p2[0] = (byte) 0x80; System.arraycopy(rest, 0, p2, 1, rest.length); p2[p2.length - 2] = (byte) 0x84; p2[p2.length - 1] = (byte) 0xf7;
        got.addAll(a.accept(p2));
        ok(got.size() == 1 && Arrays.equals(got.get(0), dt1), "realtime inside SysEx + channel traffic: " + (got.isEmpty() ? "none" : hex(got.get(0))));
        ok(RolandParam.parse(got.get(0)).firstValue() == 42, "value 42");

        // A status byte aborts an unterminated SysEx; garbage never throws.
        a = new BleMidiCodec.SysExAssembler();
        ok(a.accept(new byte[] { (byte) 0x80, (byte) 0x80, (byte) 0xf0, 1, 2, (byte) 0x80, (byte) 0x90, 60, 1 }).isEmpty(), "aborted");
        ok(a.accept(new byte[] { (byte) 0x80, 3, (byte) 0x80, (byte) 0xf7 }).isEmpty(), "no stale tail");
        byte[] big = new byte[BleMidiCodec.SysExAssembler.MAX_SYSEX + 50];
        big[0] = (byte) 0xf0; big[big.length - 1] = (byte) 0xf7;
        List<byte[]> bigPackets = BleMidiCodec.encodeSysEx(big, 0, 20);
        List<byte[]> bigOut = new ArrayList<>();
        for (byte[] p : bigPackets) bigOut.addAll(a.accept(p));
        ok(bigOut.isEmpty(), "oversized dropped");
        for (int i = 0; i < 20000; i++) {
            byte[] junk = new byte[rnd.nextInt(24)];
            rnd.nextBytes(junk);
            a.accept(junk);
        }
        ok(a.accept(BleMidiCodec.encodeSysEx(dt1, 5, 20).get(0)).size() == 1, "recovers after junk");

        // takePacket keeps SysEx alone.
        ArrayDeque<byte[]> q = new ArrayDeque<>();
        q.add(new byte[] { (byte) 0x90, 60, 80 }); q.add(dt1); q.add(new byte[] { (byte) 0x80, 60, 0 });
        ok(BleMidiCodec.takePacket(q, 20).size() == 1, "note before SysEx");
        List<byte[]> s = BleMidiCodec.takePacket(q, 20);
        ok(s.size() == 1 && BleMidiCodec.isSysEx(s.get(0)), "SysEx alone");
        ok(BleMidiCodec.takePacket(q, 20).size() == 1 && q.isEmpty(), "note after SysEx");
        ok(throwsIae(() -> BleMidiCodec.encode(dt1, 0)), "channel path still rejects SysEx");

        // Block DT1 replies (e.g. Roland app 01000200.. / 01000100.. reads): extract all whitelisted readable params.
        byte[] block0200 = new byte[0x25];
        block0200[0x13] = 57; // MASTER_VOLUME at 01000213
        block0200[0x14] = 3;  // MASTER_VOLUME_LIMIT at 01000214
        block0200[0x21] = 8;  // METRONOME_VOLUME at 01000221
        List<RolandParam.Reply> parsed0200 = RolandParam.parseReadable(RolandParam.frame(RolandParam.CMD_DT1, 0x01000200, block0200));
        ok(parsed0200.size() == 3, "01000200 block yields 3 whitelisted params");
        ok(parsed0200.get(0).address == RolandParam.MASTER_VOLUME && parsed0200.get(0).value() == 57, "block MASTER_VOLUME");
        ok(parsed0200.get(1).address == RolandParam.MASTER_VOLUME_LIMIT && parsed0200.get(1).value() == 3, "block MASTER_VOLUME_LIMIT");
        ok(parsed0200.get(2).address == RolandParam.METRONOME_VOLUME && parsed0200.get(2).value() == 8, "block METRONOME_VOLUME");

        byte[] block0100 = new byte[0x12];
        block0100[0x08] = 1;  // TEMPO high byte (1*128 + 12 = 140)
        block0100[0x09] = 12; // TEMPO low byte
        block0100[0x0F] = 1;  // METRONOME_STATUS = on
        List<RolandParam.Reply> parsed0100 = RolandParam.parseReadable(RolandParam.frame(RolandParam.CMD_DT1, 0x01000100, block0100));
        ok(parsed0100.size() == 2, "01000100 block yields 2 whitelisted params");
        ok(parsed0100.get(0).address == RolandParam.TEMPO && parsed0100.get(0).value() == 140, "block TEMPO 140");
        ok(parsed0100.get(1).address == RolandParam.METRONOME_STATUS && parsed0100.get(1).value() == 1, "block METRONOME_STATUS");

        // Bad checksum block yields empty; explicit SysExAssembler.reset() clears partial state.
        byte[] badBlock = RolandParam.frame(RolandParam.CMD_DT1, 0x01000200, block0200);
        badBlock[badBlock.length - 2] ^= 1;
        ok(RolandParam.parseReadable(badBlock).isEmpty(), "bad checksum block rejected");
        BleMidiCodec.SysExAssembler r = new BleMidiCodec.SysExAssembler();
        ok(r.accept(new byte[] { (byte) 0x80, (byte) 0x81, (byte) 0xf0, 0x41, 0x10 }).isEmpty(), "partial SysEx buffered");
        r.reset();
        ok(r.accept(new byte[] { (byte) 0x80, 0x00, 0x00, (byte) 0x82, (byte) 0xf7 }).isEmpty(), "reset clears partial SysEx");

        System.out.println("PASS " + checks + " assertions; SysEx codec, RX assembler, Roland DT1/RQ1");
    }
}
