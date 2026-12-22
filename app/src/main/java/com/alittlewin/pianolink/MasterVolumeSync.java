package com.alittlewin.pianolink;

import android.os.Handler;
import android.os.SystemClock;

/**
 * Coordinates FP-30 master volume reads, throttled user writes (<= 1 per 80 ms),
 * and read-back confirmation (250 ms after the final write) on the transport's
 * single MIDI thread. Never drops an edit arriving during the confirmation delay
 * and cancels all pending work on disconnect.
 */
public final class MasterVolumeSync {
    public interface Listener {
        /**
         * Reported on the MIDI thread whenever volume or limit changes.
         * {@code appliedEditSeq == -1L} signals a disconnect reset.
         */
        void onVolume(Integer value, Integer limit, long appliedEditSeq);
    }

    static final long WRITE_THROTTLE_MS = 80L;
    static final long CONFIRM_DELAY_MS = 250L;
    public static final int LIMIT_MAX = 4;

    private final BluetoothMidiTransport transport;
    private final Handler handler;
    private final Listener listener;
    private boolean ready;
    private Integer value;
    private Integer limit;
    private boolean pendingWrite;
    private int target = -1;
    private int lastSent = -1;
    private long nextSendAt;
    private long lastEditSeq;

    private final Runnable sendTask = this::sendNow;
    private final Runnable confirmTask = this::confirmNow;

    public MasterVolumeSync(BluetoothMidiTransport transport, Listener listener) {
        this.transport = transport;
        this.handler = transport.handler();
        this.listener = listener;
    }

    /** Called on the MIDI thread from the transport listener when link readiness changes. */
    public void onConnectionChanged(boolean isReady) {
        if (!isReady) {
            ready = false;
            value = null;
            limit = null;
            pendingWrite = false;
            target = -1;
            lastSent = -1;
            nextSendAt = 0;
            handler.removeCallbacks(sendTask);
            handler.removeCallbacks(confirmTask);
            listener.onVolume(null, null, -1L);
            return;
        }
        ready = true;
    }

    /** Called on the MIDI thread from the transport listener when a whitelisted param arrives. */
    public void onParam(int address, int rawValue) {
        if (!ready) return;
        if (address == RolandParam.MASTER_VOLUME) {
            if (pendingWrite) return;
            value = clamp(rawValue, 0, RolandParam.VOLUME_MAX);
            lastSent = value;
            listener.onVolume(value, limit, lastEditSeq);
        } else if (address == RolandParam.MASTER_VOLUME_LIMIT) {
            if (rawValue >= 0) {
                limit = clamp(rawValue, 0, LIMIT_MAX);
                listener.onVolume(value, limit, lastEditSeq);
            }
        }
    }

    /**
     * Records a user-initiated slider change. Safe to call from any thread.
     * Ignored until connected and the piano's current volume has been read.
     */
    public void setUserVolume(int rawValue, long editSeq) {
        handler.post(() -> {
            if (editSeq > lastEditSeq) lastEditSeq = editSeq;
            if (!ready || value == null) return;
            int v = clamp(rawValue, 0, RolandParam.VOLUME_MAX);
            value = v;
            target = v;
            pendingWrite = true;
            listener.onVolume(value, limit, lastEditSeq);
            handler.removeCallbacks(confirmTask);
            sendNow();
        });
    }

    /** Re-reads volume (and limit if unknown) via whitelisted RQ1. Safe from any thread. */
    public void refresh() {
        refresh(false, false);
    }

    /**
     * Re-reads volume (and limit if unknown). When {@code announceConnection} is true and
     * the piano has not yet answered a read-only RQ1, precedes the RQ1 with the whitelisted
     * Roland CONNECTION = 1 command (01 00 03 06 = 1), matching Roland Piano App's init order.
     */
    public void refresh(boolean announceConnection, boolean forceAnnounce) {
        handler.post(() -> {
            if (!ready || pendingWrite) return;
            boolean needLimit = limit == null;
            if (announceConnection) {
                transport.requestMasterVolumeWithConnection(needLimit, forceAnnounce);
            } else {
                transport.requestMasterVolume();
                if (needLimit) transport.requestMasterVolumeLimit();
            }
        });
    }

    private void sendNow() {
        if (!ready || !pendingWrite) return;
        if (target == lastSent) {
            handler.removeCallbacks(sendTask);
            scheduleConfirm();
            return;
        }
        long now = SystemClock.uptimeMillis();
        if (now < nextSendAt) {
            handler.removeCallbacks(sendTask);
            handler.postAtTime(sendTask, nextSendAt);
            return;
        }
        lastSent = target;
        transport.writeMasterVolume(lastSent);
        nextSendAt = now + WRITE_THROTTLE_MS;
        scheduleConfirm();
    }

    private void scheduleConfirm() {
        handler.removeCallbacks(confirmTask);
        handler.postDelayed(confirmTask, CONFIRM_DELAY_MS);
    }

    private void confirmNow() {
        if (!ready || !pendingWrite) return;
        if (target != lastSent) {
            sendNow();
            return;
        }
        handler.removeCallbacks(sendTask);
        pendingWrite = false;
        lastSent = -1;
        transport.requestMasterVolume();
    }

    private static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }
}
