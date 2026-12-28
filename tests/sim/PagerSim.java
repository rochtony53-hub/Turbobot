package mg.turbobot;

import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.ArrayList;
import java.util.List;
import mg.turbobot.simfake.Sim;

/**
 * v1.10.41 : pagination de la liste (« 1–10 sur 318 », fleches ‹ ›) : le VRAI clickNextPage du service sur des ecrans simules.
 * Verifie : fleche suivante sans texte, fleche nommee, derniere page -> retour a la 1re page, pas d'oscillation, flèche sans effet, jamais la fleche de gauche en avancant.
 */
public class PagerSim {
    static int fails = 0, total = 0;
    static void ck(String name, boolean ok) { total++; if (!ok) { fails++; System.out.println("ECHEC : " + name); } }

    /** Pied de liste : « a–b sur n » puis [‹] [›] (boutons sans texte, comme la capture), avec l'etat active/desactive. */
    static Object footer(int a, int b, int n, boolean namedArrows, boolean prevOn, boolean nextOn, int y) throws Exception {
        List<Object> l = new ArrayList<Object>();
        l.add(FlowSim.it("Tâches", 400, 120, 700, 180));
        l.add(FlowSim.it("Accueil", 20, 2250, 200, 2300));
        l.add(FlowSim.it("Tâches", 230, 2250, 400, 2300));
        l.add(FlowSim.it("Mes tâches", 440, 2250, 640, 2300));
        l.add(FlowSim.it("Portefeuille", 660, 2250, 880, 2300));
        l.add(FlowSim.it(a + "–" + b + " sur " + n, 60, y, 420, y + 60));
        AccessibilityNodeInfo pv = FlowSim.node(namedArrows ? "Page précédente" : "", 760, y - 10, 880, y + 70, true, false);
        AccessibilityNodeInfo nx = FlowSim.node(namedArrows ? "Page suivante" : "", 900, y - 10, 1020, y + 70, true, false);
        pv.enabled = prevOn; nx.enabled = nextOn;
        l.add(FlowSim.it(namedArrows ? "Page précédente" : "", 760, y - 10, 880, y + 70, pv, null));
        l.add(FlowSim.it(namedArrows ? "Page suivante" : "", 900, y - 10, 1020, y + 70, nx, null));
        return FlowSim.newScreen(l.toArray());
    }

    static void fresh() throws Exception {
        FlowSim.fresh();
        FlowSim.set("handler", new android.os.Handler());
        FlowSim.set("speedF", 1f);
        FlowSim.set("pr", true);
        FlowSim.set("running", true);
        ((Prefs) FlowSim.get("prefs")).setCursor(false);          // appuis immediats (sans glissement du curseur differe)
    }

    /** Abscisses des appuis (geste) et des clics d'accessibilite recus depuis le dernier effacement. */
    static List<Float> xs() {
        List<Float> l = new ArrayList<Float>();
        for (float[] p : Sim.taps) l.add(p[0]);
        for (String a : Sim.actions) if (a.startsWith("click:")) { int i = a.lastIndexOf('@'), j = a.indexOf(',', i); l.add(Float.parseFloat(a.substring(i + 1, j))); }
        return l;
    }
    static void clearActs() { Sim.taps.clear(); Sim.actions.clear(); }
    static boolean tappedNext() { for (float x : xs()) if (x > 950) return true; return false; }
    static boolean tappedPrev() { for (float x : xs()) if (x > 800 && x < 880) return true; return false; }

