package android.util;
import java.util.ArrayList;
import java.util.List;
public final class Log {
    public static final List<String> entries = new ArrayList<>();
    public static void clear() { entries.clear(); }
    public static int d(String tag, String message) { entries.add("D/" + tag + ": " + message); return 0; }
    public static int i(String tag, String message) { entries.add("I/" + tag + ": " + message); return 0; }
    public static int w(String tag, String message) { entries.add("W/" + tag + ": " + message); return 0; }
    public static int e(String tag, String message) { entries.add("E/" + tag + ": " + message); return 0; }
}
