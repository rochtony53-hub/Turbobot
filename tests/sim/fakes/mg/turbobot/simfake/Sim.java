package mg.turbobot.simfake;
import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.view.Display;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityNodeInfo;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

/** Etat du « telephone » simule : actions recues par le service, et reactions programmees par le test. */
public class Sim {
    public static final MemPrefs MEM = new MemPrefs();
    public static final PackageManager pm = new PackageManager();
    public static final ClipboardManager clipboard = new ClipboardManager();
    public static final List<String> actions = new ArrayList<String>();      // journal des actions recues
    public static final List<float[]> taps = new ArrayList<float[]>();       // points touches
    public static int swipeCount;                                           // gestes de defilement (trace > 30 px)
    public static final List<Integer> globals = new ArrayList<Integer>();
    public static final List<String> intents = new ArrayList<String>();

    public interface Hook { void onTap(float x, float y); void onGlobal(int a); void onActivity(Intent i); }
    public static AccessibilityNodeInfo root;
    public static java.util.List<AccessibilityNodeInfo> windows = new java.util.ArrayList<AccessibilityNodeInfo>();
    public static Hook hook;

    public static void reset() {
        MEM.m.clear(); swipeCount = 0; actions.clear(); taps.clear(); globals.clear(); intents.clear(); ClipboardManager.clip = null;
        android.os.Handler.QUEUE.clear(); hook = null; root = null; windows = new java.util.ArrayList<AccessibilityNodeInfo>(); PackageManager.MISSING = new String[0];
    }
    public static SharedPreferences prefs() { return MEM; }
    public static Object systemService(String n) {
        if (Context_WINDOW.equals(n)) {
            return Proxy.newProxyInstance(Sim.class.getClassLoader(), new Class<?>[]{WindowManager.class}, new InvocationHandler() {
                public Object invoke(Object p, Method m, Object[] a) {
                    if (m.getName().equals("getDefaultDisplay")) return new Display();
                    return null;
                }
            });
        }
        if ("clipboard".equals(n)) return clipboard;
        return null;
    }
    static final String Context_WINDOW = "window";
    public static boolean global(int a) {
        globals.add(a); actions.add("global:" + a);
        if (hook != null) hook.onGlobal(a);
        return true;
    }
    public static boolean gesture(GestureDescription g, AccessibilityService.GestureResultCallback cb) {
        for (GestureDescription.StrokeDescription s : g.strokes) {
            if (Math.hypot(s.path.x1 - s.path.x0, s.path.y1 - s.path.y0) > 30) swipeCount++;
            taps.add(new float[]{s.path.x0, s.path.y0});
            actions.add("tap:" + Math.round(s.path.x0) + "," + Math.round(s.path.y0));
            if (hook != null) hook.onTap(s.path.x0, s.path.y0);
        }
        if (cb != null) cb.onCompleted(g);
        return true;
    }
    public static void activity(Intent i) {
        String u = i.data == null ? "" : i.data.toString();
        intents.add(u); actions.add("intent:" + u);
        if (hook != null) hook.onActivity(i);
    }
    /** Action sur un noeud : clic, collage (presse-papiers -> champ), saisie. */
    public static boolean nodeAction(AccessibilityNodeInfo n, int a, Bundle b) {
        if (a == AccessibilityNodeInfo.ACTION_CLICK) { actions.add("click:" + n.text + "@" + n.bounds.centerX() + "," + n.bounds.centerY()); if (n.clickable && n.onClick != null) n.onClick.run(); return n.clickable; }
        if (a == AccessibilityNodeInfo.ACTION_FOCUS) return true;
        if (a == AccessibilityNodeInfo.ACTION_PASTE) {
            if (!n.editable) return false;
            ClipData c = ClipboardManager.clip;
            if (c == null || c.text == null) return false;
            n.text = (n.text == null ? "" : n.text.toString()) + c.text;
            actions.add("paste");
            return true;
        }
        if (a == AccessibilityNodeInfo.ACTION_SET_TEXT) {
            if (!n.editable || b == null) return false;
            n.text = b.getCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE);
            actions.add("settext:" + n.text);
            return true;
        }
        return false;
    }
}
