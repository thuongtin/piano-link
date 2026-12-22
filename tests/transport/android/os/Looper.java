package android.os;
public final class Looper {
    private static Looper current;
    static void setCurrent(Looper looper) { current = looper; }
    public static Looper myLooper() { return current; }
}
