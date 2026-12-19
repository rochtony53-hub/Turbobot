package android.graphics;
public class PathMeasure {
    private final Path p;
    public PathMeasure(Path p, boolean f) { this.p = p; }
    public float getLength() { return (float) Math.hypot(p.x1 - p.x0, p.y1 - p.y0); }
    public boolean getPosTan(float d, float[] pos, float[] tan) {
        if (Float.isNaN(p.x0)) return false;
        float len = getLength();
        if (len == 0f) return d == 0f ? (set(pos, p.x0, p.y0)) : false;
        float k = Math.max(0f, Math.min(1f, d / len));
        return set(pos, p.x0 + (p.x1 - p.x0) * k, p.y0 + (p.y1 - p.y0) * k);
    }
    private static boolean set(float[] pos, float x, float y) { if (pos != null) { pos[0] = x; pos[1] = y; } return true; }
}
