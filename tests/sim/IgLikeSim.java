package mg.turbobot;

import android.os.Handler;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.ArrayList;
import java.util.List;
import mg.turbobot.simfake.Sim;

/**
 * v1.10.41 : J'AIME Instagram : le VRAI stepInstagramLike du service sur des ecrans simules (publication photo coeur en bas, reel coeur a droite,
 * libelles varies, coeur sans libelle, barre sous le bord de l'ecran, rien de lisible).
 */
public class IgLikeSim {
    static int fails = 0, total = 0;
    static void ck(String name, boolean ok) { total++; if (!ok) { fails++; System.out.println("ECHEC : " + name); } }

    // ---- etat du faux Instagram ----
    static boolean liked, scrolled;
    static int heartTaps, doubleTaps, swipes, otherTaps;
    static String mode;
    static boolean dropTap;     // le 1er appui sur le coeur n'est pas pris en compte (reseau lent...)
    static final int W = 1080, H = 2400;

    static final int[] HEART_PHOTO = {40, 1650, 160, 1760};
    static final int[] HEART_REEL = {930, 1000, 1050, 1120};

    static Object txt(String t, int l, int tp, int r, int b) throws Exception { return FlowSim.it(t, l, tp, r, b); }

    static Object screen() throws Exception {
        List<Object> l = new ArrayList<Object>();
        l.add(txt("Instagram", 400, 110, 700, 190));
        String heartTxt = liked ? "Je n'aime plus" : "J'aime";
        int dy = scrolled ? -520 : 0;
        switch (mode) {
            case "photo":            // publication photo : barre d'actions SOUS la photo (J'aime / Commenter / Partager)
            case "photoLabelCount":
                l.add(txt("vigile_lux", 150, 250, 600, 320));
                l.add(txt("Photo de vigile_lux", 0, 340, W, 1640));
                l.add(btn(mode.equals("photo") ? heartTxt : (liked ? "Je n'aime plus" : "J'aime, 1,2 k"), HEART_PHOTO, true));
                l.add(btn("Commenter", new int[]{200, 1650, 320, 1760}, false));
                l.add(btn("Partager", new int[]{360, 1650, 480, 1760}, false));
                break;
            case "photoBelow":       // barre sous le bord de l'ecran tant qu'on n'a pas fait defiler
                l.add(txt("vigile_lux", 150, 250, 600, 320));
                l.add(txt("Photo de vigile_lux", 0, 340, W, 2250 + dy));
                if (scrolled) {
                    l.add(btn(heartTxt, new int[]{40, 1780, 160, 1890}, true));
                    l.add(btn("Commenter", new int[]{200, 1780, 320, 1890}, false));
                    l.add(btn("Partager", new int[]{360, 1780, 480, 1890}, false));
                }
                break;
            case "reel":             // reel : colonne de droite (coeur, compteur, commenter, partager)
            case "reelCountLabel":
                l.add(txt("Reel de vigile_lux", 0, 300, W, 2200));
                l.add(btn(mode.equals("reel") ? heartTxt : (liked ? "Je n'aime plus" : "J'aime, 12,3 k"), HEART_REEL, true));
                l.add(txt("12,3 k", 930, 1125, 1050, 1180));
                l.add(btn("Commenter", new int[]{930, 1250, 1050, 1370}, false));
                l.add(btn("Partager", new int[]{930, 1500, 1050, 1620}, false));
                break;
            case "reelStatic":       // v1.10.43 : le libelle du coeur NE CHANGE PAS apres le J'aime (« J'aime, 53 » reste) ; seul le compteur passe de 53 a 54
                l.add(txt("Reel de vigile_lux", 0, 300, W, 2200));
                l.add(btn("J'aime", HEART_REEL, true));
                l.add(txt(liked ? "54" : "53", 930, 1125, 1050, 1180));
                l.add(btn("Commenter", new int[]{930, 1250, 1050, 1370}, false));
                l.add(btn("Partager", new int[]{930, 1500, 1050, 1620}, false));
                break;
            case "reelStaticNoCount": // libelle fixe et AUCUN compteur lisible : etat du coeur illisible
                l.add(txt("Reel de vigile_lux", 0, 300, W, 2200));
                l.add(btn("J'aime", HEART_REEL, true));
                l.add(btn("Commenter", new int[]{930, 1250, 1050, 1370}, false));
                l.add(btn("Partager", new int[]{930, 1500, 1050, 1620}, false));
                break;
            case "reelNoLabel":      // coeur SANS libelle (icone) au-dessus de « Commenter »
                l.add(txt("Reel de vigile_lux", 0, 300, W, 2200));
                l.add(btn("", HEART_REEL, true));
                l.add(txt("12,3 k", 930, 1125, 1050, 1180));
                l.add(btn("Commenter", new int[]{930, 1250, 1050, 1370}, false));
                l.add(btn("Partager", new int[]{930, 1500, 1050, 1620}, false));
                break;
            case "photoNoLabel":     // coeur SANS libelle a gauche de « Commenter »
                l.add(txt("Photo de vigile_lux", 0, 340, W, 1640));
                l.add(btn("", HEART_PHOTO, true));
                l.add(btn("Commenter", new int[]{200, 1650, 320, 1760}, false));
                l.add(btn("Partager", new int[]{360, 1650, 480, 1760}, false));
                break;
            case "reelNothing":      // reel dont rien n'est lisible sauf « Commenter » (aucun candidat coeur)
                l.add(txt("Reel de vigile_lux", 0, 300, W, 2200));
                l.add(btn("Commenter", new int[]{930, 1250, 1050, 1370}, false));
                break;
            case "videoBlank":       // video plein ecran, aucune interface exposee
                l.add(txt("Reel de vigile_lux", 0, 300, W, 2200));
                break;
        }
        return FlowSim.newScreen(l.toArray());
    }

