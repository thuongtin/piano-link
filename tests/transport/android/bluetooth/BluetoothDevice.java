package android.bluetooth;
import android.content.Context;
import android.os.Handler;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

public class BluetoothDevice {
    public static final int TRANSPORT_LE = 2;
    public static final int PHY_LE_1M_MASK = 1;
    public static final int BOND_NONE = 10;
    public static final int BOND_BONDING = 11;
    public static final int BOND_BONDED = 12;
    public static final int ERROR = Integer.MIN_VALUE;
    public static final String ACTION_BOND_STATE_CHANGED = "android.bluetooth.device.action.BOND_STATE_CHANGED";
    public static final String EXTRA_DEVICE = "android.bluetooth.device.extra.DEVICE";
    public static final String EXTRA_BOND_STATE = "android.bluetooth.device.extra.BOND_STATE";
    public static final String EXTRA_PREVIOUS_BOND_STATE = "android.bluetooth.device.extra.PREVIOUS_BOND_STATE";

    private final String name;
    private final String address;
    public int bondState = BOND_NONE;
    public int createBondCalls;
    public boolean createBondResult = true;
    public Runnable onCreateBond;
    public final List<BluetoothGatt> openedGatts = new ArrayList<>();
    public Consumer<BluetoothGatt> onConnect;
    public boolean returnNullGatt;

    public BluetoothDevice(String name, String address) {
        this.name = name;
        this.address = address;
    }
    public String getName() { return name; }
    public String getAddress() { return address; }
    public int getBondState() { return bondState; }

    public boolean createBond() {
        createBondCalls++;
        if (onCreateBond != null) onCreateBond.run();
        return createBondResult;
    }

    public BluetoothGatt connectGatt(Context context, boolean autoConnect, BluetoothGattCallback callback,
                                     int transport, int phy, Handler handler) {
        if (autoConnect) throw new AssertionError("autoConnect must be false");
        if (transport != TRANSPORT_LE) throw new AssertionError("transport must be TRANSPORT_LE");
        if (returnNullGatt) return null;
        BluetoothGatt gatt = new BluetoothGatt(callback, handler);
        openedGatts.add(gatt);
        if (onConnect != null) onConnect.accept(gatt);
        return gatt;
    }
}
