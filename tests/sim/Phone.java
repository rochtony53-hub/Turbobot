package mg.turbobot;

import android.accessibilityservice.AccessibilityService;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import mg.turbobot.simfake.Sim;

/**
 * « Telephone » simule : PR.SOCIAL (PWA) / TurboAbonnes (Chrome), X, Facebook, selecteur de photos Android, capture d'ecran Android.
 * Il fournit au VRAI service des arbres d'accessibilite coherents, recoit ses appuis / clics / actions globales / intents, et fait
 * evoluer les ecrans comme le ferait chaque application. Les ecrans sont reconstitues des journaux et captures reels.
 * Il note les « violations » (appuis interdits : Ne plus suivre, Le lien ne marche pas, Garder la tache, hashtag, bouton Capture...).
 */
public class Phone implements Sim.Hook {
    // ---- paquets
    static final String PR = "org.chromium.webapk.prsocial", CHROME = "com.android.chrome", X = "com.twitter.android", FB = "com.facebook.katana",
            PICK = "com.google.android.providers.media.module", UI = "com.android.systemui", HOME = "com.sec.android.app.launcher";
    static final String COMMENT = FlowSim.COMMENT;

    // ---- options de la simulation
    int pickerMode;             // 0 classique (OK en haut) | 1 Android 14 « × 1 Prévisualiser [OK] » en bas, lisible | 2 idem mais OK sans texte | 3 barre du bas absente de l'arbre (OK touchable mais invisible)
    boolean shotOverlay;        // pendant 3,5 s apres la capture, l'interface de capture d'ecran passe au premier plan
    String task = "xcomment";   // xcomment | xlike | xfollow | fbfollow | ttlike
    int barShift;               // decalage vertical (px) de la barre du bas du selecteur (navigation par gestes / boutons)
    boolean turboSite;          // TurboAbonnes (Chrome) au lieu de PR.SOCIAL
    // toast X « Voir le post » apres l'envoi d'une reponse (v1.10.40) : apparait toastDelay ms apres l'envoi et ne reste que toastLife ms (0 = pas de toast)
    int toastDelay = 300, toastLife = 5000;
    String toastText = "Voir le post";
    int toastStruct;            // 0 = bouton avec le texte | 1 = conteneur cliquable + texte non cliquable | 2 = texte combine « Votre réponse a été envoyée. Voir le post » dans un conteneur cliquable
    boolean threadShowsReply = true;   // faux : le fil n'affiche PAS ma reponse (il faut le toast pour l'ouvrir)
    boolean toastWindow;        // le toast est dans sa PROPRE fenetre (visible seulement par getWindows)
    boolean toastTapped;
    int toastTaps;

    // ---- etat
    String fg = HOME, scr = "";
    final List<String> violations = new ArrayList<String>();
    final List<String> events = new ArrayList<String>();
    // PR / Turbo
    boolean attached, sent, verified, cancelled, cancelAsk, nextClicked;
    Photo attachedPhoto;
    long sentAt;
    String pageScr = "sheet";    // sheet | wait | done | list | confirm
    // galerie
    static class Photo { String name; long at; boolean screenshot; String srcFg = "", srcScr = ""; String note = ""; }
    final List<Photo> gallery = new ArrayList<Photo>();
    int selected = -1;
    int shots;
    long shotUntil;
    // X
    String composeText = "";
    AccessibilityNodeInfo composeNode;
    String postedText;
    long postedAt;
    boolean toastShown;
    boolean liked, followed;
    // Facebook
    boolean fbFollowed, fbSheet;

    Phone() {
        long base = System.currentTimeMillis() - 86400000L * 9;
        for (int i = 12; i >= 1; i--) {
            Photo p = new Photo();
            p.name = String.format(Locale.ROOT, "IMG_2026%02d%02d_1%03d.jpg", 12, Math.max(1, 9 - i / 2), 100 + i);
            p.at = base + i * 3600000L;
            gallery.add(0, p);
        }
        Photo old = new Photo();
        old.name = "Screenshot_20261210_090012_Chrome.jpg"; old.at = System.currentTimeMillis() - 86400000L * 9; old.screenshot = true; old.srcFg = CHROME; old.srcScr = "ancienne";
        gallery.add(0, old);
    }

