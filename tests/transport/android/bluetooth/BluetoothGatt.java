package android.bluetooth;
import android.os.Handler;
import android.os.SystemClock;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class BluetoothGatt {
    public static final int GATT_SUCCESS = 0;

    public static final class WriteRecord {
        public final UUID uuid;
        public final byte[] packet;
        public final int writeType;
        public final long atMs;
        public final boolean api33;
        WriteRecord(UUID uuid, byte[] packet, int writeType, long atMs, boolean api33) {
            this.uuid = uuid; this.packet = packet.clone(); this.writeType = writeType; this.atMs = atMs; this.api33 = api33;
        }
    }

    public final BluetoothGattCallback callback;
    public final Handler handler;
    public List<BluetoothGattService> services = new ArrayList<>();
    public boolean discoverServicesResult = true;
    public boolean setNotificationResult = true;
    public int writeDescriptorStatus = BluetoothStatusCodes.SUCCESS;
    public int writeCharacteristicStatus = BluetoothStatusCodes.SUCCESS;
    public boolean readCharacteristicResult = true;
    public boolean manualCharacteristicRead;
    public boolean enforceSingleInFlight = true;
    public boolean enforcePropertyMatch = true;

    public int discoverCalls;
    public int notificationCalls;
    public int descriptorWriteCalls;
    public int readCharacteristicCalls;
    public boolean closed;
    public boolean inFlightWrite;
    public BluetoothGattCharacteristic inFlightCharacteristic;
    public final List<WriteRecord> writes = new ArrayList<>();

    public BluetoothGatt(BluetoothGattCallback callback, Handler handler) {
        this.callback = callback;
        this.handler = handler;
    }

    public boolean discoverServices() {
        discoverCalls++;
        return discoverServicesResult;
    }

    public List<BluetoothGattService> getServices() {
        return services == null ? new ArrayList<>() : new ArrayList<>(services);
    }

    public BluetoothGattService getService(UUID uuid) {
        if (services == null) return null;
        for (BluetoothGattService service : services) {
            if (service.getUuid().equals(uuid)) return service;
        }
        return null;
    }

    public boolean setCharacteristicNotification(BluetoothGattCharacteristic characteristic, boolean enable) {
        notificationCalls++;
        return setNotificationResult;
    }

    public int writeDescriptor(BluetoothGattDescriptor descriptor, byte[] value) {
        descriptorWriteCalls++;
        descriptor.setValue(value);
        return writeDescriptorStatus;
    }

    @Deprecated
    public boolean writeDescriptor(BluetoothGattDescriptor descriptor) {
        descriptorWriteCalls++;
        return writeDescriptorStatus == BluetoothStatusCodes.SUCCESS;
    }

    public int writeCharacteristic(BluetoothGattCharacteristic characteristic, byte[] value, int writeType) {
        if (closed) return BluetoothStatusCodes.ERROR_GATT_WRITE_NOT_ALLOWED;
        if (enforceSingleInFlight && inFlightWrite) return BluetoothStatusCodes.ERROR_GATT_WRITE_REQUEST_BUSY;
        if (enforcePropertyMatch && !propertyAllows(characteristic.getProperties(), writeType)) {
            return BluetoothStatusCodes.ERROR_GATT_WRITE_NOT_ALLOWED;
        }
        if (writeCharacteristicStatus != BluetoothStatusCodes.SUCCESS) return writeCharacteristicStatus;
        inFlightWrite = true;
        inFlightCharacteristic = characteristic;
        writes.add(new WriteRecord(characteristic.getUuid(), value, writeType, SystemClock.uptimeMillis(), true));
        return BluetoothStatusCodes.SUCCESS;
    }

    @Deprecated
    public boolean writeCharacteristic(BluetoothGattCharacteristic characteristic) {
        if (closed) return false;
        if (enforceSingleInFlight && inFlightWrite) return false;
        int writeType = characteristic.getWriteType();
        if (enforcePropertyMatch && !propertyAllows(characteristic.getProperties(), writeType)) return false;
        if (writeCharacteristicStatus != BluetoothStatusCodes.SUCCESS) return false;
        inFlightWrite = true;
        inFlightCharacteristic = characteristic;
        writes.add(new WriteRecord(characteristic.getUuid(), characteristic.getValue(), writeType, SystemClock.uptimeMillis(), false));
        return true;
    }

    private static boolean propertyAllows(int props, int writeType) {
        if (writeType == BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE) {
            return (props & BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0;
        }
        if (writeType == BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT) {
            return (props & BluetoothGattCharacteristic.PROPERTY_WRITE) != 0;
        }
        return false;
    }

    public boolean readCharacteristic(BluetoothGattCharacteristic characteristic) {
        if (closed || !readCharacteristicResult) return false;
        readCharacteristicCalls++;
        if (!manualCharacteristicRead) {
            emitCharacteristicRead(characteristic, new byte[0], GATT_SUCCESS);
        }
        return true;
    }

    public void close() {
        closed = true;
        inFlightWrite = false;
    }

    // ---- Test event delivery helpers ----
    public void emitConnectionState(int status, int state) {
        handler.post(() -> callback.onConnectionStateChange(this, status, state));
    }
    public void emitServicesDiscovered(int status) {
        handler.post(() -> callback.onServicesDiscovered(this, status));
    }
    public void emitServiceChanged() {
        handler.post(() -> callback.onServiceChanged(this));
    }
    public void emitDescriptorWrite(BluetoothGattDescriptor descriptor, int status) {
        handler.post(() -> callback.onDescriptorWrite(this, descriptor, status));
    }
    public void emitCharacteristicRead(BluetoothGattCharacteristic characteristic, byte[] data, int status) {
        byte[] copy = data == null ? new byte[0] : data.clone();
        handler.post(() -> {
            if (android.os.Build.VERSION.SDK_INT >= 33) {
                callback.onCharacteristicRead(this, characteristic, copy, status);
            } else {
                characteristic.setValue(copy);
                callback.onCharacteristicRead(this, characteristic, status);
            }
        });
    }
    public void emitCharacteristicWrite(BluetoothGattCharacteristic characteristic, int status) {
        handler.post(() -> {
            inFlightWrite = false;
            callback.onCharacteristicWrite(this, characteristic, status);
        });
    }
    public void emitCharacteristicWriteDelayed(BluetoothGattCharacteristic characteristic, int status, long delayMs) {
        handler.postDelayed(() -> {
            inFlightWrite = false;
            callback.onCharacteristicWrite(this, characteristic, status);
        }, delayMs);
    }
    public void emitCharacteristicChanged(BluetoothGattCharacteristic characteristic, byte[] data) {
        byte[] copy = data.clone();
        handler.post(() -> {
            if (android.os.Build.VERSION.SDK_INT >= 33) {
                callback.onCharacteristicChanged(this, characteristic, copy);
            } else {
                characteristic.setValue(copy);
                callback.onCharacteristicChanged(this, characteristic);
            }
        });
    }
}
