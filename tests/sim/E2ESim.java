package mg.turbobot;

import android.os.Handler;
import android.os.SystemClock;
import java.util.List;
import java.util.function.BooleanSupplier;
import mg.turbobot.simfake.Sim;

/**
 * Simulation de bout en bout : le VRAI service (step() en boucle, comme onTick) pilote un faux telephone (Phone) :
 * fiche PR.SOCIAL / TurboAbonnes -> X ou Facebook -> capture d'ecran -> retour -> « Ajouter une capture » -> selecteur de photos
 * (classique, Android 14 en bas, OK invisible...) -> « Envoyer pour verification » -> « Tache suivante ».
 */
public class E2ESim {
    static int fails = 0, total = 0;
    static void ck(String name, boolean ok) { total++; if (!ok) { fails++; System.out.println("   ECHEC : " + name); } }

    static Phone ph;
    static final java.util.ArrayList<String> allLog = new java.util.ArrayList<String>();
    static List<String> prevSnap = new java.util.ArrayList<String>();
    static void grabLog() throws Exception {
        List<String> cur = FlowSim.logLines();
        int k = Math.min(prevSnap.size(), cur.size());
        for (; k > 0; k--) if (prevSnap.subList(prevSnap.size() - k, prevSnap.size()).equals(cur.subList(0, k))) break;
        for (int i = k; i < cur.size(); i++) allLog.add(cur.get(i));
        prevSnap = cur;
    }

    static int shift = 0;
    static void setup(String task, boolean turbo, int picker, boolean overlay) throws Exception {
        Sim.reset();
        SystemClock.now = 1000000L;
        FlowSim.svc = new TurboBotService();
        FlowSim.set("handler", new Handler());
        Prefs p = new Prefs(FlowSim.svc);
        FlowSim.set("prefs", p);
        p.setSite(turbo ? "turbo" : "pr");
        p.setTurboWeb(false);
        p.setBrowserPkg(turbo ? Phone.CHROME : Phone.PR);
        p.setBrowserManual(true);
        FlowSim.set("running", true);
        FlowSim.set("pr", !turbo);
        FlowSim.set("prMode", !turbo);
        FlowSim.set("speedF", 1f);
        FlowSim.set("curKind", task.equals("xcomment") ? 3 : task.equals("xlike") || task.equals("ttlike") ? 2 : 1);
        FlowSim.set("curNet", task.startsWith("x") ? "x" : task.equals("fbfollow") ? "fb" : "tt");
        FlowSim.clearLog(); allLog.clear(); prevSnap = new java.util.ArrayList<String>();
        ph = new Phone();
        ph.task = task; ph.turboSite = turbo; ph.pickerMode = picker; ph.shotOverlay = overlay; ph.barShift = shift;
        ph.fg = turbo ? Phone.CHROME : Phone.PR;
        Sim.hook = ph;
    }

    /** Boucle du robot (comme onTick) jusqu'a la condition ou le delai (temps virtuel). */
    static boolean run(long maxMs, BooleanSupplier stop) throws Exception {
        long end = SystemClock.now + maxMs;
        while (SystemClock.now < end) {
            if (stop.getAsBoolean()) return true;
            Sim.root = ph.root();
            long d;
            try { d = (Long) FlowSim.call("step"); }
            catch (RuntimeException ex) { ph.violations.add("exception du service : " + ex.getCause()); ex.printStackTrace(); d = 2000; }
            grabLog();
            SystemClock.now += Math.max(120L, d);
            Handler.runDue();
        }
        return stop.getAsBoolean();
    }

    static String[] PICKERS = {"classique (OK en haut)", "Android 14 (OK en bas, lisible)", "bas, OK sans texte", "bas, barre invisible (rien d'expose)"};