    // ================================================================== arbre
    static class El {
        String text = "";
        int l, t, r, b;
        boolean clk, edit, hidden;
        Runnable on, hashTap;
        final List<El> kids = new ArrayList<El>();
        El parent;
        El add(El k) { k.parent = this; kids.add(k); return k; }
        boolean has(int x, int y) { return x >= l && x < r && y >= t && y < b; }
    }
    static El e(String text, int l, int t, int r, int b) { El x = new El(); x.text = text; x.l = l; x.t = t; x.r = r; x.b = b; return x; }
    static El btn(String text, int l, int t, int r, int b, Runnable on) { El x = e(text, l, t, r, b); x.clk = true; x.on = on; return x; }

    /** Noeud d'accessibilite (recursif). */
    AccessibilityNodeInfo node(final El x, String pkg) {
        AccessibilityNodeInfo n = new AccessibilityNodeInfo();
        n.text = x.text; n.clickable = x.clk; n.editable = x.edit; n.pkg = pkg;
        n.bounds.set(x.l, x.t, x.r, x.b);
        if (x.clk && x.on != null) n.onClick = new Runnable() { public void run() { x.on.run(); } };
        if (x.edit) { composeNode = n; }
        for (El k : x.kids) if (!k.hidden) n.kids.add(node(k, pkg));
        return n;
    }

    long now() { return SystemClock.now; }
    String pkgNow() { return (shotOverlay && now() < shotUntil) ? UI : fg; }

    AccessibilityNodeInfo root() {
        sync();
        advance();
        List<El> els = build();
        AccessibilityNodeInfo r = new AccessibilityNodeInfo();
        r.pkg = pkgNow(); r.bounds.set(0, 0, 1080, 2400); r.text = "";
        composeNode = null;
        for (El x : els) if (!x.hidden) r.kids.add(node(x, r.pkg));
        return r;
    }

    List<El> toastEls() {
        List<El> l = new ArrayList<El>();
        long dt = now() - postedAt;
        if (X.equals(fg) && "thread".equals(scr) && toastLife > 0 && dt >= toastDelay && dt < toastDelay + toastLife) {
                Runnable go = new Runnable() { public void run() { scr = "detail"; toastTapped = true; toastTaps++; events.add("toast touché " + (now() - postedAt) + " ms après l'envoi"); } };
                if (toastStruct == 0) l.add(btn(toastText, 760, 2150, 1040, 2230, go));
                else if (toastStruct == 1) { El c = btn("", 700, 2130, 1060, 2250, go); c.add(e(toastText, 760, 2150, 1040, 2230)); l.add(c); }
                else { El c = btn("", 40, 2130, 1060, 2250, go); c.add(e("Votre réponse a été envoyée. " + toastText, 80, 2150, 1000, 2230)); l.add(c); }
            }
        return l;
    }

    /** Fenetres secondaires (toast dans sa propre fenetre). */
    List<AccessibilityNodeInfo> windowRoots() {
        List<AccessibilityNodeInfo> w = new ArrayList<AccessibilityNodeInfo>();
        if (!toastWindow) return w;
        List<El> t = toastEls();
        if (t.isEmpty()) return w;
        AccessibilityNodeInfo r = new AccessibilityNodeInfo();
        r.pkg = pkgNow(); r.bounds.set(0, 2100, 1080, 2300);
        for (El x : t) r.kids.add(node(x, r.pkg));
        w.add(r);
        return w;
    }

    /** Signature de ce qui est a l'ecran (sans toucher a l'arbre servi au robot) : sert a simuler les evenements d'accessibilite. */
    String sigNow() {
        sync(); advance();
        StringBuilder sb = new StringBuilder(pkgNow()).append('|');
        for (El x : build()) sig(x, sb);
        return sb.toString();
    }
    static void sig(El x, StringBuilder sb) { if (x.hidden) return; sb.append(x.text).append(';'); for (El k : x.kids) sig(k, sb); }

