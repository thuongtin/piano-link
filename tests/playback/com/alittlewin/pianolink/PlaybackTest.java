package com.alittlewin.pianolink;
import com.alittlewin.pianolink.midi.MidiFile;
import android.os.SystemClock;
import java.io.*;
import java.nio.file.*;
import java.util.*;

public final class PlaybackTest {
    private static int checks;
    private static void check(boolean value, String name) { if (!value) throw new AssertionError(name); checks++; }
    private static byte[] b(int... values) { byte[] result = new byte[values.length]; for(int i=0;i<values.length;i++) result[i]=(byte)values[i]; return result; }
    private static void invalid(byte[] message) {
        try { BleMidiCodec.encode(message,0); throw new AssertionError("Invalid message accepted"); }
        catch (IllegalArgumentException expected) { checks++; }
    }
    private static final class Session {
        final BluetoothMidiTransport transport = new BluetoothMidiTransport();
        final List<String> states = new ArrayList<>();
        final List<Long> completedAt = new ArrayList<>();
        final PlaybackController player = new PlaybackController(transport,(state,playing,position,duration) -> {
            states.add(state); if (!playing) completedAt.add(SystemClock.elapsedRealtime());
        });
        // These scenarios were written for one message per packet; keep that timing.
        Session() { transport.payload = 5; transport.clock.advanceTo(0); }
        void at(long time) { transport.clock.advanceTo(time); }
    }
    private static MidiFile.Song chord() throws Exception {
        ByteArrayOutputStream track = new ByteArrayOutputStream();
        for (int i=0;i<16;i++) track.write(b(0,144,48+i,45));
        // Hold for ten seconds, leaving all sixteen notes active at stop.
        track.write(b(0xcb,0,255,47,0));
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        out.writeBytes("MThd"); out.writeInt(6); out.writeShort(0); out.writeShort(1); out.writeShort(480);
        out.writeBytes("MTrk"); out.writeInt(track.size()); out.write(track.toByteArray());
        return MidiFile.parse(bytes.toByteArray());
    }
    private static MidiFile.Song instantUnbalancedChord() throws Exception {
        byte[] track = b(0,144,60,45,0,144,64,45,0,255,47,0);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        out.writeBytes("MThd"); out.writeInt(6); out.writeShort(0); out.writeShort(1); out.writeShort(480);
        out.writeBytes("MTrk"); out.writeInt(track.length); out.write(track);
        return MidiFile.parse(bytes.toByteArray());
    }
    private static long count(List<byte[]> messages,int kind,int key) {
        return messages.stream().filter(m -> (m[0]&240)==kind && (m[1]&127)==key).count();
    }
    private static void silent(List<byte[]> messages) {
        boolean[][] notes = new boolean[16][128];
        boolean[] sustain = new boolean[16];
        for (byte[] m:messages) {
            int c=m[0]&15,k=m[0]&240;
            if(k==144) notes[c][m[1]&127]=m[2]!=0;
            if(k==128) notes[c][m[1]&127]=false;
            if(k==176 && m[1]==64) sustain[c]=m[2]>=64;
        }
        for(int c=0;c<16;c++) { check(!sustain[c],"Sustain drained channel "+c); for(int n=0;n<128;n++) check(!notes[c][n],"Note drained "+c+":"+n); }
    }
    public static void main(String[] args) throws Exception {
        long[] times={0,127,128,8191,8192};
        int[][] headers={{128,128},{128,255},{129,128},{191,255},{128,128}};
        for(int i=0;i<times.length;i++) check(Arrays.equals(BleMidiCodec.encode(b(144,60,45),times[i]),b(headers[i][0],headers[i][1],144,60,45)),"Timestamp "+times[i]);
        for(int status=128;status<240;status+=16) {
            boolean shortMessage=status==192 || status==208;
            check(BleMidiCodec.encode(shortMessage?b(status,12):b(status,60,0),0).length==(shortMessage?4:5),"Channel status "+status);
        }
        invalid(null); invalid(b()); invalid(b(144)); invalid(b(144,60)); invalid(b(144,60,1,2));
        invalid(b(192,60,1)); invalid(b(208,60,1)); invalid(b(127,60,1)); invalid(b(240,60,1)); invalid(b(255,60,1)); invalid(b(144,128,1)); invalid(b(144,60,255));
        MidiFile.Song demo = MidiFile.parse(Files.readAllBytes(Path.of("demo/demo.mid")));
        Session normal = new Session(); normal.player.play(demo); normal.at(3999);
        check(normal.completedAt.isEmpty(),"No premature completion"); normal.at(4100);
        check(normal.completedAt.size()==1 && normal.completedAt.get(0)>=4000,"Demo duration completed after drain");
        check(normal.transport.submitted.size()>=17,"All demo events submitted");
        for(int i=0;i<16;i++) check(normal.transport.submittedAt.get(i)==(i/2)*500L+(i%2)*450L,"Demo schedule "+i);
        silent(normal.transport.acknowledged);

        Session queuedOff = new Session(); queuedOff.transport.callbackDelay=1000;
        queuedOff.player.play(demo); queuedOff.at(500); queuedOff.player.stop(); queuedOff.at(500);
        check(queuedOff.completedAt.isEmpty(),"Stop waits for in-flight note"); queuedOff.at(3500);
        check(count(queuedOff.transport.acknowledged,128,60)>=1,"Queued noteoff replaced by cleanup");
        silent(queuedOff.transport.acknowledged);

        Session delayed = new Session(); delayed.transport.callbackDelay=100;
        delayed.player.play(chord()); delayed.at(1500);
        check(delayed.transport.submitted.size()==16,"Sixteen notes active before stop");
        final long[] shutdownAt={-1};
        delayed.player.stop(); delayed.player.shutdown(() -> { shutdownAt[0]=SystemClock.elapsedRealtime(); delayed.transport.close(); });
        delayed.at(1500); delayed.at(3200);
        check(shutdownAt[0]==-1 && !delayed.transport.closed,"Shutdown waits for last sustain acknowledgement");
        delayed.at(3400);
        check(shutdownAt[0]>=3300 && delayed.transport.closed,"Shutdown after complete cleanup drain");
        for(int note=48;note<64;note++) check(count(delayed.transport.acknowledged,128,note)>=1,"Delayed noteoff "+note);
        check(count(delayed.transport.acknowledged,176,64)>=1,"Delayed sustain off");
        silent(delayed.transport.acknowledged);

        Session repeated = new Session(); repeated.transport.callbackDelay=100;
        repeated.player.play(chord()); repeated.at(1500);
        repeated.player.stop(); repeated.at(1525); repeated.player.stop(); repeated.at(1625);
        repeated.player.shutdown(repeated.transport::close); repeated.at(5000);
        check(repeated.transport.closed,"Repeated stop then lifecycle shutdown completes");
        for(int note=48;note<64;note++) check(count(repeated.transport.acknowledged,128,note)>=1,"Repeated stop retains noteoff "+note);
        silent(repeated.transport.acknowledged);

        Session reconnect = new Session(); reconnect.transport.callbackDelay=100;
        reconnect.player.play(chord()); reconnect.at(1500); reconnect.transport.disconnect();
        reconnect.player.connectionLost(); reconnect.at(1500);
        int before=reconnect.transport.submitted.size(); reconnect.transport.reconnect(); reconnect.player.connectionReady(); reconnect.at(3500);
        check(reconnect.transport.submitted.size()>before,"Reconnect submits retained-note cleanup");
        for(int note=48;note<64;note++) check(count(reconnect.transport.acknowledged,128,note)>=1,"Reconnect noteoff "+note);
        check(reconnect.transport.isDrained(),"Reconnect cleanup drained");
        check(reconnect.states.contains(PlaybackController.STATE_INTERRUPTED),"Lost link pauses the piece instead of ending it");
        check(PlaybackController.STATE_RECONNECTED.equals(reconnect.states.get(reconnect.states.size()-1)),"Reconnect waits for Play");
        silent(reconnect.transport.acknowledged);
        int quiet=reconnect.transport.submitted.size(); reconnect.at(6000);
        check(reconnect.transport.submitted.size()==quiet,"Reconnect does not resume on its own");
        reconnect.player.resume(); reconnect.at(6100);
        check("Đang phát trên FP-30".equals(reconnect.states.get(reconnect.states.size()-1)),"Play after reconnect continues from the paused place");
        reconnect.player.stop(); reconnect.at(9000);
        silent(reconnect.transport.acknowledged);
        Session natural = new Session(); natural.transport.callbackDelay=100;
        natural.player.play(instantUnbalancedChord()); natural.at(0);
        check(natural.transport.submitted.size()==1,"Natural EOT leaves second noteon queued initially");
        check(natural.completedAt.isEmpty(),"Natural end waits for queued noteon");
        natural.at(499);
        check(natural.completedAt.isEmpty(),"Natural end waits for both noteoffs and sustain acknowledgement");
        natural.at(600);
        check(count(natural.transport.acknowledged,128,60)==1,"Natural end cleans first note");
        check(count(natural.transport.acknowledged,128,64)==1,"Natural end cleans queued second note");
        check(natural.transport.isReady() && !natural.transport.closed && natural.transport.isDrained(),"Natural end remains connected and drained");
        check(natural.completedAt.size()==1 && natural.completedAt.get(0)>=500,"Natural end reports completion after cleanup");
        silent(natural.transport.acknowledged);
        System.out.println("PASS "+checks+" assertions; codec and 6 virtual-clock playback scenarios");
    }
}
