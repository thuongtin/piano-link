import com.alittlewin.pianolink.midi.MidiFile;
import java.io.*;
import java.nio.file.*;
import java.util.*;

public final class MidiFileTest {
    static int tests;
    static byte[] bytes(int... values) {
        byte[] result = new byte[values.length];
        for (int i = 0; i < values.length; i++) result[i] = (byte) values[i];
        return result;
    }
    static byte[] file(int format, int ppq, byte[]... tracks) throws IOException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(buffer);
        out.writeBytes("MThd"); out.writeInt(6); out.writeShort(format);
        out.writeShort(tracks.length); out.writeShort(ppq);
        for (byte[] track : tracks) {
            out.writeBytes("MTrk"); out.writeInt(track.length); out.write(track);
        }
        return buffer.toByteArray();
    }
    static byte[] end(byte[] prefix) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(prefix); out.write(bytes(0,255,47,0)); return out.toByteArray();
    }
    static void check(boolean condition, String name) {
        if (!condition) throw new AssertionError(name);
        tests++;
    }
    static void rejects(byte[] data, String name) throws Exception {
        try { MidiFile.parse(data); throw new AssertionError(name); }
        catch (IOException expected) { tests++; }
    }
    public static void main(String[] args) throws Exception {
        byte[] demo = Files.readAllBytes(Path.of("demo/demo.mid"));
        MidiFile.Song song = MidiFile.parse(demo);
        check(song.format == 0 && song.ppq == 480, "format0 header");
        check(song.durationMicros == 4_000_000, "demo duration");
        check(song.events.size() == 17, "demo event count");
        int[] notes = {60,64,67,72,71,67,64,60};
        for (int i = 0; i < notes.length; i++) {
            MidiFile.Event on = song.events.get(i * 2), off = song.events.get(i * 2 + 1);
            check(Arrays.equals(on.message, bytes(144,notes[i],45)) && on.timeMicros == i * 500_000L, "demo note on " + i);
            check(Arrays.equals(off.message, bytes(128,notes[i],0)) && off.timeMicros == i * 500_000L + 450_000, "demo note off " + i);
        }
        check(Arrays.equals(song.events.get(16).message, bytes(176,64,0)), "sustain off");
        check(Arrays.equals(demo, Files.readAllBytes(Path.of("app/src/main/assets/demo.mid"))), "asset consistency");
        byte[] tempo = bytes(0,255,81,3,7,161,32, 0x83,0x60,255,81,3,15,66,64, 0x83,0x60,255,47,0);
        byte[] notesTrack = bytes(0,144,60,45, 0x83,0x60,128,60,0, 0x83,0x60,144,64,45, 0x83,0x60,128,64,0, 0,255,47,0);
        MidiFile.Song mapped = MidiFile.parse(file(1,480,tempo,notesTrack));
        check(mapped.events.get(1).timeMicros == 500_000 && mapped.events.get(2).timeMicros == 1_500_000 && mapped.durationMicros == 2_500_000, "format1 tempo map");
        MidiFile.Song running = MidiFile.parse(file(0,480,end(bytes(0,144,60,45, 10,62,40, 10,60,0))));
        check(running.events.size() == 3 && Arrays.equals(running.events.get(2).message, bytes(144,60,0)), "running status and zero velocity");
        MidiFile.Song ties = MidiFile.parse(file(1,480,end(bytes(0,144,60,1,0,144,61,1)),end(bytes(0,144,62,1))));
        check(ties.events.get(0).message[1] == 60 && ties.events.get(1).message[1] == 61 && ties.events.get(2).message[1] == 62, "stable ties");
        check(ties.events.get(0).track == 0 && ties.events.get(1).track == 0 && ties.events.get(2).track == 1, "track index kept");
        check(mapped.events.get(0).track == 1 && song.events.get(0).track == 0, "track index in format1 and format0");
        MidiFile.Song tail = MidiFile.parse(file(0,480,bytes(0,144,60,45,0x87,0x40,255,47,0)));
        check(tail.durationMicros == 1_000_000, "EOT tail");
        MidiFile.Song sysex = MidiFile.parse(file(0,480,end(bytes(0,240,4,126,127,9,247,0,144,60,45))));
        check(sysex.events.size() == 1, "SysEx skipped");
        for (int n = 0; n < demo.length; n++) rejects(Arrays.copyOf(demo,n), "truncation " + n);
        rejects(null,"null");
        rejects(new byte[2*1024*1024+1],"file bound");
        rejects(file(2,480,end(bytes())),"format2");
        rejects(file(0,0xe728,end(bytes())),"SMPTE");
        rejects(file(0,0,end(bytes())),"zero PPQ");
        rejects(file(0,480,end(bytes()),end(bytes())),"format0 track count");
        byte[][] tracks = new byte[65][]; Arrays.fill(tracks,end(bytes()));
        rejects(file(1,480,tracks),"track bound");
        rejects(file(0,480,end(bytes(0,60,45))),"missing running status");
        rejects(file(0,480,end(bytes(0,144,60,128))),"invalid channel data");
        rejects(file(0,480,bytes(0,144,60,1)),"missing EOT");
        rejects(file(0,480,bytes(0,255,47,1,0)),"bad EOT");
        rejects(file(0,480,end(bytes(128,128,128,128,0,144,60,1))),"VLQ overflow");
        rejects(file(0,480,end(bytes(0,255,81,2,1,2))),"bad tempo length");
        rejects(file(0,480,end(bytes(0,255,81,3,0,0,0))),"zero tempo");
        rejects(file(0,480,end(bytes(0,241,0))),"system status");
        rejects(file(0,480,end(bytes(0,144,60,1,0,255,1,0,0,61,1))),"running reset after meta");
        rejects(file(0,1,end(bytes(255,255,255,127,144,60,1))),"duration bound");
        ByteArrayOutputStream many = new ByteArrayOutputStream();
        for (int i = 0; i < 100_001; i++) many.write(bytes(0,144,60,0));
        rejects(file(0,480,end(many.toByteArray())),"event bound");
        byte[] extra = Arrays.copyOf(demo,demo.length+1); rejects(extra,"trailing bytes");
        byte[] hugeChunk = demo.clone(); Arrays.fill(hugeChunk,18,22,(byte)255); rejects(hugeChunk,"chunk bound");
        // Deterministic malformed-input fuzzing must only yield a song or IOException.
        Random random = new Random(20261114);
        for (int i = 0; i < 2000; i++) {
            byte[] mutated = demo.clone();
            for (int j = 0; j < 4; j++) mutated[random.nextInt(mutated.length)] = (byte) random.nextInt(256);
            try { MidiFile.parse(mutated); } catch (IOException expected) { }
        }
        tests++;
        System.out.println("PASS " + tests + " assertions; 2000 deterministic malformed-input cases");
    }
}