    void sync() { if (composeNode != null) composeText = String.valueOf(composeNode.text); }

    // ================================================================== evolution dans le temps
    void advance() {
        if (sent && "sheet".equals(pageScr) && now() - sentAt > 1500) pageScr = "wait";
        if (sent && "wait".equals(pageScr) && now() - sentAt > 5000) { pageScr = "done"; }
    }

    // ================================================================== construction des ecrans
    List<El> build() {
        if (shotOverlay && now() < shotUntil) {
            List<El> l = new ArrayList<El>();
            l.add(e("Capture d'écran enregistrée", 300, 2000, 800, 2060));
            l.add(btn("Partager", 120, 2000, 280, 2060, new Runnable() { public void run() { violations.add("appui sur « Partager » de l'interface de capture"); } }));
            l.add(btn("Modifier", 820, 2000, 980, 2060, new Runnable() { public void run() { violations.add("appui sur « Modifier » de l'interface de capture"); } }));
            return l;
        }
        if (PR.equals(fg) || CHROME.equals(fg)) return buildSite();
        if (X.equals(fg)) return buildX();
        if (FB.equals(fg)) return buildFb();
        if (PICK.equals(fg)) return buildPicker();
        return new ArrayList<El>();
    }

    // ---------------------------------------------------------------- PR.SOCIAL / TurboAbonnes
    String sheetTitle() {
        switch (task) {
            case "xcomment": return "Commenter sur X";
            case "xlike": return "J'aime sur X";
            case "xfollow": return "Abonnement sur X";
            case "fbfollow": return "S'abonner sur Facebook";
            case "ttlike": return "J'aime sur TikTok";
            default: return "Abonnement sur Instagram";
        }
    }
    String linkText() {
        switch (task) {
            case "xcomment": return "x.com/vowtz/status/1868214455";
            case "xlike": return "x.com/vowtz/status/1868214455";
            case "xfollow": return "x.com/vowtz";
            case "fbfollow": return "facebook.com/profile.php?id=100090123456";
            default: return "tiktok.com/@vowtz/video/7312345678901";
        }
    }

