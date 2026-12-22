package android.os;
import java.util.PriorityQueue;
/** Deterministic single-thread virtual Android handler with Looper binding. */
public final class Handler {
    private static final class Task implements Comparable<Task> {
        final Runnable callback; final long when, order;
        Task(Runnable callback, long when, long order) { this.callback = callback; this.when = when; this.order = order; }
        public int compareTo(Task other) { int c = Long.compare(when, other.when); return c == 0 ? Long.compare(order, other.order) : c; }
    }
    private final Looper looper;
    private final PriorityQueue<Task> queue = new PriorityQueue<>();
    private long sequence;
    public Handler(Looper looper) { this.looper = looper; }
    public Looper getLooper() { return looper; }
    public boolean post(Runnable callback) { return postDelayed(callback, 0); }
    public boolean postDelayed(Runnable callback, long delay) { queue.add(new Task(callback, SystemClock.millis + delay, sequence++)); return true; }
    public boolean postAtTime(Runnable callback, long at) { queue.add(new Task(callback, at, sequence++)); return true; }
    public void removeCallbacks(Runnable callback) { queue.removeIf(task -> task.callback == callback); }
    public void removeCallbacksAndMessages(Object token) { queue.clear(); }
    public int pendingCount() { return queue.size(); }
    public void runOnLooper(Runnable task) {
        Looper previous = Looper.myLooper();
        Looper.setCurrent(looper);
        try { task.run(); } finally { Looper.setCurrent(previous); }
    }
    public void advanceTo(long target) {
        if (target < SystemClock.millis) throw new AssertionError("Clock moved backward");
        int steps = 0;
        while (!queue.isEmpty() && queue.peek().when <= target) {
            if (++steps > 100000) throw new AssertionError("Handler did not settle");
            Task task = queue.remove();
            SystemClock.millis = task.when;
            runOnLooper(task.callback);
        }
        SystemClock.millis = target;
    }
    public void advanceBy(long delta) { advanceTo(SystemClock.millis + delta); }
}
