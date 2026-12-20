package android.view.accessibility;
/** Fausse fenetre (getWindows) : sert a simuler un toast dans sa propre fenetre. */
public class AccessibilityWindowInfo {
    public AccessibilityNodeInfo root;
    public AccessibilityWindowInfo(AccessibilityNodeInfo r) { root = r; }
    public AccessibilityNodeInfo getRoot() { return root; }
}
