package android.bluetooth;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
public class BluetoothGattService {
    private final UUID uuid;
    private final List<BluetoothGattCharacteristic> characteristics = new ArrayList<>();
    public BluetoothGattService(UUID uuid) { this.uuid = uuid; }
    public UUID getUuid() { return uuid; }
    public BluetoothGattService addCharacteristic(BluetoothGattCharacteristic c) {
        characteristics.add(c);
        return this;
    }
    public BluetoothGattCharacteristic getCharacteristic(UUID uuid) {
        for (BluetoothGattCharacteristic c : characteristics) {
            if (c.getUuid().equals(uuid)) return c;
        }
        return null;
    }
    public List<BluetoothGattCharacteristic> getCharacteristics() {
        return new ArrayList<>(characteristics);
    }
}