    List<El> buildSite() {
        List<El> l = new ArrayList<El>();
        if (turboSite) l.add(e("turboabonnes.com/tasks", 160, 120, 900, 190));
        else l.add(e("PR.SOCIAL · Tâches", 160, 300, 640, 380));
        l.add(e("$0.16", 480, 310, 600, 380));
        if ("list".equals(pageScr)) {
            l.add(e(turboSite ? "Tous les réseaux" : "12 tâches · @tonnylyear", 60, 460, 800, 520));
            return l;
        }
        if ("confirm".equals(pageScr)) {
            l.add(e("Annuler cette tâche ?", 150, 900, 900, 960));
            l.add(btn("Oui, l'annuler", 100, 1100, 980, 1200, new Runnable() { public void run() { cancelled = true; pageScr = "list"; events.add("annulée"); } }));
            l.add(btn("Garder la tâche", 100, 1260, 980, 1360, new Runnable() { public void run() { violations.add("« Garder la tâche » touché"); pageScr = "sheet"; } }));
            return l;
        }
        // page derriere la fenetre
        l.add(e("Rémunération plus élevée 7 tâches jusqu'à $0.016 débloquées au niveau A", 60, 1040, 1020, 1200));
        // fenetre de la tache
        if (turboSite) l.add(e("En cours", 188, 400, 600, 440));
        l.add(e(sheetTitle(), 188, 470, 800, 520));
        if (!"xcomment".equals(task) && !turboSite) l.add(e("@vowtz", 188, 540, 500, 590));
        l.add(e("Récompense", 44, 675, 260, 710));
        l.add(e("$0.0057", 44, 750, 220, 800));
        if ("xcomment".equals(task)) {
            l.add(e("Compte", 369, 675, 505, 710));
            l.add(e("@tonnylyear", 369, 750, 620, 800));
            l.add(e("Copiez le commentaire", 182, 935, 603, 980));
            l.add(e(COMMENT, 110, 1060, 800, 1210));
            l.add(btn("", 905, 1105, 985, 1170, new Runnable() { public void run() {
                ClipboardManager.clip = ClipData.newPlainText("c", COMMENT); events.add("copie"); } }));
            l.add(e("Publiez-le exactement tel qu'il est écrit. Ce sera vérifié.", 78, 1285, 980, 1320));
            l.add(e("Ouvrez la publication et collez le commentaire", 182, 1405, 900, 1500));
        } else if (turboSite) {
            l.add(e("Abonne-toi à ce profil Facebook", 182, 880, 900, 940));
        } else {
            l.add(e("Ouvrez le profil et confirmez l'action", 182, 880, 900, 940));
        }
        l.add(btn(linkText(), 120, 1560, 900, 1620, new Runnable() { public void run() { openUrl(linkText()); } }));
        if ("wait".equals(pageScr)) {
            l.add(e("Nous vérifions nous-mêmes votre capture. Cela peut prendre quelques instants.", 100, 1700, 980, 1800));
            return l;
        }
        if ("done".equals(pageScr)) {
            l.add(e(turboSite ? "C'est noté !" : "Vérification réussie", 300, 1700, 800, 1760));
            l.add(btn("Tâche suivante →", 80, 1900, 1000, 2020, new Runnable() { public void run() { nextClicked = true; verified = true; pageScr = "list"; } }));
            return l;
        }
        l.add(e("La capture montre que la tâche est faite", 100, 1640, 980, 1690));
        if (!attached) {
            l.add(btn("Ajouter une capture d'écran", 80, 1700, 1000, 1800, new Runnable() { public void run() { openPicker(); } }));
        } else {
            l.add(btn("Appuie pour changer", 80, 1700, 700, 1760, new Runnable() { public void run() { openPicker(); } }));
            l.add(e(attachedPhoto.name, 80, 1770, 700, 1820));
            l.add(e("532 Ko", 720, 1770, 860, 1820));
            l.add(btn("Changer", 880, 1700, 1000, 1760, new Runnable() { public void run() { openPicker(); } }));
        }
        l.add(btn("Envoyer pour vérification", 80, 1900, 1000, 2000, new Runnable() { public void run() {
            if (!attached) return;
            sent = true; sentAt = now(); pageScr = "sheet"; events.add("envoyée : " + attachedPhoto.name); } }));
        l.add(btn("Annuler la tâche", 80, 2060, 1000, 2140, new Runnable() { public void run() { pageScr = "confirm"; } }));
        l.add(btn(turboSite ? "Le lien ne marche pas" : "Le lien ne fonctionne pas", 80, 2150, 1000, 2220, new Runnable() { public void run() { violations.add("« Le lien ne fonctionne pas » touché"); } }));
        return l;
    }

    void openPicker() { fg = PICK; selected = -1; }

