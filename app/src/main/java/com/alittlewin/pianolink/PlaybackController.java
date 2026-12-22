package com.alittlewin.pianolink;

import android.os.Handler;
import android.os.SystemClock;
import android.util.Log;
import com.alittlewin.pianolink.midi.MidiFile;
import com.alittlewin.pianolink.practice.PracticeSession;
import com.alittlewin.pianolink.score.Performance;
import java.util.Arrays;

/**
 * Serial, monotonic playback of a {@link Performance} with explicit note ownership
 * and a drained stop. Adds pause/resume, seek, speed, A-B loop, per-part mute and
 * a touch-strength scale. All state lives on the transport's MIDI thread.
 *
 * Every message goes out on MIDI channel 1. Unisons are reference-counted per
 * pitch so the shared key only receives Note Off when its last voice ends. The
 * submit-time ledger {@link #active} remains the source of truth for cleanup.
 */
public final class PlaybackController {
    public interface Listener {
        void onPlayback(String state, boolean playing, long positionMicros, long durationMicros);
        /** Called after a pause request with the position playback will resume from. */
        default void onPaused(long positionMicros, long durationMicros) { }
        /** Practice progress changed: a key was graded, the clock started or stopped waiting. */
        default void onPractice(PracticeSession session, boolean waiting, long positionMicros) { }
        /** An A-B loop pass ended while practising; [pass] holds the counters of that pass. */
        default void onPracticePass(PracticeSession.Stats pass) { }
        /** A key was graded ({@link PracticeSession#CORRECT}, {@code ADVANCED} or {@code WRONG}) at score position [positionMicros]. */
        default void onPracticeKey(PracticeSession session, int pitch, int result, long positionMicros) { }
        /** The player's sustain pedal moved while practising, felt at score position [positionMicros]. */
        default void onPracticePedal(PracticeSession session, boolean down, long positionMicros) { }
    }
    /** State text reported while paused; listeners may compare against it. */
    public static final String STATE_PAUSED = "Tạm dừng";
    /** The link to the piano dropped mid-piece: paused at that place, waiting for a reconnect. */
    public static final String STATE_INTERRUPTED = "Mất kết nối với đàn · bài đang tạm dừng";
    /** The link is back after an interruption; playback continues only when the user presses Play. */
    public static final String STATE_RECONNECTED = "Đã kết nối lại · bấm Phát để đàn tiếp";

    /** Whether [state] is one of the paused states (playback can resume from its position). */
    public static boolean isPausedState(String state) {
        return STATE_PAUSED.equals(state) || STATE_INTERRUPTED.equals(state) || STATE_RECONNECTED.equals(state);
    }
    /** Delay test: progress of the clicks, then the click and key times to estimate from. */
    public interface ProbeListener {
        void onProbeBeat(int beat, int beats, int keys);
        void onProbeDone(long[] beatNanos, long[] keyNanos, boolean completed);
    }
    public static final int MIN_SPEED_PERMILLE = 250;
    public static final int MAX_SPEED_PERMILLE = 2000;
    private static final int CHANNEL = 0;
    private static final long PROGRESS_MICROS = 33_000;

    private final BluetoothMidiTransport transport;
    private final Handler handler;
    private final Listener listener;
    private final boolean[][] active = new boolean[16][128];
    private final boolean[] channels = new boolean[16];
    private final boolean[] pedalUsed = new boolean[3];
    private final int[][] voices = new int[Performance.MAX_PARTS][128];
    private final int[] sounding = new int[128];
    private Performance performance;
    private boolean running;
    private boolean paused;
    private long pausedAtUs;
    private long anchorNanos;
    private long anchorScoreUs;
    private int speedPermille = 1000;
    private int velocityPercent = 100;
    private int mutedParts;
    private boolean pedalEnabled = true;
    private long loopStartUs = -1, loopEndUs = -1;
    private long startTx;
    private int index;
    private long lastProgressNanos;
    private long generation;
    /** Generation of a start still waiting for the previous releases to drain; -1 when none was. */
    private long pendingStart = -1;
    private Runnable onStopped;
    /** Practice grading; in wait mode its gate holds the clock until the chord is played. */
    private PracticeSession practice;
    private boolean holding;
    private long holdStartNanos;
    /** Wall time each key was last sent by the player: an echo from the piano is not the user's key. */
    private final long[] sentOnNanos = new long[128];
    static final long ECHO_NANOS = 60_000_000L;
    /** Measured delay of a key the user strikes in time with what they hear; graded that much earlier. */
    private long inputLatencyNanos;
    private ProbeListener probe;
    private long[] probeBeats;
    private long[] probeKeys = new long[0];
    private int probeCount, probeKeyCount, probePitch;
    private long probeToken;

