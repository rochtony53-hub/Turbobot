package mg.turbobot;

/** v1.10.52 — décisions de robustesse d'un navigateur intégré (sans dépendance Android, donc testables). */
final class Resilience {
    private Resilience() { }

    static final int NO = 0, YES = 1, TOO_OFTEN = 2;
    static final long WINDOW_MS = 3600000L;
    static final int MAX_RESTORES = 6;
    static final long NUDGE_AFTER_MS = 90000L, RESET_AFTER_MS = 240000L;
    static final int NONE = 0, NUDGE = 1, RESET = 2;

    /** Android a tué le processus puis relancé le service : reprendre le robot ? (want = il tournait et l'utilisateur ne l'avait pas arrêté ; licUntil 0 = sans limite). */
    static int restoreVerdict(boolean want, long licUntil, long now, int restoresInWindow) {
        if (!want) return NO;
        if (licUntil > 0 && now > licUntil) return NO;
        return restoresInWindow + 1 > MAX_RESTORES ? TOO_OFTEN : YES;
    }

    /** Fenêtre glissante d'une heure pour compter les reprises : renvoie le début de fenêtre à enregistrer. */
    static long windowStart(long t0, long now) { return now - t0 > WINDOW_MS ? now : t0; }
    static int windowCount(long t0, long now, int n) { return now - t0 > WINDOW_MS ? 0 : n; }

    /** Chien de garde : silence du cerveau (ms) → rien / réveiller les WebView (une fois) / les refaire. */
    static int watchdogAction(long quietMs, boolean alreadyNudged) {
        if (quietMs < NUDGE_AFTER_MS) return NONE;
        if (quietMs < RESET_AFTER_MS) return alreadyNudged ? NONE : NUDGE;
        return RESET;
    }
}