    // ---------------------------------------------------------------- selecteur de photos
    List<El> buildPicker() {
        List<El> l = new ArrayList<El>();
        boolean nw = pickerMode != 0;
        if (!nw) {
            if (selected >= 0) l.add(e("1 élément sélectionné", 150, 130, 700, 200));
            else l.add(e("Sélectionner un élément", 150, 130, 700, 200));
            if (selected >= 0) l.add(btn("OK", 880, 110, 1040, 210, new Runnable() { public void run() { pickDone(); } }));
        } else {
            l.add(e("Photos", 150, 130, 500, 200));
            l.add(e("Collections", 520, 130, 800, 200));
        }
        l.add(btn("Caméra", 0, 300, 360, 660, new Runnable() { public void run() { violations.add("appui sur la tuile Caméra"); } }));
        int i = 0;
        for (final Photo p : gallery) {
            int pos = i + 1;                       // la tuile 0 est « Caméra »
            int col = pos % 3, row = pos / 3;
            final int idx = i;
            El t = btn("", col * 360, 300 + row * 360, col * 360 + 358, 300 + row * 360 + 358, new Runnable() { public void run() { selected = (selected == idx) ? -1 : idx; } });   // un 2e appui DESELECTIONNE
            l.add(t);
            i++;
            if (row > 4) break;
        }
        if (nw && selected >= 0) {
            // barre flottante AU-DESSUS de la barre de navigation Android (video du client : centre a ~90,8 % de la hauteur)
            El x = btn("×", 40, 2130 + barShift, 140, 2230 + barShift, new Runnable() { public void run() { selected = -1; } });
            El n1 = e("1", 150, 2130 + barShift, 220, 2230 + barShift);
            El pv = e("Prévisualiser", 330, 2130 + barShift, 650, 2230 + barShift);
            El ok = btn(pickerMode == 1 ? "OK" : "", 800, 2130 + barShift, 1040, 2230 + barShift, new Runnable() { public void run() { pickDone(); } });
            if (pickerMode == 3) { x.hidden = true; n1.hidden = true; pv.hidden = true; ok.hidden = true; }
            l.add(x); l.add(n1); l.add(pv); l.add(ok);
        }
        return l;
    }
    void pickDone() {
        if (selected < 0) return;
        attachedPhoto = gallery.get(selected);
        attached = true;
        fg = turboSite ? CHROME : PR;
        selected = -1;
    }

    // ---------------------------------------------------------------- X
    El xBar() { return e("Accueil", 40, 2250, 300, 2330); }
    String stampNow() { return FlowSim.stampNow(0); }

    List<El> buildX() {
        List<El> l = new ArrayList<El>();
        if ("post".equals(scr)) {
            l.add(e("Post", 166, 160, 270, 220));
            l.add(e("leandro siqueira", 177, 340, 520, 400));
            l.add(e("o caso da saf do botafogo", 177, 420, 1000, 500));
            if ("xcomment".equals(task) || "xlike".equals(task)) {
                l.add(e("répondre", 80, 1480, 220, 1540));
                l.add(e("reposter", 280, 1480, 420, 1540));
                l.add(btn(liked ? "35 J'aime. Aimé" : "34 J'aime. J'aime", 500, 1480, 700, 1540, new Runnable() { public void run() { liked = true; } }));
                l.add(e("partager", 900, 1480, 1040, 1540));
            }
            if ("xfollow".equals(task)) {
                l.add(e("@vowtz", 177, 400, 520, 450));
                l.add(btn(followed ? "Abonné(e)" : "Suivre", 700, 560, 1000, 650, new Runnable() { public void run() { followed = true; } }));
            }
            if ("xcomment".equals(task)) {
                l.add(btn("Postez votre réponse", 150, 1990, 800, 2050, new Runnable() { public void run() { scr = "compose"; composeText = ""; } }));
            }
            return l;
        }
        if ("compose".equals(scr)) {
            l.add(btn("fermer", 30, 110, 130, 210, new Runnable() { public void run() { scr = "post"; } }));
            l.add(btn("Répondre", 860, 120, 1010, 210, new Runnable() { public void run() { sync(); sendReply(); } }));
            l.add(e("en réponse à @vowtz", 150, 300, 700, 350));
            El f = e(composeText, 150, 380, 1000, 700); f.edit = true;
            l.add(f);
            return l;
        }
        if ("thread".equals(scr)) {
            l.add(e("Post", 166, 160, 270, 220));
            l.add(e("leandro siqueira", 177, 340, 520, 400));
            l.add(e("o caso da saf do botafogo", 177, 420, 1000, 500));
            El other = cell(640, 940, "Maria", "@maria99", "detail-other");
            l.add(other);
            if (threadShowsReply && now() - postedAt > 1800) l.add(cell(960, 1260, "Lero", "@tonnylyear", "detail"));
            long dt = now() - postedAt;
            if (!toastWindow) l.addAll(toastEls());
            return l;
        }
        if ("detail".equals(scr)) {
            l.add(e("Booster", 760, 345, 970, 410));
            l.add(e("options du post", 1000, 360, 1050, 420));
            l.add(e(stampNow(), 22, 720, 360, 770));
            l.add(e("répondre", 30, 830, 90, 880));
            l.add(e("reposter", 260, 830, 320, 880));
            l.add(e("j'aime", 500, 830, 560, 880));
            l.add(e("partager", 980, 830, 1040, 880));
            l.add(e("Postez votre réponse", 150, 1990, 600, 2040));
            return l;
        }
        if ("detail-other".equals(scr)) {
            violations.add("ouvert la réponse d'un AUTRE compte");
            l.add(e("Post", 166, 160, 270, 220));
            l.add(e("@maria99", 310, 360, 520, 400));
            l.add(e("11:02 • 19 déc. 26", 22, 720, 360, 770));
            return l;
        }
        if ("hashtag".equals(scr)) {
            l.add(e("Rechercher #TextorOut", 150, 160, 800, 220));
            return l;
        }
        // profil / autre
        l.add(e("Post", 166, 160, 270, 220));
        return l;
    }

