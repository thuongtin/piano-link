package android.bluetooth;
import android.bluetooth.le.BluetoothLeScanner;
import java.util.LinkedHashSet;
import java.util.Set;

public class BluetoothAdapter {
    public boolean enabled = true;
    public Set<BluetoothDevice> bondedDevices = new LinkedHashSet<>();
    public BluetoothLeScanner scanner = new BluetoothLeScanner();
    public boolean isEnabled() { return enabled; }
    public Set<BluetoothDevice> getBondedDevices() {
        for (BluetoothDevice d : bondedDevices) {
            if (d != null && d.bondState == BluetoothDevice.BOND_NONE) {
                d.bondState = BluetoothDevice.BOND_BONDED;
            }
        }
        return bondedDevices;
    }
    public BluetoothLeScanner getBluetoothLeScanner() { return enabled ? scanner : null; }
}
