package android.graphics;
public class Path {
    public float x0 = Float.NaN, y0 = Float.NaN, x1 = Float.NaN, y1 = Float.NaN;
    public Path() { }
    public void moveTo(float x, float y) { x0 = x1 = x; y0 = y1 = y; }
    public void lineTo(float x, float y) { x1 = x; y1 = y; }
    public void quadTo(float a, float b, float x, float y) { x1 = x; y1 = y; }
    public void computeBounds(RectF b, boolean exact) { b.left = Math.min(x0, x1); b.right = Math.max(x0, x1); b.top = Math.min(y0, y1); b.bottom = Math.max(y0, y1); }
}
