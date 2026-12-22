package android.os;
public final class HandlerThread {
    private final Looper looper = new Looper();
    public boolean started;
    public boolean quit;
    public HandlerThread(String name) { }
    public void start() { started = true; }
    public Looper getLooper() { return looper; }
    public boolean quitSafely() { quit = true; return true; }
}
