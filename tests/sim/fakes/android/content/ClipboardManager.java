package android.content;
public class ClipboardManager {
    public static ClipData clip;
    public void setPrimaryClip(ClipData c) { clip = c; }
    public ClipData getPrimaryClip() { return clip; }
    public boolean hasPrimaryClip() { return clip != null; }
}
