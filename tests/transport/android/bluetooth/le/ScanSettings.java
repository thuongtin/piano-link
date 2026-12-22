package android.bluetooth.le;
public final class ScanSettings {
    public static final int SCAN_MODE_LOW_POWER = 0;
    public static final int SCAN_MODE_BALANCED = 1;
    public static final int SCAN_MODE_LOW_LATENCY = 2;
    public static final int CALLBACK_TYPE_ALL_MATCHES = 1;
    private final int scanMode;
    private final int callbackType;
    private ScanSettings(int scanMode, int callbackType) { this.scanMode = scanMode; this.callbackType = callbackType; }
    public int getScanMode() { return scanMode; }
    public int getCallbackType() { return callbackType; }
    public static final class Builder {
        private int scanMode = SCAN_MODE_LOW_POWER;
        private int callbackType = CALLBACK_TYPE_ALL_MATCHES;
        public Builder setScanMode(int scanMode) { this.scanMode = scanMode; return this; }
        public Builder setCallbackType(int callbackType) { this.callbackType = callbackType; return this; }
        public ScanSettings build() { return new ScanSettings(scanMode, callbackType); }
    }
}