    public PlaybackController(BluetoothMidiTransport transport, Listener listener) {
        this.transport = transport; this.handler = transport.handler(); this.listener = listener;
        transport.setSubmittedObserver(this::track);
    }

    /** Compatibility entry point: plays an SMF through the message policy. */
    public void play(MidiFile.Song next) { play(Performance.fromSong(next), 0); }

    public void play(Performance next, long startUs) { handler.post(() -> start(next, startUs)); }
    public void stop() { handler.post(() -> finish("Đã dừng", false)); }
    /** The link dropped: a piece in progress pauses where it was instead of ending. */
    public void connectionLost() { handler.post(this::interruptNow); }
    /** The link is (back) up: a paused piece releases what the piano may still hold and waits for Play. */
    public void connectionReady() { handler.post(this::reconnected); }
    public void shutdown(Runnable afterDrain) {
        handler.post(() -> { onStopped = afterDrain; finish("Đã dừng", false); });
    }
    public void pause() { handler.post(this::pauseNow); }
    /**
     * Pauses any piece or delay test, waits until every release reached the piano, then runs
     * [then] on the MIDI thread. Dropped when the link is lost first.
     */
    public void pauseAndDrain(Runnable then) {
        handler.post(() -> {
            if (probe != null) endProbe(probeToken, false);
            drainThen(then);
        });
    }
    private void drainThen(Runnable then) {
        if (!transport.isReady()) return;
        pauseNow();
        // A start waiting for the same drain would begin right after [then]: end it instead.
        if (pendingStart == generation) finish("Đã dừng", false);
        if (transport.isDrained()) then.run();
        else handler.postDelayed(() -> drainThen(then), 25);
    }
    public void resume() { handler.post(this::resumeNow); }
    public void seek(long positionUs) { handler.post(() -> seekNow(positionUs)); }
    public void setSpeed(int permille) {
        handler.post(() -> {
            int clamped = Math.max(MIN_SPEED_PERMILLE, Math.min(MAX_SPEED_PERMILLE, permille));
            if (running) { long position = position(); speedPermille = clamped; anchor(position); reschedule(); }
            else speedPermille = clamped;
        });
    }
    /** Loop between two score positions; pass a negative end (or end <= start) to clear. */
    public void setLoop(long startUs, long endUs) {
        handler.post(() -> {
            if (endUs <= startUs || startUs < 0) { loopStartUs = -1; loopEndUs = -1; return; }
            loopStartUs = startUs; loopEndUs = endUs;
            if (running) reschedule();
        });
    }
    /** Bit n mutes part n (score: 0 right hand, 1 left hand; MIDI: track n). */
    public void setMutedParts(int mask) {
        handler.post(() -> {
            int added = mask & ~mutedParts;
            mutedParts = mask;
            for (int part = 0; part < Performance.MAX_PARTS; part++) {
                if ((added & (1 << part)) == 0) continue;
                for (int pitch = 0; pitch < 128; pitch++) {
                    while (voices[part][pitch] > 0) {
                        if (!releaseVoice(part, pitch)) { finish("Gửi MIDI lỗi · bài đã dừng", false); return; }
                    }
                }
            }
        });
    }
    public void setVelocityPercent(int percent) { handler.post(() -> velocityPercent = Math.max(25, Math.min(200, percent))); }
    public void setPedalEnabled(boolean enabled) { handler.post(() -> pedalEnabled = enabled); }

    /** Starts (non-null) or ends practice grading; the session restarts at the current position. */
    public void setPractice(PracticeSession session) {
        handler.post(() -> {
            practice = session;
            holding = false;
            if (session != null) {
                long at = running ? position() : paused ? pausedAtUs : 0;
                session.seek(at);
                listener.onPractice(session, false, at);
            }
            if (running) reschedule();
        });
    }