    static void setup(String m) throws Exception {
        mode = m; dropTap = false; liked = false; scrolled = false; heartTaps = 0; doubleTaps = 0; swipes = 0; otherTaps = 0;
        FlowSim.fresh();
        FlowSim.set("handler", new Handler());
        FlowSim.set("speedF", 1f);
        FlowSim.set("pr", true);
        FlowSim.set("prMode", true);
        FlowSim.set("running", true);
        FlowSim.set("curKind", 2);
        FlowSim.set("curNet", "ig");
        ((Prefs) FlowSim.get("prefs")).setCursor(false);
        Sim.hook = new Sim.Hook() {
            long lastTapAt = -1; float lx, ly;
            public void onTap(float x, float y) {
                long now = SystemClock.now;
                if (y > H * 0.7f && y < H * 0.78f && Math.abs(x - W * 0.5f) < 5) { swipes++; if (mode.equals("photoBelow")) scrolled = true; return; }   // glissement (depart a 74 %)
                if (now - lastTapAt < 400 && Math.abs(x - lx) < 5 && Math.abs(y - ly) < 5) { doubleTaps++; liked = true; lastTapAt = -1; return; }
                lastTapAt = now; lx = x; ly = y;
                int[] hr = mode.startsWith("reel") ? HEART_REEL : HEART_PHOTO;
                boolean onHeart = x >= hr[0] && x <= hr[2] && y >= hr[1] && y <= hr[3];
                if (mode.equals("photoBelow")) onHeart = scrolled && x >= 40 && x <= 160 && y >= 1780 - 10 && y <= 1890 + 10;
                if (onHeart) { heartTaps++; if (dropTap) dropTap = false; else liked = !liked; } else otherTaps++;
            }
            public void onGlobal(int a) { }
            public void onActivity(android.content.Intent i) { }
        };
    }

    /** Joue le tick d'Instagram jusqu'a la fin de la tache (followDone / abortTask) ou 40 s. Retourne le temps ecoule (ms). */
    static long run() throws Exception {
        FlowSim.set("igSince", SystemClock.now);
        FlowSim.set("igVisited", true);
        long t0 = SystemClock.now;
        for (int i = 0; i < 400; i++) {
            Handler.runDue();
            long d = (Long) FlowSim.call("stepInstagramLike", screen());
            SystemClock.now += Math.max(100, d);
            Handler.runDue();
            if (Boolean.TRUE.equals(FlowSim.get("followDone")) || Boolean.TRUE.equals(FlowSim.get("abortTask"))) break;
            if (SystemClock.now - t0 > 40000) break;
        }
        return SystemClock.now - t0;
    }

