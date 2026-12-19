package android.content;
import android.net.Uri;
public class Intent {
    public static final String ACTION_VIEW = "android.intent.action.VIEW";
    public static final int FLAG_ACTIVITY_NEW_TASK = 0x10000000;
    public String action, pkg; public Uri data; public int flags;
    public Intent(String a, Uri d) { action = a; data = d; }
    public Intent(String a) { action = a; }
    public Intent setPackage(String p) { pkg = p; return this; }
    public Intent addFlags(int f) { flags |= f; return this; }
    public Intent setData(Uri d) { data = d; return this; }
    public Intent setAction(String a) { action = a; return this; }
    public Intent setFlags(int f) { flags = f; return this; }
}
