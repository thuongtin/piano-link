package android.bluetooth.le;
import android.os.ParcelUuid;
import java.util.List;
public final class ScanRecord {
    private final String deviceName;
    private final List<ParcelUuid> serviceUuids;
    public ScanRecord(String deviceName, List<ParcelUuid> serviceUuids) {
        this.deviceName = deviceName;
        this.serviceUuids = serviceUuids;
    }
    public String getDeviceName() { return deviceName; }
    public List<ParcelUuid> getServiceUuids() { return serviceUuids; }
}
