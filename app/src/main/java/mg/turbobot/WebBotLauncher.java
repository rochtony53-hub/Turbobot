package mg.turbobot;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import org.json.JSONObject;

/**
 * v1.10.54 — Accueil (ancien flux) : PR.SOCIAL / TurboAbonnés sans l'application du site. Le gros bouton lance le navigateur intégré n° 1
 * (le même moteur que l'écran « Navigateurs intégrés », en arrière-plan) avec les réglages de l'Accueil (vitesse, limites, écarts, pauses).
 * Ce lanceur ne touche pas à la licence (lecture seule) ni au service d'accessibilité.
 */
final class WebBotLauncher {
    private WebBotLauncher() { }

    /** Réglages du moteur (clés de TurboPR PC) à partir des réglages de l'Accueil. */
    static JSONObject settings(Prefs p, WebBotStore st) {
        JSONObject o = new JSONObject();
        try {
            o.put("site", p.isPr() ? "pr" : "turbo");
            o.put("speed", p.speed());
            o.put("netIg", true);
            o.put("kindFollow", p.kindFollow());
            o.put("kindLike", p.kindLike());
            o.put("minGap", p.minGapS());
            o.put("maxGap", p.maxGapS());
            o.put("pauseEvery", p.pauseEvery());
            o.put("pauseMin", p.pauseMinS());
            o.put("pauseMax", p.pauseMaxS());
            o.put("maxPerHour", p.maxPerHour());
            o.put("maxPerDay", p.maxPerDay());
            o.put("testMode", p.testMode());
            o.put("memGuard", st.memGuard());
            o.put("liteOn", st.liteOn(1));
            o.put("notif", false);
            o.put("cursor", false);
            o.put("preview", false);
        } catch (Throwable ignored) { }
        return o;
    }

    /** Message d'erreur (français) si l'Accueil ne peut pas démarrer le navigateur intégré, sinon null. */
    static String problem(Prefs p) {
        if (Build.VERSION.SDK_INT < 24) return "Android trop ancien";
        if (!p.netIg()) return "Le navigateur intégré ne gère qu'Instagram : cochez Instagram dans les réglages (ou désactivez « Navigateur intégré » pour TikTok / X / Facebook).";
        if (!p.kindFollow() && !p.kindLike()) return "Cochez « Abonnement » ou « J'aime » dans les réglages.";
        return null;
    }

    static void start(Context c, Prefs p, WebBotStore st, LicenseManager lic) {
        Intent i = new Intent(c, WebBot1.class).setAction(WebBotService.ACTION_START)
                .putExtra("settings", settings(p, st).toString()).putExtra("click", st.clickMode(1)).putExtra("display", st.display(1))
                .putExtra("keepOn", st.keepOn(1)).putExtra("licUntil", lic.expiresAt());
        if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i); else c.startService(i);
    }

    static void update(Context c, Prefs p, WebBotStore st) {
        try { c.startService(new Intent(c, WebBot1.class).setAction(WebBotService.ACTION_UPDATE).putExtra("settings", settings(p, st).toString())); } catch (Throwable ignored) { }
    }

    static void stop(Context c) {
        try { c.startService(new Intent(c, WebBot1.class).setAction(WebBotService.ACTION_STOP)); } catch (Throwable ignored) { }
    }
}
