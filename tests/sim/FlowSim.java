package mg.turbobot;

import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import mg.turbobot.simfake.Sim;

/**
 * Simulateur de flux : fait tourner les VRAIES methodes du service (xcPrepare, stepX, stepXComment, stepShot...) sur des ecrans
 * construits a partir des journaux / captures reels (PR.SOCIAL, X), avec un faux Android (tests/sim/fakes). Aucun telephone requis.
 * Usage : voir tests/run-sim-tests.sh
 */
public class FlowSim {
    static int fails = 0, total = 0;
    static void ck(String name, boolean ok) { total++; if (!ok) { fails++; System.out.println("ECHEC : " + name); } }

    static final String COMMENT = "John Textor is a crook. used clubs as collateral. Get out. #TextorLixo #FuckTextor #TextorOut";
    static final String BANNER = "Rémunération plus élevée 7 tâches jusqu'à $0.016 débloquées au niveau A";

    // ------------------------------------------------------------------ reflexion
    static TurboBotService svc;
    static Class<?> SCR, ITM;

    static Object get(String f) throws Exception { Field x = TurboBotService.class.getDeclaredField(f); x.setAccessible(true); return x.get(svc); }
    static void set(String f, Object v) throws Exception { Field x = TurboBotService.class.getDeclaredField(f); x.setAccessible(true); x.set(svc, v); }
    static Object call(String name, Object... args) throws Exception {
        for (Method m : TurboBotService.class.getDeclaredMethods()) {
            if (!m.getName().equals(name) || m.getParameterTypes().length != args.length) continue;
            m.setAccessible(true);
            Object[] a = args.clone();
            Class<?>[] pt = m.getParameterTypes();
            for (int i = 0; i < a.length; i++) {
                if (pt[i] == long.class && a[i] instanceof Integer) a[i] = ((Integer) a[i]).longValue();
            }
            try { return m.invoke(svc, a); } catch (java.lang.reflect.InvocationTargetException e) { throw new RuntimeException(e.getCause()); }
        }
        throw new NoSuchMethodException(name);
    }

    static void fresh() throws Exception {
        Sim.reset();
        SystemClock.now = 1000000L;
        svc = new TurboBotService();
        set("prefs", new Prefs(svc));
        set("pr", true);
        set("curKind", 3);
        set("curNet", "x");
        set("running", false);
        Object ev = Class.forName("mg.turbobot.TurboBotService").getDeclaredField("LOG");
    }

    static Object newScreen(Object... items) throws Exception {
        Constructor<?> c = SCR.getDeclaredConstructor(); c.setAccessible(true);
        Object s = c.newInstance();
        Field f = SCR.getDeclaredField("items"); f.setAccessible(true);
        @SuppressWarnings("unchecked") List<Object> l = (List<Object>) f.get(s);
        for (Object o : items) l.add(o);
        return s;
    }

    /** Un element : texte brut, rectangle, noeud cliquable (ancetre) eventuel, champ de saisie eventuel. */
    static Object it(String raw, int l, int t, int r, int b, AccessibilityNodeInfo clk, AccessibilityNodeInfo editNode) throws Exception {
        Constructor<?> c = ITM.getDeclaredConstructor(); c.setAccessible(true);
        Object o = c.newInstance();
        ITM.getDeclaredField("t").set(o, Rules.norm(raw));
        ITM.getDeclaredField("raw").set(o, raw);
        android.graphics.Rect rr = new android.graphics.Rect(l, t, r, b);
        ((android.graphics.Rect) ITM.getDeclaredField("r").get(o)).set(rr);
        ITM.getDeclaredField("clk").set(o, clk);
        if (editNode != null) {
            ITM.getDeclaredField("node").set(o, editNode);
            ITM.getDeclaredField("edit").set(o, true);
            ITM.getDeclaredField("t").set(o, Rules.norm(editNode.getText()));
            ITM.getDeclaredField("raw").set(o, String.valueOf(editNode.getText()));
        }
        return o;
    }
    static Object it(String raw, int l, int t, int r, int b) throws Exception { return it(raw, l, t, r, b, null, null); }

    static AccessibilityNodeInfo node(String text, int l, int t, int r, int b, boolean clickable, boolean editable) {
        AccessibilityNodeInfo n = new AccessibilityNodeInfo();
        n.text = text; n.clickable = clickable; n.editable = editable; n.bounds.set(l, t, r, b);
        return n;
    }

