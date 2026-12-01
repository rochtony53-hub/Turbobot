package mg.turbobot;

import android.content.Context;
import android.content.SharedPreferences;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Reglages et compteurs persistants (valeurs lues toujours bornees). */
final class Prefs {
    private static final String FILE = "turbobot";
    static final int DEF_MAX_PER_DAY = 100;
    static final int DEF_MIN_GAP_S = 8;
    static final int DEF_MAX_GAP_S = 20;
    static final int DEF_PAUSE_EVERY = 25;
    static final int DEF_PAUSE_MIN_S = 90;
    static final int DEF_PAUSE_MAX_S = 180;

    private final SharedPreferences sp;

    Prefs(Context c) { sp = c.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE); }

    private static int clamp(int v, int lo, int hi) { return Math.max(lo, Math.min(hi, v)); }

    int maxPerDay() { return clamp(sp.getInt("max_day", DEF_MAX_PER_DAY), 0, 100000); }
    int minGapS() { return clamp(sp.getInt("min_gap", DEF_MIN_GAP_S), 1, 3600); }
    int maxGapS() { return Math.max(minGapS(), clamp(sp.getInt("max_gap", DEF_MAX_GAP_S), 1, 7200)); }
    int pauseEvery() { return clamp(sp.getInt("pause_every", DEF_PAUSE_EVERY), 0, 10000); }
    int pauseMinS() { return clamp(sp.getInt("pause_min", DEF_PAUSE_MIN_S), 1, 3600); }
    int pauseMaxS() { return Math.max(pauseMinS(), clamp(sp.getInt("pause_max", DEF_PAUSE_MAX_S), 1, 7200)); }
    String browserPkg() { return sp.getString("browser", ""); }
    void setBrowserPkg(String p) { sp.edit().putString("browser", p == null ? "" : p).apply(); }

    void save(int maxDay, int minGap, int maxGap, int pauseEvery, int pauseMin, int pauseMax) {
        sp.edit().putInt("max_day", maxDay).putInt("min_gap", minGap).putInt("max_gap", maxGap)
                .putInt("pause_every", pauseEvery).putInt("pause_min", pauseMin).putInt("pause_max", pauseMax).apply();
    }

    void resetDefaults() {
        save(DEF_MAX_PER_DAY, DEF_MIN_GAP_S, DEF_MAX_GAP_S, DEF_PAUSE_EVERY, DEF_PAUSE_MIN_S, DEF_PAUSE_MAX_S);
    }

    // ---- Compteurs ----
    private static String today() { return new SimpleDateFormat("yyyyMMdd", Locale.US).format(new Date()); }
    int doneToday() { return today().equals(sp.getString("day", "")) ? sp.getInt("day_count", 0) : 0; }
    long total() { return sp.getLong("total", 0L); }
    void addDone() {
        sp.edit().putString("day", today()).putInt("day_count", doneToday() + 1).putLong("total", total() + 1).apply();
    }
}
