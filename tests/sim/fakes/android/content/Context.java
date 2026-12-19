package android.content;
import android.content.pm.PackageManager;
public abstract class Context {
    public static final String WINDOW_SERVICE = "window";
    public static final String CLIPBOARD_SERVICE = "clipboard";
    public static final String POWER_SERVICE = "power";
    public static final String NOTIFICATION_SERVICE = "notification";
    public static final int MODE_PRIVATE = 0;
    public abstract Object getSystemService(String n);
    public abstract SharedPreferences getSharedPreferences(String n, int m);
    public abstract Context getApplicationContext();
    public abstract String getPackageName();
    public abstract PackageManager getPackageManager();
    public abstract void startActivity(Intent i);
}
