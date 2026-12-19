package android.accessibilityservice;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import mg.turbobot.simfake.Sim;
/** Faux AccessibilityService : tout passe par Sim (gestes, actions globales, presse-papiers, intents). */
public abstract class AccessibilityService extends ContextWrapper {
    public static final int GLOBAL_ACTION_BACK = 1, GLOBAL_ACTION_HOME = 2, GLOBAL_ACTION_RECENTS = 3, GLOBAL_ACTION_NOTIFICATIONS = 4, GLOBAL_ACTION_TAKE_SCREENSHOT = 9;
    public static abstract class GestureResultCallback {
        public void onCompleted(GestureDescription d) { }
        public void onCancelled(GestureDescription d) { }
    }
    public abstract void onAccessibilityEvent(AccessibilityEvent e);
    public abstract void onInterrupt();
    public boolean performGlobalAction(int a) { return Sim.global(a); }
    public final boolean dispatchGesture(GestureDescription g, GestureResultCallback cb, Handler h) { return Sim.gesture(g, cb); }
    public AccessibilityNodeInfo getRootInActiveWindow() { return Sim.root; }
    public Object getSystemService(String n) { return Sim.systemService(n); }
    public SharedPreferences getSharedPreferences(String n, int m) { return Sim.prefs(); }
    public Context getApplicationContext() { return this; }
    public String getPackageName() { return "mg.turbobot"; }
    public PackageManager getPackageManager() { return Sim.pm; }
    public void startActivity(Intent i) { Sim.activity(i); }
}