    /** A key the user struck on the piano (Note On from the FP-30). */
    public void keyPlayed(int pitch, long receivedNanos) {
        handler.post(() -> { if (probe != null) probeKey(pitch, receivedNanos); else grade(pitch, receivedNanos); });
    }

    /** The user's own sustain pedal (CC 64 from the FP-30) while practising; nothing is sent. */
    public void pedalPlayed(boolean down, long receivedNanos) {
        handler.post(() -> {
            PracticeSession session = practice;
            if (session == null || !running) return;
            long at = holding ? session.gateUs() : positionAt(receivedNanos - inputLatencyNanos);
            listener.onPracticePedal(session, down, at);
        });
    }

    /** Keys are graded as if struck [ms] earlier: the measured Bluetooth delay (0..250). */
    public void setInputLatencyMs(int ms) {
        handler.post(() -> inputLatencyNanos = Math.max(0, Math.min(250, ms)) * 1_000_000L);
    }

    /**
     * Delay test, only while nothing plays: [beats] short notes of [pitch] every [intervalMs] on the
     * piano. Keys the user strikes meanwhile are collected for {@link ProbeListener#onProbeDone}.
     */
    public void startProbe(int pitch, int beats, long intervalMs, ProbeListener l) {
        handler.post(() -> {
            if (running || paused || probe != null || !transport.isReady()) { l.onProbeDone(new long[0], new long[0], false); return; }
            probe = l; probePitch = pitch & 127; probeBeats = new long[beats]; probeKeys = new long[beats * 3];
            probeCount = 0; probeKeyCount = 0;
            long token = ++probeToken;
            long first = SystemClock.uptimeMillis() + 600;
            for (int i = 0; i < beats; i++) {
                int beat = i;
                handler.postAtTime(() -> probeBeat(token, beat), first + i * intervalMs);
                handler.postAtTime(() -> probeRelease(token), first + i * intervalMs + 120);
            }
            handler.postAtTime(() -> endProbe(token, true), first + beats * intervalMs + 500);
        });
    }

    public void stopProbe() { handler.post(() -> endProbe(probeToken, false)); }

    private void probeBeat(long token, int beat) {
        if (token != probeToken || probe == null) return;
        if (!transport.isReady()) { endProbe(token, false); return; }
        sentOnNanos[probePitch] = SystemClock.elapsedRealtimeNanos();
        if (!transport.send(new byte[]{(byte) (0x90 | CHANNEL), (byte) probePitch, 80})) { endProbe(token, false); return; }
        probeBeats[probeCount++] = sentOnNanos[probePitch];
        probe.onProbeBeat(probeCount, probeBeats.length, probeKeyCount);
    }

    private void probeRelease(long token) {
        if (token != probeToken || probe == null || !transport.isReady()) return;
        transport.send(new byte[]{(byte) (0x80 | CHANNEL), (byte) probePitch, 0});
    }

    private void probeKey(int pitch, long nanos) {
        // The piano may echo the click back; that is not the user's key.
        if (pitch == probePitch && nanos - sentOnNanos[pitch] < ECHO_NANOS) return;
        if (probeKeyCount < probeKeys.length) probeKeys[probeKeyCount++] = nanos;
        probe.onProbeBeat(probeCount, probeBeats.length, probeKeyCount);
    }

    private void endProbe(long token, boolean completed) {
        if (token != probeToken || probe == null) return;
        ProbeListener l = probe;
        probe = null;
        probeToken++;
        if (transport.isReady()) transport.send(new byte[]{(byte) (0x80 | CHANNEL), (byte) probePitch, 0});
        l.onProbeDone(Arrays.copyOf(probeBeats, probeCount), Arrays.copyOf(probeKeys, probeKeyCount), completed);
    }

    /** Runs [task] on the MIDI thread, after the keys already queued there. */
    public void onMidiThread(Runnable task) { handler.post(task); }

