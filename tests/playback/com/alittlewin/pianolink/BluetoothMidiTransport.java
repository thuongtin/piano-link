package com.alittlewin.pianolink;
import android.os.Handler;
import android.os.SystemClock;
import java.util.*;
import java.util.function.Consumer;
/** Test double for serial packet submit, delayed acknowledgement and queued-only discard. */
public final class BluetoothMidiTransport {
    public final Handler clock = new Handler();
    public final List<byte[]> submitted = new ArrayList<>(), acknowledged = new ArrayList<>();
    public final List<Long> submittedAt = new ArrayList<>();
    private final ArrayDeque<byte[]> queue = new ArrayDeque<>();
    private Consumer<byte[]> observer = message -> {};
    public boolean ready = true, closed;
    public long callbackDelay = 12;
    /** BLE payload bytes per packet; 5 forces the legacy one-message packets. */
    public int payload = BleMidiCodec.DEFAULT_PAYLOAD;
    public final List<byte[]> packets = new ArrayList<>();
    private boolean writing;
    private long connectionGeneration;
    public Handler handler() { return clock; }
    public boolean isReady() { return ready; }
    public boolean isDrained() { return queue.isEmpty() && !writing; }
    public long transmittedCount() { return acknowledged.size(); }
    public void setSubmittedObserver(Consumer<byte[]> observer) { clock.post(() -> this.observer = observer); }
    public boolean send(byte[] message) { return enqueue(message,256); }
    public boolean sendCleanup(byte[] message) { return enqueue(message,4096); }
    private boolean enqueue(byte[] message, int limit) {
        if (!ready || queue.size() >= limit) return false;
        queue.add(message.clone()); drain(); return ready;
    }
    public void discardPending() { queue.clear(); }
    private void drain() {
        if (!ready || writing || queue.isEmpty()) return;
        List<byte[]> batch = BleMidiCodec.takePacket(queue,payload);
        byte[] packet = BleMidiCodec.encodePacket(batch,SystemClock.elapsedRealtime());
        if (packet.length > Math.max(payload, 5)) throw new AssertionError("Packet exceeds payload");
        packets.add(packet);
        for (byte[] message : batch) { submitted.add(message); submittedAt.add(SystemClock.elapsedRealtime()); observer.accept(message); }
        writing = true;
        long token = connectionGeneration;
        clock.postDelayed(() -> {
            if (token != connectionGeneration) return;
            acknowledged.addAll(batch); writing = false; drain();
        },callbackDelay);
    }
    public void disconnect() { ready = false; queue.clear(); writing = false; connectionGeneration++; }
    public void reconnect() { ready = true; }
    public void close() { closed = true; disconnect(); clock.removeCallbacksAndMessages(null); }
}
