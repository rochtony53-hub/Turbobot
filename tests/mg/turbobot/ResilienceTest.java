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
        // chien de garde (v1.10.53 : réveil à 45 s, refonte à 150 s)
        eq(Resilience.watchdogAction(2000, false), Resilience.NONE, "robot vivant");
        eq(Resilience.watchdogAction(44999, false), Resilience.NONE, "juste avant 45 s");
        eq(Resilience.watchdogAction(45000, false), Resilience.NUDGE, "45 s : réveil");
        eq(Resilience.watchdogAction(100000, true), Resilience.NONE, "réveil déjà fait");
        eq(Resilience.watchdogAction(149999, true), Resilience.NONE, "avant 150 s");
        eq(Resilience.watchdogAction(150000, true), Resilience.RESET, "150 s : refaire");
        eq(Resilience.watchdogAction(150000, false), Resilience.RESET, "150 s sans réveil préalable");
        eq(Resilience.watchdogAction(3600000, true), Resilience.RESET, "très long silence");
        eq(Resilience.watchdogAction(-5000, false), Resilience.NONE, "attente programmée après un plantage (silence négatif)");
        // plantages du moteur (mémoire) : attente croissante, jamais d'abandon tant que ça reste « rare »
        eq(Resilience.engineRetryDelayMs(1), 1000L, "1er plantage : 1 s");
        eq(Resilience.engineRetryDelayMs(2), 3000L, "2e : 3 s");
        eq(Resilience.engineRetryDelayMs(3), 8000L, "3e : 8 s");
        eq(Resilience.engineRetryDelayMs(4), 20000L, "4e : 20 s");
        eq(Resilience.engineRetryDelayMs(5), 45000L, "5e : 45 s");
        eq(Resilience.engineRetryDelayMs(6), 60000L, "6e : 60 s");
        eq(Resilience.engineRetryDelayMs(14), 60000L, "14e : 60 s");
        eq(Resilience.engineRetryDelayMs(15), -1L, "15e d'affilée : abandon");
        // nombre de navigateurs conseillé selon la RAM (v1.10.54)
        eq(Resilience.recommendedBrowsers(2000, false), 1, "2 Go : 1");
        eq(Resilience.recommendedBrowsers(3700, false), 2, "3,9 Go : 2");
        eq(Resilience.recommendedBrowsers(3700, true), 3, "3,9 Go en mode économie : 3");
        eq(Resilience.recommendedBrowsers(5800, false), 3, "6 Go : 3");
        eq(Resilience.recommendedBrowsers(7600, false), 4, "8 Go : 4");
        eq(Resilience.recommendedBrowsers(11800, true), 4, "12 Go : 4");
        eq(Resilience.recommendedBrowsers(1500, true), 1, "1,5 Go : 1 même en économie");
        eq(Resilience.RESET_DECAY_MS, 600000L, "10 min de stabilité remettent le compteur à zéro");
        System.out.println("Resilience : " + n + " verifications, " + f + " echec(s)");
        System.exit(f == 0 ? 0 : 1);
    }
}