    static boolean done() throws Exception { return Boolean.TRUE.equals(FlowSim.get("followDone")); }
    static boolean aborted() throws Exception { return Boolean.TRUE.equals(FlowSim.get("abortTask")); }

    static Object btn(String t, int[] r, boolean heart) throws Exception { return btnImpl(t, r, heart); }
    static Object btnImpl(String t, int[] r, boolean heart) throws Exception {
        AccessibilityNodeInfo n = FlowSim.node(t, r[0], r[1], r[2], r[3], true, false);
        if (heart) n.onClick = new Runnable() { public void run() { heartTaps++; if (dropTap) dropTap = false; else liked = !liked; } };   // appui « par le noeud » (2e appui sur le meme bouton)
        return FlowSim.it(t, r[0], r[1], r[2], r[3], n, null);
    }

    public static void main(String[] args) throws Exception {
        FlowSim.SCR = Class.forName("mg.turbobot.TurboBotService$Screen");
        FlowSim.ITM = Class.forName("mg.turbobot.TurboBotService$Item");

        String[][] cases = {
            {"photo", "publication photo : coeur « J'aime » en bas, a gauche de Commenter"},
            {"photoLabelCount", "publication photo : « J'aime, 1,2 k »"},
            {"reel", "reel / video : coeur « J'aime » dans la colonne de droite"},
            {"reelCountLabel", "reel : « J'aime, 12,3 k » dans la colonne de droite"},
        };
        for (String[] c : cases) {
            setup(c[0]);
            long dt = run();
            ck("[" + c[0] + "] " + c[1] + " : fait", done() && !aborted());
            ck("[" + c[0] + "] un seul appui sur le coeur (" + heartTaps + ")", heartTaps == 1);
            ck("[" + c[0] + "] aucun autre appui (" + otherTaps + "), aucun glissement (" + swipes + ")", otherTaps == 0 && swipes == 0);
            ck("[" + c[0] + "] J'aime bien actif a la fin", liked);
        }
        // coeur SANS libelle : devine par sa position, UN SEUL appui (jamais de 2e : il retirerait le J'aime)
        for (String m : new String[]{"reelNoLabel", "photoNoLabel"}) {
            setup(m);
            run();
            ck("[" + m + "] coeur sans libelle : fait", done() && !aborted());
            ck("[" + m + "] un seul appui (" + heartTaps + "), J'aime actif", heartTaps == 1 && liked);
            ck("[" + m + "] aucun appui ailleurs (" + otherTaps + ")", otherTaps == 0);
        }
        // photo dont la barre est sous le bord : on descend, puis on aime
        setup("photoBelow");
        run();
        if (System.getenv("DBG") != null) { System.out.println(Sim.actions); java.util.List<String> ll = FlowSim.logLines(); for (int i = Math.max(0, ll.size() - 12); i < ll.size(); i++) System.out.println("LOG " + ll.get(i)); }
        ck("[photoBelow] barre sous le bord : defilement (" + swipes + ") puis J'aime (coeur " + heartTaps + ", autres " + otherTaps + ", fait " + done() + ", annule " + aborted() + ", aime " + liked + ")", done() && !aborted() && swipes >= 1 && heartTaps == 1 && liked);
        // reel sans coeur lisible : JAMAIS de glissement (changerait de video), double appui en dernier recours
        setup("reelNothing");
        run();
        ck("[reelNothing] aucun glissement sur un reel (" + swipes + ")", swipes == 0);
        ck("[reelNothing] double appui en dernier recours, J'aime actif", doubleTaps == 1 && liked && done());
        setup("videoBlank");
        run();
        ck("[videoBlank] double appui en dernier recours", doubleTaps == 1 && liked && done() && !aborted());
        // v1.10.43 : libelle fixe (le coeur rouge s'appelle toujours « J'aime ») : UN SEUL appui, jamais de 2e qui retirerait le J'aime (video de l'utilisateur)
        setup("reelStatic");
        run();
        ck("[reelStatic] libelle fixe + compteur 53 -> 54 : un seul appui (" + heartTaps + "), J'aime actif, fait", heartTaps == 1 && liked && done() && !aborted());
        setup("reelStaticNoCount");
        run();
        ck("[reelStaticNoCount] libelle fixe sans compteur : un seul appui (" + heartTaps + "), J'aime actif, fait sans annuler", heartTaps == 1 && liked && done() && !aborted());
        // le 1er appui ne prend pas (compteur inchange) : UN nouvel appui, puis fait
        setup("reelStatic");
        dropTap = true;
        run();
        if (System.getenv("DBG") != null) { System.out.println(Sim.actions); for (String l : FlowSim.logLines()) System.out.println("LOG " + l); }
        ck("[reelStatic appui perdu] compteur inchange -> 2e appui (" + heartTaps + "), J'aime actif, fait", heartTaps == 2 && liked && done() && !aborted());
        // 2e visite du meme lien (la verification du site a echoue) : le coeur est DEJA actif mais s'appelle toujours « J'aime » -> aucun appui (sinon on le retire)
        setup("reelStaticNoCount");
        liked = true;
        FlowSim.set("likeTapped", true);
        run();
        ck("[reelStaticNoCount 2e visite] aucun appui (" + heartTaps + "), J'aime toujours actif, fait", heartTaps == 0 && liked && done());
        setup("reelStatic");
        liked = true;
        FlowSim.set("likeTapped", true);
        run();
        ck("[reelStatic 2e visite] aucun appui (" + heartTaps + "), J'aime toujours actif, fait", heartTaps == 0 && liked && done());
        // deja aime : jamais de 2e appui
        setup("reel");
        liked = true;
        run();
        if (System.getenv("DBG") != null) { System.out.println(Sim.actions); for (String l : FlowSim.logLines()) System.out.println("LOG " + l); }
        ck("[reel deja aime] aucun appui (coeur " + heartTaps + ", autres " + otherTaps + ", fait " + done() + ", annule " + aborted() + ")", heartTaps == 0 && otherTaps == 0 && done());

        // v1.10.43 : reseau / type DECOCHE dans le menu HUD : une tache de ce reseau deja ouverte est abandonnee (aucune action)
        setup("reel");
        Prefs pf = (Prefs) FlowSim.get("prefs");
        String TT = "com.zhiliaoapp.musically", IG = "com.instagram.android";
        FlowSim.set("curKind", 1);
        pf.setNetTt(true); pf.setKind("tt", 1, true);
        ck("[décoché] TikTok + abonnement coches : pas bloque", FlowSim.call("appNetBlocked", TT) == null);
        pf.setKind("tt", 1, false);
        ck("[décoché] TikTok « abonnement » décoché (réseau coché) : bloque", "tt".equals(FlowSim.call("appNetBlocked", TT)));
        FlowSim.set("curKind", 2);
        ck("[décoché] TikTok « abonnement » décoché mais tâche J'aime : pas bloque", FlowSim.call("appNetBlocked", TT) == null);
        pf.setNetTt(false);
        ck("[décoché] réseau TikTok décoché : bloque quel que soit le type", "tt".equals(FlowSim.call("appNetBlocked", TT)));
        FlowSim.set("curKind", 0);
        ck("[décoché] réseau TikTok décoché, type inconnu : bloque", "tt".equals(FlowSim.call("appNetBlocked", TT)));
        ck("[décoché] Instagram non touché par la décoche de TikTok", FlowSim.call("appNetBlocked", IG) == null);
        ck("[décoché] appli non sociale : jamais bloquée", FlowSim.call("appNetBlocked", "com.android.chrome") == null);
        pf.setNetTt(true); pf.setKind("tt", 1, true);
        // regles de texte
        String[] yes = {"J'aime", "J'aime, 1,2 k", "Aimer la vidéo", "J'aime ce reel", "Like reel", "Like", "J'aime la publication", "Me gusta"};
        for (String t : yes) ck("[regle] coeur reconnu : " + t, Rules.isLikeBtn(Rules.norm(t)));
        String[] no = {"Je n'aime plus", "J'aime déjà", "34 mentions J'aime", "Commenter", "Aimé", "Partager", "12,3 k", "Voir les 120 commentaires"};
        for (String t : no) ck("[regle] PAS un coeur : " + t, !Rules.isLikeBtn(Rules.norm(t)));
        ck("[regle] compteur", Rules.isCountText("12,3 k") && Rules.isCountText("345") && !Rules.isCountText("Commenter"));

        System.out.println("IgLikeSim : " + total + " verifications, " + fails + " echec(s)");
        System.exit(fails == 0 ? 0 : 1);
    }
}
