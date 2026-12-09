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
    static final int DEF_MIN_GAP_S = 3;
    static final int DEF_MAX_GAP_S = 6;
    static final int DEF_PAUSE_EVERY = 40;
    static final int DEF_PAUSE_MIN_S = 60;
    static final int DEF_PAUSE_MAX_S = 120;

    private final SharedPreferences sp;

    Prefs(Context c) { sp = c.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE); }

    private static int clamp(int v, int lo, int hi) { return Math.max(lo, Math.min(hi, v)); }

    int maxPerDay() { return clamp(sp.getInt("max_day", DEF_MAX_PER_DAY), 0, 100000); }
    int minGapS() { return clamp(sp.getInt("min_gap", DEF_MIN_GAP_S), 1, 3600); }
    int maxGapS() { return Math.max(minGapS(), clamp(sp.getInt("max_gap", DEF_MAX_GAP_S), 1, 7200)); }
    int pauseEvery() { return clamp(sp.getInt("pause_every", DEF_PAUSE_EVERY), 0, 10000); }
    int pauseMinS() { return clamp(sp.getInt("pause_min", DEF_PAUSE_MIN_S), 1, 3600); }
    int pauseMaxS() { return Math.max(pauseMinS(), clamp(sp.getInt("pause_max", DEF_PAUSE_MAX_S), 1, 7200)); }
    // ---- Site : TurboAbonnes ou PR.SOCIAL (chacun garde son propre navigateur / appli) ----
    static final String SITE_TURBO = "turbo";
    static final String SITE_PR = "pr";
    static final int DEF_SPEED = 2;

    String site() { return SITE_PR.equals(sp.getString("site", SITE_TURBO)) ? SITE_PR : SITE_TURBO; }
    boolean isPr() { return SITE_PR.equals(site()); }
    void setSite(String s) { sp.edit().putString("site", SITE_PR.equals(s) ? SITE_PR : SITE_TURBO).apply(); }
    String siteName() { return isPr() ? "PR.SOCIAL" : "TurboAbonnes"; }

    private String browserKey() { return isPr() ? "browser_pr" : "browser"; }
    String browserPkg() { return sp.getString(browserKey(), ""); }
    boolean browserManual() { return sp.getBoolean(browserKey() + "_manual", false); }
    void setBrowserManual(boolean v) { sp.edit().putBoolean(browserKey() + "_manual", v).apply(); }
    void setBrowserPkg(String p) { sp.edit().putString(browserKey(), p == null ? "" : p).apply(); }

    // ---- Vitesse du robot (1 Prudent .. 5 Ultra Pro) ----
    int speed() { return clamp(sp.getInt("speed", DEF_SPEED), 1, 5); }
    void setSpeed(int v) { sp.edit().putInt("speed", clamp(v, 1, 5)).apply(); }
    static float speedFactor(int level) {
        switch (clamp(level, 1, 5)) {
            case 1: return 0.65f;
            case 2: return 1.0f;
            case 3: return 1.5f;
            case 4: return 2.2f;
            default: return 3.0f;
        }
    }
    static String speedName(int level) {
        switch (clamp(level, 1, 5)) {
            case 1: return "Prudent";
            case 2: return "Normal";
            case 3: return "Rapide";
            case 4: return "Turbo";
            default: return "Ultra Pro";
        }
    }

    // ---- Panneau flottant (mouvement du robot) ----
    boolean hud() { return sp.getBoolean("hud", true); }
    void setHud(boolean v) { sp.edit().putBoolean("hud", v).apply(); }
    boolean cursor() { return sp.getBoolean("cursor", true); }
    void setCursor(boolean v) { sp.edit().putBoolean("cursor", v).apply(); }
    int dockX() { return sp.getInt("dock_x", -1); }
    int dockY() { return sp.getInt("dock_y", -1); }
    void setDock(int x, int y) { sp.edit().putInt("dock_x", x).putInt("dock_y", y).apply(); }
    void resetDock() { sp.edit().remove("dock_x").remove("dock_y").apply(); }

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
