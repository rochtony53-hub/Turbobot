package mg.turbobot;

/** Verifie la reconnaissance des ecrans connus (textes releves sur les captures PR.SOCIAL / TurboAbonnes). Sans Android. */
public class RulesFlowTest {
    static int fails = 0, total = 0;
    static void ck(String name, boolean ok) { total++; if (!ok) { fails++; System.out.println("ECHEC : " + name); } }
    static String n(String s) { return Rules.norm(s); }

    public static void main(String[] a) {
        // ---- PR.SOCIAL : fenetre d'un abonnement (capture « Abonnement sur Instagram ») ----
        String[] prSheet = {"Récompense", "Ouvrez le profil et suivez-le", "Confirmez votre abonnement",
                "Nous vérifions nous-mêmes. Aucune capture d'écran n'est nécessaire."};
        for (String t : prSheet) {
            ck("PR fenetre : " + t, Rules.isPrSheetText(n(t)));
            ck("PR fenetre pas une preuve : " + t, !Rules.isProofText(n(t)));
            ck("PR fenetre pas un commentaire : " + t, !Rules.isPrComment(n(t)));
        }
        ck("PR abonnement = type 1", Rules.kindOf(n("Ouvrez le profil et suivez-le")) == 1);
        ck("PR Commencer", Rules.isStart(n("Commencer")));
        ck("PR ligne de liste n'est pas une fenetre", !Rules.isPrSheetText(n("Abonnement sur Instagram")) && !Rules.isPrSheetText(n("Commentaire sur Instagram")));
        ck("PR ligne de liste : titre", Rules.isPrRowTitle(n("Abonnement sur Instagram")));
        // ---- PR.SOCIAL : commentaire (jamais pris) ----
        ck("PR commentaire : texte de fenetre", Rules.isPrComment(n("Le texte apparaît une fois la tâche commencée")));
        ck("PR commentaire : titre de liste ignore", !Rules.isPrComment(n("Commentaire sur Instagram")));
        // ---- PR.SOCIAL : deja pris / autre tache en cours ----
        ck("deja pris", Rules.isHaveTaken(n("Vous avez déjà pris cette tâche")));
        ck("ouvrir mes taches", Rules.isOpenMyTasks(n("Ouvrir « Mes tâches »")));
        ck("autre tache en cours", Rules.isOtherRunning(n("Vous avez une autre tâche en cours")));
        ck("ouvrir l'autre tache", Rules.isOpenOther(n("Ouvrir l’autre tâche")));
        ck("autre tache : fenetre", Rules.isPrSheetText(n("Vous avez une autre tâche en cours")));
        // ---- Turbo : lignes ----
        ck("Turbo S'abonner", Rules.rowKind(n("S'abonner sur Instagram")) == 1);
        ck("Turbo Liker", Rules.rowKind(n("Liker sur Instagram")) == 2);
        ck("Turbo Commenter", Rules.rowKind(n("Commenter sur Instagram")) == 3);
        ck("Turbo TikTok : ligne connue mais autre reseau si Instagram choisi", Rules.rowKind(n("S'abonner sur TikTok")) == 1 && Rules.isOtherNetwork(n("S'abonner sur TikTok")));
        ck("Turbo YouTube refuse", Rules.isOtherNetwork(n("Regarder sur YouTube")));
        ck("Turbo Instagram jamais refuse", !Rules.isOtherNetwork(n("S'abonner sur Instagram")));
        ck("Récompense max n'est pas un reseau", !Rules.isOtherNetwork(n("Récompense max")));
        // ---- Turbo : fenetre de preuve (capture) ----
        ck("Turbo preuve : Ajouter une capture", Rules.isProofAdd(n("2. Ajouter une capture")));
        ck("Turbo preuve : Envoyer", Rules.isProofSend(n("Envoyer pour vérification")));
        ck("Turbo preuve : jointe", Rules.isProofAttached(n("Appuie pour changer")));
        ck("Turbo preuve : textes", Rules.isProofText(n("Montre que la tâche est faite")) && Rules.isProofText(n("Ton nom d'utilisateur est visible")) && Rules.isProofText(n("Plein écran, ni rognée ni modifiée")));
        ck("Turbo preuve n'est pas une tache inconnue", !Rules.isUnknownSheetText(n("Envoyer pour vérification")) && !Rules.isUnknownSheetText(n("Ajouter une capture")));
        ck("Turbo preuve : fenetre", Rules.isSheetText(n("Envoyer pour vérification")));
        ck("Turbo commentaire = type 3", Rules.kindOf(n("Ouvre la publication et écris ton propre commentaire depuis @jrt_vera")) == 3);
        ck("Turbo vérifier", Rules.isVerify(n("Vérifier mon abonnement")) && Rules.isVerify(n("Vérifier mon like")));
        ck("Turbo suivante", Rules.isNext(n("Tâche suivante")));
        ck("Turbo lien interdit", Rules.isBrokenLink(n("Le lien ne marche pas")) && Rules.isBrokenLink(n("Le lien ne fonctionne pas")));
        // ---- Selecteur de photos ----
        ck("picker : selection", Rules.isPickerSel(n("1 élément sélectionné")));
        ck("picker : OK", Rules.isOkBtn(n("OK")));
        ck("picker : camera / parcourir", Rules.isCameraTile(n("Caméra")) && Rules.isCameraTile(n("Parcourir")));
        // ---- Pages vides ----
        ck("page vide", Rules.isNoTasks(n("Aucune tâche pour le moment")) && Rules.isNoTasks(n("Repasse vers 08:08 UTC")));
        // ---- Instagram ----
        ck("like deja fait n'est pas un like a faire", !Rules.isLikeBtn(n("J'aime déjà")) && Rules.isLikedIg(n("J'aime déjà")));
        ck("suivre", Rules.isFollowBtn(n("Suivre")) && Rules.isFollowedText(n("Suivi(e)")));
        // ---- Montants ----
        ck("montant $", Rules.rewardOf("$0.0024") > 0);
        ck("montant n'est pas un @compte", Rules.rewardOf("@lyear60") < 0);
        // ---- Liens d'autres reseaux ----
        ck("lien TikTok", Rules.isOtherNetLink("tiktok.com/@abc/video/1") && Rules.isOtherNetLink("https://youtube.com/watch?v=1"));
        ck("lien Instagram", !Rules.isOtherNetLink("instagram.com/p/abc123/"));
        // ---- PR.SOCIAL : variante « Suivez-nous sur Instagram » / « Début » / « Consultez mon abonnement » ----
        ck("PR variante : titre", Rules.isPrRowTitle(n("Suivez-nous sur Instagram")) && !Rules.isPrRowTitle(n("Rejoindre Telegram")));
        ck("PR variante : restants", Rules.isPrPlaces(n("@ugc_by_vina· 4 655 restants")) && Rules.isPrPlaces(n("@sevincc.official· 80 840 restants")));
        ck("Turbo restantes n'est pas PR", !Rules.isPrPlaces(n("Profil · 699 restantes")));
        ck("PR variante : Début", Rules.isStart(n("Début · 0,0028 $")) && !Rules.isStart(n("Débuté")) && !Rules.isStart(n("Aujourd'hui")));
        ck("PR variante : Consultez mon abonnement", Rules.isVerify(n("Consultez mon abonnement")));
        ck("PR variante : textes de fenetre", Rules.isPrSheetText(n("Ouvrez le profil et abonnez-vous.")) && Rules.isPrSheetText(n("Nous le vérifions nous-mêmes. Aucune capture d'écran n'est nécessaire.")));
        ck("PR variante : genre de tache", Rules.kindOf(n("Ouvrez le profil et abonnez-vous.")) == 1 && Rules.kindOf(n("Consultez mon abonnement")) == 1);
        ck("PR variante : handle", Rules.prHandleOf(n("@ugc_by_vina· 4 655 restants")).equals("ugc_by_vina"));
        ck("Instagram autres langues", Rules.isFollowBtn(n("Seguir")) && Rules.isFollowBtn(n("S'abonner")) && Rules.isFollowedText(n("Siguiendo")) && Rules.isLikeBtn(n("Me gusta")));
        // ---- TikTok dans PR.SOCIAL ----
        ck("TikTok : titres de ligne", Rules.isPrRowTitle(n("Abonnement sur TikTok")) && Rules.isPrRowTitle(n("J’aime sur TikTok")) && !Rules.isPrRowTitle(n("Partage sur TikTok")));
        ck("TikTok : reseau de la ligne", Rules.rowNet(n("Abonnement sur TikTok")).equals("tt") && Rules.rowNet(n("Abonnement sur Instagram")).equals("ig"));
        ck("TikTok : sous-titre @compte · places", Rules.isPrPlaces(n("@Sirbody24 · places : 6")) && Rules.isPrPlaces(n("places : 2,369")));
        ck("TikTok : textes de fenetre", Rules.kindOf(n("Ouvrez le profil et suivez-le")) == 1 && Rules.kindOf(n("Ouvrez la publication et aimez-la")) == 2 && Rules.kindOf(n("Confirmez votre J’aime")) == 2);
        ck("TikTok : bouton Suivre sans Abonnement payant", Rules.isTtFollowBtn(n("Suivre")) && !Rules.isTtFollowBtn(n("Abonnement")) && !Rules.isTtFollowBtn(n("S'abonner")));
        ck("TikTok : coeur", Rules.isTtLikeNode(n("Aimer la vidéo. 34 mentions J'aime")) && !Rules.isTtLikeNode(n("Lire ou ajouter des commentaires")) && !Rules.isTtLikeNode(n("Partager la vidéo")));
        ck("TikTok : paquets", Rules.isTt("com.zhiliaoapp.musically") && Rules.isTt("com.zhiliaoapp.musically.go") && Rules.isTt("com.ss.android.ugc.trill") && !Rules.isTt("com.instagram.android"));
        Rules.net = "tt";
        ck("TikTok : lien du choix n'est pas un autre reseau", !Rules.isOtherNetLink("www.tiktok.com/@abc") && Rules.isLinkText("www.tiktok.com/@abc"));
        Rules.net = "ig";
        ck("Instagram choisi : lien TikTok = autre reseau", Rules.isOtherNetLink("www.tiktok.com/@abc"));
        // ---- TurboAbonnes + TikTok (1.9.1) ----
        ck("Turbo : lignes TikTok", Rules.rowKind(n("S'abonner sur TikTok")) == 1 && Rules.rowKind(n("Liker sur TikTok")) == 2 && Rules.isTurboRow(n("S'abonner sur TikTok")));
        ck("Turbo : jamais partage / profil", Rules.rowKind(n("Partager en story")) == 0 && Rules.rowKind(n("Profil")) == 0 && Rules.rowKind(n("Partager sur TikTok")) == 0);
        Rules.net = "tt";
        ck("Turbo TikTok choisi : TikTok n'est pas un autre reseau", !Rules.isOtherNetwork(n("S'abonner sur TikTok")) && Rules.isOtherNetwork(n("Regarder sur YouTube")));
        Rules.net = "ig";
        ck("Turbo Instagram choisi : TikTok = autre reseau", Rules.isOtherNetwork(n("S'abonner sur TikTok")));
        // ---- PR.SOCIAL : Recommencer / Revérifier / J'aime masqués (1.9.3) ----
        ck("Recommencer reconnu, pas Commencer", Rules.isRestartBtn(n("Recommencer")) && !Rules.isStart(n("Recommencer")) && !Rules.isRestartBtn(n("Commencer · $0.001")));
        ck("Tâche inactive", Rules.isTaskInactive(n("Cette tâche n’est plus active")));
        ck("Revérifier", Rules.isRecheck(n("Revérifier")) && Rules.isVerify(n("Revérifier")) && Rules.isVerify(n("Vérifier mon J’aime")));
        ck("J'aime masqués", Rules.isLikesHidden(n("Vos J’aime sur TikTok sont masqués")) && !Rules.isLikesHidden(n("J’aime sur TikTok")));
        // ---- v1.10.1 : tous les reseaux coches, connexion, Take a breath ----
        Rules.net = "all";
        ck("Reseaux Instagram+TikTok : aucun n'est un autre reseau", !Rules.isOtherNetwork(n("S'abonner sur TikTok")) && !Rules.isOtherNetwork(n("Liker sur Instagram"))
                && Rules.isOtherNetwork(n("Regarder sur YouTube")) && !Rules.isOtherNetLink("tiktok.com/@abc") && Rules.isOtherNetLink("youtube.com/watch/abc"));
        Rules.net = "ig";
        ck("Connexion TurboAbonnes", Rules.isLoginMarker(n("Bon retour parmi nous")) && Rules.isLoginMarker(n("Se connecter")) && Rules.isLoginMarker(n("Mot de passe"))
                && Rules.isLoginMarker(n("E-mail ou nom sur le site")) && !Rules.isLoginMarker(n("S'abonner sur TikTok")) && !Rules.isLoginMarker(n("Tâches sociales")));
        ck("Take a breath", Rules.isWaitBtn(n("Take a breath: next task in 1 s.")));
        // ---- v1.10.3 : X, Facebook, Prochaine tâche, TikTok Message ----
        ck("Prochaine tâche = suivante, pas l'attente", Rules.isNext(n("Prochaine tâche")) && Rules.isNext(n("Prochaine tâche →")) && !Rules.isNext(n("Prochaine tâche dans 5 s")) && !Rules.isNext(n("Ouvrir Mes tâches")));
        ck("Lignes X PR.SOCIAL", Rules.isPrRowTitle(n("Abonnement sur X")) && Rules.isPrRowTitle(n("J'aime sur X")) && Rules.isPrRowTitle(n("Suivez-nous sur X/Twitter"))
                && !Rules.isPrRowTitle(n("Abonnement sur Xyz")) && "x".equals(Rules.rowNet(n("Suivez-nous sur X/Twitter"))) && "x".equals(Rules.rowNet(n("Abonnement sur X")))
                && "ig".equals(Rules.rowNet(n("Abonnement sur Instagram"))) && "tt".equals(Rules.rowNet(n("J'aime sur TikTok"))));
        ck("Titres X : abonnement / like", Rules.isXFollowTitle(n("Abonnement sur X")) && Rules.isXLikeTitle(n("J'aime sur X")) && !Rules.isXLikeTitle(n("Abonnement sur X")));
        Rules.netX = false;
        ck("X decoche : lien x.com = autre reseau", Rules.isOtherNetLink("x.com/intersteller_x") && !Rules.isLinkText("x.com/intersteller_x"));
        Rules.netX = true;
        ck("X coche : lien x.com reconnu, netflix.com non", !Rules.isOtherNetLink("x.com/intersteller_x") && Rules.isLinkText("x.com/intersteller_x") && Rules.isLinkText("x.com/mediavault/s\u2026")
                && !Rules.isLinkText("netflix.com/abc") && !Rules.isOtherNetwork(n("Suivez-nous sur X/Twitter")));
        ck("X : boutons", Rules.isXFollowBtn("suivre") && Rules.isXFollowBtn("suivre @abc") && !Rules.isXFollowBtn("abonnements")
                && Rules.isXFollowed("abonné") && !Rules.isXFollowed("abonnés") && !Rules.isXFollowed("146 abonnements") && Rules.isXLiked("aimé"));
        Rules.netX = false;
        Rules.netFb = true;
        ck("Facebook Turbo : ligne S'abonner prise, Liker non", Rules.rowKind(n("S'abonner sur Facebook")) == 1 && Rules.isTurboRow(n("S'abonner sur Facebook"))
                && Rules.rowKind(n("Liker sur Facebook")) == 0 && !Rules.isOtherNetwork(n("S'abonner sur Facebook")) && "fb".equals(Rules.rowNet(n("S'abonner sur Facebook"))));
        ck("Facebook : lien reconnu", Rules.isLinkText("facebook.com/valentin.l\u2026") && !Rules.isOtherNetLink("facebook.com/valentin.l\u2026"));
        Rules.netFb = false;
        ck("Facebook decoche : autre reseau", Rules.isOtherNetwork(n("S'abonner sur Facebook")) && Rules.isOtherNetLink("facebook.com/abc") && !Rules.isLinkText("facebook.com/abc"));
        ck("Facebook : etats", Rules.isFbFollowBtn("suivre") && Rules.isFbFollowed("suivi(e)") && Rules.isFbFollowed("favoris") && !Rules.isFbFollowed("suivi(e)s")
                && Rules.isFbOptionsSheet("ne plus suivre") && Rules.isFbOptionsSheet("par défaut"));
        ck("Packages X / Facebook", Rules.isX("com.twitter.android") && Rules.isFb("com.facebook.katana") && Rules.isSocial("com.facebook.lite") && !Rules.isSocial("com.google.android.apps.photos"));
        ck("TikTok : bouton Message", Rules.isTtMessageBtn("message") && !Rules.isTtMessageBtn("messages privés"));
        ck("Commenter sur X (PR.SOCIAL)", Rules.isXCommentTitle(n("Commenter sur X")) && Rules.isPrRowTitle(n("Commenter sur X")) && "x".equals(Rules.rowNet(n("Commenter sur X")))
                && !Rules.isXCommentTitle(n("Commenter sur Instagram")) && Rules.isPrCommentSheet(n("Copiez le commentaire")));
        System.out.println("RulesFlow : " + total + " verifications, " + fails + " echec(s)");
        if (fails > 0) System.exit(1);
    }
}