    static List<String> logLines() throws Exception {
        Field f = TurboBotService.class.getDeclaredField("LOG"); f.setAccessible(true);
        @SuppressWarnings("unchecked") ArrayDeque<String> q = (ArrayDeque<String>) f.get(null);
        synchronized (q) { return new ArrayList<String>(q); }
    }
    static boolean logHas(String frag) throws Exception { for (String s : logLines()) if (s.contains(frag)) return true; return false; }
    static void clearLog() throws Exception {
        Field f = TurboBotService.class.getDeclaredField("LOG"); f.setAccessible(true);
        @SuppressWarnings("unchecked") ArrayDeque<String> q = (ArrayDeque<String>) f.get(null);
        synchronized (q) { q.clear(); }
    }
    static int prefsDone() throws Exception { return ((Prefs) get("prefs")).doneToday(); }
    static String str(String f) throws Exception { return String.valueOf(get(f)); }
    static boolean bool(String f) throws Exception { return (Boolean) get(f); }

    // ------------------------------------------------------------------ ecrans (coordonnees reelles 1080x2400, captures du 18 dec.)
    static final int ICON_L = 905, ICON_T = 1105, ICON_R = 985, ICON_B = 1170;

    /** Fenetre PR.SOCIAL « Commenter sur X » : page derriere (DOM d'abord, avec la banniere), puis la fenetre. */
    static Object prSheet(int headTop, int footTop, int commentTop, boolean withComment) throws Exception {
        List<Object> l = new ArrayList<Object>();
        l.add(it("PR Tâches", 160, 300, 640, 380));
        l.add(it("$0.16", 480, 310, 600, 380));
        // banniere de la page derriere la fenetre : elle chevauche la zone entre « Copiez » et « Publiez-le »
        l.add(it(BANNER, 60, 1040, 1020, 1200));
        l.add(it("Tous", 80, 1500, 200, 1560));
        // la fenetre (au-dessus)
        l.add(it("Commenter sur X", 188, 470, 600, 520));
        l.add(it("Récompense", 44, 675, 260, 710));
        l.add(it("$0.0057", 44, 750, 220, 800));
        l.add(it("Compte", 369, 675, 505, 710));
        l.add(it("@tonnylyear", 369, 750, 620, 800));
        l.add(it("Copiez le commentaire", 182, headTop, 603, headTop + 45));
        if (withComment) l.add(it(COMMENT, 110, commentTop, 800, commentTop + 150));
        l.add(it("", ICON_L, headTop + 170, ICON_R, headTop + 235, node("", ICON_L, headTop + 170, ICON_R, headTop + 235, true, false), null));
        l.add(it("Publiez-le exactement tel qu'il est écrit. Ce sera vérifié.", 78, footTop, 980, footTop + 35));
        l.add(it("Ouvrez la publication et collez le commentaire", 182, footTop + 120, 800, footTop + 220));
        return newScreen(l.toArray());
    }

    /** Ecran de redaction de reponse dans X : champ, bouton « Répondre » en haut a droite. */
    static AccessibilityNodeInfo composeField;
    static Object compose(AccessibilityNodeInfo field, AccessibilityNodeInfo sendBtn) throws Exception {
        return newScreen(
                it("fermer", 30, 110, 130, 210, node("fermer", 30, 110, 130, 210, true, false), null),
                it("Répondre", 860, 120, 1010, 210, sendBtn, null),
                it("en réponse à @vowtz", 150, 300, 700, 350),
                it("", 150, 380, 1000, 700, null, field));
    }

