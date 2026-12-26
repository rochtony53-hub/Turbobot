package mg.turbobot;

import android.os.Handler;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.ArrayList;
import java.util.List;
import mg.turbobot.simfake.Sim;

/**
 * v1.10.42 : ABONNEMENT Instagram : le VRAI stepInstagram du service sur des ecrans simules :
 * feuille « Connaissez-vous X ? » (Suivre quand meme / Annuler), « Profil restreint (20 ans) », profil normal.
 */
public class IgFollowSim {
    static int fails = 0, total = 0;
    static void ck(String name, boolean ok) { total++; if (!ok) { fails++; System.out.println("ECHEC : " + name); } }

    static boolean followed, sheet;
    static int followTaps, anywayTaps, cancelTaps, otherTaps;
    static String mode;
    static final int[] FOLLOW = {400, 500, 700, 600}, ANYWAY = {200, 1700, 880, 1820}, CANCEL = {200, 1850, 880, 1970};

    static Object screen() throws Exception {
        List<Object> l = new ArrayList<Object>();
        l.add(txt("Instagram", 400, 110, 700, 190));
        if (mode.equals("restricted")) {
            l.add(txt("Profil restreint", 200, 400, 880, 480));
            l.add(txt("Vous devez avoir au moins 20 ans pour voir ce profil", 100, 500, 980, 640));
            return FlowSim.newScreen(l.toArray());
        }
        l.add(txt("pes_al_sat.27", 150, 250, 600, 320));
        l.add(btn(followed ? "Suivi(e)" : "Suivre", FOLLOW));
        l.add(btn("Contacter", new int[]{720, 500, 1000, 600}));
        l.add(txt("817 publications", 100, 700, 500, 760));
        if (sheet) {
            l.add(txt("Connaissez-vous pes_al_sat.27 ?", 100, 1500, 980, 1600));
            l.add(btn("Suivre quand même", ANYWAY));
            l.add(btn("Annuler", CANCEL));
        }
        return FlowSim.newScreen(l.toArray());
    }
    static Object txt(String t, int l, int tp, int r, int b) throws Exception { return FlowSim.it(t, l, tp, r, b); }
    static Object btn(String t, int[] r) throws Exception {
        AccessibilityNodeInfo n = FlowSim.node(t, r[0], r[1], r[2], r[3], true, false);
        return FlowSim.it(t, r[0], r[1], r[2], r[3], n, null);
    }
    static boolean in(float x, float y, int[] r) { return x >= r[0] && x <= r[2] && y >= r[1] && y <= r[3]; }

    static void setup(String m) throws Exception {
        mode = m; followed = false; sheet = false; followTaps = 0; anywayTaps = 0; cancelTaps = 0; otherTaps = 0;
        FlowSim.fresh();
        FlowSim.set("handler", new Handler());
        FlowSim.set("speedF", 1f);
        FlowSim.set("pr", true);
        FlowSim.set("prMode", true);
        FlowSim.set("running", true);
        FlowSim.set("curKind", 1);
        FlowSim.set("curNet", "ig");
        ((Prefs) FlowSim.get("prefs")).setCursor(false);
        Sim.hook = new Sim.Hook() {
            public void onTap(float x, float y) {
                if (sheet && in(x, y, ANYWAY)) { anywayTaps++; followed = true; sheet = false; return; }
                if (sheet && in(x, y, CANCEL)) { cancelTaps++; sheet = false; return; }
                if (!sheet && in(x, y, FOLLOW) && !followed) { followTaps++; if (mode.equals("know")) sheet = true; else followed = true; return; }
                otherTaps++;
            }
            public void onGlobal(int a) { }
            public void onActivity(android.content.Intent i) { }
        };
    }

    static long run() throws Exception {
        FlowSim.set("igSince", SystemClock.now);
        FlowSim.set("igVisited", true);
        long t0 = SystemClock.now;
        for (int i = 0; i < 400; i++) {
            Handler.runDue();
            long d = (Long) FlowSim.call("stepInstagram", screen());
            SystemClock.now += Math.max(100, d);
            Handler.runDue();
            if (done() || aborted()) break;
            if (SystemClock.now - t0 > 40000) break;
        }
        return SystemClock.now - t0;
    }
    static boolean done() throws Exception { return Boolean.TRUE.equals(FlowSim.get("followDone")); }
    static boolean aborted() throws Exception { return Boolean.TRUE.equals(FlowSim.get("abortTask")); }

    public static void main(String[] args) throws Exception {
        FlowSim.SCR = Class.forName("mg.turbobot.TurboBotService$Screen");
        FlowSim.ITM = Class.forName("mg.turbobot.TurboBotService$Item");

        setup("plain");
        run();
        ck("[plain] profil normal : abonne, un seul appui sur Suivre (" + followTaps + ")", done() && !aborted() && followTaps == 1 && followed && otherTaps == 0);

        setup("know");
        long dt = run();
        if (System.getenv("DBG") != null) { System.out.println(Sim.actions); for (String l : FlowSim.logLines()) System.out.println("LOG " + l); }
        ck("[know] « Connaissez-vous X ? » : abonnement fait (suivre " + followTaps + ", quand meme " + anywayTaps + ", annule " + aborted() + ")", done() && !aborted() && followed);
        ck("[know] « Suivre quand même » appuye, JAMAIS « Annuler » (" + cancelTaps + ")", anywayTaps >= 1 && cancelTaps == 0);
        ck("[know] pas de 2e « Suivre » avant la confirmation (" + followTaps + ") et aucun appui ailleurs (" + otherTaps + ")", followTaps == 1 && otherTaps == 0);
        ck("[know] rapide (" + dt + " ms < 15 s)", dt < 15000);

        setup("restricted");
        dt = run();
        ck("[restricted] « Profil restreint » : tache laissee tout de suite (" + dt + " ms), aucun appui (" + (followTaps + anywayTaps + cancelTaps + otherTaps) + ")", aborted() && !done() && dt < 5000 && followTaps + anywayTaps + cancelTaps + otherTaps == 0);

        System.out.println("IgFollowSim : " + total + " verifications, " + fails + " echec(s)");
        System.exit(fails == 0 ? 0 : 1);
    }
}
