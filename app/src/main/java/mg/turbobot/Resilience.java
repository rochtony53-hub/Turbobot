package mg.turbobot;

/** v1.10.52 — décisions de robustesse d'un navigateur intégré (sans dépendance Android, donc testables). */
final class Resilience {
    private Resilience() { }

    static final int NO = 0, YES = 1, TOO_OFTEN = 2;
    static final long WINDOW_MS = 3600000L;
    static final int MAX_RESTORES = 6;
    static final long NUDGE_AFTER_MS = 45000L, RESET_AFTER_MS = 150000L;
    static final long RESET_DECAY_MS = 600000L;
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

    /**
     * Le moteur WebView plante (souvent faute de mémoire) : attente avant de relancer le cerveau, en ms ; -1 = abandon.
     * 1re fois tout de suite (1 s), puis 3, 8, 20, 45, 60 s ; au-delà de 14 plantages d'affilée (sans 10 min de stabilité) on abandonne.
     */
    static long engineRetryDelayMs(int restarts) {
        if (restarts <= 1) return 1000L;
        if (restarts > 14) return -1L;
        long[] d = {0L, 1000L, 3000L, 8000L, 20000L, 45000L};
        return restarts < d.length ? d[restarts] : 60000L;
    }

    /** Chien de garde : silence du cerveau (ms) → rien / réveiller les WebView (une fois) / les refaire. */
    static int watchdogAction(long quietMs, boolean alreadyNudged) {
        if (quietMs < NUDGE_AFTER_MS) return NONE;
        if (quietMs < RESET_AFTER_MS) return alreadyNudged ? NONE : NUDGE;
        return RESET;
    }

    /** v1.10.54 — Nombre de navigateurs intégrés raisonnable selon la RAM TOTALE du téléphone (Mo) : chacun coûte 250 à 400 Mo, Android et les autres applis gardent ~1,5 Go. */
    static int recommendedBrowsers(long totalMb, boolean economy) {
        int n = totalMb <= 2600 ? 1 : totalMb <= 4600 ? 2 : totalMb <= 6600 ? 3 : 4;
        if (economy && totalMb > 2600 && totalMb <= 4600) n = 3;
        return Math.min(4, n);
    }
}
