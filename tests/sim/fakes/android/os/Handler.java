package android.os;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
/** Faux Handler : taches differees executees par le simulateur quand leur heure (SystemClock.now) est venue. */
public class Handler {
    public static final class Due { public final Runnable r; public final long at; Due(Runnable r, long at) { this.r = r; this.at = at; } }
    public static final List<Due> QUEUE = new ArrayList<Due>();
    public Handler() { }
    public Handler(Looper l) { }
    public boolean post(Runnable r) { QUEUE.add(new Due(r, SystemClock.now)); return true; }
    public boolean postDelayed(Runnable r, long ms) { QUEUE.add(new Due(r, SystemClock.now + ms)); return true; }
    public void removeCallbacks(Runnable r) { for (Iterator<Due> it = QUEUE.iterator(); it.hasNext();) if (it.next().r == r) it.remove(); }
    public void removeCallbacksAndMessages(Object o) { QUEUE.clear(); }
    /** Execute les taches dues. */
    public static void runDue() {
        for (int guard = 0; guard < 50; guard++) {
            Due d = null;
            for (Due x : QUEUE) if (x.at <= SystemClock.now) { d = x; break; }
            if (d == null) return;
            QUEUE.remove(d);
            d.r.run();
        }
    }
}