    static void scenario(String task, boolean turbo, int picker, boolean overlay) throws Exception {
        String name = task + (turbo ? " [TurboAbonnes/Chrome]" : " [PR.SOCIAL]") + " · sélecteur " + PICKERS[picker] + (overlay ? " · interface de capture au 1er plan" : "");
        int f0 = fails;
        setup(task, turbo, picker, overlay);
        boolean done = run(600000L, () -> ph.verified);
        ck("[" + name + "] tâche terminée jusqu'à « Tâche suivante »", done);
        ck("[" + name + "] une seule capture prise (" + ph.shots + ")", ph.shots == 1);
        ck("[" + name + "] la photo jointe est LA capture prise (" + (ph.attachedPhoto == null ? "aucune" : ph.attachedPhoto.name) + ")", ph.attachedPhoto != null && ph.attachedPhoto.screenshot && ph.attachedPhoto.srcScr.length() > 0 && ph.attachedPhoto == ph.gallery.get(0));
        if (ph.attachedPhoto != null) {
            String n = ph.attachedPhoto.note;
            switch (task) {
                case "xcomment": ck("[" + name + "] capture = MA réponse affichée, texte exact (" + n + ")", n.equals("ma réponse : " + Phone.COMMENT)); break;
                case "xlike": ck("[" + name + "] capture = publication aimée (" + n + ")", n.equals("aimé")); break;
                case "xfollow": ck("[" + name + "] capture = profil abonné (" + n + ")", n.equals("abonné")); break;
                case "fbfollow": ck("[" + name + "] capture = profil suivi (" + n + ")", n.equals("suivi")); break;
                default: break;
            }
        }
        if (task.equals("xcomment")) ck("[" + name + "] texte publié = commentaire exact", Phone.COMMENT.equals(ph.postedText));
        ck("[" + name + "] aucune violation : " + ph.violations, ph.violations.isEmpty());
        ck("[" + name + "] tâche comptée (aujourd'hui = " + FlowSim.prefsDone() + ")", FlowSim.prefsDone() == 1);
        System.out.println((fails > f0 ? "KO  " : "OK  ") + name);
        if (fails > f0 && System.getenv("VERBOSE") != null) {
            System.out.println("   --- événements du téléphone : " + ph.events);
            List<String> lg = allLog;
            int n = Integer.parseInt(System.getenv("VERBOSE"));
            int from = Math.max(0, lg.size() - n);
            for (int i = (System.getenv("HEAD") != null ? 0 : from); i < (System.getenv("HEAD") != null ? Math.min(lg.size(), n) : lg.size()); i++) System.out.println("   | " + lg.get(i));
        }
    }

    public static void main(String[] a) throws Exception {
        FlowSim.SCR = Class.forName("mg.turbobot.TurboBotService$Screen");
        FlowSim.ITM = Class.forName("mg.turbobot.TurboBotService$Item");
        String only = System.getenv("ONLY");
        String[] tasks = {"xcomment", "xlike", "xfollow"};
        for (String t : tasks) for (int pk = 0; pk < PICKERS.length; pk++) for (int ov = 0; ov < 2; ov++) {
            if (only != null && !(t + pk + ov).contains(only)) continue;
            scenario(t, false, pk, ov == 1);
        }
        for (int pk = 0; pk < PICKERS.length; pk++) for (int ov = 0; ov < 2; ov++) {
            if (only != null && !("fbfollow" + pk + ov).contains(only)) continue;
            scenario("fbfollow", true, pk, ov == 1);
        }
        // barre du bas decalee (navigation par gestes : plus bas ; autre telephone : plus haut), rien d'expose dans l'arbre
        for (int sh : new int[]{-60, -20, 40, 70}) {
            shift = sh;
            if (only != null && !("shift").contains(only)) continue;
            scenario("xcomment", false, 3, false);
            scenario("fbfollow", true, 3, false);
        }
        shift = 0;
        // J'aime TikTok qui demande une capture : « Annuler la tâche » puis « Oui, l'annuler », jamais « Garder la tâche »
        if (only == null || "ttlike".contains(only)) {
            setup("ttlike", false, 0, false);
            boolean ok = run(300000L, () -> ph.cancelled);
            ck("[ttlike] tâche annulée (Annuler la tâche → Oui, l'annuler)", ok);
            ck("[ttlike] aucune violation : " + ph.violations, ph.violations.isEmpty());
            ck("[ttlike] aucune capture prise", ph.shots == 0);
        }
        System.out.println("E2ESim : " + total + " vérifications, " + fails + " échec(s)");
        System.exit(fails == 0 ? 0 : 1);
    }
}
