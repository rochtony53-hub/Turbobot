package android.os;
import java.util.HashMap;
import java.util.Map;
public class Bundle {
    private final Map<String, Object> m = new HashMap<String, Object>();
    public Bundle() { }
    public void putCharSequence(String k, CharSequence v) { m.put(k, v); }
    public CharSequence getCharSequence(String k) { return (CharSequence) m.get(k); }
    public void putInt(String k, int v) { m.put(k, v); }
    public void putFloat(String k, float v) { m.put(k, v); }
    public void putString(String k, String v) { m.put(k, v); }
}
