package android.bluetooth.le;
import android.bluetooth.BluetoothDevice;
public final class ScanResult {
    private final BluetoothDevice device;
    private final ScanRecord scanRecord;
    public ScanResult(BluetoothDevice device, ScanRecord scanRecord) {
        this.device = device;
        this.scanRecord = scanRecord;
    }
    public BluetoothDevice getDevice() { return device; }
    public ScanRecord getScanRecord() { return scanRecord; }
}