    static String stampNow(int minusMin) {
        Calendar c = Calendar.getInstance();
        c.add(Calendar.MINUTE, -minusMin);
        return String.format("%02d:%02d • %d déc. 26", c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), c.get(Calendar.DAY_OF_MONTH));
    }

    /** Fil de la publication apres envoi : reponses d'autres comptes AU MEME TEXTE puis la mienne. */
    static AccessibilityNodeInfo cellOther = node("", 0, 640, 1080, 940, true, false), cellMine = node("", 0, 960, 1080, 1260, true, false);
    static Object thread() throws Exception {
        return newScreen(
                it("Post", 166, 160, 270, 220),
                it("leandro siqueira", 177, 340, 520, 400),
                it("o caso da saf do botafogo", 177, 420, 1000, 500),
                it("Maria", 177, 660, 300, 700, cellOther, null),
                it("@maria99", 310, 660, 520, 700, cellOther, null),
                it("expliquer ce post avec grok", 600, 660, 900, 700, cellOther, null),
                it("options du post", 960, 660, 1040, 700, cellOther, null),
                it("en réponse à @vowtz", 177, 710, 600, 750, cellOther, null),
                it(COMMENT, 177, 760, 1040, 920, cellOther, null),
                it("partager", 950, 930, 1040, 970),
                it("Lero", 177, 980, 300, 1020, cellMine, null),
                it("@tonnylyear", 310, 980, 560, 1020, cellMine, null),
                it("expliquer ce post avec grok", 600, 980, 900, 1020, cellMine, null),
                it("options du post", 960, 980, 1040, 1020, cellMine, null),
                it("en réponse à @vowtz", 177, 1030, 600, 1070, cellMine, null),
                it(COMMENT, 177, 1080, 1040, 1240, cellMine, null),
                it("partager", 950, 1250, 1040, 1290));
    }

    /** Page « Post » de MA reponse (X n'expose pas le texte du post affiche). */
    static Object myDetail(String stamp, boolean booster) throws Exception {
        List<Object> l = new ArrayList<Object>();
        if (booster) l.add(it("Booster", 760, 345, 970, 410));
        l.add(it("options du post", 1000, 360, 1050, 420));
        l.add(it(stamp, 22, 720, 360, 770));
        l.add(it("répondre", 30, 830, 90, 880));
        l.add(it("reposter", 260, 830, 320, 880));
        l.add(it("j'aime", 500, 830, 560, 880));
        l.add(it("partager", 980, 830, 1040, 880));
        l.add(it("Postez votre réponse", 150, 1990, 600, 2040));
        return newScreen(l.toArray());
    }

    static void tickN(String fn, int n, long step, Object screen) throws Exception {
        for (int i = 0; i < n; i++) { call(fn, screen); SystemClock.now += step; }
    }

    // ------------------------------------------------------------------ scenarios
    public static void main(String[] a) throws Exception {
        SCR = Class.forName("mg.turbobot.TurboBotService$Screen");
        ITM = Class.forName("mg.turbobot.TurboBotService$Item");
        String label = a.length > 0 ? a[0] : "courant";
        int[] sc = {1080, 2400};

        // ============ 1. lecture du commentaire pendant l'animation de la fenetre ============
        fresh();
        // la fenetre glisse : « Copiez » / « Publiez-le » bougent, le texte du commentaire est encore a une position perimee (hors cadre)
        long r1 = (Long) call("xcPrepare", prSheet(1500, 1850, 1900, true));
        String afterAnim = str("commentText");
        ck("[1] animation : le texte de la page derriere (banniere) n'est JAMAIS pris pour le commentaire", !afterAnim.contains("Rémunération") && !afterAnim.contains("rémunération"));
        SystemClock.now += 300;
        call("xcPrepare", prSheet(1200, 1560, 1620, true));
        SystemClock.now += 300;
        call("xcPrepare", prSheet(935, 1285, 1060, true));
        ck("[1] fenetre encore en mouvement : rien de lu", !str("commentText").contains("Rémunération"));
        // fenetre stable
        for (int i = 0; i < 8; i++) { call("xcPrepare", prSheet(935, 1285, 1060, true)); SystemClock.now += 450; if (!str("commentText").isEmpty() && bool("xcCopied")) break; }
        ck("[1] commentaire lu = « John Textor… » complet (" + str("commentText") + ")", COMMENT.equals(str("commentText")));
        ck("[1] jamais la banniere dans le commentaire", !str("commentText").toLowerCase().contains("rémunération"));
        ck("[1] « copier » touche (appui ou clic)", bool("xcCopied") && !Sim.taps.isEmpty());
        ck("[1] @compte lu dans la fenetre (colonne COMPTE)", "tonnylyear".equals(str("xcAcct")) || label.startsWith("1.10.34"));

        // ============ 2. redaction dans X : collage verifie, puis envoi ============
        // le bouton « copier » met le texte dans le presse-papiers (apres le marqueur) : on simule l'effet du vrai appui
        android.content.ClipboardManager.clip = android.content.ClipData.newPlainText("c", COMMENT);
        AccessibilityNodeInfo fld = node("", 150, 380, 1000, 700, false, true);
        AccessibilityNodeInfo snd = node("Répondre", 860, 120, 1010, 210, true, false);
        set("igSince", SystemClock.now - 3000L);
        call("stepXComment", compose(fld, snd), SystemClock.now, 3000L, sc);          // 1er tour : collage
        ck("[2] collage effectue dans le champ", String.valueOf(fld.getText()).equals(COMMENT));
        SystemClock.now += 1000;
        call("stepXComment", compose(fld, snd), SystemClock.now, 4000L, sc);          // verification
        ck("[2] collage verifie (texte identique)", bool("cmTyped"));
        ck("[2] le texte du champ n'a PAS ete remplace", String.valueOf(fld.getText()).equals(COMMENT));
        SystemClock.now += 700;
        call("stepXComment", compose(fld, snd), SystemClock.now, 5000L, sc);          // masquage du bloc flottant
        ck("[2] bloc flottant masque avant « Répondre » (xcHudHold)", bool("xcHudHold"));
        SystemClock.now += 700;
        call("stepXComment", compose(fld, snd), SystemClock.now, 6000L, sc);          // envoi
        ck("[2] « Répondre » touche, reponse envoyee (cmSent)", bool("cmSent") && Sim.actions.toString().contains("click:Répondre"));

        // ============ 3. apres l'envoi : fil avec des reponses IDENTIQUES d'autres comptes ============
        Sim.actions.clear(); Sim.taps.clear();
        SystemClock.now += 3000;
        call("stepXComment", thread(), SystemClock.now, 9000L, sc);   // stabilite
        SystemClock.now += 900;
        call("stepXComment", thread(), SystemClock.now, 10000L, sc);
        SystemClock.now += 900;
        call("stepXComment", thread(), SystemClock.now, 11000L, sc);
        String acts = Sim.actions.toString();
        boolean clickedMineCell = acts.contains("@" + cellMine.bounds.centerX() + "," + cellMine.bounds.centerY());
        boolean clickedOtherCell = Sim.actions.toString().contains("@" + cellOther.bounds.centerX() + "," + cellOther.bounds.centerY());
        ck("[3] cellule de MON compte touchee (clic de cellule, pas un appui au milieu du texte) : " + acts, clickedMineCell);
        ck("[3] cellule de l'autre compte jamais touchee", !clickedOtherCell);
        ck("[3] aucun appui au milieu du texte (risque de #hashtag)", Sim.taps.stream().noneMatch(p -> p[1] > 1080 && p[1] < 1240 && p[0] > 500 && p[0] < 1000));

        // ============ 4. page « Post » de MA reponse : reconnue par l'heure, puis capture ============
        SystemClock.now += 1500;
        clearLog();
        call("stepX", myDetail(stampNow(0), true));
        ck("[4] page de ma reponse : on attend 1 s (pas encore de capture)", !bool("followDone"));
        SystemClock.now += 1100;
        call("stepX", myDetail(stampNow(0), true));
        ck("[4] page de ma reponse reconnue a l'heure (« Booster » vu) : followDone", bool("followDone"));
        ck("[4] journal : page de ma reponse reconnue", logHas("page de ma réponse reconnue") && logHas("« Booster » vu"));
        // la capture : phase 0 -> 1 -> 2, bloc flottant garde masque, capture globale demandee
        set("needProof", true);
        SystemClock.now += 700;
        Sim.globals.clear();
        for (int i = 0; i < 8 && !bool("shotTaken"); i++) { call("stepX", myDetail(stampNow(0), true)); SystemClock.now += 1000; }
        ck("[4] capture d'ecran demandee a Android (action globale 9)", Sim.globals.contains(9));
        ck("[4] capture terminee (shotTaken)", bool("shotTaken"));
        ck("[4] bloc flottant toujours retenu jusqu'au retour sur PR.SOCIAL", bool("xcHudHold"));

        // ============ 5. cas limites ============
        // 5a. page « Post » sans « Booster » : attente de 3 s puis capture quand meme
        fresh(); prepToSent();
        SystemClock.now += 100; call("stepX", myDetail(stampNow(0), false));
        SystemClock.now += 1500; call("stepX", myDetail(stampNow(0), false));
        ck("[5a] sans « Booster » : pas de capture avant 3 s", !bool("followDone"));
        SystemClock.now += 2000; call("stepX", myDetail(stampNow(0), false));
        ck("[5a] sans « Booster » : capture apres 3 s (proprietaire non confirme)", bool("followDone") && logHas("propriétaire non confirmé"));
        // 5b. publication ANCIENNE (une autre reponse vieille de 25 min) : jamais prise pour la mienne
        fresh(); prepToSent();
        for (int i = 0; i < 6; i++) { SystemClock.now += 1200; call("stepX", myDetail(stampNow(25), true)); }
        ck("[5b] heure vieille de 25 min : pas ma reponse, pas de capture", !bool("followDone"));
        // 5c. le champ de saisie contient deja un brouillon : le texte lu est saisi a la place
        fresh();
        set("commentText", COMMENT); set("xcCopied", true);
        android.content.ClipboardManager.clip = android.content.ClipData.newPlainText("c", COMMENT);
        AccessibilityNodeInfo fld2 = node("vieux brouillon ", 150, 380, 1000, 700, false, true);
        AccessibilityNodeInfo snd2 = node("Répondre", 860, 120, 1010, 210, true, false);
        set("igSince", SystemClock.now - 3000L);
        call("stepXComment", compose(fld2, snd2), SystemClock.now, 3000L, sc);
        SystemClock.now += 1000;
        call("stepXComment", compose(fld2, snd2), SystemClock.now, 4000L, sc);
        ck("[5c] brouillon + collage : le texte final est EXACTEMENT le commentaire (" + fld2.getText() + ")", String.valueOf(fld2.getText()).equals(COMMENT));
        // 5d. lecture fausse + collage correct : le collage (texte du cadre) est garde, la lecture est corrigee
        fresh();
        set("commentText", BANNER); set("xcCopied", true);
        @SuppressWarnings("unchecked") List<String> cand = (List<String>) get("xcCand");
        cand.add(alnum(BANNER)); cand.add(alnum(COMMENT));
        android.content.ClipboardManager.clip = android.content.ClipData.newPlainText("c", COMMENT);
        AccessibilityNodeInfo fld3 = node("", 150, 380, 1000, 700, false, true);
        set("igSince", SystemClock.now - 3000L);
        call("stepXComment", compose(fld3, snd2), SystemClock.now, 3000L, sc);
        SystemClock.now += 1000;
        call("stepXComment", compose(fld3, snd2), SystemClock.now, 4000L, sc);
        ck("[5d] lecture banniere + collage correct : le champ garde le BON texte", String.valueOf(fld3.getText()).equals(COMMENT));
        ck("[5d] et le texte retenu est corrige", COMMENT.equals(str("commentText")));
        // 5e. copie echouee (marqueur) : le texte lu (fiable) est saisi directement
        fresh();
        set("commentText", COMMENT); set("xcCopied", true);
        android.content.ClipboardManager.clip = android.content.ClipData.newPlainText("c", "turbo-copie-en-attente");
        AccessibilityNodeInfo fld4 = node("", 150, 380, 1000, 700, false, true);
        set("igSince", SystemClock.now - 3000L);
        call("stepXComment", compose(fld4, snd2), SystemClock.now, 3000L, sc);
        SystemClock.now += 1000;
        call("stepXComment", compose(fld4, snd2), SystemClock.now, 4000L, sc);
        ck("[5e] copie echouee : texte saisi directement = commentaire (" + fld4.getText() + ")", String.valueOf(fld4.getText()).equals(COMMENT));
        ck("[5e] journal : copie non aboutie", logHas("la copie n'a pas abouti"));
        // 5f. ordre de lecture inexploitable : retour a la lecture par position
        fresh();
        Object odd = newScreen(
                it("Copiez le commentaire", 182, 935, 603, 980),
                it("Publiez-le exactement tel qu'il est écrit.", 78, 1285, 980, 1320),
                it(COMMENT, 110, 1060, 800, 1210),
                it("", ICON_L, 1105, ICON_R, 1170, node("", ICON_L, 1105, ICON_R, 1170, true, false), null));
        for (int i = 0; i < 6 && str("commentText").isEmpty(); i++) { call("xcPrepare", odd); SystemClock.now += 900; }
        ck("[5f] DOM non conforme : lecture par position (" + str("commentText") + ")", COMMENT.equals(str("commentText")));

        System.out.println("FlowSim [" + label + "] : " + total + " verifications, " + fails + " echec(s)");
        System.exit(fails == 0 ? 0 : 1);
    }

    static String alnum(String t) {
        StringBuilder b = new StringBuilder();
        String n = Rules.norm(t);
        for (int i = 0; i < n.length(); i++) if (Character.isLetterOrDigit(n.charAt(i))) b.append(n.charAt(i));
        return b.toString();
    }

    /** Etat « reponse envoyee » : texte connu, cmSent, instant d'envoi un peu avant. */
    static void prepToSent() throws Exception {
        set("commentText", COMMENT); set("xcCopied", true); set("cmTyped", true); set("cmPasteTried", true); set("cmPasteChecked", true);
        set("cmSent", true); set("cmAt", SystemClock.now - 4000L); set("igSince", SystemClock.now - 8000L); set("needProof", true);
    }
}
