package android.os;
import java.util.Objects;
import java.util.UUID;
public final class ParcelUuid {
    private final UUID uuid;
    public ParcelUuid(UUID uuid) { this.uuid = uuid; }
    public UUID getUuid() { return uuid; }
    @Override public boolean equals(Object o) { return o instanceof ParcelUuid && Objects.equals(uuid, ((ParcelUuid) o).uuid); }
    @Override public int hashCode() { return Objects.hashCode(uuid); }
    @Override public String toString() { return String.valueOf(uuid); }
}
