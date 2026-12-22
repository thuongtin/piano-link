package android.os;
public final class SystemClock {
    static long millis;
    public static void reset() { millis = 0; }
    public static long elapsedRealtimeNanos() { return millis * 1_000_000L; }
    public static long elapsedRealtime() { return millis; }
    public static long uptimeMillis() { return millis; }
}
