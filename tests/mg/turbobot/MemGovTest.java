package mg.turbobot;

public class MemGovTest {
    static int f = 0, n = 0;
    static void eq(Object a, Object b, String m) { n++; if (a == null ? b != null : !a.equals(b)) { f++; System.out.println("ECHEC " + m + " : obtenu=" + a + " attendu=" + b); } }

    public static void main(String[] x) {
        long t = 100000L;
        MemGov g = new MemGov();
        // navigateur 1 : jamais en attente
        for (int i = 0; i < 50; i++) eq(g.step(1, 50, true, 15, t += 3000), MemGov.NONE, "navigateur 1 ne cède jamais");
        eq(MemGov.yieldBelowMb(1), -1, "seuil rang 1");
        eq(MemGov.yieldBelowMb(2) < MemGov.yieldBelowMb(3) && MemGov.yieldBelowMb(3) < MemGov.yieldBelowMb(4), true, "rang élevé = cède d'abord");
        eq(MemGov.releaseAboveMb(4), 700 + MemGov.COST_MB, "seuil de reprise rang 4");

        // mémoire inconnue : rien
        g = new MemGov();
        eq(g.step(4, -1, false, 0, t += 3000), MemGov.NONE, "mémoire inconnue");

        // une seule mauvaise mesure ne suffit pas
        g = new MemGov();
        eq(g.step(4, 300, false, 0, t += 3000), MemGov.NONE, "1re mesure basse");
        eq(g.step(4, 900, false, 0, t += 3000), MemGov.NONE, "mesure normale : compteur remis à zéro");
        eq(g.step(4, 300, false, 0, t += 3000), MemGov.NONE, "1re mesure basse (bis)");
        eq(g.step(4, 300, false, 0, t += 3000), MemGov.YIELD, "2 mesures basses de suite : attente");
        eq(g.held, true, "état en attente");
        eq(g.step(4, 300, false, 0, t += 3000), MemGov.NONE, "déjà en attente : pas de 2e ordre");

        // reprise : mémoire haute, calme assez long, attente minimale
        long h0 = t;
        eq(g.step(4, 900, false, 0, t += 3000), MemGov.NONE, "900 Mo < seuil de reprise (1150)");
        eq(g.step(4, 1300, false, 0, t += 3000), MemGov.NONE, "calme depuis 0 s");
        eq(g.step(4, 1300, false, 0, t += 3000), MemGov.NONE, "calme depuis 3 s");
        eq(g.step(4, 1300, true, 0, t += 3000), MemGov.NONE, "indicateur « basse » : on repart de zéro");
        long c0 = t;
        int rel = MemGov.NONE;
        while (rel == MemGov.NONE && t - c0 < 120000) { t += 3000; rel = g.step(4, 1300, false, 0, t); }
        eq(rel, MemGov.RELEASE, "reprise après un calme suffisant");
        eq(t - h0 >= MemGov.MIN_HOLD_MS, true, "attente minimale respectée");
        eq(g.held, false, "plus en attente");

        // rang 3 : le rang 4 reprend plus tard (décalage)
        MemGov g3 = new MemGov(), g4 = new MemGov();
        long u = 500000L;
        g3.step(3, 100, false, 0, u); g4.step(4, 100, false, 0, u);
        eq(g3.step(3, 100, false, 0, u += 3000), MemGov.YIELD, "rang 3 en attente");
        eq(g4.step(4, 100, false, 0, u), MemGov.YIELD, "rang 4 en attente");
        long cs = u; long r3 = -1, r4 = -1;
        while (u - cs < 200000 && (r3 < 0 || r4 < 0)) { u += 3000; if (r3 < 0 && g3.step(3, 2000, false, 0, u) == MemGov.RELEASE) r3 = u; if (r4 < 0 && g4.step(4, 2000, false, 0, u) == MemGov.RELEASE) r4 = u; }
        eq(r3 > 0 && r4 > 0 && r4 > r3, true, "le rang 3 reprend avant le rang 4");

        // alertes d'Android
        g = new MemGov();
        g.step(3, 5000, false, 15, t += 3000);
        eq(g.step(3, 5000, false, 15, t += 3000), MemGov.YIELD, "rang 3 : trim critique prolongé");
        g = new MemGov();
        g.step(2, 5000, false, 15, t += 3000);
        eq(g.step(2, 5000, false, 15, t += 3000), MemGov.NONE, "rang 2 : ignore le trim");
        g = new MemGov();
        g.step(4, 5000, false, 10, t += 3000);
        eq(g.step(4, 5000, false, 10, t += 3000), MemGov.YIELD, "rang 4 : trim 10");
        g = new MemGov();
        g.step(3, 5000, false, 10, t += 3000);
        eq(g.step(3, 5000, false, 10, t += 3000), MemGov.NONE, "rang 3 : trim 10 ignoré");
        g = new MemGov();
        g.step(3, 5000, true, 0, t += 3000);
        eq(g.step(3, 5000, true, 0, t += 3000), MemGov.YIELD, "rang 3 : mémoire basse du système");
        g = new MemGov();
        g.step(2, 5000, true, 0, t += 3000);
        eq(g.step(2, 5000, true, 0, t += 3000), MemGov.NONE, "rang 2 : le drapeau « basse » seul ne suffit pas");
        g = new MemGov();
        g.step(2, 350, true, 0, t += 3000);
        eq(g.step(2, 350, true, 0, t += 3000), MemGov.YIELD, "rang 2 : sous 400 Mo");

        // reprise manuelle
        g = new MemGov();
        g.step(4, 100, false, 0, t += 3000); g.step(4, 100, false, 0, t += 3000);
        eq(g.held, true, "en attente avant le forçage");
        g.force(t);
        eq(g.held, false, "forcé : plus en attente");
        for (int i = 0; i < 10; i++) eq(g.step(4, 100, false, 0, t += 3000), MemGov.NONE, "pas de nouvelle attente pendant 2 min");
        long w = t; int y = MemGov.NONE;
        while (y == MemGov.NONE && t - w < 300000) { t += 3000; y = g.step(4, 100, false, 0, t); }
        eq(y, MemGov.YIELD, "après 2 min la protection revient");

        // reset (moteur refait)
        g.reset();
        eq(g.held, false, "reset");

        System.out.println("MemGov : " + (n - f) + "/" + n + " ok");
        if (f > 0) { System.out.println(f + " échec(s)"); System.exit(1); }
    }
}
