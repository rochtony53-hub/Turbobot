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
        ck("TikTok : coeur rouge (deja aime) / blanc", Rules.isTtLikedNode(n("Retirer le J'aime. 15 K mentions J'aime")) && Rules.isTtLikedNode(n("Unlike video")) && !Rules.isTtLikedNode(n("Aimer la vidéo. 15 K mentions J'aime")) && !Rules.isTtLikedNode(n("Partager la vidéo")) && Rules.isTtHeartNode(n("Retirer le J'aime. 15 K mentions J'aime")) && Rules.isTtHeartNode(n("Aimer la vidéo. 15 K mentions J'aime")));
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
        // v1.10.40 : bouton du toast X apres l'envoi d'une reponse
        ck("Toast X : « voir le post » / « voir la publication » / « voir le tweet » / « view post »", Rules.isXToastView("voir le post", false) && Rules.isXToastView("voir la publication", false)
                && Rules.isXToastView("voir le tweet", false) && Rules.isXToastView("view post", false) && Rules.isXToastView("voir la réponse", false) && Rules.isXToastView("voir le post.", false));
        ck("Toast X : texte combine « votre réponse a été envoyée. voir le post »", Rules.isXToastView("votre réponse a été envoyée. voir le post", false) && Rules.isXToastView("votre post a ete envoye voir le post", true));
        ck("Toast X : mots seuls (voir / view / afficher) seulement en bas de l'ecran", Rules.isXToastView("voir", true) && Rules.isXToastView("view", true) && Rules.isXToastView("afficher", true)
                && !Rules.isXToastView("voir", false) && !Rules.isXToastView("view", false) && !Rules.isXToastView("afficher", false));
        ck("Toast X : jamais pour d'autres textes (voir plus, voir les réponses, partager, répondre, ne plus suivre...)", !Rules.isXToastView("voir plus", true) && !Rules.isXToastView("voir les réponses", true)
                && !Rules.isXToastView("afficher plus de réponses", true) && !Rules.isXToastView("partager", true) && !Rules.isXToastView("répondre", true) && !Rules.isXToastView("ne plus suivre", true)
                && !Rules.isXToastView("", true) && !Rules.isXToastView(null, true) && !Rules.isXToastView("le lien ne marche pas", true) && !Rules.isXToastView("preview le post", false));
        ck("Packages X / Facebook", Rules.isX("com.twitter.android") && Rules.isFb("com.facebook.katana") && Rules.isSocial("com.facebook.lite") && !Rules.isSocial("com.google.android.apps.photos"));
        ck("TikTok : bouton Message", Rules.isTtMessageBtn("message") && !Rules.isTtMessageBtn("messages privés"));
        ck("Commenter sur X (PR.SOCIAL)", Rules.isXCommentTitle(n("Commenter sur X")) && Rules.isPrRowTitle(n("Commenter sur X")) && "x".equals(Rules.rowNet(n("Commenter sur X")))
                && !Rules.isXCommentTitle(n("Commenter sur Instagram")) && Rules.isPrCommentSheet(n("Copiez le commentaire")));
        // ---- v1.10.9 : capture jointe PR.SOCIAL, titres connus / inconnus ----
        ck("PR capture jointe : Changer / fichier / taille", Rules.isProofFileHint("changer") && Rules.isProofFileHint("screenshot_2026-12-15...") && Rules.isProofFileHint("532 ko")
                && Rules.isProofFileHint("1.2 mo") && !Rules.isProofFileHint("changer de compte") && !Rules.isProofFileHint("annuler la tâche"));
        ck("PR : J'aime X / TikTok connus, commentaire Instagram inconnu", Rules.isPrRowTitle(n("J'aime sur X")) && Rules.isPrRowTitle(n("J'aime sur TikTok"))
                && !Rules.isPrRowTitle(n("Commentaire sur Instagram")) && !Rules.isPrRowTitle(n("Commentaire sur TikTok")) && !Rules.isPrRowTitle(n("Vue sur YouTube")));
        ck("PR : titre en cours X like = reseau x", "x".equals(Rules.rowNet(n("J'aime sur X"))) && "tt".equals(Rules.rowNet(n("J'aime sur TikTok"))));
        ck("PR : bouton Ajouter / titre Ajoutez", Rules.isProofAdd(n("Ajouter une capture d'écran")) && Rules.isProofAdd(n("Ajoutez une capture d'écran"))
                && !Rules.isProofAdd(n("Nous vérifions nous-mêmes. Aucune capture d'écran n'est nécessaire.")) && !Rules.isProofText(n("Confirmez votre J'aime")));
        // ---- v1.10.9 : liste blanche stricte : seules les taches connues sont prises (YouTube, Bilibili, Snapchat... jamais) ----
        String[] inconnues = {"Abonnement sur YouTube", "Abonnement sur Bilibili", "Abonnement sur Snapchat", "J'aime sur YouTube", "Vue sur YouTube", "Commentaire sur Instagram",
                "Commentaire sur TikTok", "Partage sur X", "Repost sur X", "Abonnement sur Telegram", "Abonnement sur Threads", "Rejoindre Discord", "Abonnement sur Facebook",
                "J'aime sur Facebook", "Abonnement sur Twitch"};
        for (String u : inconnues) ck("PR liste blanche : « " + u + " » jamais prise", !Rules.isPrRowTitle(n(u)));
        String[] connues = {"Abonnement sur Instagram", "J'aime sur Instagram", "Abonnement sur TikTok", "J'aime sur TikTok", "Abonnement sur X", "J'aime sur X", "Commenter sur X"};
        for (String k : connues) ck("PR liste blanche : « " + k + " » prise", Rules.isPrRowTitle(n(k)));
        String[] turboInconnues = {"S'abonner sur YouTube", "S'abonner sur Snapchat", "S'abonner sur Bilibili", "Liker sur YouTube", "Liker sur Facebook", "Regarder sur YouTube", "Partager en story"};
        for (String u : turboInconnues) ck("Turbo liste blanche : « " + u + " » jamais prise", !Rules.isTurboRow(n(u)));
        String[] turboConnues = {"S'abonner sur Instagram", "Liker sur Instagram", "S'abonner sur TikTok", "Liker sur TikTok", "S'abonner sur Facebook"};
        for (String k : turboConnues) ck("Turbo liste blanche : « " + k + " » prise", Rules.isTurboRow(n(k)));
        // ---- v1.10.11 : tous les reseaux du tableau de bord PR.SOCIAL : seuls Instagram, TikTok et X sont pris ----
        String[] reseaux = {"MAX", "Snapchat", "LinkedIn", "SoundCloud", "GitHub", "VK", "Telegram", "Bluesky", "Bilibili", "Dzen", "Kwai", "Clapper", "Discord", "Twitch",
                "Facebook", "OK", "Kick", "Mastodon", "Likee", "Jaco", "Lemon8", "Pinterest", "Quora", "Threads", "YouTube", "Reddit", "Spotify", "WhatsApp"};
        String[] verbes = {"Abonnement sur ", "J'aime sur ", "Partage sur ", "Commentaire sur ", "Suivez-nous sur ", "Vue sur ", "Repost sur ", "Follow on ", "Like on "};
        int refus = 0;
        for (String r : reseaux) for (String v : verbes) { if (Rules.isPrRowTitle(n(v + r))) { refus++; ck("PR reseau inconnu pris par erreur : " + v + r, false); } }
        ck("PR : 28 reseaux x 9 verbes : aucun pris (" + refus + " pris)", refus == 0);
        String[] ig = {"Partage sur Instagram", "Commentaire sur Instagram", "Partage en story sur Instagram", "Vue sur Instagram", "Commentaire sur TikTok", "Partage sur TikTok", "Repost sur X", "Partage sur X"};
        for (String u : ig) ck("PR : « " + u + " » jamais prise", !Rules.isPrRowTitle(n(u)));
        // ---- geometrie de la fenetre (coordonnees des captures d'ecran du telephone, 1080 px de large) ----
        ck("Fenetre J'aime TikTok (avant Commencer) : titre connu",
                Rules.prSheetState(new String[]{"abonnement sur tiktok", "places : 65", "commentaire sur tiktok", "j'aime sur tiktok", "récompense", "compte", "places restantes"},
                        new int[]{828, 877, 1010, 1140, 1298, 1298, 1298}, 1f) == 1);
        ck("Fenetre J'aime X (en cours) : titre connu",
                Rules.prSheetState(new String[]{"x (twitter)", "3 tâches · @tonnylyear", "j'aime sur x", "en cours", "@dpaintly", "récompense", "compte", "début"},
                        new int[]{720, 772, 707, 775, 775, 901, 901, 901}, 1f) == 1);
        ck("Fenetre inconnue (Commentaire sur Instagram) devant des lignes connues : INCONNUE",
                Rules.prSheetState(new String[]{"abonnement sur tiktok", "places : 65", "j'aime sur tiktok", "commentaire sur instagram", "récompense", "compte", "places restantes"},
                        new int[]{828, 877, 1010, 1140, 1298, 1298, 1298}, 1f) == 2);
        ck("Fenetre inconnue (Abonnement sur Snapchat, en cours) : INCONNUE",
                Rules.prSheetState(new String[]{"abonnement sur snapchat", "en cours", "récompense", "compte", "début"}, new int[]{707, 775, 901, 901, 901}, 1f) == 2);
        ck("Fenetre connue avec bandeau d'avertissement : jamais prise pour inconnue",
                Rules.prSheetState(new String[]{"abonnement sur instagram", "cette tâche n'est plus active", "récompense", "compte"}, new int[]{600, 810, 901, 901}, 1f) != 2);
        ck("Fenetre connue, ecran 1,5x plus grand : meme resultat",
                Rules.prSheetState(new String[]{"j'aime sur x", "en cours", "récompense", "compte"}, new int[]{1060, 1162, 1351, 1351}, 1.5f) == 1);
        ck("Tableau de bord (Accueil) : pas une fenetre de tache",
                Rules.prSheetState(new String[]{"disponible maintenant", "instagram", "64 tâches", "tiktok", "19 tâches"}, new int[]{500, 800, 920, 800, 920}, 1f) == 0);
        ck("Liste Tâches : pas une fenetre de tache", Rules.prSheetState(new String[]{"abonnement sur tiktok", "places : 65", "$0.004"}, new int[]{828, 877, 850}, 1f) == 0);
        // ---- v1.10.12 : Facebook sans bouton « Suivre » (menu ···) ----
        ck("Facebook : fenetre « Paramètres de suivi » (capture 13:01) reconnue", Rules.isFbOptionsSheet(n("Paramètres de suivi")) && Rules.isFbOptionsSheet(n("Par défaut")) && Rules.isFbOptionsSheet(n("Ne plus suivre")));
        ck("Facebook : un profil normal n'est pas une fenetre d'options", !Rules.isFbOptionsSheet(n("Suivi(e)")) && !Rules.isFbOptionsSheet(n("Suivre")) && !Rules.isFbOptionsSheet(n("Suggestions pour vous")) && !Rules.isFbOptionsSheet(n("Drynova")));
        ck("Puces reseau PR.SOCIAL reconnues", Rules.prChipNet(n("Tous")).equals("tous") && Rules.prChipNet(n("Instagram 40")).equals("ig") && Rules.prChipNet(n("TikTok")).equals("tt")
                && Rules.prChipNet(n("X 0")).equals("x") && Rules.prChipNet(n("X")).equals("x") && Rules.prChipNet(n("Instagram")).equals("ig"));
        ck("Puces : jamais une tache ni un titre", Rules.prChipNet(n("Abonnement sur Instagram")).isEmpty() && Rules.prChipNet(n("@melissaflentzeris · places : 100")).isEmpty()
                && Rules.prChipNet(n("Tous les réseaux")).isEmpty() && Rules.prChipNet(n("52 tâches sur 3 réseaux")).isEmpty() && Rules.prChipNet(n("J'aime sur X")).isEmpty()
                && Rules.prChipNet(n("40")).isEmpty() && Rules.prChipNet(n("+22")).isEmpty() && Rules.prChipNet(n("Mes tâches")).isEmpty() && Rules.prChipNet(n("Tâches")).isEmpty());
        ck("Desabonnement interdit", Rules.isUnfollowText(n("Ne plus suivre")) && Rules.isUnfollowText(n("Unfollow @bob")) && Rules.isUnfollowText(n("Se désabonner")) && !Rules.isUnfollowText(n("Suivre")) && !Rules.isUnfollowText(n("Suivi(e)")));
        ck("Ouvrir avec : cocher d'abord « Se souvenir de mon choix »", Rules.isOpenWithRemember(n("Se souvenir de mon choix")) && !Rules.isOpenWithRemember(n("Toujours")) && !Rules.isOpenWithRemember(n("Facebook")));
        ck("Ouvrir avec : « Toujours » = bouton apres le choix", Rules.isOpenWithAlways(n("Toujours")) && Rules.isOpenWithAlways(n("Always")) && !Rules.isOpenWithAlways(n("Une seule fois")));
        ck("Ouvrir avec : titre et choix Facebook (capture 9:28)", Rules.isOpenWithTitle(n("Ouvrir avec")) && Rules.isOpenWithApp(n("Facebook"), "fb") && !Rules.isOpenWithApp(n("Annuler"), "fb") && !Rules.isOpenWithApp(n("Se souvenir de mon choix"), "fb"));
        ck("Facebook : S'abonner = bouton de suivi", Rules.isFbFollowBtn("s'abonner") && Rules.isFbFollowBtn("suivre") && !Rules.isFbFollowBtn("ne plus suivre"));
        ck("Facebook : menu ··· : Suivre oui, Ne plus suivre non", Rules.isFbMenuFollow("suivre") && Rules.isFbMenuFollow("suivre valentin") && !Rules.isFbMenuFollow("ne plus suivre")
                && !Rules.isFbMenuFollow("suivre en retour") && !Rules.isFbMenuFollow("bloquer"));
        ck("Facebook : bouton ···", Rules.isFbMoreBtn("···") && Rules.isFbMoreBtn("plus d'options") && !Rules.isFbMoreBtn("voir tout") && !Rules.isFbMoreBtn("suivre"));
        // ---- v1.10.13 : capture : nom horodate (tout telephone), selecteur multi-langues ----
        java.util.Calendar cc = java.util.Calendar.getInstance(); cc.clear(); cc.set(2026, 11, 16, 5, 54, 52);
        long ref = cc.getTimeInMillis();
        ck("Capture Xiaomi : horodatage", Rules.parseShotStamp("screenshot_2026-12-16-05-54-52-062_com.android.chrome.jpg") == ref);
        ck("Capture Samsung : horodatage", Rules.parseShotStamp("screenshot_20261216_055452_chrome.jpg") == ref);
        ck("Capture Pixel : horodatage", Rules.parseShotStamp("screenshot_20261216-055452.png") == ref);
        ck("Capture : nom sans date = inconnu", Rules.parseShotStamp("photo de famille") == -1L && Rules.parseShotStamp("screenshot_2026-12-15…") == -1L && Rules.parseShotStamp("532 ko") == -1L);
        ck("Selecteur : OK / Ajouter / Add / Terminé", Rules.isOkBtn("ok") && Rules.isOkBtn("ajouter") && Rules.isOkBtn("add") && Rules.isOkBtn("done") && !Rules.isOkBtn("annuler") && !Rules.isOkBtn("ajouter une capture d'écran"));
        // v1.10.38 : video client (Samsung / Android 14+) : barre du bas « × 1  Prévisualiser  [OK] », OK a ~76 % de la hauteur
        ck("Selecteur bas : « Prévisualiser » reconnu", Rules.isPickerPreview(n("Prévisualiser")) && Rules.isPickerPreview("preview") && !Rules.isPickerPreview("previsualiser la photo suivante"));
        ck("Selecteur bas : OK en bas choisi (ligne de Prévisualiser)", Rules.chooseOk(new float[]{1640f}, 1640f, 2160f) == 0);
        ck("Selecteur bas : un « ouvrir » de la page derriere (haut) ne vole pas le OK du bas", Rules.chooseOk(new float[]{500f, 1640f}, 1640f, 2160f) == 1);
        ck("Selecteur classique : OK en haut, sans Prévisualiser (inchange)", Rules.chooseOk(new float[]{160f}, Float.NaN, 2160f) == 0 && Rules.chooseOk(new float[]{160f, 1900f}, Float.NaN, 2160f) == 0);
        ck("Selecteur : OK seulement en bas, sans Prévisualiser -> le plus bas", Rules.chooseOk(new float[]{1200f, 2000f}, Float.NaN, 2160f) == 1);
        ck("Selecteur : aucun OK -> -1", Rules.chooseOk(new float[]{}, Float.NaN, 2160f) == -1 && Rules.chooseOk(new float[]{}, 1640f, 2160f) == -1);
        ck("Selecteur : « 1 élément sélectionné » / « 1 selected » / « 1 sélectionné(s) »", Rules.isPickerSel("1 élément sélectionné") && Rules.isPickerSel("1 selected") && Rules.isPickerSel("1 item selected")
                && Rules.isPickerSel("1 sélectionné(s)") && Rules.isPickerSel("sélectionné : 1") && !Rules.isPickerSel("sélectionner des photos"));
        ck("Selecteur : applis galerie de tout fabricant", Rules.isPickerPkg("com.miui.gallery") && Rules.isPickerPkg("com.sec.android.gallery3d") && Rules.isPickerPkg("com.google.android.apps.photos")
                && Rules.isPickerPkg("com.android.documentsui") && Rules.isPickerPkg("com.google.android.providers.media.module") && !Rules.isPickerPkg("com.facebook.katana") && !Rules.isPickerPkg("com.twitter.android"));
        // ---- v1.10.14 : « DÉBUT » (en-tete de champ) n'est PAS « Commencer » ; boutons Annuler ----
        ck("« DÉBUT » seul n'est pas un bouton Commencer", !Rules.isStart(n("DÉBUT")) && !Rules.isStart(n("Début")) && Rules.isBareStart(n("DÉBUT")));
        ck("« Début · 0,0028 $ » reste un bouton Commencer", Rules.isStart(n("Début · 0,0028 $")) && Rules.isStart(n("Commencer · $0.001")) && !Rules.isStart(n("Débuté")));
        ck("Annuler la tâche / Annuler cette tâche = bouton", Rules.isCancelTask(n("Annuler la tâche")) && Rules.isCancelTask(n("Annuler cette tâche")) && Rules.isCancelTask(n("Annuler tâche")));
        ck("« Annuler cette tâche ? » (titre de confirmation) n'est pas un bouton", !Rules.isCancelTask(n("Annuler cette tâche ?")));
        ck("Confirmation : Oui, annuler / Oui, l'annuler ; Garder la tâche", Rules.isConfirmCancel(n("Oui, annuler")) && Rules.isConfirmCancel(n("Oui, l'annuler")) && Rules.isKeep(n("Garder la tâche")));
        ck("Quitter / Quitté / Fermer ne sont jamais des boutons d'annulation", !Rules.isCancelTask(n("Quitter")) && !Rules.isCancelTask(n("Quitté")) && !Rules.isConfirmCancel(n("Quitter")));
        // ---- v1.10.32 : Instagram « Suivre » avant « S'abonner » (abonnement payant) ----
        ck("« S'abonner » reconnu comme mot d'abonnement ; « Suivre » non", Rules.isSubscribeWord(n("S'abonner")) && Rules.isSubscribeWord(n("S\u2019abonner")) && !Rules.isSubscribeWord(n("Suivre")));
        ck("S'abonner et Suivre restent des boutons de suivi (profil ordinaire)", Rules.isFollowBtn(n("S'abonner")) && Rules.isFollowBtn(n("Suivre")));
        ck("Page d'abonnement payant reconnue", Rules.isIgSubPage(n("Abonnement à ceia_tattoo")) && Rules.isIgSubPage(n("Contenu exclusif")) && Rules.isIgSubPage(n("Essai gratuit pendant 14 jours")));
        ck("Erreur Google Play reconnue", Rules.isIgSubError(n("Une erreur s'est produite")) && Rules.isIgSubError(n("Assurez-vous de votre connexion à Google Play et réessayez. Code d'erreur : 4")));
        ck("Profil ordinaire : pas pris pour une page d'abonnement", !Rules.isIgSubPage(n("Suivre")) && !Rules.isIgSubPage(n("Envoyer un message")) && !Rules.isIgSubPage(n("publications")) && !Rules.isIgSubError(n("Suivi(e) par aafiraafiifah")));
        // v1.10.33 : page « Tâches » TurboAbonnes reconnue meme sans « Tous les réseaux »
        ck("Bandeau « Limite horaire » = liste des tâches", Rules.isTurboListExtra(n("Limite horaire atteinte sur @dero.lyear pour les tâches « like » : la suite à partir de 11:23. Cela protège ton compte.")));
        ck("Barre cadeau « Touche pour en profiter »", Rules.isTurboListExtra(n("50 abonnés : prêt … Touche pour en profiter")) == false && Rules.isTurboListExtra(n("Touche pour en profiter")));
        ck("« 14 tâches » / « · 14 tâches » reconnus", Rules.isTurboListExtra(n("14 tâches")) && Rules.isTurboListExtra(n("· 14 tâches")) && Rules.isTurboListExtra(n("1 tâche")));
        ck("« Aucune tâche pour le moment » reconnu", Rules.isTurboListExtra(n("Aucune tâche pour le moment")));
        ck("Portefeuille / Mes tâches / Tâches ne sont PAS la liste", !Rules.isTurboListExtra(n("Portefeuille")) && !Rules.isTurboListExtra(n("Mes tâches")) && !Rules.isTurboListExtra(n("Tâches")) && !Rules.isTurboListExtra(n("Accueil")));
        ck("En-tête de liste toujours reconnu", Rules.isTurboListHead(n("Tous les réseaux · 14 tâches")) && Rules.isTurboListHead(n("Tous les types")) && Rules.isTurboListHead(n("Meilleure récompense")));
        // v1.10.34 : PR.SOCIAL « Aucune capture d'écran n'est nécessaire » = jamais de preuve par capture
        // ---- v1.10.35 : horodatage de la page « Post » de MA reponse ----
        ck("horodatage + vues", Rules.stampMinutes(n("20:55 • 18 déc. 26 • 1,6 k vues")) == 20 * 60 + 55 && Rules.stampDay(n("20:55 • 18 déc. 26 • 1,6 k vues")) == 18);
        ck("horodatage fr", Rules.stampMinutes(n("20:55 • 18 déc. 26")) == 20 * 60 + 55);
        ck("horodatage en pm", Rules.stampMinutes(n("8:55 PM · Dec 18, 2026")) == 20 * 60 + 55);
        ck("horodatage 12 am", Rules.stampMinutes(n("12:05 AM · Dec 18, 2026")) == 5);
        ck("pas un horodatage : compteur", Rules.stampMinutes(n("1,6m")) < 0 && Rules.stampMinutes(n("503")) < 0);
        ck("pas un horodatage : duree d'une video", Rules.stampMinutes(n("0:35")) < 0);
        ck("jour fr", Rules.stampDay(n("20:55 • 18 déc. 26")) == 18);
        ck("maintenant : meme minute et meme jour", Rules.stampIsNow(n("20:55 • 18 déc. 26"), 20 * 60 + 56, 18, 8));
        ck("pas maintenant : 20 min plus tot", !Rules.stampIsNow(n("20:35 • 18 déc. 26"), 20 * 60 + 56, 18, 8));
        ck("pas maintenant : autre jour", !Rules.stampIsNow(n("20:55 • 17 déc. 26"), 20 * 60 + 56, 18, 8));
        ck("minuit : 23:58 (18) vu a 00:02 (19)", Rules.stampIsNow(n("23:58 • 18 déc. 26"), 2, 19, 8));
        ck("minuit : 23:58 (17) pas a 00:02 (19)", !Rules.stampIsNow(n("23:58 • 17 déc. 26"), 2 + 1440 - 1440, 19, 3));
        ck("« Aucune capture d'écran n'est nécessaire » reconnu", Rules.isNoCaptureNeeded(n("Nous vérifions nous-mêmes. Aucune capture d’écran n’est nécessaire.")));
        ck("Fiche qui EXIGE une capture : pas « sans capture »", !Rules.isNoCaptureNeeded(n("Ajoutez une capture d'écran qui montre que la tâche est faite")) && !Rules.isNoCaptureNeeded(n("Appuie pour changer")) && !Rules.isNoCaptureNeeded(n("Envoyer pour vérification")));
        ck("Pied de liste « 1–10 sur 65 » reconnu (liste PR.SOCIAL sans entête visible)", Rules.isPageInfo(n("1–10 sur 65")) && !Rules.isPageInfo(n("Portefeuille")));
        ck("« Suivre quand même » reconnu, « Annuler » jamais", Rules.isFollowAnyway(n("Suivre quand même")) && Rules.isFollowAnyway(n("Follow anyway")) && !Rules.isFollowAnyway(n("Annuler")) && !Rules.isFollowAnyway(n("Suivre")));
        ck("Profil restreint (20 ans) reconnu", Rules.isRestricted(n("Profil restreint")) && Rules.isRestricted(n("Vous devez avoir au moins 20 ans pour voir ce profil")) && Rules.isRestricted(n("You must be at least 18 years old to view this profile")));
        ck("Profil normal : pas « restreint »", !Rules.isRestricted(n("817 publications 218 K followers")) && !Rules.isRestricted(n("Suivre")) && !Rules.isRestricted(n("Restreindre")));
        System.out.println("RulesFlow : " + total + " verifications, " + fails + " echec(s)");
        if (fails > 0) System.exit(1);
    }
}