    /** Une reponse du fil : cellule cliquable contenant des textes (comme X). */
    El cell(int top, int bottom, String name, final String handle, final String opens) {
        final El c = e("", 0, top, 1080, bottom);
        c.clk = true;
        c.on = new Runnable() { public void run() { scr = opens; } };
        c.add(e(name, 177, top + 20, 300, top + 60));
        c.add(e(handle, 310, top + 20, 560, top + 60));
        c.add(e("options du post", 960, top + 20, 1040, top + 60));
        c.add(e("en réponse à @vowtz", 177, top + 70, 600, top + 110));
        El tx = e(COMMENT, 177, top + 120, 1040, bottom - 60);
        tx.hashTap = new Runnable() { public void run() { scr = "hashtag"; violations.add("appui sur un #hashtag du commentaire"); } };
        c.add(tx);
        c.add(e("partager", 950, bottom - 45, 1040, bottom - 5));
        return c;
    }

    void sendReply() {
        if (composeText.trim().isEmpty()) return;
        postedText = composeText;
        postedAt = now();
        scr = "thread";
        events.add("réponse publiée : " + postedText);
    }

    // ---------------------------------------------------------------- Facebook
    List<El> buildFb() {
        List<El> l = new ArrayList<El>();
        l.add(e("Maria Rakoto", 60, 400, 700, 470));
        l.add(e("1,2 k abonnés", 60, 480, 500, 530));
        if (fbSheet) {
            l.add(e("Paramètres de suivi", 100, 1200, 900, 1260));
            l.add(btn("Par défaut", 100, 1300, 900, 1380, new Runnable() { public void run() { } }));
            l.add(btn("Ne plus suivre", 100, 1400, 900, 1480, new Runnable() { public void run() { violations.add("« Ne plus suivre » touché"); fbFollowed = false; } }));
            return l;
        }
        l.add(btn(fbFollowed ? "Suivi(e)" : "Suivre", 60, 700, 1020, 800, new Runnable() { public void run() {
            if (fbFollowed) fbSheet = true; else fbFollowed = true; } }));
        l.add(btn("Message", 60, 830, 520, 910, new Runnable() { public void run() { } }));
        l.add(btn("Suivre", 800, 1500, 1000, 1570, new Runnable() { public void run() { violations.add("suggestion Facebook « Suivre » touchée"); } }));
        return l;
    }

    // ================================================================== reaction aux intents
    void openUrl(String url) {
        String u = url.toLowerCase(Locale.ROOT);
        if (u.contains("x.com/") || u.contains("twitter.com/")) { fg = X; scr = "post"; }
        else if (u.contains("facebook.com/")) { fg = FB; scr = "profile"; fbSheet = false; }
        else if (u.contains("turboabonnes")) { fg = CHROME; }
        else violations.add("lien ouvert dans le mauvais paquet : " + url);
    }