    public static void main(String[] args) throws Exception {
        FlowSim.SCR = Class.forName("mg.turbobot.TurboBotService$Screen");
        FlowSim.ITM = Class.forName("mg.turbobot.TurboBotService$Item");
        for (int variant = 0; variant < 2; variant++) {
            boolean named = variant == 1;
            String v = named ? "flèches nommées" : "flèches sans texte";
            // 1. page 1 : on avance par la fleche de DROITE
            fresh();
            Object r = FlowSim.call("clickNextPage", footer(1, 10, 318, named, false, true, 2000));
            ck("[1/" + v + "] page 1 : clic accepte", Boolean.TRUE.equals(r));
            ck("[1/" + v + "] flèche DROITE touchée (x=" + (xs().isEmpty() ? -1 : xs().get(0)) + ")", tappedNext() && !tappedPrev());
            ck("[1/" + v + "] remontée programmée sur la nouvelle page", ((Integer) FlowSim.get("pgTop")) == 3);

            // 2. pages 11..40 : toujours la droite, jamais d'oscillation (l'ancien code revenait en arriere au 4e appui)
            fresh();
            boolean backward = false; int clicks = 0;
            for (int p = 0; p < 12; p++) {
                int a = 1 + p * 10, b = a + 9;
                clearActs();
                Object rr = FlowSim.call("clickNextPage", footer(a, b, 318, named, p > 0, true, 2000));
                SystemClock.now += 1500;
                if (Boolean.TRUE.equals(rr)) clicks++;
                if (tappedPrev()) backward = true;
            }
            ck("[2/" + v + "] 12 pages de suite : 12 appuis sur suivant", clicks == 12);
            ck("[2/" + v + "] jamais la flèche gauche en avançant", !backward);

            // 3. derniere page « 311–318 sur 318 » : retour a la 1re page par la fleche de GAUCHE, page apres page, puis on recommence
            fresh();
            clearActs();
            Object r3 = FlowSim.call("clickNextPage", footer(311, 318, 318, named, true, false, 2000));
            ck("[3/" + v + "] dernière page : retour au début (clic)", Boolean.TRUE.equals(r3) && tappedPrev() && !tappedNext());
            ck("[3/" + v + "] mode retour actif", Boolean.TRUE.equals(FlowSim.get("pgWrap")));
            int back = 0;
            for (int p = 30; p >= 0; p--) {
                int a = 1 + p * 10, b = Math.min(318, a + 9);
                clearActs();
                SystemClock.now += 1500;
                Object rr = FlowSim.call("clickNextPage", footer(a, b, 318, named, p > 0, true, 2000));
                if (a <= 1) { ck("[3/" + v + "] page 1 atteinte : retour terminé, on recommence (remontée)", Boolean.TRUE.equals(rr) && !Boolean.TRUE.equals(FlowSim.get("pgWrap")) && ((Integer) FlowSim.get("pgTop")) == 3 && xs().isEmpty()); break; }
                if (tappedPrev() && !tappedNext()) back++;
            }
            ck("[3/" + v + "] 31 retours en arrière, sans jamais avancer (" + back + ")", back == 30);

            // 4. page unique « 1–7 sur 7 » : aucune flèche, pas de boucle
            fresh();
            clearActs();
            Object r4 = FlowSim.call("clickNextPage", footer(1, 7, 7, named, false, false, 2000));
            ck("[4/" + v + "] une seule page : rien touché", !Boolean.TRUE.equals(r4) && xs().isEmpty());

            // 5. fleche sans effet (page qui ne change pas) : 3 appuis puis on laisse les autres moyens (onglet...)
            fresh();
            int taps5 = 0; Object last5 = null;
            for (int k = 0; k < 6; k++) {
                clearActs();
                last5 = FlowSim.call("clickNextPage", footer(1, 10, 318, named, false, true, 2000));
                SystemClock.now += 1500;
                if (Boolean.TRUE.equals(last5)) taps5++; else break;
            }
            ck("[5/" + v + "] flèche sans effet : 4 appuis au plus puis abandon (" + taps5 + ")", taps5 >= 3 && taps5 <= 4 && !Boolean.TRUE.equals(last5));
        }

        // 6. pas de pied de liste : rien (le reste du balayage s'en charge)
        fresh();
        Object none = FlowSim.newScreen(FlowSim.it("Tâches", 400, 120, 700, 180));
        ck("[6] sans pied de liste : faux", !Boolean.TRUE.equals(FlowSim.call("clickNextPage", none)));

        // 7. icônes lues comme texte (noms Material) : « chevron_right » / « chevron_left »
        fresh();
        List<Object> l7 = new ArrayList<Object>();
        l7.add(FlowSim.it("1–10 sur 29", 60, 2000, 420, 2060));
        l7.add(FlowSim.it("chevron_left", 760, 1990, 880, 2070, FlowSim.node("chevron_left", 760, 1990, 880, 2070, true, false), null));
        l7.add(FlowSim.it("chevron_right", 900, 1990, 1020, 2070, FlowSim.node("chevron_right", 900, 1990, 1020, 2070, true, false), null));
        clearActs();
        Object r7 = FlowSim.call("clickNextPage", FlowSim.newScreen(l7.toArray()));
        ck("[7] « chevron_right » touché, pas « chevron_left »", Boolean.TRUE.equals(r7) && tappedNext() && !tappedPrev());

        // 8. regles de texte
        ck("[8] rowKind titre tronqué « S'abonner sur Inst… »", Rules.rowKind(Rules.norm("S'abonner sur Inst…")) == 1);
        ck("[8] rowKind « Liker sur Insta... »", Rules.rowKind(Rules.norm("Liker sur Insta...")) == 2);
        ck("[8] rowKind « S'abonner sur Instagram » inchangé", Rules.rowKind(Rules.norm("S'abonner sur Instagram")) == 1);
        ck("[8] rowKind « S'abonner sur TikTok » inchangé", Rules.rowKind(Rules.norm("S'abonner sur TikTok")) == 1);
        ck("[8] rowKind « Partager sur Instagram » = 0", Rules.rowKind(Rules.norm("Partager sur Instagram")) == 0);
        ck("[8] rowKind « S'abonner sur Y » (trop court) = 0", Rules.rowKind(Rules.norm("S'abonner sur Y")) == 0);
        String[] adds = {"Ajouter une capture d'écran", "Ajouter capture d'écran", "Ajoute une capture d'écran", "Joindre une capture d'écran", "Add a screenshot", "2. Ajouter une capture", "Ajoutez une capture d'écran"};
        for (String t : adds) ck("[8] bouton d'ajout reconnu : " + t, Rules.isProofAdd(Rules.norm(t)));
        String[] notAdds = {"Annuler la tâche", "Envoyer pour vérification", "Aucune capture d'écran n'est nécessaire", "Capture d'écran", "Ajouter un commentaire", "Le lien ne marche pas"};
        for (String t : notAdds) ck("[8] PAS un bouton d'ajout : " + t, !Rules.isProofAdd(Rules.norm(t)));
        ck("[8] « 1–10 sur 29 » : nombres", java.util.Arrays.equals(Rules.pageNumbers("1–10 sur 29"), new int[]{1, 10, 29}));
        ck("[8] dernière page", Rules.isLastPage("26–29 sur 29") && !Rules.isLastPage("1–10 sur 29"));

        // 9. v1.10.41 : « Ajouter une capture d'écran » ne s'appuie JAMAIS dans la zone d'« Annuler la tâche » (page qui a bougé : le bouton d'ajout glisse sous le doigt)
        fresh();
        Object addIt = FlowSim.it("Ajouter une capture d'écran", 80, 2040, 1000, 2100, FlowSim.node("Ajouter une capture d'écran", 80, 2040, 1000, 2100, true, false), null);
        Object cancelIt = FlowSim.it("Annuler la tâche", 80, 2060, 1000, 2140, FlowSim.node("Annuler la tâche", 80, 2060, 1000, 2140, true, false), null);
        Object scr9 = FlowSim.newScreen(addIt, cancelIt);
        FlowSim.call("computeDanger", scr9);
        clearActs();
        Object ok9 = FlowSim.call("clickWeb", addIt);
        ck("[9] bouton d'ajout dans la zone d'« Annuler la tâche » : refusé", !Boolean.TRUE.equals(ok9) && Boolean.TRUE.equals(FlowSim.get("guardBlocked")) && xs().isEmpty());
        ck("[9] journal : appui refusé", FlowSim.logHas("Appui refusé"));
        // « Envoyer pour vérification » aussi
        Object sendIt = FlowSim.it("Envoyer pour vérification", 80, 2050, 1000, 2120, FlowSim.node("Envoyer pour vérification", 80, 2050, 1000, 2120, true, false), null);
        clearActs();
        Object ok9b = FlowSim.call("clickWeb", sendIt);
        ck("[9] « Envoyer » dans la zone d'« Annuler la tâche » : refusé", !Boolean.TRUE.equals(ok9b) && xs().isEmpty());

        // 10. v1.10.46 : page « Portefeuille » de TurboAbonnes : jamais prise pour la liste des taches : on touche l'onglet « Tâches » (pas de defilement)
        {
            fresh();
            FlowSim.set("pr", false);
            List<Object> w = new ArrayList<Object>();
            w.add(FlowSim.it("Retirer 0,10 € maintenant", 120, 300, 900, 380));
            w.add(FlowSim.it("Disponible maintenant", 60, 500, 300, 560));
            w.add(FlowSim.it("13 tâches", 400, 600, 600, 640));
            w.add(FlowSim.it("Adresse de retrait", 120, 800, 700, 860));
            w.add(FlowSim.it("Comment se passe un retrait", 120, 1200, 900, 1260));
            w.add(FlowSim.it("Vues", 20, 2250, 200, 2300));
            AccessibilityNodeInfo tabN = FlowSim.node("Tâches", 230, 2230, 400, 2310, true, false);
            w.add(FlowSim.it("Tâches", 230, 2250, 400, 2300, tabN, null));
            w.add(FlowSim.it("Mes tâches", 440, 2250, 640, 2300));
            w.add(FlowSim.it("Portefeuille", 660, 2250, 880, 2300));
            Object ws = FlowSim.newScreen(w.toArray());
            ck("[10] Rules.isWalletText : Adresse de retrait / Comment se passe un retrait / Retirer … maintenant", Rules.isWalletText(Rules.norm("Adresse de retrait")) && Rules.isWalletText(Rules.norm("Comment se passe un retrait")) && Rules.isWalletText(Rules.norm("Retirer 0,10 € maintenant")));
            ck("[10] la liste des tâches n'est PAS une page Portefeuille", !Rules.isWalletText(Rules.norm("Tous les réseaux · 14 tâches")) && !Rules.isWalletText(Rules.norm("Disponible maintenant")) && !Rules.isWalletText(Rules.norm("S'abonner sur Instagram")));
            clearActs();
            int swipes0 = Sim.swipeCount;
            for (int k = 0; k < 6; k++) { FlowSim.call("stepSite", ws); SystemClock.now += 4000; }
            boolean tapTab = false;
            for (float x : xs()) if (x > 230 && x < 400) tapTab = true;
            ck("[10] Portefeuille : l'onglet « Tâches » est touché", tapTab);
            ck("[10] Portefeuille : aucun défilement de recherche", Sim.swipeCount == swipes0);
            ck("[10] Portefeuille : pas de passage par un autre onglet", !FlowSim.logHas("passage par l'onglet"));
            FlowSim.clearLog();
            // 6 essais sans succes (le site ne change pas) : on ne « parcourt » toujours PAS la page Portefeuille
            for (int k = 0; k < 14; k++) { FlowSim.call("stepSite", ws); SystemClock.now += 4000; }
            ck("[10] Portefeuille : jamais de balayage (même après 20 essais)", Sim.swipeCount == swipes0 && !FlowSim.logHas("je la parcours quand même"));
        }

        // 11. v1.10.46 : limite de taches PAR HEURE (fenetre glissante de 60 min)
        {
            long T = 10_000_000_000L, M = 60000L;
            long[] st = {T - 50 * M, T - 40 * M, T - 10 * M};
            ck("[11] 3 validations / 3 par heure : attente jusqu'à la sortie de la plus ancienne (10 min)", Rules.hourWaitMs(st, 3, T) == 10 * M);
            ck("[11] 3 validations / 4 par heure : pas d'attente", Rules.hourWaitMs(st, 4, T) == 0L);
            ck("[11] limite 0 = illimité", Rules.hourWaitMs(st, 0, T) == 0L);
            ck("[11] 3 validations / 2 par heure : on attend que 2 sortent (20 min)", Rules.hourWaitMs(st, 2, T) == 20 * M);
            ck("[11] les validations de plus d'une heure ne comptent plus", Rules.hourCount(new long[]{T - 61 * M, T - 59 * M, T}, T) == 2 && Rules.hourWaitMs(new long[]{T - 61 * M, T - 62 * M}, 2, T) == 0L);
            ck("[11] dates futures (horloge changée) ignorées", Rules.hourCount(new long[]{T + 10 * 3600000L}, T) == 0);
            ck("[11] horloge « 12 min 05 s »", Rules.clock(725000L).equals("12 min 05 s") && Rules.clock(45000L).equals("45 s"));
            fresh();
            FlowSim.set("pr", false);
            Prefs pf = (Prefs) FlowSim.get("prefs");
            pf.setMaxPerHour(2);
            pf.addDone(); pf.addDone();
            ck("[11] Prefs : 2 validations comptées sur l'heure", pf.doneLastHour() == 2 && pf.hourWaitMs() > 3000000L);
            List<Object> lst = new ArrayList<Object>();
            lst.add(FlowSim.it("Tous les réseaux", 60, 300, 500, 360));
            lst.add(FlowSim.it("Tâches", 230, 2250, 400, 2300));
            Object ls = FlowSim.newScreen(lst.toArray());
            clearActs();
            long sw0 = Sim.swipeCount;
            Object d = FlowSim.call("stepSite", ls);
            ck("[11] limite atteinte : pause, aucun appui ni défilement", xs().isEmpty() && Sim.swipeCount == sw0 && ((Number) d).longValue() <= 2000L && ((Number) d).longValue() > 0L);
            ck("[11] limite atteinte : journal + statut", FlowSim.logHas("Limite par heure atteinte (2/2)") && FlowSim.str("status").contains("Limite 2 tâches/heure"));
            pf.setMaxPerHour(0);
            FlowSim.call("stepSite", ls);
            ck("[11] limite à 0 : reprise immédiate (journal)", FlowSim.logHas("une place s'est libérée"));
            // un reglage plus haut libere aussi
            pf.setMaxPerHour(3);
            ck("[11] limite relevée à 3 : plus d'attente", pf.hourWaitMs() == 0L);
        }

        System.out.println("PagerSim : " + total + " verifications, " + fails + " echec(s)");
        System.exit(fails == 0 ? 0 : 1);
    }
}
