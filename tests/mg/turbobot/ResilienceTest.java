package mg.turbobot;

/** v1.10.52 — décisions de reprise après arrêt d'Android et chien de garde (JVM pur). */
public class ResilienceTest {
    static int f = 0, n = 0;
    static void eq(Object a, Object b, String m) { n++; if (a == null ? b != null : !a.equals(b)) { f++; System.out.println("ECHEC " + m + " : obtenu=" + a + " attendu=" + b); } }

    public static void main(String[] x) {
        long H = 3600000L, now = 10 * H;
        // reprise après arrêt d'Android
        eq(Resilience.restoreVerdict(true, 0, now, 0), Resilience.YES, "reprise simple");
        eq(Resilience.restoreVerdict(false, 0, now, 0), Resilience.NO, "arrêté par l'utilisateur : pas de reprise");
        eq(Resilience.restoreVerdict(true, now - 1, now, 0), Resilience.NO, "jeton expiré : pas de reprise");
        eq(Resilience.restoreVerdict(true, now + 1000, now, 0), Resilience.YES, "jeton encore valide");
        eq(Resilience.restoreVerdict(true, 0, now, 5), Resilience.YES, "6e reprise acceptée");
        eq(Resilience.restoreVerdict(true, 0, now, 6), Resilience.TOO_OFTEN, "7e reprise refusée");
        eq(Resilience.windowCount(now - 10 * 60000L, now, 4), 4, "dans l'heure : on garde le compte");
        eq(Resilience.windowCount(now - 2 * H, now, 4), 0, "fenêtre expirée : compte remis à zéro");
        eq(Resilience.windowStart(now - 10 * 60000L, now), now - 10 * 60000L, "début de fenêtre conservé");
        eq(Resilience.windowStart(now - 2 * H, now), now, "nouvelle fenêtre");
        eq(Resilience.windowStart(0L, now), now, "première reprise");
        // chien de garde
        eq(Resilience.watchdogAction(2000, false), Resilience.NONE, "robot vivant");
        eq(Resilience.watchdogAction(89999, false), Resilience.NONE, "juste avant 90 s");
        eq(Resilience.watchdogAction(90000, false), Resilience.NUDGE, "90 s : réveil");
        eq(Resilience.watchdogAction(120000, true), Resilience.NONE, "réveil déjà fait");
        eq(Resilience.watchdogAction(239999, true), Resilience.NONE, "avant 240 s");
        eq(Resilience.watchdogAction(240000, true), Resilience.RESET, "240 s : refaire");
        eq(Resilience.watchdogAction(240000, false), Resilience.RESET, "240 s sans réveil préalable");
        eq(Resilience.watchdogAction(3600000, true), Resilience.RESET, "très long silence");
        System.out.println("Resilience : " + n + " verifications, " + f + " echec(s)");
        System.exit(f == 0 ? 0 : 1);
    }
}
