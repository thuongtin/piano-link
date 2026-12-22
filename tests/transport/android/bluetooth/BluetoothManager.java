package android.bluetooth;
import java.util.ArrayList;
import java.util.List;

public class BluetoothManager {
    public BluetoothAdapter adapter = new BluetoothAdapter();
    public List<BluetoothDevice> connectedDevices = new ArrayList<>();
    public BluetoothAdapter getAdapter() { return adapter; }
    public List<BluetoothDevice> getConnectedDevices(int profile) { return new ArrayList<>(connectedDevices); }
}
