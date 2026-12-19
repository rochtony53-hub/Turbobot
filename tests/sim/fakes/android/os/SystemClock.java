package android.os;
public final class SystemClock {
    public static long now = 100000L;
    public static long uptimeMillis() { return now; }
    public static long elapsedRealtime() { return now; }
    public static void sleep(long ms) { now += ms; }
}
