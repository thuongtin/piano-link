package android.bluetooth.le;
import java.util.ArrayList;
import java.util.List;
public final class BluetoothLeScanner {
    public int startCalls;
    public int stopCalls;
    public boolean active;
    public boolean throwSecurityOnStart;
    public List<ScanFilter> lastFilters;
    public ScanSettings lastSettings;
    public ScanCallback activeCallback;
    public final List<ScanCallback> allCallbacks = new ArrayList<>();

    public void startScan(List<ScanFilter> filters, ScanSettings settings, ScanCallback callback) {
        startCalls++;
        if (throwSecurityOnStart) throw new SecurityException("BLUETOOTH_SCAN denied");
        lastFilters = filters == null ? null : new ArrayList<>(filters);
        lastSettings = settings;
        activeCallback = callback;
        allCallbacks.add(callback);
        active = true;
    }

    public void stopScan(ScanCallback callback) {
        stopCalls++;
        if (callback == activeCallback) {
            active = false;
            activeCallback = null;
        }
    }
}
