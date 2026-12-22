package android.bluetooth;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
public class BluetoothGattCharacteristic {
    public static final int PROPERTY_BROADCAST = 0x01;
    public static final int PROPERTY_READ = 0x02;
    public static final int PROPERTY_WRITE_NO_RESPONSE = 0x04;
    public static final int PROPERTY_WRITE = 0x08;
    public static final int PROPERTY_NOTIFY = 0x10;
    public static final int PROPERTY_INDICATE = 0x20;
    public static final int PROPERTY_SIGNED_WRITE = 0x40;
    public static final int PROPERTY_EXTENDED_PROPS = 0x80;

    public static final int WRITE_TYPE_NO_RESPONSE = 1;
    public static final int WRITE_TYPE_DEFAULT = 2;
    public static final int WRITE_TYPE_SIGNED = 4;

    private final UUID uuid;
    private final int properties;
    private int writeType;
    private byte[] value;
    private final Map<UUID, BluetoothGattDescriptor> descriptors = new LinkedHashMap<>();

    public BluetoothGattCharacteristic(UUID uuid, int properties) {
        this.uuid = uuid;
        this.properties = properties;
        this.writeType = (properties & PROPERTY_WRITE_NO_RESPONSE) != 0 ? WRITE_TYPE_NO_RESPONSE : WRITE_TYPE_DEFAULT;
    }
    public UUID getUuid() { return uuid; }
    public int getProperties() { return properties; }
    public int getWriteType() { return writeType; }
    public void setWriteType(int writeType) { this.writeType = writeType; }
    public byte[] getValue() { return value; }
    public boolean setValue(byte[] value) { this.value = value == null ? null : value.clone(); return true; }
    public BluetoothGattCharacteristic addDescriptor(BluetoothGattDescriptor descriptor) {
        descriptors.put(descriptor.getUuid(), descriptor);
        return this;
    }
    public BluetoothGattDescriptor getDescriptor(UUID uuid) { return descriptors.get(uuid); }
}