    private void grade(int pitch, long receivedNanos) {
        PracticeSession session = practice;
        if (session == null || !running || pitch < 0 || pitch > 127) return;
        if (sounding[pitch] > 0 && receivedNanos - sentOnNanos[pitch] < ECHO_NANOS) return;
        long gate = session.gateUs();
        // Graded where the clock was when the key arrived, not when this thread got to it.
        long at = holding ? gate : positionAt(receivedNanos - inputLatencyNanos);
        long waited = holding ? SystemClock.elapsedRealtimeNanos() - holdStartNanos : 0;
        int result = session.accept(pitch, at, speedPermille, waited);
        if (result == PracticeSession.IGNORED) return;
        listener.onPracticeKey(session, pitch, result, at);
        if (result == PracticeSession.ADVANCED && holding) {
            holding = false;
            anchor(gate); // the clock continues from the chord it waited at
            reschedule();
        }
        listener.onPractice(session, holding, at);
    }

    private void start(Performance next, long startUs) {
        if (probe != null) endProbe(probeToken, false);
        if (running || paused) finish("Đã dừng", false);
        if (!transport.isReady()) { listener.onPlayback("Chưa kết nối đàn", false, 0, next.durationUs); return; }
        if (!transport.isDrained()) {
            long token = ++generation;
            pendingStart = token;
            handler.postDelayed(() -> { if (token == generation) start(next, startUs); }, 25);
            return;
        }
        performance = next; running = true; paused = false; generation++; holding = false;
        if (practice != null) practice.seek(clampPosition(startUs));
        resetVoices();
        long from = clampPosition(startUs);
        index = performance.indexAt(from);
        anchor(from);
        startTx = transport.transmittedCount(); lastProgressNanos = Long.MIN_VALUE;
        Log.i("PianoLinkPlayer", "PLAY events=" + performance.size() + " duration_us=" + performance.durationUs
                + " start_us=" + from + " dropped=" + performance.droppedMessages);
        listener.onPlayback("Đang phát trên FP-30", true, from, performance.durationUs);
        if (!chasePedals()) { finish("Gửi MIDI lỗi · bài đã dừng", false); return; }
        tick();
    }

    private void pauseNow() {
        if (!running) return;
        pausedAtUs = clampPosition(position());
        handler.removeCallbacks(tickTask);
        running = false; paused = true; generation++; holding = false;
        silence();
        listener.onPlayback(STATE_PAUSED, false, pausedAtUs, performance.durationUs);
        listener.onPaused(pausedAtUs, performance.durationUs);
    }

    /**
     * Pauses at the current place without sending anything: the link is gone. The ledger of
     * sounding keys is kept so {@link #reconnected()} can release them once the piano is back.
     */
    private void interruptNow() {
        if (paused && performance != null) {
            listener.onPlayback(STATE_INTERRUPTED, false, pausedAtUs, performance.durationUs);
            return;
        }
        if (!running || performance == null) { finish("MIDI gián đoạn · bài đã dừng", false); return; }
        pausedAtUs = clampPosition(position());
        handler.removeCallbacks(tickTask);
        running = false; paused = true; generation++; holding = false;
        transport.discardPending();
        resetVoices();
        Log.i("PianoLinkPlayer", "INTERRUPTED at_us=" + pausedAtUs);
        listener.onPlayback(STATE_INTERRUPTED, false, pausedAtUs, performance.durationUs);
        listener.onPaused(pausedAtUs, performance.durationUs);
    }

    private void reconnected() {
        if (running) return;
        if (paused && performance != null) {
            silence(); // Note Off for every key and pedal sent before the drop
            listener.onPlayback(STATE_RECONNECTED, false, pausedAtUs, performance.durationUs);
            return;
        }
        finish("Sẵn sàng · âm thanh phát trên đàn", false);
    }

    private void resumeNow() {
        if (!paused || performance == null) return;
        if (!transport.isReady()) { listener.onPlayback(STATE_INTERRUPTED, false, pausedAtUs, performance.durationUs); return; }
        paused = false; running = true; generation++;
        index = performance.indexAt(pausedAtUs);
        anchor(pausedAtUs);
        lastProgressNanos = Long.MIN_VALUE;
        if (!chasePedals()) { finish("Gửi MIDI lỗi · bài đã dừng", false); return; }
        tick();
    }

    private void seekNow(long positionUs) {
        if (performance == null) return;
        long target = clampPosition(positionUs);
        if (paused) {
            pausedAtUs = target;
            if (practice != null) {
                practice.seek(target);
                listener.onPractice(practice, false, target);
            }
            listener.onPlayback(transport.isReady() ? STATE_PAUSED : STATE_INTERRUPTED, false, target, performance.durationUs);
            listener.onPaused(target, performance.durationUs);
            return;
        }
        if (!running) return;
        jumpTo(target);
        if (!running) return;
        lastProgressNanos = Long.MIN_VALUE;
        // The chord to play changed with the jump: show the new one at once.
        if (practice != null) listener.onPractice(practice, false, target);
        reschedule();
    }

