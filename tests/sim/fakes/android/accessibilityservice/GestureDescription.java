package android.accessibilityservice;
import android.graphics.Path;
import java.util.ArrayList;
import java.util.List;
public class GestureDescription {
    public final List<StrokeDescription> strokes = new ArrayList<StrokeDescription>();
    public static class StrokeDescription {
        public final Path path; public final long start, duration;
        public StrokeDescription(Path p, long s, long d) { path = p; start = s; duration = d; }
        public Path getPath() { return path; }
    }
    public static class Builder {
        private final GestureDescription g = new GestureDescription();
        public Builder addStroke(StrokeDescription s) { g.strokes.add(s); return this; }
        public GestureDescription build() { return g; }
    }
}
