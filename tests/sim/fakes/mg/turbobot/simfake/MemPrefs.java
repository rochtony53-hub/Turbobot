package mg.turbobot.simfake;
import android.content.SharedPreferences;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
/** SharedPreferences en memoire. */
public class MemPrefs implements SharedPreferences {
    final Map<String, Object> m = new HashMap<String, Object>();
    public Map<String, ?> getAll() { return new HashMap<String, Object>(m); }
    public String getString(String k, String d) { Object o = m.get(k); return o instanceof String ? (String) o : d; }
    public Set<String> getStringSet(String k, Set<String> d) { Object o = m.get(k); return o instanceof Set ? (Set<String>) o : d; }
    public int getInt(String k, int d) { Object o = m.get(k); return o instanceof Integer ? (Integer) o : d; }
    public long getLong(String k, long d) { Object o = m.get(k); return o instanceof Long ? (Long) o : d; }
    public float getFloat(String k, float d) { Object o = m.get(k); return o instanceof Float ? (Float) o : d; }
    public boolean getBoolean(String k, boolean d) { Object o = m.get(k); return o instanceof Boolean ? (Boolean) o : d; }
    public boolean contains(String k) { return m.containsKey(k); }
    public Editor edit() { return new Ed(); }
    public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) { }
    public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) { }
    class Ed implements Editor {
        public Editor putString(String k, String v) { m.put(k, v); return this; }
        public Editor putStringSet(String k, Set<String> v) { m.put(k, new HashSet<String>(v)); return this; }
        public Editor putInt(String k, int v) { m.put(k, v); return this; }
        public Editor putLong(String k, long v) { m.put(k, v); return this; }
        public Editor putFloat(String k, float v) { m.put(k, v); return this; }
        public Editor putBoolean(String k, boolean v) { m.put(k, v); return this; }
        public Editor remove(String k) { m.remove(k); return this; }
        public Editor clear() { m.clear(); return this; }
        public boolean commit() { return true; }
        public void apply() { }
    }
}
