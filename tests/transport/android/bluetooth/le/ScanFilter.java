package android.bluetooth.le;
import android.os.ParcelUuid;
public final class ScanFilter {
    private final ParcelUuid serviceUuid;
    private ScanFilter(ParcelUuid serviceUuid) { this.serviceUuid = serviceUuid; }
    public ParcelUuid getServiceUuid() { return serviceUuid; }
    public static final class Builder {
        private ParcelUuid serviceUuid;
        public Builder setServiceUuid(ParcelUuid uuid) { this.serviceUuid = uuid; return this; }
        public ScanFilter build() { return new ScanFilter(serviceUuid); }
    }
}
