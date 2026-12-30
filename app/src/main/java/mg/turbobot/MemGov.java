package mg.turbobot;

/**
 * v1.10.54 — « Gouverneur de mémoire » d'UN navigateur intégré (logique pure, sans Android : testée dans tests/).
 * Idée : quand le téléphone manque de RAM, Android tue des processus au hasard (souvent un navigateur, ou Facebook / l'appel qu'on utilise).
 * Ici les navigateurs de rang élevé (4, puis 3, puis 2) se mettent EUX-MÊMES en attente (pages vidées, robot en pause) avant que le système ne les tue,
 * puis reprennent tout seul quand la mémoire revient. Le navigateur 1 n'attend jamais.
 */
final class MemGov {
    static final int NONE = 0, YIELD = 1, RELEASE = 2;
    /** Mémoire qu'un navigateur libère en attendant (approx. 350 Mo) + marge. */
    static final int COST_MB = 450;
    static final long BAD_SAMPLES = 2;                 // 2 mesures de suite (3 s chacune) sous le seuil avant de se mettre en attente
    static final long MIN_HOLD_MS = 45000L;            // attente minimale (évite le va-et-vient)
    static final long CALM_MS = 12000L;                // mémoire OK depuis 12 s (+ 8 s par rang) avant de reprendre
    static final long OVERRIDE_MS = 120000L;           // après un « Reprendre » manuel on ne remet pas en attente pendant 2 min

    boolean held;
    private int bad;
    private long heldAt, calmAt, suppressUntil;

    /** Seuil (Mo libres) en dessous duquel le navigateur idx se met en attente. -1 = jamais (navigateur 1). */
    static int yieldBelowMb(int idx) { return idx <= 1 ? -1 : idx == 2 ? 400 : idx == 3 ? 550 : 700; }
    /** Seuil au-dessus duquel il peut reprendre : assez haut pour ne pas retomber aussitôt sous le seuil d'attente. */
    static int releaseAboveMb(int idx) { return idx <= 1 ? -1 : yieldBelowMb(idx) + COST_MB; }

    /** Niveau « trim » récent (0 = aucun) : les rangs 3 et 4 réagissent aux alertes d'Android avant même que la mémoire libre ne baisse. */
    static boolean trimPressure(int idx, int trimLevel) { return (idx >= 3 && trimLevel >= 15) || (idx >= 4 && trimLevel >= 10); }

    /**
     * Une mesure toutes les 3 s.
     * @param freeMb mémoire disponible du système (-1 = inconnue : on ne fait rien)
     * @param low indicateur « mémoire basse » du système
     * @param trimLevel dernier niveau onTrimMemory reçu il y a moins de 20 s (0 sinon)
     */
    int step(int idx, long freeMb, boolean low, int trimLevel, long now) {
        if (idx <= 1 || freeMb < 0) return NONE;
        boolean pressure = freeMb < yieldBelowMb(idx) || (low && idx >= 3) || trimPressure(idx, trimLevel);
        if (!held) {
            if (now < suppressUntil) { bad = 0; return NONE; }
            bad = pressure ? bad + 1 : 0;
            if (bad >= BAD_SAMPLES) { held = true; heldAt = now; calmAt = 0; bad = 0; return YIELD; }
            return NONE;
        }
        boolean calm = freeMb >= releaseAboveMb(idx) && !low && !trimPressure(idx, trimLevel);
        if (!calm) { calmAt = 0; return NONE; }
        if (calmAt == 0) calmAt = now;
        long rank = (idx - 2) * 8000L;                  // le rang 4 reprend après le rang 3, qui reprend après le rang 2 (évite de reprendre tous ensemble)
        if (now - calmAt >= CALM_MS + rank && now - heldAt >= MIN_HOLD_MS + rank) { held = false; bad = 0; return RELEASE; }
        return NONE;
    }

    /** L'utilisateur a touché « Reprendre » : on repart, et on ne remet pas en attente tout de suite. */
    void force(long now) { held = false; bad = 0; calmAt = 0; suppressUntil = now + OVERRIDE_MS; }

    /** Nouveau cerveau (moteur refait) : plus rien n'est en attente côté page. */
    void reset() { held = false; bad = 0; calmAt = 0; }
}