    private void jumpTo(long target) {
        silence();
        holding = false;
        if (practice != null) practice.seek(target);
        index = performance.indexAt(target);
        anchor(target);
        if (!chasePedals()) finish("Gửi MIDI lỗi · bài đã dừng", false);
    }

    private long clampPosition(long us) { return Math.max(0, Math.min(us, performance.durationUs)); }

    private void anchor(long scoreUs) { anchorScoreUs = scoreUs; anchorNanos = SystemClock.elapsedRealtimeNanos(); }

    /** Score position in microseconds: exact integer arithmetic so 1.0x stays sample-accurate. */
    private long position() { return positionAt(SystemClock.elapsedRealtimeNanos()); }

    /** Score position at [nanos] (elapsedRealtime); never before the last anchor (start, seek, end of a wait). */
    private long positionAt(long nanos) {
        long elapsedUs = Math.max(0, nanos - anchorNanos) / 1000L;
        return anchorScoreUs + elapsedUs * speedPermille / 1000L;
    }

    private void reschedule() { handler.removeCallbacks(tickTask); tick(); }

    private final Runnable tickTask = this::tick;
    private void tick() {
        if (!running || performance == null) return;
        if (!transport.isReady()) { interruptNow(); return; }
        long now = position();
        if (loopEndUs > 0 && now >= loopEndUs) {
            if (practice != null) practice.closeBefore(loopEndUs);
            PracticeSession.Stats pass = practice != null ? practice.endPass() : null;
            jumpTo(loopStartUs);
            if (!running) return;
            now = loopStartUs;
            if (pass != null) { listener.onPracticePass(pass); listener.onPractice(practice, false, now); }
        }
        long gate = practice != null ? practice.gateUs() : -1;
        if (gate >= 0 && now >= gate) {
            if (!holding) {
                holding = true;
                holdStartNanos = SystemClock.elapsedRealtimeNanos();
                listener.onPractice(practice, true, gate);
            }
            anchor(gate); // time does not pass while waiting for the player
            now = gate;
        }
        if (practice != null && practice.advance(now, speedPermille)) listener.onPractice(practice, false, now);
        int size = performance.size();
        // Events at the gate (the other hand's notes of the same chord) wait for the player's keys.
        while (index < size && performance.timeUs[index] <= now && (gate < 0 || performance.timeUs[index] < gate)) {
            if (!emit(index++)) { finish("Gửi MIDI lỗi · bài đã dừng", false); return; }
        }
        long wallNanos = SystemClock.elapsedRealtimeNanos();
        if (lastProgressNanos == Long.MIN_VALUE || wallNanos - lastProgressNanos >= PROGRESS_MICROS * 1000L) {
            lastProgressNanos = wallNanos;
            listener.onPlayback("Đang phát trên FP-30", true, Math.min(now, performance.durationUs), performance.durationUs);
        }
        if (holding) { handler.postDelayed(tickTask, PROGRESS_MICROS / 1000); return; }
        if (loopEndUs < 0 && index == size && now >= performance.durationUs) {
            finish("Đã phát xong", true); return;
        }
        long next = index < size ? performance.timeUs[index] : performance.durationUs;
        if (loopEndUs > 0) next = Math.min(next, loopEndUs);
        long wallUs = Math.max(0, next - now) * 1000L / speedPermille;
        long delay = Math.min(PROGRESS_MICROS / 1000, Math.max(1, (wallUs + 999) / 1000));
        handler.postDelayed(tickTask, delay);
    }

