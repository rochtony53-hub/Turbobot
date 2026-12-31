package mg.turbobot;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

/**
 * v1.10.47 — Réglages des navigateurs intégrés (1 à 4). Vit dans le processus principal ; les valeurs sont envoyées au service du navigateur (autre processus) dans l'Intent.
 * Les clés des réglages sont celles de TurboPR PC (core/prefs.js) : site, speed, kindFollow, kindLike, netIg, minGap, maxGap, pauseEvery, pauseMin, pauseMax, maxPerHour, maxPerDay, testMode.
 */
final class WebBotStore {
    static final int MAX = 4;
    private final SharedPreferences sp;

    WebBotStore(Context c) { sp = c.getApplicationContext().getSharedPreferences("webbots", Context.MODE_PRIVATE); }

    int count() { return Math.max(1, Math.min(MAX, sp.getInt("count", 2))); }
    void setCount(int n) { sp.edit().putInt("count", Math.max(1, Math.min(MAX, n))).apply(); }

    /** Réglages complets du navigateur idx (1..4), valeurs par défaut comprises. */
    JSONObject settings(int idx) {
        JSONObject o = new JSONObject();
        try {
            JSONObject saved = new JSONObject(sp.getString("cfg" + idx, "{}"));
            o.put("site", "turbo".equals(saved.optString("site", "pr")) ? "turbo" : "pr");
            int sp6 = clamp(saved.optInt("speed", 6), 1, 6);
            if (sp6 == 5 && !saved.optBoolean("sp6", false)) sp6 = 6;     // v1.10.57 : « Ultra Pro » (5) était le maximum, le nouveau maximum « Éclair ×3 » (6) devient le défaut
            o.put("speed", sp6);
            o.put("sp6", true);
            o.put("netIg", true);
            o.put("kindFollow", saved.optBoolean("kindFollow", true));
            o.put("kindLike", saved.optBoolean("kindLike", true));
            int minGap = clamp(saved.optInt("minGap", 0), 0, 3600);
            o.put("minGap", minGap);
            o.put("maxGap", Math.max(minGap, clamp(saved.optInt("maxGap", 2), 0, 7200)));
            o.put("pauseEvery", clamp(saved.optInt("pauseEvery", 40), 0, 10000));
            int pMin = clamp(saved.optInt("pauseMin", 60), 1, 3600);
            o.put("pauseMin", pMin);
            o.put("pauseMax", Math.max(pMin, clamp(saved.optInt("pauseMax", 120), 1, 7200)));
            o.put("maxPerHour", clamp(saved.optInt("maxPerHour", 0), 0, 10000));
            o.put("maxPerDay", clamp(saved.optInt("maxPerDay", 0), 0, 100000));
            o.put("testMode", saved.optBoolean("testMode", false));
            o.put("dataSaver", saved.optBoolean("dataSaver", true));   // v1.10.57 : pas d'images Instagram ni de vidéos (forfait mobile)
            o.put("memGuard", memGuard());                      // v1.10.54 : mise en attente automatique quand la mémoire manque
            o.put("liteOn", liteOn(idx));                       // v1.10.53 : mode économie résolu (envoyé au service, ignoré par le moteur)
            o.put("notif", false);
            o.put("cursor", false);
            o.put("preview", false);
        } catch (Throwable ignored) { }
        return o;
    }

    /** Site de CE navigateur (comme TurboPR PC : chaque navigateur a son choix PR.SOCIAL / TurboAbonnés). */
    void setSite(int idx, String site) {
        try { JSONObject o = settings(idx); o.put("site", "turbo".equals(site) ? "turbo" : "pr"); save(idx, o); } catch (Throwable ignored) { }
    }

    void save(int idx, JSONObject o) { sp.edit().putString("cfg" + idx, o.toString()).apply(); }

    // options propres à l'appareil (pas des réglages du robot)
    String clickMode(int idx) { String m = sp.getString("click" + idx, "auto"); return "touch".equals(m) || "js".equals(m) ? m : "auto"; }
    void setClickMode(int idx, String m) { sp.edit().putString("click" + idx, m).apply(); }
    /** Affichage en arrière-plan : ghost (fenêtre fantôme pleine taille, défaut) / pixel (1 px) / preview (miniature visible). */
    String display(int idx) { String m = sp.getString("display" + idx, "ghost"); return "pixel".equals(m) || "preview".equals(m) ? m : "ghost"; }
    void setDisplay(int idx, String m) { sp.edit().putString("display" + idx, m).apply(); }
    boolean keepOn(int idx) { return sp.getBoolean("keepon" + idx, false); }
    void setKeepOn(int idx, boolean on) { sp.edit().putBoolean("keepon" + idx, on).apply(); }

    /** Mode économie (v1.10.53) : auto (défaut : actif dès 3 navigateurs), on, off. Pas d'images dans Instagram + Instagram vidé entre deux tâches. */
    String lite(int idx) { String m = sp.getString("lite" + idx, "auto"); return "on".equals(m) || "off".equals(m) ? m : "auto"; }
    void setLite(int idx, String m) { sp.edit().putString("lite" + idx, m).apply(); }
    boolean liteOn(int idx) { String m = lite(idx); return "on".equals(m) || ("auto".equals(m) && count() >= 3); }

    /** Mise en attente automatique des navigateurs 2 à 4 quand le téléphone manque de mémoire (v1.10.54, activée par défaut). */
    boolean memGuard() { return sp.getBoolean("memguard", true); }
    void setMemGuard(boolean on) { sp.edit().putBoolean("memguard", on).apply(); }

    private static int clamp(int v, int lo, int hi) { return Math.max(lo, Math.min(hi, v)); }
}
