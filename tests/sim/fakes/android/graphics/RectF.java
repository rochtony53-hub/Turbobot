package android.graphics;
public class RectF {
    public float left, top, right, bottom;
    public RectF() { }
    public final float centerX() { return (left + right) * 0.5f; }
    public final float centerY() { return (top + bottom) * 0.5f; }
}
