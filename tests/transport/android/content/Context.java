package android.content;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class Context {
    public static final int RECEIVER_EXPORTED = 2;
    public static final int RECEIVER_NOT_EXPORTED = 4;

    public static final class ReceiverRegistration {
        public final BroadcastReceiver receiver;
        public final IntentFilter filter;
        public final int flags;
        ReceiverRegistration(BroadcastReceiver receiver, IntentFilter filter, int flags) {
            this.receiver = receiver; this.filter = filter; this.flags = flags;
        }
    }

    private final Map<Class<?>, Object> services = new HashMap<>();
    public final List<ReceiverRegistration> receivers = new ArrayList<>();
    public int registerReceiverCalls;
    public int unregisterReceiverCalls;

    public <T> void registerService(Class<T> type, T instance) { services.put(type, instance); }
    public Context getApplicationContext() { return this; }
    @SuppressWarnings("unchecked")
    public <T> T getSystemService(Class<T> serviceClass) { return (T) services.get(serviceClass); }

    public Intent registerReceiver(BroadcastReceiver receiver, IntentFilter filter) {
        registerReceiverCalls++;
        receivers.add(new ReceiverRegistration(receiver, filter, 0));
        return null;
    }

    public Intent registerReceiver(BroadcastReceiver receiver, IntentFilter filter, int flags) {
        registerReceiverCalls++;
        receivers.add(new ReceiverRegistration(receiver, filter, flags));
        return null;
    }

    public void unregisterReceiver(BroadcastReceiver receiver) {
        unregisterReceiverCalls++;
        boolean removed = receivers.removeIf(r -> r.receiver == receiver);
        if (!removed) throw new IllegalArgumentException("Receiver not registered");
    }

    public void dispatchBroadcast(Intent intent) {
        for (ReceiverRegistration reg : new ArrayList<>(receivers)) {
            if (reg.filter != null && reg.filter.hasAction(intent.getAction())) {
                reg.receiver.onReceive(this, intent);
            }
        }
    }
}