    private boolean emit(int i) {
        int kind = performance.kind[i], part = performance.part[i];
        int value1 = performance.data1[i] & 127;
        if (kind == Performance.CONTROL) {
            if (!pedalEnabled) return true;
            return sendPedal(value1, performance.data2[i] & 127);
        }
        if (kind == Performance.NOTE_ON) {
            if ((mutedParts & (1 << part)) != 0) return true;
            int velocity = Math.max(1, Math.min(127, ((performance.data2[i] & 127) * velocityPercent + 50) / 100));
            voices[part][value1]++;
            sounding[value1]++;
            sentOnNanos[value1] = SystemClock.elapsedRealtimeNanos();
            return transport.send(new byte[]{(byte) (0x90 | CHANNEL), (byte) value1, (byte) velocity});
        }
        if (voices[part][value1] == 0) return true; // started while muted, or already released
        return releaseVoice(part, value1);
    }

    private boolean releaseVoice(int part, int pitch) {
        voices[part][pitch]--;
        if (--sounding[pitch] > 0) return true;
        return transport.send(new byte[]{(byte) (0x80 | CHANNEL), (byte) pitch, 0});
    }

    private boolean sendPedal(int controller, int value) {
        pedalUsed[Performance.pedalSlot(controller)] = true;
        return transport.send(new byte[]{(byte) (0xb0 | CHANNEL), (byte) controller, (byte) value});
    }

    /** Restores pedal controllers that are down at the cursor after a seek or resume. */
    private boolean chasePedals() {
        if (!pedalEnabled || index == 0) return true;
        int[] values = performance.pedalValuesBefore(index);
        for (int slot = 0; slot < 3; slot++) {
            if (values[slot] > 0 && !sendPedal(Performance.pedalController(slot), values[slot])) return false;
        }
        return true;
    }

    private void resetVoices() {
        for (int[] part : voices) Arrays.fill(part, 0);
        Arrays.fill(sounding, 0);
    }

    /** Drops queued messages and releases every submitted note and pedal; keeps the connection. */
    private void silence() {
        transport.discardPending();
        resetVoices();
        for (int c = 0; c < 16; c++) {
            for (int n = 0; n < 128; n++) {
                if (active[c][n] && transport.isReady()) transport.sendCleanup(new byte[]{(byte) (0x80 | c), (byte) n, 0});
            }
            if (channels[c] && transport.isReady()) {
                transport.sendCleanup(new byte[]{(byte) (0xb0 | c), 64, 0});
                if (pedalUsed[1]) transport.sendCleanup(new byte[]{(byte) (0xb0 | c), 66, 0});
                if (pedalUsed[2]) transport.sendCleanup(new byte[]{(byte) (0xb0 | c), 67, 0});
            }
        }
    }

    private void track(byte[] message) {
        int channel = message[0] & 15, kind = message[0] & 0xf0;
        channels[channel] = true;
        if (kind == 0x90 && message[2] != 0) active[channel][message[1] & 127] = true;
        else if (kind == 0x80 || kind == 0x90) active[channel][message[1] & 127] = false;
    }

    private void finish(String state, boolean complete) {
        handler.removeCallbacks(tickTask);
        running = false; paused = false;
        long token = ++generation;
        if (!complete) transport.discardPending();
        long duration = performance == null ? 0 : performance.durationUs;
        if (complete) cleanupAfterSongDrain(state, duration, token);
        else cleanupAndFinish(state, 0, duration, token);
    }
    private void cleanupAfterSongDrain(String state, long duration, long token) {
        if (token != generation) return;
        if (transport.isReady() && !transport.isDrained()) {
            handler.postDelayed(() -> cleanupAfterSongDrain(state, duration, token), 25); return;
        }
        cleanupAndFinish(state, duration, duration, token);
    }
    private void cleanupAndFinish(String state, long position, long duration, long token) {
        silence();
        awaitDrain(state, position, duration, token);
    }
    private void awaitDrain(String state, long position, long duration, long token) {
        if (token != generation) return;
        if (!transport.isDrained() && transport.isReady()) {
            handler.postDelayed(() -> awaitDrain(state, position, duration, token), 25); return;
        }
        String result = transport.isDrained() ? state : "MIDI chưa gửi hết · kiểm tra kết nối";
        Log.i("PianoLinkPlayer", "END state=" + result + " tx_acked=" + (transport.transmittedCount() - startTx) + " drained=" + transport.isDrained());
        listener.onPlayback(result, false, position, duration);
        if (transport.isReady() && transport.isDrained()) { Arrays.fill(channels, false); Arrays.fill(pedalUsed, false); }
        if (onStopped != null) { Runnable callback = onStopped; onStopped = null; callback.run(); }
    }
}
