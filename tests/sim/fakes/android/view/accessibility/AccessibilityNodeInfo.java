package android.view.accessibility;
import android.graphics.Rect;
import android.os.Bundle;
import java.util.ArrayList;
import java.util.List;
import mg.turbobot.simfake.Sim;
/** Faux noeud d'accessibilite : texte, cliquable, saisie ; performAction simule clic / collage / saisie. */
public class AccessibilityNodeInfo {
    public static final int ACTION_FOCUS = 1, ACTION_CLICK = 16, ACTION_PASTE = 32768, ACTION_SET_TEXT = 2097152, ACTION_SCROLL_FORWARD = 4096, ACTION_SCROLL_BACKWARD = 8192;
    public static final String ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE = "ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE";
    public CharSequence text = "", desc;
    public final Rect bounds = new Rect();
    public boolean clickable, editable, visible = true, enabled = true;
    public String name = "";
    public final List<AccessibilityNodeInfo> kids = new ArrayList<AccessibilityNodeInfo>();
    public AccessibilityNodeInfo() { }
    public CharSequence getText() { return text; }
    public CharSequence getContentDescription() { return desc; }
    public void getBoundsInScreen(Rect r) { r.set(bounds); }
    public boolean isClickable() { return clickable; }
    public boolean isEditable() { return editable; }
    public boolean isEnabled() { return enabled; }
    public boolean isVisibleToUser() { return visible; }
    public int getChildCount() { return kids.size(); }
    public AccessibilityNodeInfo getChild(int i) { return kids.get(i); }
    public void recycle() { }
    public boolean refresh() { return true; }
    public CharSequence getClassName() { return "android.view.View"; }
    public String getViewIdResourceName() { return null; }
    public boolean isFocusable() { return clickable || editable; }
    public boolean isScrollable() { return false; }
    public AccessibilityNodeInfo getParent() { return null; }
    public String pkg = "sim";
    public Runnable onClick;
    public CharSequence getPackageName() { return pkg; }
    public boolean performAction(int a) { return Sim.nodeAction(this, a, null); }
    public boolean performAction(int a, Bundle b) { return Sim.nodeAction(this, a, b); }
}
