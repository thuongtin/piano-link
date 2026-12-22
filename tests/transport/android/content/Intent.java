package android.content;
import java.util.HashMap;
import java.util.Map;

public class Intent {
    private final String action;
    private final Map<String, Object> extras = new HashMap<>();

    public Intent(String action) { this.action = action; }
    public String getAction() { return action; }
    public Intent putExtra(String name, Object value) { extras.put(name, value); return this; }
    public int getIntExtra(String name, int defaultValue) {
        Object v = extras.get(name);
        return v instanceof Integer ? (Integer) v : defaultValue;
    }
    @SuppressWarnings("unchecked")
    public <T> T getParcelableExtra(String name, Class<T> clazz) {
        Object v = extras.get(name);
        return clazz.isInstance(v) ? (T) v : null;
    }
    @Deprecated
    @SuppressWarnings("unchecked")
    public <T> T getParcelableExtra(String name) {
        return (T) extras.get(name);
    }
}
