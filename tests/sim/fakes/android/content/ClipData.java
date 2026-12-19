package android.content;
public class ClipData {
    public final CharSequence text;
    private ClipData(CharSequence t) { text = t; }
    public static ClipData newPlainText(CharSequence label, CharSequence t) { return new ClipData(t); }
    public int getItemCount() { return 1; }
    public Item getItemAt(int i) { return new Item(text); }
    public static class Item { private final CharSequence t; public Item(CharSequence t) { this.t = t; } public CharSequence getText() { return t; } }
}
