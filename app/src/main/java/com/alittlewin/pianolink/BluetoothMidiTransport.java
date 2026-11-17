package com.alittlewin.pianolink;

import android.annotation.SuppressLint;
import android.bluetooth.*;
import android.content.Context;
import android.os.*;
import android.util.Log;
import java.util.*;
import java.util.function.Consumer;

/** Owns only this app's GATT client, never bonds, scans, or disconnects other clients. */
@SuppressLint("MissingPermission")
public final class BluetoothMidiTransport {
    public interface Listener {
        void onState(String state, boolean ready);
        void onError(String message);
        /** A whitelisted Roland parameter value reported by the piano (MIDI thread). */
        default void onParam(int address, int value) { }
        /** A channel message played on the piano itself (MIDI thread). Read-only: nothing is sent back. */
        default void onChannelMessage(int status, int data1, int data2) { }
    }
    private static final String TAG = "PianoLinkBLE";
    private static final UUID SERVICE = UUID.fromString("03b80e5a-ede8-4b33-a751-6ce34ec4c700");
    private static final UUID MIDI = UUID.fromString("7772e5db-3868-4112-a1a9-f2669d106bf3");
    private static final UUID CCCD = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");
    private final Context context;
    private final Listener listener;
    private final HandlerThread thread = new HandlerThread("PianoLink-MIDI");
    private final Handler handler;
    private final ArrayDeque<byte[]> queue = new ArrayDeque<>();
    /** Remaining BLE packets of a SysEx split across writes; always finished before new messages. */
    private final ArrayDeque<byte[]> sysexPackets = new ArrayDeque<>();
    private final BleMidiCodec.SysExAssembler assembler = new BleMidiCodec.SysExAssembler();
    private final BleMidiCodec.ChannelDecoder decoder = new BleMidiCodec.ChannelDecoder();
    private BluetoothGatt gatt;
    private BluetoothGattCharacteristic characteristic;
    private volatile boolean ready;
    /** connection = 1 was sent on this GATT link. */
    private boolean announced;
    private boolean writing;
    private long nextWriteAt;
    private long txCount;
    private long rxCount;
    private Consumer<byte[]> submittedObserver = message -> { };
    private volatile String selectedName = "FP-30";
    private final Runnable connectionTimeout = () -> fail("Hết thời gian mở MIDI. Giữ nguyên ghép đôi và thử lại.");
    private final Runnable writeTimeout = () -> fail("Đàn chưa phản hồi lượt ghi MIDI.");

    public BluetoothMidiTransport(Context context, Listener listener) {
        this.context = context.getApplicationContext();
        this.listener = listener;
        thread.start();
        handler = new Handler(thread.getLooper());
    }
    public Handler handler() { return handler; }
    public boolean isReady() { return ready; }
    public String deviceName() { return selectedName; }
    public void setSubmittedObserver(Consumer<byte[]> observer) { handler.post(() -> submittedObserver = observer); }
    public void connectExisting() { handler.post(() -> { attempt = 0; connectOnThread(); }); }

    /** Connection attempts after the first one, when the link could not be established. */
    private static final int MAX_RETRIES = 2;
    private int attempt;
    private final Runnable retryConnect = this::connectOnThread;