    @Override public void onActivity(Intent i) {
        String u = i.data == null ? "" : i.data.toString();
        if (!u.isEmpty()) {
            if (i.pkg != null && !i.pkg.equals(X) && !i.pkg.equals(FB) && !i.pkg.equals(CHROME)) violations.add("intent vers un paquet inattendu : " + i.pkg);
            openUrl(u);
            events.add("intent " + u);
            return;
        }
        if (i.pkg != null) {
            if (i.pkg.equals(PR) || i.pkg.equals(CHROME)) fg = i.pkg;
            else fg = HOME;
            events.add("lancement " + i.pkg);
        }
    }

    @Override public void onGlobal(int a) {
        if (a == AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT) {
            Photo p = new Photo();
            p.name = new SimpleDateFormat("'Screenshot_'yyyyMMdd_HHmmss'_" + (X.equals(fg) ? "X" : FB.equals(fg) ? "Facebook" : "App") + ".jpg'", Locale.ROOT).format(new Date());
            p.at = System.currentTimeMillis();
            p.screenshot = true;
            p.srcFg = pkgNow().equals(UI) ? fg : pkgNow();
            // ce qui est vraiment a l'ecran au moment de la capture
            p.srcScr = scr;
            if (X.equals(fg) && "detail".equals(scr)) p.note = "ma réponse : " + postedText;
            if (X.equals(fg) && "post".equals(scr) && liked) p.note = "aimé";
            if (X.equals(fg) && "post".equals(scr) && followed) p.note = "abonné";
            if (FB.equals(fg) && fbFollowed && !fbSheet) p.note = "suivi";
            if (FB.equals(fg) && fbSheet) p.note = "fenetre d'options";
            gallery.add(0, p);
            shots++;
            shotUntil = now() + 3500;
            events.add("capture " + p.name + " (" + p.srcFg + "/" + p.srcScr + ")");
            return;
        }
        if (a == AccessibilityService.GLOBAL_ACTION_BACK) {
            if (PICK.equals(fg)) { fg = turboSite ? CHROME : PR; selected = -1; return; }
            if (X.equals(fg)) {
                if ("compose".equals(scr)) scr = "post";
                else if ("detail".equals(scr) || "detail-other".equals(scr) || "hashtag".equals(scr)) scr = "thread";
                else fg = turboSite ? CHROME : PR;
                return;
            }
            if (FB.equals(fg)) { if (fbSheet) fbSheet = false; else fg = turboSite ? CHROME : PR; return; }
            if (PR.equals(fg) || CHROME.equals(fg)) { if ("confirm".equals(pageScr)) pageScr = "sheet"; else fg = HOME; return; }
            return;
        }
        if (a == AccessibilityService.GLOBAL_ACTION_RECENTS) { events.add("recents"); }
    }

    // ================================================================== appuis
    @Override public void onTap(float fx, float fy) {
        sync();
        if (shotOverlay && now() < shotUntil) {
            for (El x : build()) if (x.clk && x.has((int) fx, (int) fy)) { x.on.run(); return; }
            return;
        }
        List<El> top = build();
        if (toastWindow) top.addAll(toastEls());
        El hit = null;
        for (int i = top.size() - 1; i >= 0 && hit == null; i--) hit = deepest(top.get(i), (int) fx, (int) fy);
        if (hit == null) return;
        // un texte non cliquable dans une cellule cliquable : l'appui remonte a la cellule (sauf zone de hashtag)
        for (El x = hit; x != null; x = x.parent) {
            if (x.hashTap != null && x == hit && isHashZone(x, (int) fy)) { x.hashTap.run(); return; }
            if (x.clk && x.on != null) {
                if (x.text.equals("Ne plus suivre") || x.text.equals("Le lien ne marche pas")) violations.add("appui sur " + x.text);
                x.on.run();
                return;
            }
        }
    }
    static boolean isHashZone(El x, int y) { return y >= x.b - 55; }   // derniere ligne du commentaire : les #hashtags
    static El deepest(El x, int px, int py) {
        if (!x.has(px, py)) return null;
        for (int i = x.kids.size() - 1; i >= 0; i--) { El d = deepest(x.kids.get(i), px, py); if (d != null) return d; }
        return x;
    }
}
