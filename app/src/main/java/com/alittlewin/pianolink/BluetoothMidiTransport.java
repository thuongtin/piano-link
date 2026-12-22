package com.alittlewin.pianolink;

import android.annotation.SuppressLint;
import android.bluetooth.*;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanFilter;
import android.bluetooth.le.ScanRecord;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.*;
import android.util.Log;
import java.util.*;
import java.util.function.Consumer;

/**
 * Owns only this app's GATT client; never auto-bonds, never removes pairing, never auto-accepts
 * pairing dialogs, never toggles Bluetooth, and never scans in the background. Opt-in BLE-MIDI
 * pairing runs only when the user explicitly requests it on the currently connected FP-30.
 */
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
    private static final ParcelUuid SERVICE_PARCEL_UUID = new ParcelUuid(SERVICE);
    private static final UUID MIDI = UUID.fromString("7772e5db-3868-4112-a1a9-f2669d106bf3");
    private static final UUID CCCD = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");
    private static final int MAX_DISCOVERY_RETRIES = 1;
    private static final long DISCOVERY_RETRY_DELAY_MS = 500L;
    private static final long MIDI_READ_TIMEOUT_MS = 1500L;
    private static final long WRITE_INTERVAL_MS = 12L;
    /** Roland FP-30 MIDI spec requires >= 40 ms between successive DT1 SysEx messages. */
    static final long SYSEX_INTERVAL_MS = 50L;
    private static final long WRITE_TIMEOUT_MS = 2500L;
    private static final int CONTROL_QUEUE_LIMIT = 512;
    static final long SCAN_TIMEOUT_MS = 6000L;
    static final long SCAN_SETTLE_MS = 1000L;
    static final long PAIRING_TIMEOUT_MS = 30_000L;
    static final long PAIRING_WRITE_WAIT_MS = 1_500L;
    static final long PAIRING_AUTH_FALLBACK_MS = 800L;
    static final long POST_BOND_READ_SETTLE_MS = 600L;
    static final long POST_BOND_OP_TIMEOUT_MS = 2_500L;
    static final long POST_BOND_CCCD_RETRY_MS = 250L;
    static final long POST_BOND_RECONNECT_DELAY_MS = 500L;
    enum WriteMode { NO_RESPONSE, DEFAULT }
    private enum PairPhase {
        NONE,
        WAITING_WRITE_DRAIN,
        READING_FOR_BOND,
        AWAITING_BOND_RESULT,
        AWAITING_POST_BOND_READ_FINISH,
        RECONFIGURING_CCCD,
        POST_BOND_READ
    }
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
    private BluetoothDevice targetDevice;
    private String connectSource = "existing";
    private BluetoothGattCharacteristic characteristic;
    private WriteMode writeMode;
    private int discoveryAttempt;
    private boolean discoveryStarted;
    private boolean rediscoveryPending;
    private boolean midiReadPending;
    private boolean rxLoggedFirst;
    private boolean allowScan;
    private boolean scanPermissionDenied;
    private boolean scannedThisAttempt;
    private volatile boolean scanning;
    private volatile boolean connecting;
    private boolean retryPending;
    private long scanToken;
    private BluetoothLeScanner activeScanner;
    private ScanCallback activeScanCallback;
    private final Map<String, BluetoothDevice> scanMatches = new LinkedHashMap<>();
    private volatile boolean ready;
    private volatile boolean linkBonded;
    private volatile boolean pairing;
    private volatile String pairingNotice;
    private PairPhase pairPhase = PairPhase.NONE;
    private long pairToken;
    private String pairTargetAddress;
    private boolean pairSawBonding;
    private boolean pairReadInFlight;
    private boolean pairReadCompletedAfterBond;
    private boolean pairCreateBondFallbackUsed;
    private boolean pairCccdRetried;
    private BroadcastReceiver bondReceiver;
    /** connection = 1 was sent on this GATT link. */
    private boolean announced;
    private boolean writing;
    private long nextWriteAt;
    private long nextSysExAt;
    private long txCount;
    private long rxCount;
    private Consumer<byte[]> submittedObserver = message -> { };
    private volatile String selectedName = "FP-30";
    private final Runnable connectionTimeout = () -> fail("Hết thời gian mở MIDI. Giữ nguyên ghép đôi và thử lại.");
    private final Runnable writeTimeout = () -> fail("Đàn chưa phản hồi lượt ghi MIDI.");
    private final Runnable rediscoverServices = this::rediscoverOnThread;
    private final Runnable midiReadTimeout = this::onMidiReadTimeout;
    private final Runnable scanTimeout = this::onScanTimeout;
    private final Runnable scanSettle = this::finishScanMatchOnThread;
    private final Runnable pairTimeout = this::onPairTimeout;
    private final Runnable pairFallback = this::onPairFallback;
    private final Runnable pairWriteWaitTimeout = this::onPairWriteWaitTimeout;
    private final Runnable postBondReadSettle = this::onPostBondReadSettle;
    private final Runnable postBondTimeout = this::onPostBondTimeout;
    private final Runnable postBondCccdRetry = this::onPostBondCccdRetry;

    public BluetoothMidiTransport(Context context, Listener listener) {
        this.context = context.getApplicationContext();
        this.listener = listener;
        thread.start();
        handler = new Handler(thread.getLooper());
    }
    public Handler handler() { return handler; }
    public boolean isReady() { return ready; }
    /** True when the active GATT link is ready on an OS-bonded BLE-MIDI device (encrypted RX capable). */
    public boolean isBonded() { return ready && linkBonded; }
    /** True while an explicit user-initiated BLE-MIDI pairing attempt is active on the connected FP-30. */
    public boolean isPairing() { return ready && pairing; }
    /** Optional non-fatal status or outcome message for the active opt-in pairing flow. */
    public String pairingNotice() { return ready ? pairingNotice : null; }
    public boolean isScanning() { return scanning; }
    public boolean isConnecting() { return !ready && (connecting || scanning); }
    public String deviceName() { return selectedName; }
    WriteMode activeWriteMode() { return writeMode; }
    public void setSubmittedObserver(Consumer<byte[]> observer) { handler.post(() -> submittedObserver = observer); }
    public void connectExisting() {
        handler.post(() -> beginConnectOnThread(false, false));
    }
    /** Existing-only connect used when the user granted BLUETOOTH_CONNECT but denied BLUETOOTH_SCAN. */
    public void connectExistingWithoutScanPermission() {
        handler.post(() -> beginConnectOnThread(false, true));
    }
    /** User-initiated foreground connect: checks connected/bonded FP-30 first, then runs one bounded BLE-MIDI scan. */
    public void connectWithScan() {
        handler.post(() -> beginConnectOnThread(true, false));
    }
    private void beginConnectOnThread(boolean scan, boolean scanDenied) {
        if (ready) { listener.onState(currentReadyStateText(), true); return; }
        if (gatt != null || scanning) return;
        handler.removeCallbacks(retryConnect);
        retryPending = false;
        targetDevice = null;
        attempt = 0;
        allowScan = scan;
        scanPermissionDenied = scanDenied;
        scannedThisAttempt = false;
        connectOnThread();
    }
    /** Stops any active foreground BLE-MIDI scan without disturbing an already-ready connection. */
    public void cancelScan() {
        handler.post(() -> {
            if (!scanning) return;
            stopScanOnThread("cancelled");
            allowScan = false;
            connecting = gatt != null || retryPending;
            listener.onState("Đã dừng quét tìm FP-30.", false);
        });
    }
    /**
     * Explicit opt-in BLE-MIDI pairing on the currently connected unbonded FP-30.
     * Follows Roland's CoreMIDIBLEDriver readCharacteristic(MIDI) path so Android displays
     * its standard pairing dialog for user approval; never auto-accepts or removes pairing.
     */
    public void requestPairing() {
        handler.post(this::beginPairingOnThread);
    }
    /** Stops waiting for an in-progress opt-in pairing attempt while keeping TX playback active. */
    public void cancelPairing() {
        handler.post(this::cancelPairingOnThread);
    }

    /** Connection attempts after the first one, when the link could not be established. */
    private static final int MAX_RETRIES = 2;
    private int attempt;
    private final Runnable retryConnect = this::retryConnectOnThread;

    private void connectOnThread() {
        if (ready) { listener.onState(currentReadyStateText(), true); return; }
        if (gatt != null || scanning) return;
        try {
            BluetoothManager manager = context.getSystemService(BluetoothManager.class);
            BluetoothAdapter adapter = manager == null ? null : manager.getAdapter();
            if (adapter == null || !adapter.isEnabled()) {
                fail("Bluetooth chưa bật. App không thay đổi cài đặt Bluetooth."); return;
            }
            Map<String, BluetoothDevice> candidates = new LinkedHashMap<>();
            Set<String> connected = new HashSet<>();
            List<BluetoothDevice> gattConnected = manager.getConnectedDevices(BluetoothProfile.GATT);
            if (gattConnected != null) {
                for (BluetoothDevice device : gattConnected) {
                    connected.add(device.getAddress());
                    if ("FP-30".equalsIgnoreCase(device.getName())) candidates.put(device.getAddress(), device);
                }
            }
            Set<BluetoothDevice> bonded = adapter.getBondedDevices();
            if (bonded != null) {
                for (BluetoothDevice device : bonded) {
                    if ("FP-30".equalsIgnoreCase(device.getName())) candidates.put(device.getAddress(), device);
                }
            }
            if (candidates.size() > 1) {
                fail("Có nhiều FP-30. Cần chọn đúng đàn trước khi phát."); return;
            }
            if (candidates.isEmpty()) {
                if (allowScan && !scannedThisAttempt) {
                    startScanOnThread(adapter);
                    return;
                }
                fail(scanPermissionDenied
                        ? "Chưa thấy FP-30 đã ghép đôi và chưa có quyền quét BLE-MIDI."
                        : "Chưa thấy FP-30 trong thiết bị đã ghép đôi hoặc đang kết nối.");
                return;
            }
            BluetoothDevice device = candidates.values().iterator().next();
            openGatt(device, "existing", connected.contains(device.getAddress()));
        } catch (SecurityException | IllegalStateException e) {
            fail("Quyền Bluetooth hoặc thiết bị chưa sẵn sàng: " + e.getClass().getSimpleName());
        }
    }

    private void retryConnectOnThread() {
        retryPending = false;
        if (ready || gatt != null || scanning) return;
        if (targetDevice != null) {
            try {
                openGatt(targetDevice, connectSource, false);
            } catch (SecurityException | IllegalStateException e) {
                fail("Quyền Bluetooth hoặc thiết bị chưa sẵn sàng: " + e.getClass().getSimpleName());
            }
        } else {
            connectOnThread();
        }
    }

    private void openGatt(BluetoothDevice device, String source, boolean physicalAlreadyConnected) {
        if (device == null) { fail("Chưa xác định được thiết bị FP-30."); return; }
        targetDevice = device;
        connectSource = source;
        String name = device.getName();
        if (name != null && !name.trim().isEmpty()) selectedName = name.trim();
        discoveryAttempt = 0;
        discoveryStarted = false;
        rediscoveryPending = false;
        midiReadPending = false;
        handler.removeCallbacks(midiReadTimeout);
        characteristic = null;
        writeMode = null;
        linkBonded = false;
        pairingNotice = null;
        cleanupPairingOnThread("open_gatt");
        connecting = true;
        Log.i(TAG, "CONNECT device=" + selectedName + " source=" + connectSource
                + " physical_already_connected=" + physicalAlreadyConnected
                + " bonded=" + isDeviceBonded(device));
        listener.onState("Đang mở MIDI trên kết nối " + selectedName + "…", false);
        gatt = device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE,
                BluetoothDevice.PHY_LE_1M_MASK, handler);
        if (gatt == null) { fail("Android chưa mở được GATT client."); return; }
        handler.removeCallbacks(connectionTimeout);
        handler.postDelayed(connectionTimeout, 15000);
    }

    private void startScanOnThread(BluetoothAdapter adapter) {
        if (adapter == null || !adapter.isEnabled()) {
            fail("Bluetooth chưa bật. App không thay đổi cài đặt Bluetooth."); return;
        }
        BluetoothLeScanner scanner = adapter.getBluetoothLeScanner();
        if (scanner == null) {
            Log.e(TAG, "SCAN_UNAVAILABLE");
            fail("Chưa mở được bộ quét BLE-MIDI. Kiểm tra Bluetooth đã bật rồi thử lại.");
            return;
        }
        ScanFilter filter = new ScanFilter.Builder()
                .setServiceUuid(SERVICE_PARCEL_UUID)
                .build();
        ScanSettings settings = new ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                .setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES)
                .build();
        scannedThisAttempt = true;
        scanning = true;
        final long token = ++scanToken;
        scanMatches.clear();
        ScanCallback cb = new ScanCallback() {
            @Override public void onScanResult(int callbackType, ScanResult result) {
                handler.post(() -> handleScanResult(token, result));
            }
            @Override public void onBatchScanResults(List<ScanResult> results) {
                if (results == null) return;
                List<ScanResult> copy = new ArrayList<>(results);
                handler.post(() -> {
                    for (ScanResult r : copy) handleScanResult(token, r);
                });
            }
            @Override public void onScanFailed(int errorCode) {
                handler.post(() -> handleScanFailed(token, errorCode));
            }
        };
        activeScanner = scanner;
        activeScanCallback = cb;
        try {
            scanner.startScan(Collections.singletonList(filter), settings, cb);
        } catch (SecurityException e) {
            scanning = false;
            scanToken++;
            activeScanner = null;
            activeScanCallback = null;
            Log.e(TAG, "SCAN_PERMISSION_DENIED");
            fail("Cần quyền Thiết bị ở gần để quét tìm FP-30 phát BLE-MIDI.");
            return;
        } catch (IllegalStateException e) {
            scanning = false;
            scanToken++;
            activeScanner = null;
            activeScanCallback = null;
            Log.e(TAG, "SCAN_UNAVAILABLE error=" + e.getClass().getSimpleName());
            fail("Chưa mở được bộ quét BLE-MIDI. Kiểm tra Bluetooth đã bật rồi thử lại.");
            return;
        }
        Log.i(TAG, "SCAN_START filter_service=" + SERVICE + " timeout_ms=" + SCAN_TIMEOUT_MS);
        listener.onState("Đang quét BLE-MIDI tìm FP-30…", false);
        handler.removeCallbacks(scanTimeout);
        handler.removeCallbacks(scanSettle);
        handler.postDelayed(scanTimeout, SCAN_TIMEOUT_MS);
    }

    private void handleScanResult(long token, ScanResult result) {
        if (token != scanToken || !scanning || ready || gatt != null || result == null) return;
        BluetoothDevice device = result.getDevice();
        if (device == null || device.getAddress() == null) return;
        ScanRecord record = result.getScanRecord();
        if (record != null) {
            List<ParcelUuid> uuids = record.getServiceUuids();
            if (uuids != null && !uuids.contains(SERVICE_PARCEL_UUID)) return;
        }
        String name = candidateName(device, record);
        if (!"FP-30".equalsIgnoreCase(name)) return;
        if (scanMatches.putIfAbsent(device.getAddress(), device) != null) return;
        if (scanMatches.size() == 1) {
            selectedName = name;
            Log.i(TAG, "SCAN_MATCH device=" + selectedName + " candidates=1");
            handler.removeCallbacks(scanSettle);
            handler.postDelayed(scanSettle, SCAN_SETTLE_MS);
        } else {
            Log.w(TAG, "SCAN_AMBIGUOUS candidates=" + scanMatches.size());
            stopScanOnThread("ambiguous");
            fail("Tìm thấy nhiều FP-30 gần đây. Chỉ bật một đàn rồi thử lại.");
        }
    }

    private void finishScanMatchOnThread() {
        if (!scanning || ready || gatt != null) return;
        if (scanMatches.size() != 1) {
            stopScanOnThread("ambiguous");
            fail("Tìm thấy nhiều FP-30 gần đây. Chỉ bật một đàn rồi thử lại.");
            return;
        }
        BluetoothDevice matched = scanMatches.values().iterator().next();
        stopScanOnThread("matched");
        try {
            openGatt(matched, "scan", false);
        } catch (SecurityException | IllegalStateException e) {
            fail("Quyền Bluetooth hoặc thiết bị chưa sẵn sàng: " + e.getClass().getSimpleName());
        }
    }

    private void onScanTimeout() {
        if (!scanning) return;
        if (scanMatches.size() == 1) {
            finishScanMatchOnThread();
            return;
        }
        Log.w(TAG, "SCAN_TIMEOUT candidates=" + scanMatches.size());
        stopScanOnThread("timeout");
        fail("Không tìm thấy FP-30 phát BLE-MIDI. Kiểm tra đàn đã bật Bluetooth MIDI (FUNCTION + B0 hoặc E1) rồi thử lại.");
    }

    private void handleScanFailed(long token, int errorCode) {
        if (token != scanToken || !scanning) return;
        Log.e(TAG, "SCAN_ERROR code=" + errorCode);
        stopScanOnThread("error_" + errorCode);
        fail("Không quét được BLE-MIDI (mã " + errorCode + ").");
    }

    private void stopScanOnThread(String reason) {
        handler.removeCallbacks(scanTimeout);
        handler.removeCallbacks(scanSettle);
        scanMatches.clear();
        if (!scanning && activeScanCallback == null) return;
        scanning = false;
        scanToken++;
        BluetoothLeScanner scanner = activeScanner;
        ScanCallback cb = activeScanCallback;
        activeScanner = null;
        activeScanCallback = null;
        if (scanner != null && cb != null) {
            try { scanner.stopScan(cb); } catch (SecurityException | IllegalStateException ignored) { }
        }
        Log.i(TAG, "SCAN_STOP reason=" + reason);
    }

    private static String candidateName(BluetoothDevice device, ScanRecord record) {
        String advertised = record == null ? null : record.getDeviceName();
        if (advertised != null && !advertised.trim().isEmpty()) return advertised.trim();
        String known = device.getName();
        return known == null ? "" : known.trim();
    }

    private void rediscoverOnThread() {
        if (gatt == null || ready || !rediscoveryPending) return;
        rediscoveryPending = false;
        startDiscovery(gatt);
    }

    private void startDiscovery(BluetoothGatt current) {
        try {
            if (!current.discoverServices()) fail("Chưa đọc được dịch vụ BLE-MIDI.");
        } catch (SecurityException | IllegalStateException e) {
            fail("Không thể đọc dịch vụ BLE-MIDI: " + e.getClass().getSimpleName());
        }
    }

    private final BluetoothGattCallback callback = new BluetoothGattCallback() {
        @Override public void onConnectionStateChange(BluetoothGatt current, int status, int state) {
            if (current != gatt) return;
            Log.i(TAG, "GATT status=" + status + " state=" + state);
            if (status != BluetoothGatt.GATT_SUCCESS) {
                if (ready && pairing && targetDevice != null && isDeviceBonded(targetDevice)) {
                    reconnectAfterBondDisconnectOnThread("status_" + status);
                    return;
                }
                // 133 (GATT_ERROR) or 62 (HCI "connection failed to be established") while opening:
                // the piano did not answer. Often transient; retry on a fresh client after closing this one.
                if (!ready && characteristic == null && attempt < MAX_RETRIES) { retryLater(status); return; }
                fail(ready ? "Mất kết nối với đàn (mã " + status + "). Bài đang phát được tạm dừng; kết nối lại rồi bấm Phát để đàn tiếp." : openFailure(status));
                return;
            }
            if (state == BluetoothProfile.STATE_CONNECTED) {
                if (!ready && !discoveryStarted) {
                    discoveryStarted = true;
                    startDiscovery(current);
                }
            } else if (state == BluetoothProfile.STATE_DISCONNECTED) {
                if (ready && pairing && targetDevice != null && isDeviceBonded(targetDevice)) {
                    reconnectAfterBondDisconnectOnThread("disconnected");
                    return;
                }
                fail("Mất kết nối với đàn. Bài đang phát được tạm dừng; kết nối lại rồi bấm Phát để đàn tiếp.");
            }
        }
        @Override public void onServiceChanged(BluetoothGatt current) {
            if (current != gatt) return;
            if (ready) {
                Log.w(TAG, "SERVICE_CHANGED while_ready=true");
                return;
            }
            if (rediscoveryPending) {
                rediscoveryPending = false;
                handler.removeCallbacks(rediscoverServices);
                Log.i(TAG, "SERVICE_CHANGED rediscovering=true attempt=" + discoveryAttempt);
                startDiscovery(current);
            } else {
                Log.i(TAG, "SERVICE_CHANGED noted attempt=" + discoveryAttempt);
            }
        }
        @Override public void onServicesDiscovered(BluetoothGatt current, int status) {
            if (current != gatt || ready) return;
            rediscoveryPending = false;
            handler.removeCallbacks(rediscoverServices);
            if (status != BluetoothGatt.GATT_SUCCESS) {
                Log.e(TAG, "DISCOVERY_ERROR status=" + status);
                fail("Đọc dịch vụ lỗi " + status);
                return;
            }
            List<BluetoothGattService> services = current.getServices();
            BluetoothGattService service = findMidiService(current, services);
            if (service == null) {
                if (discoveryAttempt < MAX_DISCOVERY_RETRIES) {
                    discoveryAttempt++;
                    rediscoveryPending = true;
                    Log.w(TAG, "DISCOVERY_MISSING_SERVICE retry=" + discoveryAttempt + " services=" + describeServices(services));
                    listener.onState("Đang đọc lại dịch vụ BLE-MIDI của " + selectedName + "…", false);
                    handler.postDelayed(rediscoverServices, DISCOVERY_RETRY_DELAY_MS);
                    return;
                }
                if (allowScan && !scannedThisAttempt && "existing".equals(connectSource)) {
                    Log.w(TAG, "DISCOVERY_FALLBACK_SCAN reason=missing_service services=" + describeServices(services));
                    handler.removeCallbacks(connectionTimeout);
                    handler.removeCallbacks(rediscoverServices);
                    discoveryAttempt = 0;
                    discoveryStarted = false;
                    rediscoveryPending = false;
                    writeMode = null;
                    characteristic = null;
                    targetDevice = null;
                    BluetoothGatt previous = gatt;
                    gatt = null;
                    if (previous != null) {
                        try { previous.close(); } catch (SecurityException ignored) { }
                    }
                    BluetoothManager manager = context.getSystemService(BluetoothManager.class);
                    BluetoothAdapter adapter = manager == null ? null : manager.getAdapter();
                    startScanOnThread(adapter);
                    return;
                }
                Log.e(TAG, "DISCOVERY_FAILED reason=missing_service services=" + describeServices(services));
                fail("Thiết bị không có dịch vụ BLE-MIDI.");
                return;
            }
            characteristic = service.getCharacteristic(MIDI);
            if (characteristic == null) {
                Log.e(TAG, "DISCOVERY_FAILED reason=missing_characteristic service=" + SERVICE + " chars=" + describeCharacteristics(service));
                fail("Dịch vụ BLE-MIDI không có đặc tính MIDI I/O.");
                return;
            }
            int properties = characteristic.getProperties();
            WriteMode resolvedMode = resolveWriteMode(properties);
            if (resolvedMode == null) {
                Log.e(TAG, "DISCOVERY_FAILED reason=unsupported_properties props=" + describeProperties(properties));
                fail("Đặc tính MIDI không hỗ trợ ghi (properties=" + describeProperties(properties) + ").");
                return;
            }
            writeMode = resolvedMode;
            BluetoothGattDescriptor descriptor = characteristic.getDescriptor(CCCD);
            Log.i(TAG, "DISCOVERY_OK services=" + (services == null ? 0 : services.size())
                    + " props=" + describeProperties(properties)
                    + " write_type=" + writeModeName(writeMode)
                    + " has_cccd=" + (descriptor != null));
            if (descriptor == null) {
                Log.e(TAG, "DISCOVERY_FAILED reason=missing_cccd props=" + describeProperties(properties));
                fail("Chưa đăng ký được thông báo MIDI.");
                return;
            }
            if (!current.setCharacteristicNotification(characteristic, true)) {
                Log.e(TAG, "DISCOVERY_FAILED reason=set_notification_failed");
                fail("Chưa đăng ký được thông báo MIDI.");
                return;
            }
            int descStatus = BluetoothStatusCodes.SUCCESS;
            boolean submitted;
            try {
                if (Build.VERSION.SDK_INT >= 33) {
                    descStatus = current.writeDescriptor(descriptor, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE);
                    submitted = descStatus == BluetoothStatusCodes.SUCCESS;
                } else {
                    descriptor.setValue(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE);
                    submitted = current.writeDescriptor(descriptor);
                }
            } catch (SecurityException | IllegalStateException e) {
                Log.e(TAG, "CCCD_WRITE_EXCEPTION error=" + e.getClass().getSimpleName());
                fail("Chưa gửi được đăng ký MIDI.");
                return;
            }
            if (!submitted) {
                Log.e(TAG, "CCCD_WRITE_REJECTED status=" + descStatus);
                fail("Chưa gửi được đăng ký MIDI.");
            }
        }
        @Override public void onDescriptorWrite(BluetoothGatt current, BluetoothGattDescriptor descriptor, int status) {
            if (current != gatt || descriptor == null || !CCCD.equals(descriptor.getUuid())) return;
            if (ready && pairing && pairPhase == PairPhase.RECONFIGURING_CCCD) {
                handlePostBondDescriptorWriteOnThread(status);
                return;
            }
            if (ready || midiReadPending) return;
            if (status != BluetoothGatt.GATT_SUCCESS) {
                Log.e(TAG, "CCCD_WRITE_ERROR status=" + status);
                fail("Đăng ký MIDI lỗi " + status);
                return;
            }
            if (characteristic == null) {
                fail("Dịch vụ BLE-MIDI không có đặc tính MIDI I/O.");
                return;
            }
            boolean hasRead = (characteristic.getProperties() & BluetoothGattCharacteristic.PROPERTY_READ) != 0;
            boolean bonded = isDeviceBonded(targetDevice);
            // BLE-MIDI 1.0 (and Roland CoreMIDIBLEDriver) reads the MIDI I/O characteristic after CCCD write
            // to complete session/encryption activation. Only do this for already-bonded devices so Android
            // never initiates an unsolicited pairing dialog on unbonded scanned links.
            if (hasRead && bonded) {
                midiReadPending = true;
                boolean submitted = false;
                try {
                    submitted = current.readCharacteristic(characteristic);
                } catch (SecurityException | IllegalStateException e) {
                    Log.w(TAG, "MIDI_READ_EXCEPTION error=" + e.getClass().getSimpleName() + " continuing_to_ready=true");
                }
                if (submitted) {
                    Log.i(TAG, "MIDI_READ_START device=" + selectedName);
                    handler.removeCallbacks(midiReadTimeout);
                    handler.postDelayed(midiReadTimeout, MIDI_READ_TIMEOUT_MS);
                    return;
                }
                midiReadPending = false;
                Log.w(TAG, "MIDI_READ_REJECTED continuing_to_ready=true");
            } else {
                Log.i(TAG, "MIDI_READ_SKIPPED reason=" + (!hasRead ? "no_read_property" : "unbonded")
                        + " source=" + connectSource);
            }
            markReadyOnThread();
        }
        @Override public void onCharacteristicRead(BluetoothGatt current, BluetoothGattCharacteristic value, byte[] data, int status) {
            handleCharacteristicRead(current, value, data, status);
        }
        @SuppressWarnings("deprecation") // getValue() is the only API before 33
        @Override public void onCharacteristicRead(BluetoothGatt current, BluetoothGattCharacteristic value, int status) {
            if (Build.VERSION.SDK_INT < 33) handleCharacteristicRead(current, value, value == null ? null : value.getValue(), status);
        }
        @Override public void onCharacteristicWrite(BluetoothGatt current, BluetoothGattCharacteristic value, int status) {
            if (current != gatt || value == null || !MIDI.equals(value.getUuid()) || !writing) return;
            handler.removeCallbacks(writeTimeout);
            writing = false;
            if (status != BluetoothGatt.GATT_SUCCESS) {
                Log.e(TAG, "TX_ERROR write_type=" + writeModeName(writeMode) + " status=" + status);
                fail("Ghi MIDI lỗi " + status);
                return;
            }
            txCount++;
            Log.d(TAG, "TX_OK write_type=" + writeModeName(writeMode) + " packets=" + txCount);
            if (pairing && pairPhase == PairPhase.WAITING_WRITE_DRAIN) {
                handler.removeCallbacks(pairWriteWaitTimeout);
                submitPairingReadOnThread(pairToken);
                return;
            }
            drain();
        }
        @Override public void onCharacteristicChanged(BluetoothGatt current, BluetoothGattCharacteristic value, byte[] data) {
            if (current == gatt && value != null && MIDI.equals(value.getUuid())) receive(data);
        }
        @SuppressWarnings("deprecation") // getValue() is the only API before 33
        @Override public void onCharacteristicChanged(BluetoothGatt current, BluetoothGattCharacteristic value) {
            if (Build.VERSION.SDK_INT < 33 && current == gatt && value != null && MIDI.equals(value.getUuid())) receive(value.getValue());
        }
    };

    private void handleCharacteristicRead(BluetoothGatt current, BluetoothGattCharacteristic value, byte[] data, int status) {
        if (current != gatt || value == null || !MIDI.equals(value.getUuid())) return;
        if (ready && pairing) {
            handlePairingCharacteristicReadOnThread(data, status);
            return;
        }
        if (ready || !midiReadPending) return;
        midiReadPending = false;
        handler.removeCallbacks(midiReadTimeout);
        int len = data == null ? 0 : data.length;
        if (status == BluetoothGatt.GATT_SUCCESS) {
            Log.i(TAG, "MIDI_READ_OK status=0 bytes=" + len);
        } else {
            Log.w(TAG, "MIDI_READ_STATUS status=" + status + " bytes=" + len + " continuing_to_ready=true");
        }
        markReadyOnThread();
    }

    private String currentReadyStateText() {
        return linkBonded
                ? "Đã kết nối " + selectedName + " · BLE-MIDI"
                : "Đã kết nối " + selectedName + " · BLE-MIDI (chưa ghép đôi)";
    }

    private void beginPairingOnThread() {
        if (!ready || gatt == null || characteristic == null || targetDevice == null) return;
        if (pairing) return;
        String address = targetDevice.getAddress();
        if (address == null || !"FP-30".equalsIgnoreCase(selectedName)) {
            Log.w(TAG, "PAIR_REJECTED reason=device_mismatch device=" + selectedName);
            return;
        }
        if (isDeviceBonded(targetDevice)) {
            final long token = ++pairToken;
            pairTargetAddress = address;
            pairSawBonding = false;
            pairReadInFlight = false;
            pairReadCompletedAfterBond = false;
            pairCreateBondFallbackUsed = false;
            pairCccdRetried = false;
            pairing = true;
            Log.i(TAG, "PAIR_ALREADY_BONDED device=" + selectedName);
            startPostBondReconfigureOnThread(token);
            return;
        }
        if (deviceBondState(targetDevice) == BluetoothDevice.BOND_BONDING) {
            final long token = ++pairToken;
            pairTargetAddress = address;
            pairSawBonding = true;
            pairReadInFlight = false;
            pairReadCompletedAfterBond = false;
            pairCreateBondFallbackUsed = false;
            pairCccdRetried = false;
            pairing = true;
            pairPhase = PairPhase.AWAITING_BOND_RESULT;
            pairingNotice = "Đang chờ xác nhận ghép đôi BLE-MIDI trên Android cho " + selectedName + ".";
            registerBondReceiverOnThread(token);
            Log.i(TAG, "PAIR_JOIN_BONDING device=" + selectedName + " source=" + connectSource);
            listener.onState(currentReadyStateText(), true);
            handler.removeCallbacks(pairTimeout);
            handler.postDelayed(pairTimeout, PAIRING_TIMEOUT_MS);
            return;
        }
        boolean hasRead = (characteristic.getProperties() & BluetoothGattCharacteristic.PROPERTY_READ) != 0;
        if (!hasRead) {
            Log.w(TAG, "PAIR_UNSUPPORTED reason=no_read_property device=" + selectedName);
            pairingNotice = "Đặc tính BLE-MIDI không hỗ trợ đọc để kích hoạt ghép đôi. Đàn vẫn phát được nhạc.";
            listener.onState(currentReadyStateText(), true);
            return;
        }
        final long token = ++pairToken;
        pairTargetAddress = address;
        pairSawBonding = false;
        pairReadInFlight = false;
        pairReadCompletedAfterBond = false;
        pairCreateBondFallbackUsed = false;
        pairCccdRetried = false;
        pairing = true;
        pairingNotice = "Đang yêu cầu ghép đôi BLE-MIDI… Xác nhận hộp thoại Bluetooth của Android cho " + selectedName + ".";
        registerBondReceiverOnThread(token);
        Log.i(TAG, "PAIR_START device=" + selectedName + " source=" + connectSource + " method=roland_ble_midi_read");
        listener.onState(currentReadyStateText(), true);
        handler.removeCallbacks(pairTimeout);
        handler.postDelayed(pairTimeout, PAIRING_TIMEOUT_MS);
        if (writing) {
            pairPhase = PairPhase.WAITING_WRITE_DRAIN;
            handler.removeCallbacks(pairWriteWaitTimeout);
            handler.postDelayed(pairWriteWaitTimeout, PAIRING_WRITE_WAIT_MS);
        } else {
            submitPairingReadOnThread(token);
        }
    }

    private void registerBondReceiverOnThread(final long token) {
        unregisterBondReceiverOnThread();
        BroadcastReceiver receiver = new BroadcastReceiver() {
            @Override public void onReceive(Context ctx, Intent intent) {
                if (intent == null || !BluetoothDevice.ACTION_BOND_STATE_CHANGED.equals(intent.getAction())) return;
                BluetoothDevice device = extractBluetoothDevice(intent);
                int bondState = intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.ERROR);
                int prevState = intent.getIntExtra(BluetoothDevice.EXTRA_PREVIOUS_BOND_STATE, BluetoothDevice.ERROR);
                handler.post(() -> handleBondStateChangedOnThread(token, device, bondState, prevState));
            }
        };
        IntentFilter filter = new IntentFilter(BluetoothDevice.ACTION_BOND_STATE_CHANGED);
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED);
            } else {
                context.registerReceiver(receiver, filter);
            }
            bondReceiver = receiver;
        } catch (SecurityException | IllegalArgumentException | IllegalStateException e) {
            Log.w(TAG, "PAIR_RECEIVER_REGISTER_FAILED error=" + e.getClass().getSimpleName());
        }
    }

    private void unregisterBondReceiverOnThread() {
        BroadcastReceiver receiver = bondReceiver;
        bondReceiver = null;
        if (receiver != null) {
            try { context.unregisterReceiver(receiver); } catch (IllegalArgumentException ignored) { }
        }
    }

    @SuppressWarnings("deprecation") // getParcelableExtra(String) is the only API before 33
    private static BluetoothDevice extractBluetoothDevice(Intent intent) {
        if (Build.VERSION.SDK_INT >= 33) {
            return intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice.class);
        }
        return intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
    }

    private void submitPairingReadOnThread(long token) {
        if (token != pairToken || !pairing || !ready || gatt == null || characteristic == null) return;
        pairPhase = PairPhase.READING_FOR_BOND;
        boolean submitted = false;
        try {
            submitted = gatt.readCharacteristic(characteristic);
        } catch (SecurityException | IllegalStateException e) {
            Log.w(TAG, "PAIR_MIDI_READ_EXCEPTION error=" + e.getClass().getSimpleName());
        }
        if (submitted) {
            pairReadInFlight = true;
            Log.i(TAG, "PAIR_MIDI_READ_START device=" + selectedName);
        } else {
            pairReadInFlight = false;
            Log.w(TAG, "PAIR_MIDI_READ_REJECTED device=" + selectedName);
            endPairingUnbondedOnThread("Chưa gửi được yêu cầu ghép đôi tới đàn. Đàn vẫn phát được nhạc; thử bấm Ghép đôi lại.");
        }
    }

    private void onPairWriteWaitTimeout() {
        if (!pairing || pairPhase != PairPhase.WAITING_WRITE_DRAIN) return;
        Log.w(TAG, "PAIR_WRITE_WAIT_TIMEOUT device=" + selectedName);
        endPairingUnbondedOnThread("Đang bận gửi MIDI nên chưa bắt đầu ghép đôi được. Đàn vẫn phát được nhạc; thử lại sau.");
    }

    private void handlePairingCharacteristicReadOnThread(byte[] data, int status) {
        if (!pairReadInFlight) return;
        int len = data == null ? 0 : data.length;
        pairReadInFlight = false;
        if (pairPhase == PairPhase.POST_BOND_READ) {
            handler.removeCallbacks(postBondTimeout);
            Log.i(TAG, "PAIR_POST_BOND_READ status=" + status + " bytes=" + len);
            completePairingBondedOnThread();
            return;
        }
        if (pairPhase == PairPhase.AWAITING_POST_BOND_READ_FINISH) {
            handler.removeCallbacks(postBondReadSettle);
            if (status == BluetoothGatt.GATT_SUCCESS) pairReadCompletedAfterBond = true;
            Log.i(TAG, "PAIR_POST_BOND_READ_SETTLED status=" + status + " bytes=" + len);
            startPostBondReconfigureOnThread(pairToken);
            return;
        }
        if (pairPhase != PairPhase.READING_FOR_BOND && pairPhase != PairPhase.AWAITING_BOND_RESULT) return;
        boolean bondedNow = isDeviceBonded(targetDevice);
        int bondState = deviceBondState(targetDevice);
        Log.i(TAG, "PAIR_MIDI_READ_RESULT status=" + status + " bytes=" + len + " bonded=" + bondedNow + " bond_state=" + bondState);
        if (bondedNow) {
            if (status == BluetoothGatt.GATT_SUCCESS) pairReadCompletedAfterBond = true;
            startPostBondReconfigureOnThread(pairToken);
            return;
        }
        if (bondState == BluetoothDevice.BOND_BONDING || pairSawBonding) {
            pairPhase = PairPhase.AWAITING_BOND_RESULT;
            return;
        }
        handler.removeCallbacks(pairFallback);
        handler.postDelayed(pairFallback, PAIRING_AUTH_FALLBACK_MS);
    }

    private void onPairFallback() {
        if (!pairing || !ready || gatt == null || targetDevice == null) return;
        if (pairPhase != PairPhase.READING_FOR_BOND && pairPhase != PairPhase.AWAITING_BOND_RESULT) return;
        if (isDeviceBonded(targetDevice)) {
            startPostBondReconfigureOnThread(pairToken);
            return;
        }
        int bondState = deviceBondState(targetDevice);
        if (bondState == BluetoothDevice.BOND_BONDING || pairSawBonding) {
            pairPhase = PairPhase.AWAITING_BOND_RESULT;
            return;
        }
        if (!pairCreateBondFallbackUsed) {
            pairCreateBondFallbackUsed = true;
            pairPhase = PairPhase.AWAITING_BOND_RESULT;
            boolean started = false;
            try {
                started = targetDevice.createBond();
            } catch (SecurityException | IllegalStateException e) {
                Log.w(TAG, "PAIR_FALLBACK_CREATE_BOND_EXCEPTION error=" + e.getClass().getSimpleName());
            }
            Log.i(TAG, "PAIR_FALLBACK_CREATE_BOND device=" + selectedName + " started=" + started);
            if (!started) {
                endPairingUnbondedOnThread("Android chưa mở được hộp thoại ghép đôi cho " + selectedName + ". Đàn vẫn phát được nhạc; thử lại sau.");
            }
            return;
        }
        endPairingUnbondedOnThread("Chưa ghép đôi được " + selectedName + ". Đàn vẫn phát được nhạc; bấm Ghép đôi BLE-MIDI để thử lại.");
    }

    private void handleBondStateChangedOnThread(long token, BluetoothDevice device, int bondState, int prevState) {
        if (token != pairToken || !pairing || !ready || targetDevice == null) return;
        if (device == null || pairTargetAddress == null || !pairTargetAddress.equalsIgnoreCase(device.getAddress())) return;
        Log.i(TAG, "PAIR_BOND_STATE prev=" + prevState + " state=" + bondState + " device=" + selectedName);
        if (bondState == BluetoothDevice.BOND_BONDING) {
            pairSawBonding = true;
            handler.removeCallbacks(pairFallback);
            if (pairPhase == PairPhase.READING_FOR_BOND) pairPhase = PairPhase.AWAITING_BOND_RESULT;
            return;
        }
        if (bondState == BluetoothDevice.BOND_BONDED) {
            handler.removeCallbacks(pairFallback);
            handler.removeCallbacks(pairTimeout);
            Log.i(TAG, "PAIR_BONDED device=" + selectedName);
            if (pairReadInFlight && (pairPhase == PairPhase.READING_FOR_BOND || pairPhase == PairPhase.AWAITING_BOND_RESULT)) {
                pairPhase = PairPhase.AWAITING_POST_BOND_READ_FINISH;
                handler.removeCallbacks(postBondReadSettle);
                handler.postDelayed(postBondReadSettle, POST_BOND_READ_SETTLE_MS);
            } else {
                startPostBondReconfigureOnThread(token);
            }
            return;
        }
        if (bondState == BluetoothDevice.BOND_NONE && (prevState == BluetoothDevice.BOND_BONDING || pairSawBonding)) {
            Log.i(TAG, "PAIR_CANCELLED device=" + selectedName + " prev=" + prevState);
            endPairingUnbondedOnThread("Đã hủy ghép đôi. Đàn vẫn phát được nhạc; thanh âm lượng cần ghép đôi để nhận phản hồi.");
        }
    }

    private void onPostBondReadSettle() {
        if (!pairing || pairPhase != PairPhase.AWAITING_POST_BOND_READ_FINISH) return;
        pairReadInFlight = false;
        Log.i(TAG, "PAIR_POST_BOND_READ_SETTLE_TIMEOUT proceeding_to_cccd=true");
        startPostBondReconfigureOnThread(pairToken);
    }

    private void startPostBondReconfigureOnThread(long token) {
        if (token != pairToken || !pairing || !ready || gatt == null || characteristic == null) return;
        if (pairPhase == PairPhase.RECONFIGURING_CCCD || pairPhase == PairPhase.POST_BOND_READ) return;
        handler.removeCallbacks(pairFallback);
        handler.removeCallbacks(pairTimeout);
        handler.removeCallbacks(postBondReadSettle);
        handler.removeCallbacks(postBondCccdRetry);
        pairPhase = PairPhase.RECONFIGURING_CCCD;
        pairCccdRetried = false;
        pairingNotice = "Đã ghép đôi " + selectedName + ", đang kích hoạt phản hồi BLE-MIDI…";
        listener.onState(currentReadyStateText(), true);
        submitPostBondCccdOnThread();
    }

    private void submitPostBondCccdOnThread() {
        if (!pairing || pairPhase != PairPhase.RECONFIGURING_CCCD || !ready || gatt == null || characteristic == null) return;
        BluetoothGattDescriptor descriptor = characteristic.getDescriptor(CCCD);
        if (descriptor == null) {
            Log.w(TAG, "PAIR_POST_BOND_CCCD_SKIPPED reason=missing_cccd");
            completePairingBondedOnThread();
            return;
        }
        boolean notifOk = false;
        try {
            notifOk = gatt.setCharacteristicNotification(characteristic, true);
        } catch (SecurityException | IllegalStateException e) {
            Log.w(TAG, "PAIR_POST_BOND_NOTIF_EXCEPTION error=" + e.getClass().getSimpleName());
        }
        if (!notifOk) {
            Log.w(TAG, "PAIR_POST_BOND_CCCD_SKIPPED reason=set_notification_failed");
            completePairingBondedOnThread();
            return;
        }
        int descStatus = BluetoothStatusCodes.SUCCESS;
        boolean submitted = false;
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                descStatus = gatt.writeDescriptor(descriptor, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE);
                submitted = descStatus == BluetoothStatusCodes.SUCCESS;
            } else {
                descriptor.setValue(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE);
                submitted = gatt.writeDescriptor(descriptor);
            }
        } catch (SecurityException | IllegalStateException e) {
            Log.w(TAG, "PAIR_POST_BOND_CCCD_EXCEPTION error=" + e.getClass().getSimpleName());
        }
        if (submitted) {
            Log.i(TAG, "PAIR_POST_BOND_CCCD_START device=" + selectedName);
            handler.removeCallbacks(postBondTimeout);
            handler.postDelayed(postBondTimeout, POST_BOND_OP_TIMEOUT_MS);
            return;
        }
        if (!pairCccdRetried) {
            pairCccdRetried = true;
            Log.w(TAG, "PAIR_POST_BOND_CCCD_RETRY status=" + descStatus);
            handler.removeCallbacks(postBondCccdRetry);
            handler.postDelayed(postBondCccdRetry, POST_BOND_CCCD_RETRY_MS);
            return;
        }
        Log.w(TAG, "PAIR_POST_BOND_CCCD_SKIPPED status=" + descStatus);
        completePairingBondedOnThread();
    }

    private void onPostBondCccdRetry() {
        submitPostBondCccdOnThread();
    }

    private void handlePostBondDescriptorWriteOnThread(int status) {
        handler.removeCallbacks(postBondTimeout);
        Log.i(TAG, "PAIR_POST_BOND_CCCD_RESULT status=" + status);
        boolean hasRead = characteristic != null && (characteristic.getProperties() & BluetoothGattCharacteristic.PROPERTY_READ) != 0;
        if (!pairReadCompletedAfterBond && hasRead && gatt != null) {
            pairPhase = PairPhase.POST_BOND_READ;
            boolean submitted = false;
            try {
                submitted = gatt.readCharacteristic(characteristic);
            } catch (SecurityException | IllegalStateException e) {
                Log.w(TAG, "PAIR_POST_BOND_READ_EXCEPTION error=" + e.getClass().getSimpleName());
            }
            if (submitted) {
                pairReadInFlight = true;
                handler.removeCallbacks(postBondTimeout);
                handler.postDelayed(postBondTimeout, POST_BOND_OP_TIMEOUT_MS);
                return;
            }
        }
        completePairingBondedOnThread();
    }

    private void onPostBondTimeout() {
        if (!pairing || (pairPhase != PairPhase.RECONFIGURING_CCCD && pairPhase != PairPhase.POST_BOND_READ)) return;
        Log.w(TAG, "PAIR_POST_BOND_TIMEOUT phase=" + pairPhase + " continuing_bonded=true");
        completePairingBondedOnThread();
    }

    private void completePairingBondedOnThread() {
        if (!ready || gatt == null) {
            cleanupPairingOnThread("not_ready");
            return;
        }
        cleanupPairingOnThread("bonded");
        linkBonded = true;
        pairingNotice = null;
        announced = false;
        nextWriteAt = 0;
        nextSysExAt = 0;
        decoder.reset();
        assembler.reset();
        Log.i(TAG, "PAIR_COMPLETE device=" + selectedName + " bonded=true");
        listener.onState(currentReadyStateText(), true);
        Log.i(TAG, "TX_RQ1 address=1000213,1000214 reason=post_pair rx_packets=" + rxCount);
        enqueue(RolandParam.read(RolandParam.MASTER_VOLUME), CONTROL_QUEUE_LIMIT);
        enqueue(RolandParam.read(RolandParam.MASTER_VOLUME_LIMIT), CONTROL_QUEUE_LIMIT);
    }

    private void onPairTimeout() {
        if (!pairing) return;
        if (isDeviceBonded(targetDevice)) {
            startPostBondReconfigureOnThread(pairToken);
            return;
        }
        Log.w(TAG, "PAIR_TIMEOUT device=" + selectedName + " bond_state=" + deviceBondState(targetDevice));
        endPairingUnbondedOnThread("Hết thời gian ghép đôi. Đàn vẫn phát được nhạc; bấm Ghép đôi BLE-MIDI để thử lại.");
    }

    private void cancelPairingOnThread() {
        if (!pairing) return;
        if (pairPhase == PairPhase.RECONFIGURING_CCCD || pairPhase == PairPhase.POST_BOND_READ || isDeviceBonded(targetDevice)) {
            startPostBondReconfigureOnThread(pairToken);
            return;
        }
        Log.i(TAG, "PAIR_CANCELLED_BY_USER device=" + selectedName);
        endPairingUnbondedOnThread("Đã dừng chờ ghép đôi. Đàn vẫn phát được nhạc; bấm Ghép đôi BLE-MIDI khi muốn thử lại.");
    }

    private void endPairingUnbondedOnThread(String notice) {
        cleanupPairingOnThread("unbonded");
        pairingNotice = notice;
        if (ready) {
            listener.onState(currentReadyStateText(), true);
            drain();
        }
    }

    private void reconnectAfterBondDisconnectOnThread(String reason) {
        BluetoothDevice bondedDevice = targetDevice;
        String source = connectSource;
        Log.i(TAG, "PAIR_RECONNECT_AFTER_BOND device=" + selectedName + " reason=" + reason);
        cleanupPairingOnThread("reconnect_after_bond");
        ready = false;
        linkBonded = false;
        pairingNotice = null;
        announced = false;
        handler.removeCallbacks(connectionTimeout);
        handler.removeCallbacks(writeTimeout);
        handler.removeCallbacks(drainTask);
        handler.removeCallbacks(retryConnect);
        handler.removeCallbacks(rediscoverServices);
        handler.removeCallbacks(midiReadTimeout);
        queue.clear(); sysexPackets.clear(); writing = false; nextWriteAt = 0; nextSysExAt = 0;
        decoder.reset(); assembler.reset();
        discoveryAttempt = 0; discoveryStarted = false; rediscoveryPending = false; midiReadPending = false; rxLoggedFirst = false; writeMode = null;
        BluetoothGatt previous = gatt;
        gatt = null; characteristic = null;
        if (previous != null) {
            try { previous.close(); } catch (SecurityException ignored) { }
        }
        targetDevice = bondedDevice;
        connectSource = source;
        attempt = 0;
        retryPending = true;
        connecting = true;
        listener.onState("Đã ghép đôi " + selectedName + ", đang kết nối lại…", false);
        handler.postDelayed(retryConnect, POST_BOND_RECONNECT_DELAY_MS);
    }

    private void cleanupPairingOnThread(String reason) {
        pairToken++;
        pairing = false;
        pairPhase = PairPhase.NONE;
        pairTargetAddress = null;
        pairSawBonding = false;
        pairReadInFlight = false;
        pairReadCompletedAfterBond = false;
        pairCreateBondFallbackUsed = false;
        pairCccdRetried = false;
        handler.removeCallbacks(pairTimeout);
        handler.removeCallbacks(pairFallback);
        handler.removeCallbacks(pairWriteWaitTimeout);
        handler.removeCallbacks(postBondReadSettle);
        handler.removeCallbacks(postBondTimeout);
        handler.removeCallbacks(postBondCccdRetry);
        unregisterBondReceiverOnThread();
    }

    private void onMidiReadTimeout() {
        if (gatt == null || ready || !midiReadPending) return;
        midiReadPending = false;
        Log.w(TAG, "MIDI_READ_TIMEOUT continuing_to_ready=true");
        markReadyOnThread();
    }

    private void markReadyOnThread() {
        if (gatt == null || ready) return;
        handler.removeCallbacks(connectionTimeout);
        handler.removeCallbacks(rediscoverServices);
        handler.removeCallbacks(midiReadTimeout);
        midiReadPending = false;
        boolean bonded = isDeviceBonded(targetDevice);
        linkBonded = bonded;
        ready = true;
        connecting = false;
        retryPending = false;
        announced = false;
        nextWriteAt = 0;
        nextSysExAt = 0;
        rxLoggedFirst = false;
        decoder.reset();
        assembler.reset();
        Log.i(TAG, "READY device=" + selectedName + " source=" + connectSource
                + " write_type=" + writeModeName(writeMode)
                + " bonded=" + bonded
                + " bonded_state_unchanged=true");
        listener.onState(bonded
                ? "Đã kết nối " + selectedName + " · BLE-MIDI"
                : "Đã kết nối " + selectedName + " · BLE-MIDI (chưa ghép đôi)", true);
        // Read-only: learn the current master volume so the slider starts from the piano's value.
        Log.i(TAG, "TX_RQ1 address=1000213,1000214 reason=connect rx_packets=" + rxCount);
        enqueue(RolandParam.read(RolandParam.MASTER_VOLUME), CONTROL_QUEUE_LIMIT);
        enqueue(RolandParam.read(RolandParam.MASTER_VOLUME_LIMIT), CONTROL_QUEUE_LIMIT);
    }

    private void receive(byte[] packet) {
        rxCount++;
        if (!rxLoggedFirst) {
            rxLoggedFirst = true;
            Log.i(TAG, "RX_FIRST_PACKET len=" + (packet == null ? 0 : packet.length) + " hex=" + hexPrefix(packet, 20));
        }
        decoder.accept(packet, listener::onChannelMessage);
        for (byte[] sysex : assembler.accept(packet)) {
            List<RolandParam.Reply> replies = RolandParam.parseReadable(sysex);
            if (replies.isEmpty()) {
                Log.i(TAG, "RX_SYSEX_UNHANDLED len=" + sysex.length + " hex=" + hexPrefix(sysex, 12));
                continue;
            }
            for (RolandParam.Reply reply : replies) {
                int v = reply.value();
                if (v >= 0) {
                    Log.i(TAG, "RX_PARAM address=" + Integer.toHexString(reply.address) + " value=" + v);
                    listener.onParam(reply.address, v);
                }
            }
        }
    }

    private static String hexPrefix(byte[] bytes, int maxBytes) {
        if (bytes == null || bytes.length == 0) return "";
        int n = Math.min(bytes.length, maxBytes);
        StringBuilder sb = new StringBuilder(n * 2);
        for (int i = 0; i < n; i++) sb.append(String.format(Locale.US, "%02X", bytes[i] & 0xff));
        if (bytes.length > n) sb.append("...");
        return sb.toString();
    }

    /** Re-reads the master volume (read-only RQ1). Safe to call from any thread. */
    public void requestMasterVolume() {
        handler.post(() -> {
            if (!ready) return;
            Log.i(TAG, "TX_RQ1 address=1000213 reason=refresh rx_packets=" + rxCount);
            enqueue(RolandParam.read(RolandParam.MASTER_VOLUME), CONTROL_QUEUE_LIMIT);
        });
    }

    /** Re-reads the master volume limit (read-only RQ1). Safe to call from any thread. */
    public void requestMasterVolumeLimit() {
        handler.post(() -> {
            if (!ready) return;
            Log.i(TAG, "TX_RQ1 address=1000214 reason=refresh rx_packets=" + rxCount);
            enqueue(RolandParam.read(RolandParam.MASTER_VOLUME_LIMIT), CONTROL_QUEUE_LIMIT);
        });
    }

    /**
     * Re-reads master volume (and optionally limit) after ensuring the whitelisted Roland
     * CONNECTION = 1 command (01 00 03 06 = 1) has been sent, matching Roland Piano App's
     * handshake order when an initial read-only RQ1 received no response.
     */
    public void requestMasterVolumeWithConnection(boolean includeLimit, boolean forceAnnounce) {
        handler.post(() -> {
            if (!ready) return;
            if (!announced || forceAnnounce) {
                Log.i(TAG, "TX_PARAM connection=1 user_initiated=true reason=volume_read");
                if (!enqueue(RolandParam.announceConnection(), CONTROL_QUEUE_LIMIT)) return;
                announced = true;
            }
            Log.i(TAG, "TX_RQ1 address=" + (includeLimit ? "1000213,1000214" : "1000213")
                    + " reason=handshake_refresh rx_packets=" + rxCount);
            enqueue(RolandParam.read(RolandParam.MASTER_VOLUME), CONTROL_QUEUE_LIMIT);
            if (includeLimit) enqueue(RolandParam.read(RolandParam.MASTER_VOLUME_LIMIT), CONTROL_QUEUE_LIMIT);
        });
    }

    /** Sends the master volume DT1. Only call in response to the user moving the slider. */
    public void writeMasterVolume(int value) {
        userWrite("master_volume=" + value, RolandParam.writeMasterVolume(value));
    }

    /** Reads the state of the piano's metronome (read-only RQ1): running, tempo, click level. */
    public void requestMetronome() {
        handler.post(() -> {
            if (!ready) return;
            enqueue(RolandParam.read(RolandParam.METRONOME_STATUS), CONTROL_QUEUE_LIMIT);
            enqueue(RolandParam.read(RolandParam.TEMPO), CONTROL_QUEUE_LIMIT);
            enqueue(RolandParam.read(RolandParam.METRONOME_VOLUME), CONTROL_QUEUE_LIMIT);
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
                Log.i(TAG, "TX_PARAM connection=1 user_initiated=true");
                if (!enqueue(RolandParam.announceConnection(), CONTROL_QUEUE_LIMIT)) return;
                announced = true;
            }
            Log.i(TAG, "TX_PARAM " + what + " user_initiated=true");
            enqueue(message, CONTROL_QUEUE_LIMIT);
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
        if (!ready || pairing || writing || gatt == null || characteristic == null || writeMode == null
                || (queue.isEmpty() && sysexPackets.isEmpty())) return;
        long now = SystemClock.uptimeMillis();
        boolean startingSysEx = sysexPackets.isEmpty() && BleMidiCodec.isSysEx(queue.peekFirst());
        long earliest = startingSysEx ? Math.max(nextWriteAt, nextSysExAt) : nextWriteAt;
        if (now < earliest) { handler.removeCallbacks(drainTask); handler.postAtTime(drainTask, earliest); return; }
        List<byte[]> batch;
        byte[] packet;
        boolean finishedSysEx = false;
        if (!sysexPackets.isEmpty()) {
            batch = Collections.emptyList();
            packet = sysexPackets.removeFirst();
            finishedSysEx = sysexPackets.isEmpty();
        } else {
            // Several messages per packet keep chords together; 20 bytes fits the default MTU.
            batch = BleMidiCodec.takePacket(queue, BleMidiCodec.DEFAULT_PAYLOAD);
            if (BleMidiCodec.isSysEx(batch.get(0))) {
                sysexPackets.addAll(BleMidiCodec.encodeSysEx(batch.get(0), SystemClock.elapsedRealtime(), BleMidiCodec.DEFAULT_PAYLOAD));
                Log.d(TAG, "TX_SYSEX bytes=" + batch.get(0).length + " packets=" + sysexPackets.size());
                batch = Collections.emptyList();
                packet = sysexPackets.removeFirst();
                finishedSysEx = sysexPackets.isEmpty();
            } else {
                packet = BleMidiCodec.encodePacket(batch, SystemClock.elapsedRealtime());
            }
        }
        int writeStatus = BluetoothStatusCodes.SUCCESS;
        boolean submitted;
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                if (writeMode == WriteMode.NO_RESPONSE) {
                    writeStatus = gatt.writeCharacteristic(characteristic, packet, BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE);
                } else {
                    writeStatus = gatt.writeCharacteristic(characteristic, packet, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT);
                }
                submitted = writeStatus == BluetoothStatusCodes.SUCCESS;
            } else {
                if (writeMode == WriteMode.NO_RESPONSE) {
                    characteristic.setWriteType(BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE);
                } else {
                    characteristic.setWriteType(BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT);
                }
                characteristic.setValue(packet);
                submitted = gatt.writeCharacteristic(characteristic);
            }
        } catch (SecurityException | IllegalStateException e) {
            Log.e(TAG, "TX_EXCEPTION write_type=" + writeModeName(writeMode) + " error=" + e.getClass().getSimpleName());
            fail("MIDI write unavailable");
            return;
        }
        if (!submitted) {
            Log.e(TAG, "TX_REJECTED write_type=" + writeModeName(writeMode) + " status=" + writeStatus);
            fail("Android từ chối lượt ghi MIDI.");
            return;
        }
        for (byte[] midi : batch) submittedObserver.accept(midi);
        writing = true;
        nextWriteAt = now + WRITE_INTERVAL_MS;
        if (finishedSysEx) nextSysExAt = now + SYSEX_INTERVAL_MS;
        handler.removeCallbacks(writeTimeout);
        handler.postDelayed(writeTimeout, WRITE_TIMEOUT_MS);
    }
    private final Runnable drainTask = this::drain;

    private static int deviceBondState(BluetoothDevice device) {
        if (device == null) return BluetoothDevice.BOND_NONE;
        try {
            return device.getBondState();
        } catch (SecurityException e) {
            return BluetoothDevice.BOND_NONE;
        }
    }

    private static boolean isDeviceBonded(BluetoothDevice device) {
        return deviceBondState(device) == BluetoothDevice.BOND_BONDED;
    }

    static WriteMode resolveWriteMode(int properties) {
        if ((properties & BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0) {
            return WriteMode.NO_RESPONSE;
        }
        if ((properties & BluetoothGattCharacteristic.PROPERTY_WRITE) != 0) {
            return WriteMode.DEFAULT;
        }
        return null;
    }

    static String writeModeName(WriteMode mode) {
        return mode == null ? "UNSUPPORTED" : mode.name();
    }

    static String describeProperties(int properties) {
        List<String> flags = new ArrayList<>();
        if ((properties & BluetoothGattCharacteristic.PROPERTY_BROADCAST) != 0) flags.add("BROADCAST");
        if ((properties & BluetoothGattCharacteristic.PROPERTY_READ) != 0) flags.add("READ");
        if ((properties & BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0) flags.add("WRITE_NO_RESPONSE");
        if ((properties & BluetoothGattCharacteristic.PROPERTY_WRITE) != 0) flags.add("WRITE");
        if ((properties & BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0) flags.add("NOTIFY");
        if ((properties & BluetoothGattCharacteristic.PROPERTY_INDICATE) != 0) flags.add("INDICATE");
        if ((properties & BluetoothGattCharacteristic.PROPERTY_SIGNED_WRITE) != 0) flags.add("SIGNED_WRITE");
        if ((properties & BluetoothGattCharacteristic.PROPERTY_EXTENDED_PROPS) != 0) flags.add("EXTENDED_PROPS");
        return "0x" + Integer.toHexString(properties) + "(" + (flags.isEmpty() ? "NONE" : String.join("|", flags)) + ")";
    }

    private static BluetoothGattService findMidiService(BluetoothGatt current, List<BluetoothGattService> services) {
        BluetoothGattService fallback = null;
        if (services != null) {
            for (BluetoothGattService candidate : services) {
                if (candidate == null || !SERVICE.equals(candidate.getUuid())) continue;
                if (candidate.getCharacteristic(MIDI) != null) return candidate;
                if (fallback == null) fallback = candidate;
            }
        }
        return fallback != null ? fallback : current.getService(SERVICE);
    }

    private static String describeServices(List<BluetoothGattService> services) {
        if (services == null) return "count=0 []";
        StringBuilder sb = new StringBuilder("count=").append(services.size()).append(" [");
        int limit = Math.min(services.size(), 12);
        for (int i = 0; i < limit; i++) {
            if (i > 0) sb.append(", ");
            BluetoothGattService s = services.get(i);
            sb.append(s == null ? "null" : s.getUuid());
        }
        if (services.size() > limit) sb.append(", ...");
        return sb.append(']').toString();
    }

    private static String describeCharacteristics(BluetoothGattService service) {
        List<BluetoothGattCharacteristic> chars = service.getCharacteristics();
        if (chars == null) return "count=0 []";
        StringBuilder sb = new StringBuilder("count=").append(chars.size()).append(" [");
        int limit = Math.min(chars.size(), 12);
        for (int i = 0; i < limit; i++) {
            if (i > 0) sb.append(", ");
            BluetoothGattCharacteristic c = chars.get(i);
            sb.append(c == null ? "null" : c.getUuid() + "=" + describeProperties(c.getProperties()));
        }
        if (chars.size() > limit) sb.append(", ...");
        return sb.append(']').toString();
    }

    private void retryLater(int status) {
        attempt++;
        handler.removeCallbacks(connectionTimeout);
        handler.removeCallbacks(rediscoverServices);
        handler.removeCallbacks(midiReadTimeout);
        discoveryAttempt = 0;
        discoveryStarted = false;
        rediscoveryPending = false;
        midiReadPending = false;
        writeMode = null;
        characteristic = null;
        BluetoothGatt previous = gatt;
        gatt = null;
        if (previous != null) {
            try { previous.close(); } catch (SecurityException ignored) { }
        }
        retryPending = true;
        connecting = true;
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
        linkBonded = false;
        pairingNotice = null;
        cleanupPairingOnThread("failed");
        connecting = false;
        retryPending = false;
        announced = false;
        stopScanOnThread("failed");
        handler.removeCallbacks(connectionTimeout);
        handler.removeCallbacks(writeTimeout);
        handler.removeCallbacks(drainTask);
        handler.removeCallbacks(retryConnect);
        handler.removeCallbacks(rediscoverServices);
        handler.removeCallbacks(midiReadTimeout);
        queue.clear(); sysexPackets.clear(); writing = false; nextWriteAt = 0; nextSysExAt = 0;
        decoder.reset(); assembler.reset();
        discoveryAttempt = 0; discoveryStarted = false; rediscoveryPending = false; midiReadPending = false; rxLoggedFirst = false; writeMode = null;
        allowScan = false; scanPermissionDenied = false; scannedThisAttempt = false;
        targetDevice = null;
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
            ready = false; linkBonded = false; pairingNotice = null; cleanupPairingOnThread("closed"); connecting = false; retryPending = false; announced = false;
            writing = false; nextWriteAt = 0; nextSysExAt = 0;
            stopScanOnThread("closed");
            decoder.reset(); assembler.reset();
            discoveryAttempt = 0; discoveryStarted = false; rediscoveryPending = false; midiReadPending = false; rxLoggedFirst = false; writeMode = null; characteristic = null;
            allowScan = false; scanPermissionDenied = false; scannedThisAttempt = false; targetDevice = null;
            queue.clear(); sysexPackets.clear(); handler.removeCallbacksAndMessages(null);
            if (gatt != null) { try { gatt.close(); } catch (SecurityException ignored) { } gatt = null; }
            thread.quitSafely();
        });
    }
}