    private void connectOnThread() {
        if (ready) { listener.onState("Đã kết nối " + selectedName, true); return; }
        if (gatt != null) return;
        try {
            BluetoothManager manager = context.getSystemService(BluetoothManager.class);
            BluetoothAdapter adapter = manager == null ? null : manager.getAdapter();
            if (adapter == null || !adapter.isEnabled()) {
                fail("Bluetooth chưa bật. App không thay đổi cài đặt Bluetooth."); return;
            }
            Map<String, BluetoothDevice> candidates = new LinkedHashMap<>();
            Set<String> connected = new HashSet<>();
            for (BluetoothDevice device : manager.getConnectedDevices(BluetoothProfile.GATT)) {
                connected.add(device.getAddress());
                if ("FP-30".equalsIgnoreCase(device.getName())) candidates.put(device.getAddress(), device);
            }
            for (BluetoothDevice device : adapter.getBondedDevices()) {
                if ("FP-30".equalsIgnoreCase(device.getName())) candidates.put(device.getAddress(), device);
            }
            if (candidates.isEmpty()) {
                fail("Chưa thấy FP-30 trong thiết bị đã ghép đôi hoặc đang kết nối."); return;
            }
            if (candidates.size() != 1) {
                fail("Có nhiều FP-30. Cần chọn đúng đàn trước khi phát."); return;
            }
            BluetoothDevice device = candidates.values().iterator().next();
            selectedName = device.getName();
            Log.i(TAG, "CONNECT existing_device=" + selectedName + " physical_already_connected=" + connected.contains(device.getAddress()));
            listener.onState("Đang mở MIDI trên kết nối " + selectedName + "…", false);
            gatt = device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE,
                    BluetoothDevice.PHY_LE_1M_MASK, handler);
            if (gatt == null) { fail("Android chưa mở được GATT client."); return; }
            handler.postDelayed(connectionTimeout, 15000);
        } catch (SecurityException | IllegalStateException e) {
            fail("Quyền Bluetooth hoặc thiết bị chưa sẵn sàng: " + e.getClass().getSimpleName());
        }
    }

    private final BluetoothGattCallback callback = new BluetoothGattCallback() {
        @Override public void onConnectionStateChange(BluetoothGatt current, int status, int state) {
            if (current != gatt) return;
            Log.i(TAG, "GATT status=" + status + " state=" + state);
            if (status != BluetoothGatt.GATT_SUCCESS) {
                // 133 (GATT_ERROR) or 62 (HCI "connection failed to be established") while opening:
                // the piano did not answer. Often transient; retry on a fresh client after closing this one.
                if (!ready && characteristic == null && attempt < MAX_RETRIES) { retryLater(status); return; }
                fail(ready ? "Mất kết nối với đàn (mã " + status + "). Bài đang phát được tạm dừng; kết nối lại rồi bấm Phát để đàn tiếp." : openFailure(status));
                return;
            }
            if (state == BluetoothProfile.STATE_CONNECTED) {
                if (!current.discoverServices()) fail("Chưa đọc được dịch vụ BLE-MIDI.");
            } else if (state == BluetoothProfile.STATE_DISCONNECTED) {
                fail("Mất kết nối với đàn. Bài đang phát được tạm dừng; kết nối lại rồi bấm Phát để đàn tiếp.");
            }
        }
        @Override public void onServicesDiscovered(BluetoothGatt current, int status) {
            if (current != gatt) return;
            if (status != BluetoothGatt.GATT_SUCCESS) { fail("Đọc dịch vụ lỗi " + status); return; }
            BluetoothGattService service = current.getService(SERVICE);
            characteristic = service == null ? null : service.getCharacteristic(MIDI);
            if (characteristic == null || (characteristic.getProperties() & BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) == 0) {
                fail("Thiết bị không có MIDI write-without-response."); return;
            }
            BluetoothGattDescriptor descriptor = characteristic.getDescriptor(CCCD);
            if (descriptor == null || !current.setCharacteristicNotification(characteristic, true)) {
                fail("Chưa đăng ký được thông báo MIDI."); return;
            }
            boolean submitted;
            if (Build.VERSION.SDK_INT >= 33) {
                submitted = current.writeDescriptor(descriptor, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE) == BluetoothStatusCodes.SUCCESS;
            } else {
                descriptor.setValue(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE);
                submitted = current.writeDescriptor(descriptor);
            }
            if (!submitted) fail("Chưa gửi được đăng ký MIDI.");
        }
        @Override public void onDescriptorWrite(BluetoothGatt current, BluetoothGattDescriptor descriptor, int status) {
            if (current != gatt || !CCCD.equals(descriptor.getUuid())) return;
            if (status != BluetoothGatt.GATT_SUCCESS) { fail("Đăng ký MIDI lỗi " + status); return; }
            handler.removeCallbacks(connectionTimeout);
            ready = true;
            announced = false;
            decoder.reset();
            Log.i(TAG, "READY device=" + selectedName + " bonded_state_unchanged=true");
            listener.onState("Đã kết nối " + selectedName + " · BLE-MIDI", true);
            // Read-only: learn the current master volume so the slider starts from the piano's value.
            enqueue(RolandParam.read(RolandParam.MASTER_VOLUME), 256);
            enqueue(RolandParam.read(RolandParam.MASTER_VOLUME_LIMIT), 256);
        }
        @Override public void onCharacteristicWrite(BluetoothGatt current, BluetoothGattCharacteristic value, int status) {
            if (current != gatt || !MIDI.equals(value.getUuid()) || !writing) return;
            handler.removeCallbacks(writeTimeout);
            writing = false;
            if (status != BluetoothGatt.GATT_SUCCESS) { fail("Ghi MIDI lỗi " + status); return; }
            txCount++;
            Log.d(TAG, "TX_OK packets=" + txCount);
            drain();
        }
        @Override public void onCharacteristicChanged(BluetoothGatt current, BluetoothGattCharacteristic value, byte[] data) {
            if (current == gatt && MIDI.equals(value.getUuid())) receive(data);
        }
        @SuppressWarnings("deprecation") // getValue() is the only API before 33
        @Override public void onCharacteristicChanged(BluetoothGatt current, BluetoothGattCharacteristic value) {
            if (Build.VERSION.SDK_INT < 33 && current == gatt && MIDI.equals(value.getUuid())) receive(value.getValue());
        }
    };

    private void receive(byte[] packet) {
        rxCount++;
        decoder.accept(packet, listener::onChannelMessage);
        for (byte[] sysex : assembler.accept(packet)) {
            RolandParam.Reply reply = RolandParam.parse(sysex);
            if (reply == null) continue;
            if (RolandParam.isReadable(reply.address) && reply.value() >= 0) {
                Log.i(TAG, "RX_PARAM address=" + Integer.toHexString(reply.address) + " value=" + reply.value());
                listener.onParam(reply.address, reply.value());
            }
        }
    }

    /** Re-reads the master volume (read-only RQ1). Safe to call from any thread. */
    public void requestMasterVolume() {
        handler.post(() -> { if (ready) enqueue(RolandParam.read(RolandParam.MASTER_VOLUME), 256); });
    }

    /** Sends the master volume DT1. Only call in response to the user moving the slider. */
    public void writeMasterVolume(int value) {
        userWrite("master_volume=" + value, RolandParam.writeMasterVolume(value));
    }

    /** Reads the state of the piano's metronome (read-only RQ1): running, tempo, click level. */
    public void requestMetronome() {
        handler.post(() -> {
            if (!ready) return;
            enqueue(RolandParam.read(RolandParam.METRONOME_STATUS), 256);
            enqueue(RolandParam.read(RolandParam.TEMPO), 256);
            enqueue(RolandParam.read(RolandParam.METRONOME_VOLUME), 256);
        });
    }

    /** Starts or stops the piano's metronome. Only call in response to the user pressing the button. */
    public void toggleMetronome() { userWrite("metronome_toggle", RolandParam.toggleMetronome()); }

    /** Sets the metronome tempo on the piano. Only call in response to the user. */
    public void writeTempo(int bpm) { userWrite("tempo=" + bpm, RolandParam.writeTempo(bpm)); }

    /** Sets the metronome click level on the piano. Only call in response to the user. */
    public void writeMetronomeVolume(int value) { userWrite("metronome_volume=" + value, RolandParam.writeMetronomeVolume(value)); }

    private void userWrite(String what, byte[] message) {
        handler.post(() -> {
            if (!ready) return;
            if (!announced) {
                // Without it the FP-30 answers reads but ignores writes.
                announced = true;
                Log.i(TAG, "TX_PARAM connection=1 user_initiated=true");
                enqueue(RolandParam.announceConnection(), 256);
            }
            Log.i(TAG, "TX_PARAM " + what + " user_initiated=true");
            enqueue(message, 256);
        });
    }

    /** Called only on the MIDI handler; rejects overload instead of silently dropping notes. */
    public boolean send(byte[] message) {
        return enqueue(message, 256);
    }
    public boolean sendCleanup(byte[] message) {
        return enqueue(message, 4096);
    }
    private boolean enqueue(byte[] message, int limit) {
        if (Looper.myLooper() != handler.getLooper()) throw new IllegalStateException("MIDI thread required");
        if (!ready) return false;
        if (queue.size() >= limit) {
            Log.e(TAG, "MIDI queue limit reached; player must stop and clean up");
            return false;
        }
        queue.add(message.clone());
        drain();
        return ready;
    }
    public boolean isDrained() { return queue.isEmpty() && sysexPackets.isEmpty() && !writing; }
    public long transmittedCount() { return txCount; }
    /** Drops queued playback messages; parameter SysEx (user volume, reads) is kept. */
    public void discardPending() { queue.removeIf(m -> !BleMidiCodec.isSysEx(m)); }

    private void drain() {
        if (!ready || writing || (queue.isEmpty() && sysexPackets.isEmpty())) return;
        long now = SystemClock.uptimeMillis();
        if (now < nextWriteAt) { handler.removeCallbacks(drainTask); handler.postAtTime(drainTask, nextWriteAt); return; }
        List<byte[]> batch;
        byte[] packet;
        if (!sysexPackets.isEmpty()) {
            batch = Collections.emptyList();
            packet = sysexPackets.removeFirst();
        } else {
            // Several messages per packet keep chords together; 20 bytes fits the default MTU.
            batch = BleMidiCodec.takePacket(queue, BleMidiCodec.DEFAULT_PAYLOAD);
            if (BleMidiCodec.isSysEx(batch.get(0))) {
                sysexPackets.addAll(BleMidiCodec.encodeSysEx(batch.get(0), SystemClock.elapsedRealtime(), BleMidiCodec.DEFAULT_PAYLOAD));
                Log.d(TAG, "TX_SYSEX bytes=" + batch.get(0).length + " packets=" + sysexPackets.size());
                batch = Collections.emptyList();
                packet = sysexPackets.removeFirst();
            } else {
                packet = BleMidiCodec.encodePacket(batch, SystemClock.elapsedRealtime());
            }
        }
        boolean submitted;
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                submitted = gatt.writeCharacteristic(characteristic, packet, BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE) == BluetoothStatusCodes.SUCCESS;
            } else {
                characteristic.setWriteType(BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE);
                characteristic.setValue(packet);
                submitted = gatt.writeCharacteristic(characteristic);
            }
        } catch (SecurityException | IllegalStateException e) { fail("MIDI write unavailable"); return; }
        if (!submitted) { fail("Android từ chối lượt ghi MIDI."); return; }
        for (byte[] midi : batch) submittedObserver.accept(midi);
        writing = true;
        nextWriteAt = now + 12;
        handler.postDelayed(writeTimeout, 2500);
    }
    private final Runnable drainTask = this::drain;

    private void retryLater(int status) {
        attempt++;
        handler.removeCallbacks(connectionTimeout);
        BluetoothGatt previous = gatt;
        gatt = null;
        if (previous != null) {
            try { previous.close(); } catch (SecurityException ignored) { }
        }
        long delay = 1000L * attempt;
        Log.w(TAG, "GATT open failed status=" + status + " retry=" + attempt + " in_ms=" + delay);
        listener.onState("Đàn chưa phản hồi, thử lại lần " + attempt + "…", false);
        handler.postDelayed(retryConnect, delay);
    }

    static String openFailure(int status) {
        return "Không mở được kết nối tới FP-30 (mã " + status + "). Đàn có thể đang nối với máy khác"
                + " (như điện thoại mở Roland Piano App), đang tắt hoặc ở xa. Ngắt máy kia rồi bấm Kết nối.";
    }

    private void fail(String message) {
        ready = false;
        handler.removeCallbacks(connectionTimeout);
        handler.removeCallbacks(writeTimeout);
        handler.removeCallbacks(drainTask);
        handler.removeCallbacks(retryConnect);
        queue.clear(); sysexPackets.clear(); writing = false;
        BluetoothGatt previous = gatt;
        gatt = null; characteristic = null;
        if (previous != null) {
            try { previous.close(); } catch (SecurityException ignored) { }
        }
        Log.e(TAG, message);
        listener.onState(message, false);
        listener.onError(message);
    }
    public void close() {
        handler.post(() -> {
            ready = false; queue.clear(); sysexPackets.clear(); handler.removeCallbacksAndMessages(null);
            if (gatt != null) { try { gatt.close(); } catch (SecurityException ignored) { } gatt = null; }
            thread.quitSafely();
        });
    }
}
