package mg.turbobot;

import java.util.Locale;

/** Regles de reconnaissance de texte, sans dependance Android (testables sur une JVM). */
final class Rules {
    private Rules() {}

    static final String IG_PKG = "com.instagram.android";
    static final String IG_LITE = "com.instagram.lite";
    /** Reseaux choisis : "all" (Instagram + TikTok, defaut), "ig" ou "tt". Mis a jour par le service a chaque cycle. */
    static volatile String net = "ig";
    /** v1.10.3 : X (PR.SOCIAL) et Facebook (TurboAbonnes) coches : mis a jour par le service a chaque cycle. */
    static volatile boolean netX = false, netFb = false;
    static final String X_LINK = ".*(^|[^a-z0-9])(x\\.com|twitter\\.com)/.*";
    static final String FB_LINK = ".*(^|[^a-z0-9])(facebook\\.com|fb\\.com|fb\\.watch|fb\\.me)/.*";
    /** TikTok, TikTok Lite, TikTok Asie... */
    static boolean isTt(String pkg) {
        return pkg != null && (pkg.startsWith("com.zhiliaoapp.musically") || pkg.startsWith("com.ss.android.ugc.trill") || pkg.startsWith("com.tiktok"));
    }
    static boolean isSocial(String pkg) { return isIg(pkg) || isTt(pkg) || isX(pkg) || isFb(pkg); }
    /** X (Twitter) et Facebook (appli classique ou Lite). */
    static boolean isX(String pkg) { return pkg != null && (pkg.equals("com.twitter.android") || pkg.equals("com.twitter.android.lite")); }
    /**
     * v1.10.40 : bouton d'action du toast X apres l'envoi d'une reponse (« Voir le post »...). Il ne reste que 1 a 2 s a l'ecran.
     * t = texte normalise (minuscules). Les libelles precis sont acceptes partout ; les mots seuls (« voir », « view », « afficher »)
     * seulement dans la moitie basse de l'ecran (low = vrai), la ou X affiche ce toast.
     */
    static boolean isXToastView(String t, boolean low) {
        if (t == null) return false;
        String s = t.trim().replace('\u00e9', 'e').replace('\u00e8', 'e').replace('\u00ea', 'e').replace('’', '\'');
        while (s.endsWith(".") || s.endsWith("!") || s.endsWith("\u2026")) s = s.substring(0, s.length() - 1).trim();
        if (s.isEmpty() || s.length() > 80) return false;
        String[] strong = {"voir le post", "voir la publication", "voir le tweet", "voir la reponse", "voir ma reponse", "voir votre reponse",
                "voir votre post", "view post", "view the post", "view reply", "view your post", "view your reply", "see post", "see reply"};
        for (String w : strong) {
            if (s.equals(w)) return true;
            if (s.endsWith(w) && s.length() > w.length() && !Character.isLetter(s.charAt(s.length() - w.length() - 1))) return true;
        }
        if (!low) return false;
        return s.equals("voir") || s.equals("view") || s.equals("afficher") || s.equals("see");
    }

    static boolean isFb(String pkg) { return pkg != null && (pkg.equals("com.facebook.katana") || pkg.equals("com.facebook.lite")); }
    /** Reseau d'une ligne de tache PR.SOCIAL : "tt" si le titre parle de TikTok, sinon "ig". */
    static String rowNet(String t) {
        if (t.contains("tiktok")) return "tt";
        if (t.contains("facebook")) return "fb";
        if (isXTitle(t) || t.contains("twitter") || t.matches(".*\\bsur x\\b.*")) return "x";
        return "ig";
    }
    private static boolean xStart(String t, String p) {
        if (!t.startsWith(p)) return false;
        if (t.length() == p.length()) return true;
        return !Character.isLetterOrDigit(t.charAt(p.length()));
    }
    /** PR.SOCIAL : « Abonnement sur X », « Suivez-nous sur X/Twitter ». */
    static boolean isXFollowTitle(String t) {
        return xStart(t, "abonnement sur x") || xStart(t, "suivez-nous sur x") || xStart(t, "suivez nous sur x") || xStart(t, "suivez sur x")
                || xStart(t, "abonnez-vous sur x") || xStart(t, "follow us on x") || xStart(t, "follow on x") || xStart(t, "subscription on x");
    }
    /** PR.SOCIAL : « J'aime sur X ». */
    static boolean isXLikeTitle(String t) {
        return xStart(t, "j'aime sur x") || xStart(t, "aimez sur x") || xStart(t, "aimez-nous sur x") || xStart(t, "like on x");
    }
    /** PR.SOCIAL : « Commenter sur X » (copier le texte, repondre sur X, capture). */
    static boolean isXCommentTitle(String t) {
        return xStart(t, "commenter sur x") || xStart(t, "commentaire sur x") || xStart(t, "comment on x") || xStart(t, "répondre sur x") || xStart(t, "repondre sur x");
    }
    static boolean isXTitle(String t) { return isXFollowTitle(t) || isXLikeTitle(t) || isXCommentTitle(t); }
    /** Bouton « Suivre » de l'appli X. */
    static boolean isXFollowBtn(String t) {
        return t.equals("suivre") || t.equals("follow") || t.equals("suivre en retour") || t.equals("follow back")
                || t.startsWith("suivre @") || t.startsWith("follow @");
    }
    static boolean isXFollowed(String t) {
        return t.equals("abonné") || t.equals("abonné(e)") || t.equals("following") || t.equals("suivi") || t.equals("suivi(e)")
                || t.equals("demande envoyée") || t.equals("pending") || t.equals("en attente")
                || t.startsWith("abonné @") || t.startsWith("following @") || t.startsWith("se désabonner") || t.startsWith("unfollow");
    }
    static boolean isXLiked(String t) { return t.equals("aimé") || t.equals("liked") || t.startsWith("aimé ") || t.startsWith("j'aime retiré") || t.startsWith("liked ")
            || t.contains("n'aime plus") || t.startsWith("retirer le j'aime") || t.startsWith("annuler le j'aime") || t.startsWith("unlike") || t.endsWith(". aimé") || t.endsWith(". liked"); }
    static boolean isXUnavailable(String t) {
        return t.contains("ce compte n'existe pas") || t.contains("this account doesn't exist") || t.contains("compte suspendu")
                || t.contains("account suspended") || t.contains("cette publication n'existe pas") || t.contains("this post is unavailable")
                || t.contains("cette page n'existe pas") || t.contains("hmm...this page doesn't exist");
    }
    /** Facebook : gros bouton « Suivre » du profil, etat « Suivi(e) » / « Favoris », feuille d'options du fil. */
    static boolean isFbFollowBtn(String t) { return t.equals("suivre") || t.equals("follow") || t.equals("suivre la page") || t.equals("follow page") || t.equals("s'abonner") || t.equals("s’abonner"); }
    /** Ligne « Suivre » du menu « ··· » d'un profil Facebook (« Suivre », « Suivre Prénom ») : jamais « Ne plus suivre ». */
    static boolean isFbMenuFollow(String t) { return t.equals("suivre") || t.equals("follow") || (t.startsWith("suivre ") && !t.startsWith("suivre en ")) || t.startsWith("follow "); }
    /** Bouton « ··· » (plus d'options) d'un profil Facebook. */
    static boolean isFbMoreBtn(String t) {
        return t.equals("···") || t.equals("…") || t.equals("...") || t.equals("\u2022\u2022\u2022") || t.equals("plus d'options") || t.equals("autres options") || t.equals("more options")
                || t.equals("options du profil") || t.equals("voir les options du profil") || t.equals("plus d’options") || t.equals("more") || t.equals("plus");
    }
    static boolean isFbFollowed(String t) {
        return t.equals("suivi(e)") || t.equals("suivi") || t.equals("favoris") || t.equals("abonné(e)") || t.equals("abonné") || t.equals("following")
                || t.equals("favorites") || t.equals("demande envoyée");
    }
    /** v1.10.17 : fenetre systeme « Ouvrir avec » et ses choix « Facebook ». */
    static boolean isOpenWithTitle(String t) { return t.equals("ouvrir avec") || t.equals("ouvrir avec :") || t.equals("open with") || t.equals("ouvrir avec…") || t.equals("ouvrir avec..."); }
    /** Case a cocher « Se souvenir de mon choix » (MIUI / Samsung...) : a cocher AVANT de choisir l'appli. */
    static boolean isOpenWithRemember(String t) { return t.startsWith("se souvenir de mon choix") || t.startsWith("remember my choice") || t.startsWith("mémoriser mon choix") || t.startsWith("memoriser mon choix"); }
    /** v1.10.24 : variante Android « pur » : boutons « Toujours » / « Always » qui apparaissent APRES le choix d'une appli. */
    static boolean isOpenWithAlways(String t) { return t.equals("toujours") || t.equals("always") || t.equals("toujours utiliser") || t.equals("always use"); }
    /** v1.10.24 : textes de DESABONNEMENT : jamais touches, quoi qu'il arrive. */
    static boolean isUnfollowText(String t) {
        return t.equals("ne plus suivre") || t.startsWith("ne plus suivre ") || t.equals("unfollow") || t.startsWith("unfollow ")
                || t.equals("se désabonner") || t.equals("se desabonner") || t.startsWith("se désabonner de ") || t.equals("ne plus être abonné");
    }
    /** v1.10.20 : choix de la fenetre « Ouvrir avec » pour le reseau en cours (net vide = n'importe lequel des 4). */
    static boolean isOpenWithApp(String t, String net) {
        if (t.isEmpty() || t.length() > 24) return false;
        boolean fb = t.startsWith("facebook"), tt = t.startsWith("tiktok"), ig = t.startsWith("instagram"), x = t.equals("x") || t.startsWith("twitter") || t.equals("x (twitter)");
        if ("fb".equals(net)) return fb;
        if ("tt".equals(net)) return tt;
        if ("ig".equals(net)) return ig;
        if ("x".equals(net)) return x;
        return fb || tt || ig || x;
    }
    /** v1.10.20 : message rouge d'echec d'envoi de la capture (« L'envoi a échoué. Vérifie ta connexion et réessaie. »). */
    static boolean isSendFailed(String t) {
        if (t.isEmpty() || t.length() > 120) return false;
        return t.contains("envoi") && (t.contains("échoué") || t.contains("echoué") || t.contains("echoue") || t.contains("a échoué"));
    }
    /** v1.10.20 : coeur « J'aime » de X : « J'aime », « Aimer », « 12 J'aime. J'aime » (jamais le simple compteur « 12 J'aime » ni « Aimé »). */
    static boolean isXLikeBtn(String t) {
        if (isLikeBtn(t)) return true;
        if (t.isEmpty() || t.length() > 70) return false;
        int i = t.lastIndexOf(". ");
        return i > 0 && isLikeBtn(t.substring(i + 2).trim());
    }
    static boolean isOpenWithFacebook(String t) { return t.equals("facebook") || t.equals("facebook lite") || (t.startsWith("facebook") && t.length() <= 16); }
    static boolean isFbOptionsSheet(String t) {
        return t.equals("par défaut") || t.equals("ne plus suivre") || t.equals("dans votre fil") || t.equals("unfollow") || t.equals("default")
                || t.startsWith("paramètres de suivi") || t.startsWith("parametres de suivi") || t.startsWith("follow settings") || t.startsWith("following settings");
    }
    static boolean isFbUnavailable(String t) {
        return t.contains("ce contenu n'est pas disponible") || t.contains("this content isn't available") || t.contains("cette page n'est pas disponible")
                || t.contains("page introuvable") || t.contains("contenu indisponible") || t.contains("ce lien est peut-être rompu");
    }
    /** TikTok : le bouton « Suivre » a laisse la place a « Message » (profil deja suivi). */
    static boolean isTtMessageBtn(String t) {
        return t.equals("message") || t.equals("messages") || t.equals("envoyer un message") || t.equals("send message") || t.equals("mensaje") || t.equals("nachricht");
    }
    /** Bouton « Suivre » de TikTok (jamais « Abonnement » / « S'abonner » : c'est l'abonnement payant du createur). */
    static boolean isTtFollowBtn(String t) {
        return t.equals("suivre") || t.equals("follow") || t.equals("suivre en retour") || t.equals("follow back")
                || t.equals("seguir") || t.equals("folgen") || t.equals("takip et") || t.equals("ikuti");
    }
    /** Coeur « J'aime » de TikTok (descriptions du type « Aimer la vidéo », « J'aime ») : jamais commentaires / partage / favoris. */
    static boolean isTtLikeNode(String t) {
        if (t.isEmpty() || t.length() > 90) return false;
        if (t.contains("commentaire") || t.contains("comment") || t.contains("partag") || t.contains("share")
                || t.contains("enregistr") || t.contains("favori") || t.contains("save") || t.contains("bookmark")) return false;
        return t.startsWith("aimer") || t.startsWith("j'aime") || t.startsWith("like") || t.contains("mentions j'aime") || t.contains(" likes");
    }

    /** v1.10.15 : coeur TikTok DEJA aime (rouge) : « Retirer le j'aime », « Annuler le j'aime », « Unlike », « Vidéo aimée »... Jamais « Aimer la vidéo » (pas encore aime). */
    static boolean isTtLikedNode(String t) {
        if (t.isEmpty() || t.length() > 120) return false;
        if (t.contains("commentaire") || t.contains("comment") || t.contains("partag") || t.contains("share")
                || t.contains("enregistr") || t.contains("favori") || t.contains("save") || t.contains("bookmark")) return false;
        return t.contains("retirer le j'aime") || t.contains("retirer j'aime") || t.contains("annuler le j'aime") || t.contains("annuler j'aime")
                || t.contains("n'aime plus") || t.contains("unlike") || t.contains("remove like") || t.contains("undo like")
                || t.contains("vidéo aimée") || t.contains("video aimée") || t.contains("video aimee") || t.contains("vidéo aimee")
                || t.startsWith("aimé") || t.startsWith("aimée") || t.startsWith("liked");
    }
    /** Coeur TikTok, aime ou non. */
    static boolean isTtHeartNode(String t) { return isTtLikeNode(t) || isTtLikedNode(t); }

    /** Instagram classique OU Instagram Lite (certains telephones n'ont que Lite). */
    static boolean isIg(String pkg) { return IG_PKG.equals(pkg) || IG_LITE.equals(pkg); }

    static String norm(CharSequence cs) {
        if (cs == null) return "";
        return cs.toString().replace('’', '\'').replace('‘', '\'')
                .replace(' ', ' ').replace(' ', ' ').trim().toLowerCase(Locale.ROOT);
    }

    /** TurboAbonnes : texte des pages de connexion / d'inscription (le robot ne touche a rien et attend l'utilisateur). */
    static boolean isLoginMarker(String t) {
        return t.startsWith("bon retour parmi nous") || t.startsWith("connecte-toi pour retrouver") || t.equals("se connecter")
                || t.startsWith("mot de passe") || t.startsWith("e-mail ou nom sur le site") || t.startsWith("créer mon compte")
                || t.startsWith("nouveau site, nouveau compte") || t.equals("créer un compte") || t.startsWith("confirmer le mot de passe");
    }

    /** PR.SOCIAL : le bouton « Commencer » n'est pas encore actif (« Take a breath: next task in 1 s », « Le bouton est prêt dans quelques secondes »). */
    static boolean isWaitBtn(String t) {
        return t.startsWith("take a breath") || t.contains("next task in") || t.contains("prêt dans quelques secondes")
                || t.contains("pret dans quelques secondes") || t.startsWith("respirez") || t.contains("prochaine tâche dans");
    }
    /** Instagram : « Examinez ce compte avant de le suivre » (fenetre avec un gros bouton « Suivre »). */
    /** v1.10.42 : feuille « Connaissez-vous X ? » : « Suivre quand même » CONFIRME l'abonnement (« Annuler » l'abandonne : jamais touche). */
    static boolean isFollowAnyway(String t) {
        return t.equals("suivre quand même") || t.equals("suivre quand meme") || t.equals("follow anyway") || t.equals("s'abonner quand même")
                || t.equals("s’abonner quand même") || t.equals("seguir de todos modos") || t.equals("seguir mesmo assim");
    }

    /** v1.10.42 : profil impossible a consulter (age minimum, profil restreint) : tache impossible, on la laisse (jamais « Le lien ne marche pas »). */
    static boolean isRestricted(String t) {
        return t.contains("profil restreint") || t.contains("restricted profile")
                || t.matches(".*vous devez avoir au moins \\d+ ans.*") || t.matches(".*you must be at least \\d+ years.*")
                || t.matches(".*(au moins|at least) \\d+ ans? pour voir.*");
    }

    static boolean isExamine(String t) { return t.startsWith("examinez ce compte") || t.startsWith("review this account"); }

    /** PR.SOCIAL : bouton « Recommencer » d'une tache devenue inactive (« Cette tâche n'est plus active »). */
    static boolean isRestartBtn(String t) { return t.equals("recommencer") || t.startsWith("recommencer ") || t.equals("restart") || t.equals("try again"); }
    static boolean isTaskInactive(String t) { return t.startsWith("cette tâche n'est plus active") || t.startsWith("cette tache n'est plus active") || t.contains("n'est plus active"); }
    /** PR.SOCIAL : « Vos J'aime sur TikTok sont masqués » (la verification d'un like est impossible tant que le compte les cache). */
    static boolean isLikesHidden(String t) { return t.contains("sont masqués") && (t.contains("tiktok") || t.contains("j'aime")) || t.startsWith("vos j'aime sur tiktok"); }
    /** Bouton de nouvelle verification (apres un echec). */
    static boolean isRecheck(String t) { return t.equals("revérifier") || t.equals("reverifier") || t.equals("re-vérifier") || t.equals("vérifier à nouveau") || t.equals("verifier a nouveau"); }
    static boolean isNext(String t) {
        if (t.startsWith("tâche suivante") || t.startsWith("tache suivante")) return true;
        // PR.SOCIAL : « Prochaine tâche → » (jamais « Prochaine tâche dans 5 s » = bouton d'attente)
        return (t.startsWith("prochaine tâche") || t.startsWith("prochaine tache")) && !t.contains(" dans ") && !isWaitBtn(t) && t.length() <= 24;
    }
    static boolean isVerify(String t) {
        return ((t.startsWith("vérifier mon") || t.startsWith("verifier mon") || t.startsWith("consultez mon")
                || t.startsWith("vérifiez mon") || t.startsWith("check my")) && t.length() <= 40)
                || t.equals("revérifier") || t.equals("reverifier") || t.equals("re-vérifier");
    }

    /** Avertissement PR.SOCIAL « Un peu trop vite : patientez quelques secondes puis vérifiez de nouveau ». */
    static boolean isTooFast(String t) { return t.startsWith("un peu trop vite"); }

    /** 1 = abonnement, 2 = like, 0 = autre tache (inconnue). Depuis un texte de la fenetre de tache. */
    static int kindOf(String t) {
        if (t.contains("abonne-toi") || t.contains("confirme ton abonnement") || t.contains("mon abonnement")
                || t.contains("confirmez votre abonnement") || t.contains("suivez-le") || t.contains("abonnez-vous") || t.contains("confirm your follow") || t.contains("confirm your subscription")) return 1;
        if (t.contains("like-la") || t.contains("confirme ton like") || t.contains("mon like")
                || t.contains("aimez-la") || t.contains("confirmez votre j'aime") || t.contains("mon j'aime")) return 2;
        if (t.contains("ton propre commentaire") || t.contains("écris ton propre") || t.contains("ecris ton propre")) return 3;
        return 0;
    }

    static int verifyKind(String t) { return kindOf(t); }

    /** v1.10.41 : titre tronque par la page (« S'abonner sur Inst… ») : on compare le debut commun (au moins « sur ins »). */
    private static boolean startsTrunc(String t, String full) {
        if (t.startsWith(full)) return true;
        String c = t.replace("\u2026", "").replace("...", "").trim();
        int min = full.indexOf(" sur ") + 7;                         // « s'abonner sur in »
        return c.length() >= min && c.length() < full.length() && full.startsWith(c);
    }

    static int rowKind(String t) {
        if (startsTrunc(t, "s'abonner sur instagram") || t.equals("s'abonner")) return 1;
        if (startsTrunc(t, "liker sur instagram") || t.equals("liker")) return 2;
        if (startsTrunc(t, "commenter sur instagram")) return 3;
        // TurboAbonnes + TikTok : uniquement S'abonner et Liker (jamais Partager en story, profil, commentaire)
        if (t.startsWith("s'abonner sur tiktok")) return 1;
        if (t.startsWith("liker sur tiktok") || t.startsWith("aimer sur tiktok")) return 2;
        // TurboAbonnes + Facebook : uniquement S'abonner (les « Liker sur Facebook » ne sont jamais prises)
        if (t.startsWith("s'abonner sur fac")) return 1;
        return 0;
    }

    static boolean isConfirmCancel(String t) {
        return t.startsWith("oui, l'annuler") || (t.startsWith("oui") && t.contains("annul") && t.length() <= 40);
    }
    static boolean isConfirmReport(String t) {
        return t.startsWith("oui, le signaler") || (t.startsWith("oui") && t.contains("signal") && t.length() <= 40);
    }
    static boolean isKeep(String t) { return t.startsWith("garder la tâche") || t.startsWith("garder la tache"); }

    /** Bouton coeur d'Instagram pas encore aime. */
    static boolean isLikeBtn(String t) {
        if (t.isEmpty() || t.length() > 22) return false;
        if (t.contains("n'aime plus") || t.contains("unlike") || t.contains("aimé") || t.contains("déjà") || t.contains("deja")
                || t.contains("already") || t.equals("liked")) return false;
        if (t.equals("j'aime") || t.equals("like") || t.equals("aimer") || t.equals("me gusta") || t.equals("curtir") || t.equals("gefällt mir") || t.equals("mi piace") || t.equals("нравится") || t.equals("beğen") || t.equals("suka") || t.startsWith("j'aime ") || t.startsWith("like ")) return true;
        // v1.10.41 : libelles du coeur des videos (Reels) et des photos : « J'aime, 1,2 k », « Aimer la vidéo », « J'aime ce reel », « Like reel »
        return t.matches("(j'aime|aimer|like)([ ,.:·]+(la|cette|ce|le|this|the)?\\s*(publication|vidéo|video|photo|post|reel|réel|reels|clip))?([ ,.:·]+[\\d][\\d\\s.,kmkM]*)?");
    }

    /** Compteur sous un coeur (« 1,2 k », « 345 », « 12 M »). */
    static boolean isCountText(String t) { return !t.isEmpty() && t.length() <= 10 && t.matches("[\\d][\\d\\s.,kmKM\u202f\u00a0]*"); }

    /** Bouton « Commenter » de la barre d'actions d'une publication / d'un reel. */
    static boolean isCommentBtn(String t) { return t.equals("commenter") || t.startsWith("commenter,") || t.startsWith("commenter ") || t.equals("comment") || t.startsWith("comment,") || t.startsWith("comment "); }

    static boolean isLikedIg(String t) {
        return t.contains("n'aime plus") || t.contains("unlike") || t.contains("j'aime déjà") || t.contains("j'aime deja") || t.contains("déjà aimé") || t.contains("already liked") || t.equals("aimé") || t.equals("aimé(e)")
                || t.equals("liked") || t.contains("vous aimez");
    }
    // ---- Preuve par capture d'ecran (feuille « Ajouter une capture » / « Envoyer pour verification ») ----
    /** v1.10.34 : PR.SOCIAL dit lui-meme « Nous vérifions nous-mêmes. Aucune capture d'écran n'est nécessaire. » : cette tâche n'a JAMAIS de preuve par capture. */
    static boolean isNoCaptureNeeded(String t) { return t.contains("aucune capture") && t.contains("cessaire"); }
    static boolean isProofAdd(String t) {
        if (t.contains("ajouter une capture") || t.contains("ajoutez une capture")) return true;
        // v1.10.41 : autres libelles du meme bouton (« Ajouter capture d'écran », « Ajoute une capture », « Joindre une capture », « Add a screenshot »...)
        return t.length() <= 90 && t.matches(".*\\b(ajoute|ajouter|ajoutez|joindre|joignez|joins|importer|importez|téléverser|télécharger|add|upload|attach)\\s+(une\\s+|la\\s+|ta\\s+|votre\\s+|ma\\s+|a\\s+|your\\s+|the\\s+)?(capture|screenshot|photo d'écran).*");
    }
    static boolean isProofAttached(String t) { return t.contains("appuie pour changer") || t.contains("appuyez pour changer"); }
    /** PR.SOCIAL : une fois la capture jointe, la carte montre « Screenshot_... », « 532 Ko » et un bouton « Changer » (plus « Appuie pour changer »). */
    static boolean isProofFileHint(String t) {
        return t.equals("changer") || t.startsWith("screenshot_") || t.startsWith("screenshot ") || t.matches("\\d+([.,]\\d+)?\\s*(ko|mo|kb|mb|o)");
    }
    static boolean isProofSend(String t) { return t.startsWith("envoyer pour v") && t.length() <= 40; }
    static boolean isProofText(String t) {
        return isProofAdd(t) || isProofAttached(t) || t.startsWith("envoyer pour v") || t.contains("montre que la tâche est faite")
                || t.contains("nom d'utilisateur est visible") || t.contains("ni rognée");
    }
    /** Page vide : « Aucune tâche pour le moment ... Repasse vers 08:08 UTC ». */
    static boolean isNoTasks(String t) {
        return t.startsWith("aucune tâche pour le moment") || t.startsWith("aucune tache pour le moment") || t.startsWith("repasse vers")
                || t.startsWith("aucune tâche disponible");
    }
    /** PR.SOCIAL : « Vous avez déjà pris cette tâche » -> bouton « Ouvrir « Mes tâches » ». */
    static boolean isHaveTaken(String t) { return t.startsWith("vous avez déjà pris cette tâche") || t.startsWith("vous avez deja pris cette tache"); }
    static boolean isOpenMyTasks(String t) { return t.startsWith("ouvrir") && (t.contains("mes tâches") || t.contains("mes taches")); }
    /** PR.SOCIAL : « Vous avez une autre tâche en cours » -> bouton « Ouvrir l'autre tâche ». */
    static boolean isOtherRunning(String t) { return t.startsWith("vous avez une autre tâche en cours") || t.startsWith("vous avez une autre tache en cours"); }
    static boolean isOpenOther(String t) { return t.startsWith("ouvrir l'autre tâche") || t.startsWith("ouvrir l'autre tache"); }
    /** PR.SOCIAL : tache « Commentaire sur Instagram » (texte pas encore connu, capture exigee) : jamais prise. */
    static boolean isPrComment(String t) {
        return isPrCommentSheet(t);       // jamais le titre « Commentaire sur Instagram » : il est aussi dans la liste visible derriere la fenetre
    }
    /** Textes propres a la FENETRE d'une tache commentaire (jamais sur la liste) : seuls ceux-la comptent comme « fenetre de tache ». */
    static boolean isPrCommentSheet(String t) {
        return t.startsWith("copiez le commentaire") || t.startsWith("collez le commentaire") || t.contains("le texte apparaît une fois");
    }
    /** Selecteur de photos Android. */
    static boolean isPickerSel(String t) {
        return t.matches(".*\\d+\\s+(élément|element|éléments|elements|photo|photos|image|images|item|items)\\s+(sélectionné|selectionne|sélectionnés|selectionnes|selected).*")
                || t.contains("élément sélectionné") || t.contains("éléments sélectionnés")
                || t.matches(".*\\b\\d+\\s+(sélectionné|sélectionnée|sélectionnés|sélectionnées|selected)\\b.*") || t.matches(".*\\b(sélectionné|selected)\\s*:?\\s*\\d+\\b.*") || t.matches(".*\\b\\d+\\s+(sélectionné|selected)\\(s\\).*");
    }
    /** v1.10.38 : barre du bas du selecteur Android 14+ / One UI « × 1  Prévisualiser  [OK] » : le texte « Prévisualiser » est sur la meme ligne que le bouton OK. */
    static boolean isPickerPreview(String t) {
        return t.equals("prévisualiser") || t.equals("previsualiser") || t.equals("aperçu") || t.equals("apercu") || t.equals("preview") || t.equals("prévisualisation");
    }
    /**
     * v1.10.38 : quel bouton « OK » du selecteur de photos ? cy = centres verticaux des textes « OK / Terminé / Ajouter… » ; prevCy = centre de « Prévisualiser »
     * (NaN si absent) ; H = hauteur de l'ecran. Retourne l'index choisi, ou -1.
     *  1. Barre du bas (Android 14+ / One UI : « × 1  Prévisualiser  [OK] ») : le OK qui est sur la meme ligne que « Prévisualiser ».
     *  2. Sinon selecteur classique : le premier OK dans la moitie HAUTE (comportement inchange).
     *  3. Sinon le OK le plus BAS de l'ecran.
     */
    static int chooseOk(float[] cy, float prevCy, float H) {
        int best = -1;
        if (!Float.isNaN(prevCy)) {
            float bd = Float.MAX_VALUE;
            for (int i = 0; i < cy.length; i++) {
                float d = Math.abs(cy[i] - prevCy);
                if (d <= Math.max(120f, H * 0.06f) && d < bd) { bd = d; best = i; }
            }
            if (best >= 0) return best;
        }
        for (int i = 0; i < cy.length; i++) if (cy[i] < H * 0.5f) return i;
        for (int i = 0; i < cy.length; i++) if (best < 0 || cy[i] > cy[best]) best = i;
        return best;
    }
    static boolean isOkBtn(String t) {
        return t.equals("ok") || t.equals("terminé") || t.equals("termine") || t.equals("done") || t.equals("ajouter") || t.equals("sélectionner") || t.equals("select")
                || t.equals("add") || t.equals("choisir") || t.equals("choose") || t.equals("valider") || t.equals("confirmer") || t.equals("confirm") || t.equals("ouvrir") || t.equals("open")
                || t.equals("terminer") || t.equals("sélectionner (1)") || t.equals("ajouter (1)") || t.equals("ok (1)") || t.equals("done (1)");
    }
    /** Nom de fichier de capture d'ecran « Screenshot_2026-12-16-05-54-52... », « Screenshot_20261216_055452... » : date et heure (ms, heure locale), ou -1. */
    static long parseShotStamp(String t) {
        if (t == null) return -1L;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(20\\d{2})[-_.]?(\\d{2})[-_.]?(\\d{2})[-_ .tT]?(\\d{2})[-_.:]?(\\d{2})[-_.:]?(\\d{2})").matcher(t);
        if (!t.contains("screenshot") && !t.contains("capture") && !t.contains("screen") && !t.contains("img") && !t.contains("image")) return -1L;
        if (!m.find()) return -1L;
        try {
            int mo = Integer.parseInt(m.group(2)), d = Integer.parseInt(m.group(3)), h = Integer.parseInt(m.group(4)), mi = Integer.parseInt(m.group(5)), sc = Integer.parseInt(m.group(6));
            if (mo < 1 || mo > 12 || d < 1 || d > 31 || h > 23 || mi > 59 || sc > 59) return -1L;
            java.util.Calendar c = java.util.Calendar.getInstance();
            c.clear();
            c.set(Integer.parseInt(m.group(1)), mo - 1, d, h, mi, sc);
            return c.getTimeInMillis();
        } catch (Throwable e) {
            return -1L;
        }
    }
    static boolean isCameraTile(String t) { return t.contains("caméra") || t.contains("camera") || t.contains("appareil photo") || t.contains("parcourir") || t.contains("browse"); }
    static boolean isPickerPkg(String p) {
        if (p == null) return false;
        return p.contains("providers.media") || p.contains("documentsui") || p.contains("photopicker") || p.contains("gallery") || p.contains("picker")
                || p.equals("com.google.android.apps.photos") || p.contains("mediastore") || p.contains(".photos") || p.contains("filemanager") || p.contains("myfiles");
    }

    /** « $0.0024 », « 0,05 € », « +€0.02 » -> montant ; -1 si ce n'est pas un montant seul. */
    static double rewardOf(String t) {
        if (t == null) return -1;
        String x = t.replace('\u00a0', ' ').replace('\u202f', ' ').trim();
        if (!(x.matches("^\\+?\\s*[€$]\\s*\\d+([.,]\\d+)?$") || x.matches("^\\+?\\d+([.,]\\d+)?\\s*[€$]$"))) return -1;
        String n = x.replaceAll("[^0-9.,]", "").replace(',', '.');
        try { return Double.parseDouble(n); } catch (Throwable e) { return -1; }
    }

    /** Nom d'un autre reseau (TikTok, YouTube, Max...) : ligne / tache que le robot ne prend JAMAIS. */
    static boolean isOtherNetwork(String t) {
        if (t == null || t.isEmpty() || t.contains("instagram")) return false;
        if (("tt".equals(Rules.net) || "all".equals(Rules.net)) && t.contains("tiktok")) return false;      // TikTok fait partie des reseaux choisis
        if (netX && (t.contains("twitter") || isXTitle(t))) return false;                                    // v1.10.3 : X (PR.SOCIAL)
        if (netFb && t.contains("facebook")) return false;                                                   // v1.10.3 : Facebook (TurboAbonnes)
        String net = "(tiktok|tik tok|youtube|facebook|twitter|telegram|snapchat|threads|spotify|pinterest|linkedin|twitch|discord|reddit|whatsapp|kick|vk|vkontakte|likee|kwai|soundcloud|deezer|max)";
        // « S'abonner sur TikTok », « Regarder sur YouTube » ou le nom du reseau seul ; pas « Récompense max »
        return t.matches("^" + net + "$") || t.matches("^.{0,40}\\b(sur|on|pour)\\s+" + net + "\\b.*$");
    }
    /** Lien d'un autre reseau affiche dans la fenetre de tache (tiktok.com/..., youtube.com/..., x.com/...). */
    static boolean isOtherNetLink(String t) {
        if (t == null || t.length() > 120 || t.contains("instagram.com")) return false;
        if (("tt".equals(net) || "all".equals(net)) && t.contains("tiktok.com")) return false;      // TikTok choisi : son lien n'est pas « autre reseau »
        if (netX && t.matches(X_LINK)) return false;
        if (netFb && t.matches(FB_LINK)) return false;
        return t.matches(".*(^|[^a-z0-9])(tiktok\\.com|youtube\\.com|youtu\\.be|facebook\\.com|fb\\.com|fb\\.watch|twitter\\.com|x\\.com|t\\.me|snapchat\\.com|threads\\.net|spotify\\.com|pinterest\\.[a-z]+|linkedin\\.com|twitch\\.tv|discord\\.(gg|com)|telegram\\.(me|org)|reddit\\.com|vk\\.com|kick\\.com|wa\\.me|whatsapp\\.com|max\\.ru)/.*");
    }

    static boolean isStart(String t) {
        if (t.length() > 30) return false;
        if (t.startsWith("commencer")) return true;
        // PR.SOCIAL (autre libelle) : « Début · 0,0028 $ » (pas « Débuté », date de la tache) ; anglais : « Start · $0.0028 »
        return (t.startsWith("début") && !t.startsWith("débuté") && t.contains("·"))
                || (t.startsWith("debut") && !t.startsWith("debute") && t.contains("·"))
                || t.startsWith("start ·") || t.equals("start") || t.equals("start task");
    }
    /**
     * v1.10.14 : « DÉBUT » seul est l'EN-TETE d'un champ de la fenetre de tache (date de debut), pas un bouton : il ne vaut JAMAIS « Commencer »
     * (sinon le robot retape l'en-tete sur une tache deja « En cours », puis ferme la fenetre avec la croix et boucle sur « Continuer »).
     * Repli uniquement (tache sans aucun autre bouton visible) : voir TurboBotService.bareStart.
     */
    static boolean isBareStart(String t) { return t.equals("début") || t.equals("debut"); }
    static boolean isTaskRow(String t) { return rowKind(t) != 0; }
    static boolean isLinkText(String t) {
        if (t.length() > 80) return false;
        if (t.contains("instagram.com/") || t.contains("tiktok.com/")) return true;
        if (netX && t.matches(X_LINK)) return true;
        return netFb && t.matches(FB_LINK);
    }
    /** Textes propres a une fenetre de tache que le robot ne sait pas faire (story, capture d'ecran a envoyer...). */
    static boolean isUnknownSheetText(String t) {
        return t.startsWith("enregistrer ou partager")
                || t.startsWith("copie le texte") || t.startsWith("publie l'image");
    }
    /** Page « Mes taches » (historique) : les lignes « S'abonner sur Instagram » y sont des resultats, jamais des taches a ouvrir. */
    static boolean isHistoryMarker(String t) {
        return t.equals("approuvées") || t.equals("refusées") || t.startsWith("gagné :") || t.startsWith("gagné:")
                || t.equals("7 derniers jours") || t.equals("30 derniers jours") || t.equals("payée") || t.equals("rejetée")
                || t.equals("toutes les tâches") || t.equals("depuis le début");
    }

    // ---- v1.10.46 : limite de taches PAR HEURE (fenetre glissante de 60 min) ----
    static final long HOUR_MS = 3600000L;

    /** Nombre de validations dans les 60 dernieres minutes (les dates futures / trop vieilles sont ignorees). */
    static int hourCount(long[] stamps, long now) {
        int n = 0;
        if (stamps != null) for (long t : stamps) if (t > now - HOUR_MS && t <= now + 60000L) n++;
        return n;
    }

    /** 0 = pas d'attente ; sinon millisecondes avant qu'une place se libere dans la fenetre de 60 min (cap <= 0 : illimite). */
    static long hourWaitMs(long[] stamps, int cap, long now) {
        if (cap <= 0 || stamps == null) return 0L;
        long[] v = new long[stamps.length];
        int n = 0;
        for (long t : stamps) if (t > now - HOUR_MS && t <= now + 60000L) v[n++] = t;
        if (n < cap) return 0L;
        java.util.Arrays.sort(v, 0, n);
        return Math.max(1L, v[n - cap] + HOUR_MS - now);
    }

    /** « 12 min 05 s » / « 45 s ». */
    static String clock(long ms) {
        long sec = (ms + 999L) / 1000L;
        return sec >= 60 ? (sec / 60) + " min " + String.format(java.util.Locale.US, "%02d", sec % 60) + " s" : sec + " s";
    }

    static boolean isTasksTab(String t) { return t.equals("tâches") || t.equals("taches"); }
    /** « Le lien ne marche pas » (TurboAbonnes) / « Le lien ne fonctionne pas » (PR.SOCIAL) : INTERDIT, jamais touche. */
    static boolean isBrokenLink(String t) { return t.startsWith("le lien ne marche pas") || t.startsWith("le lien ne fonctionne pas"); }
    static boolean isCancelTask(String t) {
        if (t.endsWith("?") || t.length() > 40) return false;             // « Annuler cette tâche ? » = titre de la confirmation, pas un bouton
        return t.startsWith("annuler la tâche") || t.startsWith("annuler la tache") || t.startsWith("annuler cette tâche") || t.startsWith("annuler cette tache")
                || t.equals("annuler tâche") || t.equals("annuler tache") || t.startsWith("cancel task") || t.startsWith("cancel the task") || t.startsWith("cancel this task");
    }
    static boolean isCopy(String t) { return t.equals("copier") || t.startsWith("copier le lien") || t.equals("copy"); }

    /** Page TurboAbonnes reconnaissable (liste ou fenetre de tache). */
    static boolean isTurboMarker(String t) {
        return isUnknownSheetText(t) || isProofText(t) || isNext(t) || isVerify(t) || isStart(t) || isTaskRow(t) || isBrokenLink(t) || isConfirmCancel(t) || isConfirmReport(t) || isKeep(t) || isCancelTask(t)
                || t.startsWith("liker sur instagram")
                || t.equals("ouvertes") || t.startsWith("c'est noté") || t.startsWith("tous les réseaux");
    }

    static boolean isFollowBtn(String t) {
        return t.equals("suivre") || t.equals("follow") || t.equals("suivre en retour") || t.equals("follow back")
                || t.equals("s'abonner") || t.equals("s’abonner") || t.equals("seguir") || t.equals("seguir también") || t.equals("seguir tambien")
                || t.equals("seguir de volta") || t.equals("segui") || t.equals("folgen") || t.equals("zurückfolgen")
                || t.equals("подписаться") || t.equals("takip et") || t.equals("ikuti");
    }

    /**
     * v1.10.32 : « S'abonner » seul = soit le vrai bouton Suivre d'un profil ordinaire (Instagram en francais), soit l'ABONNEMENT PAYANT d'un createur
     * (profil avec « Suivre » + « Envoyer un message » + « S'abonner »). Quand « Suivre » est sur la meme ligne, c'est lui qu'on touche.
     */
    static boolean isSubscribeWord(String t) { return t.equals("s'abonner") || t.equals("s\u2019abonner"); }

    /** Page / fenetre d'ABONNEMENT PAYANT d'Instagram (ouverte par erreur par « S'abonner ») : « Abonnement à X », « Essai gratuit pendant 14 jours »... */
    static boolean isIgSubPage(String t) {
        return t.startsWith("abonnement à ") || t.startsWith("abonnement a ") || t.contains("essai gratuit pendant") || t.equals("contenu exclusif")
                || t.startsWith("avantages d'abonn") || t.startsWith("avantages d\u2019abonn") || t.startsWith("canal social pour abonn") || t.startsWith("canal de diffusion pour abonn")
                || t.startsWith("badge d'abonn") || t.contains("réclamant un essai gratuit") || t.contains("reclamant un essai gratuit")
                || t.startsWith("subscribe to ") || t.contains("free trial for") || t.equals("exclusive content") || t.startsWith("subscriber benefits");
    }

    /** Fenetre d'erreur de Google Play / abonnement (« Une erreur s'est produite … Code d'erreur : 4 »). */
    static boolean isIgSubError(String t) {
        return t.startsWith("une erreur s'est produite") || t.startsWith("une erreur s\u2019est produite") || t.contains("connexion à google play") || t.contains("connexion a google play")
                || t.startsWith("code d'erreur") || t.startsWith("something went wrong") || t.contains("google play");
    }

    /** Etat "deja suivi" ou "demande envoyee" sur le profil Instagram. */
    static boolean isFollowedText(String t) {
        return t.equals("suivi(e)") || t.equals("suivi") || t.equals("abonné(e)") || t.equals("abonné")
                || t.equals("following") || t.equals("demande envoyée") || t.equals("demandé") || t.equals("requested")
                || t.equals("suivi(e) ˅") || t.equals("siguiendo") || t.equals("seguindo") || t.equals("segui già")
                || t.equals("gefolgt") || t.equals("abonniert") || t.equals("angefragt") || t.equals("solicitado")
                || t.equals("вы подписаны") || t.equals("запрос отправлен") || t.equals("takip ediliyor") || t.equals("mengikuti");
    }

    static boolean isActionBlocked(String t) {
        return t.contains("action bloquée") || t.contains("action blocked") || t.contains("réessayer plus tard")
                || t.contains("try again later") || t.contains("nous limitons certaines activit")
                || t.contains("we restrict certain activity") || t.contains("temporarily blocked")
                || t.contains("bloqué temporairement");
    }

    static boolean isUnavailable(String t) {
        return t.contains("cette page n'est pas disponible") || t.contains("page isn't available")
                || t.contains("utilisateur introuvable") || t.contains("user not found")
                || t.contains("le lien sur lequel vous avez cliqué")
                || t.contains("compte introuvable") || t.contains("couldn't find this account") || t.contains("cette vidéo n'est pas disponible") || t.contains("video currently unavailable");
    }

    static String clip(CharSequence cs, int max) {
        if (cs == null) return "";
        String s = cs.toString().replace('\n', ' ').replace('\r', ' ').replace('"', '\'');
        return s.length() <= max ? s : s.substring(0, max) + "\u2026";
    }

    static String simpleName(String cls) {
        if (cls == null) return "?";
        int i = cls.lastIndexOf('.');
        return i >= 0 ? cls.substring(i + 1) : cls;
    }

    /** Texte propre a une fenetre (feuille) de tache TurboAbonnes : tant qu'elle est la, on ne touche pas la liste. */
    static boolean isSheetText(String t) {
        return t.startsWith("en cours") || t.equals("récompense") || t.startsWith("confirme ton")
                || t.startsWith("ouvre le") || t.startsWith("ouvre la") || t.startsWith("envoi")
                || t.contains("pas de capture") || t.startsWith("depuis le compte") || t.equals("places restantes")
                || t.startsWith("commencée") || t.startsWith("c'est noté") || t.startsWith("annuler cette")
                || t.startsWith("le lien n'ouvre pas") || t.equals("compte") || isProofText(t);
    }

    /** Idem pour PR.SOCIAL (sans « en vérification » ni « en cours », qui sont des filtres de la page « Mes tâches »). */
    static boolean isPrSheetText(String t) {
        return t.equals("récompense") || t.startsWith("confirme ton")
                || t.startsWith("ouvre le") || t.startsWith("ouvre la") || t.startsWith("envoi")
                || t.contains("pas de capture") || t.startsWith("depuis le compte") || t.equals("places restantes")
                || t.startsWith("commencée") || t.startsWith("annuler cette")
                || t.startsWith("le lien n'ouvre pas") || t.equals("compte")
                || t.startsWith("ouvrez le profil") || t.startsWith("confirmez votre")
                || t.startsWith("nous vérifions") || t.startsWith("nous le vérifions") || t.contains("aucune capture") || t.equals("débuté") || t.equals("debuté")
                || t.startsWith("la vérification prend") || t.startsWith("la récompense est ajoutée")
                || isProofText(t) || isHaveTaken(t) || isOtherRunning(t) || isPrCommentSheet(t);
    }

    // ---- Distinction des deux sites : jamais de melange ----
    /** Ligne de tache TurboAbonnes (le bandeau « Tâche en cours » contient « · @compte » : exclu). */
    static boolean isTurboRow(String t) { return rowKind(t) != 0 && !t.contains("@"); }

    /** Textes qu'on ne voit QUE sur TurboAbonnes. */
    static boolean isTurboOnly(String t) {
        return isUnknownSheetText(t) || isTurboRow(t) || t.startsWith("c'est noté") || t.startsWith("confirme ton")
                || t.contains("abonne-toi") || t.contains("like-la")
                || t.startsWith("le lien ne marche pas") || t.equals("ouvertes") || t.equals("acheter")
                || t.equals("tous les types") || t.startsWith("meilleure récompense") || t.matches(".*\\d[\\s\u00a0\u202f]*restantes.*")
                || t.equals("déconnexion") || t.equals("top membres") || t.startsWith("inviter des membres")
                || t.contains("turboabonnes.com");
    }

    /** Textes qu'on ne voit QUE sur PR.SOCIAL. */
    static boolean isPrOnly(String t) {
        return isPrRowTitle(t) || isPrPlaces(t) || t.startsWith("le lien ne fonctionne pas")
                || t.startsWith("ouvrez le profil") || t.startsWith("confirmez votre") || t.startsWith("nous vérifions") || t.startsWith("nous le vérifions")
                || t.startsWith("la récompense est ajoutée") || t.equals("les mieux payées")
                || t.matches(".*\\d+ tâches sur \\d+ réseaux.*") || t.contains("tâches \u00b7 @") || t.contains("taches \u00b7 @")
                || t.startsWith("se déconnecter") || t.equals("parrainage") || t.equals("classement")
                || t.startsWith("pr.social");
    }

    /** Textes communs aux deux sites (ne prouvent pas quel site est affiche). */
    static boolean isSharedMarker(String t) {
        return isNext(t) || isVerify(t) || isStart(t) || isCancelTask(t) || isConfirmCancel(t) || isConfirmReport(t) || isKeep(t)
                || isProofText(t) || isNoTasks(t) || isPrRunningBanner(t) || t.equals("portefeuille") || t.equals("mes tâches") || t.equals("mes taches")
                || t.equals("récompense") || t.equals("places restantes") || t.startsWith("tous les réseaux") || isContinue(t);
    }

    /**
     * v1.10.46 : page « Portefeuille » de TurboAbonnes (Adresse de retrait, Comment se passe un retrait, Retirer 0,10 € maintenant, Retraits...).
     * Elle contient « Disponible maintenant » et « 13 tâches » comme la page Taches : sans ce test le robot la prenait pour la liste et la faisait defiler sans fin.
     */
    static boolean isWalletText(String t) {
        return t.startsWith("adresse de retrait") || t.startsWith("comment se passe un retrait") || t.equals("file de retraits")
                || t.startsWith("délai de sécurité") || t.startsWith("delai de securite") || t.startsWith("chaque ligne de ton solde")
                || t.startsWith("tes retraits et où") || (t.startsWith("retirer ") && t.endsWith("maintenant"));
    }

    static boolean isTurboListHead(String t) {
        return t.startsWith("tous les réseaux") || t.equals("tous les types") || t.startsWith("meilleure récompense")
                || t.startsWith("disponible maintenant") || t.equals("lier un compte");
    }

    /**
     * v1.10.33 : autres textes de la page « Tâches » de TurboAbonnes (bandeau « Limite horaire atteinte… », barre cadeau « Touche pour en profiter »,
     * sous-titre « 14 tâches ») : le robot ne doit pas se croire hors de la liste quand « Tous les réseaux » n'est pas lisible.
     */
    static boolean isTurboListExtra(String t) {
        return t.startsWith("limite horaire") || t.startsWith("touche pour en profiter") || t.matches("(·\\s*)?\\d+\\s+tâches?")
                || t.startsWith("aucune tâche pour le moment");
    }

    /** Boutons de relance : « Afficher d'autres tâches » / « Réessayer » (tâche deja faite, ou erreur) : on les touche toujours. */
    static boolean isRetryBtn(String t) {
        return t.equals("réessayer") || t.equals("reessayer") || t.equals("retry") || t.startsWith("afficher d'autres");
    }

    /** « 1–10 sur 74 » : pied de liste avec les fleches de pagination. */
    /**
     * v1.10.30 : puce de reseau de la page Taches de PR.SOCIAL : « Tous » / « Instagram 40 » / « TikTok 12 » / « X 0 ».
     * Retourne "tous", "ig", "tt", "x" ou "" (autre texte). Tres strict : un titre de tache (« Abonnement sur Instagram ») n'est jamais une puce.
     */
    static String prChipNet(String t) {
        if (t == null || t.isEmpty() || t.length() > 26) return "";
        if (t.contains("@") || t.contains(" sur ") || t.contains("place") || t.contains("tâche") || t.contains("tache") || t.contains("réseaux")
                || t.contains("abonnement") || t.contains("aime") || t.contains("commenter") || t.contains("\u00b7")) return "";
        String w = t.trim();
        int sp = w.indexOf(' ');
        String first = sp < 0 ? w : w.substring(0, sp);
        String rest = sp < 0 ? "" : w.substring(sp + 1).trim();
        if (!rest.isEmpty() && !rest.matches("[0-9 .,\u00a0+]*") && !(first.equals("x") && rest.startsWith("(twitter)"))) return "";
        if (first.equals("tous")) return "tous";
        if (first.equals("instagram")) return "ig";
        if (first.equals("tiktok")) return "tt";
        if (first.equals("x") || first.equals("twitter")) return "x";
        return "";
    }

    /**
     * v1.10.35 : horodatage de la page « Post » d'une publication X (« 20:55 • 18 déc. 26 », « 8:55 PM · Dec 18, 2026 ») : minutes depuis minuit, -1 si ce n'est pas un horodatage.
     * Sert a reconnaitre MA reponse tout juste publiee : X n'expose pas le texte du post affiche, mais l'heure est celle de maintenant.
     */
    static int stampMinutes(String t) {
        if (t == null || t.length() > 70) return -1;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(\\d{1,2}):(\\d{2})\\s*(am|pm)?\\s*[\u2022\u00b7]").matcher(t.trim());
        if (!m.find()) return -1;
        int h = Integer.parseInt(m.group(1)), mi = Integer.parseInt(m.group(2));
        if (h > 23 || mi > 59) return -1;
        String ap = m.group(3);
        if (ap != null) {
            if (h < 1 || h > 12) return -1;
            if (ap.equals("pm") && h < 12) h += 12;
            if (ap.equals("am") && h == 12) h = 0;
        }
        return h * 60 + mi;
    }

    /** Jour du mois d'un horodatage « 20:55 • 18 déc. 26 » (jour avant le mois) ; -1 si absent (format anglais « Dec 18, 2026 »). */
    static int stampDay(String t) {
        if (t == null) return -1;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("[\u2022\u00b7]\\s*(\\d{1,2})\\s+[^\\d\\s]").matcher(t);
        if (!m.find()) return -1;
        int d = Integer.parseInt(m.group(1));
        return d >= 1 && d <= 31 ? d : -1;
    }

    /** Vrai si l'horodatage est celui de « maintenant » (ecart <= maxDiff minutes, minuit compris) ; nowDay <= 0 : jour non controle. */
    static boolean stampIsNow(String t, int nowMin, int nowDay, int maxDiff) {
        int sm = stampMinutes(t);
        if (sm < 0) return false;
        int d = Math.abs(sm - nowMin);
        d = Math.min(d, 1440 - d);
        if (d > maxDiff) return false;
        int day = stampDay(t);
        if (day > 0 && nowDay > 0 && day != nowDay) return Math.abs(sm - nowMin) > 720;      // autre jour : accepte seulement de part et d'autre de minuit
        return true;
    }

    static boolean isPageInfo(String t) { return t.matches("\\d+\\s*[\u2013\u2014-]\\s*\\d+\\s+sur\\s+\\d+.*"); }

    /** v1.10.41 : « 11–20 sur 318 » -> {11, 20, 318} ; null si ce n'est pas un pied de liste. */
    static int[] pageNumbers(String t) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d+)\\s*[\u2013\u2014-]\\s*(\\d+)\\s+sur\\s+(\\d+)").matcher(t == null ? "" : t);
        if (!m.find()) return null;
        try { return new int[]{Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3))}; } catch (NumberFormatException e) { return null; }
    }

    /** Derniere page : « 81–87 sur 87 ». */
    static boolean isLastPage(String t) {
        int[] n = pageNumbers(t);
        return n != null && n[1] >= n[2];
    }

    /** Fleche « page suivante » (texte, description ou nom d'icone lu par l'accessibilite). */
    static boolean isNextArrowText(String t) {
        if (t == null) return false;
        return t.equals("suivant") || t.equals("suivante") || t.equals("next") || t.equals(">") || t.equals("\u203a") || t.equals("\u00bb") || t.equals("\u2192") || t.equals("\u25b6") || t.equals("\u276f")
                || t.startsWith("page suivante") || t.startsWith("next page") || t.equals("chevron_right") || t.equals("chevron right") || t.equals("arrow_forward") || t.equals("navigate_next")
                || t.equals("keyboard_arrow_right") || t.equals("arrow_forward_ios") || t.equals("expand_more_right");
    }

    /** Fleche « page precedente » : jamais touchee par la recherche de taches. */
    static boolean isPrevArrowText(String t) {
        if (t == null) return false;
        return t.equals("précédent") || t.equals("precedent") || t.equals("précédente") || t.equals("previous") || t.equals("prev") || t.equals("<") || t.equals("\u2039") || t.equals("\u00ab") || t.equals("\u2190")
                || t.equals("\u25c0") || t.equals("\u276e") || t.startsWith("page précédente") || t.startsWith("page precedente") || t.startsWith("previous page")
                || t.equals("chevron_left") || t.equals("chevron left") || t.equals("arrow_back") || t.equals("navigate_before") || t.equals("keyboard_arrow_left") || t.equals("arrow_back_ios");
    }

    static boolean isLogout(String t) {
        return t.equals("déconnexion") || t.startsWith("se déconnecter") || t.equals("logout") || t.equals("log out") || t.equals("sign out");
    }

    /** Fenetre de choix d'onglets de Chrome (grille des onglets). */
    static boolean isTabSwitcher(String t) {
        // « Nouvel onglet » (bouton + de la barre Chrome) est present sur TOUTES les pages : ne surtout pas l'utiliser ici
        return t.contains("rechercher dans vos onglets") || t.startsWith("fermer l'onglet") || t.startsWith("close tab")
                || t.contains("search your tabs");
    }

    /** Bouton « Ouvrir Instagram » / « Ouvrir l'application » de la page web Instagram. */
    static boolean isOpenIgBtn(String t) {
        return t.equals("ouvrir instagram") || t.equals("ouvrir l'application") || t.equals("open instagram")
                || t.equals("open app") || t.equals("ouvrir l’application");
    }

    static boolean isKnownBrowser(String p) {
        if (p == null) return false;
        return p.equals("com.android.chrome") || p.startsWith("com.chrome.") || p.equals("com.google.android.apps.chrome")
                || p.equals("com.sec.android.app.sbrowser") || p.startsWith("org.mozilla.") || p.startsWith("com.brave.")
                || p.equals("com.microsoft.emmx") || p.startsWith("com.opera.") || p.equals("com.kiwibrowser.browser")
                || p.equals("com.vivaldi.browser") || p.equals("com.duckduckgo.mobile.android");
    }

    static boolean isTabButtonDesc(String t) {
        return (t.contains("onglet") && (t.startsWith("changer") || t.startsWith("passer") || t.startsWith("basculer") || t.contains("ouvert") || t.matches(".*\\d+.*")))
                || t.contains("switch or close tabs") || t.contains("tabs open");
    }

    // =====================================================================
    //  PR.SOCIAL (pr.social)
    // =====================================================================

    /**
     * v1.10.11 : nature de la fenetre de tache PR.SOCIAL a partir des textes et de leur hauteur (centre Y, en pixels) :
     * 0 = pas une fenetre de tache ; 1 = titre connu (ou titre illisible : on ne conclut pas) ; 2 = titre INCONNU (YouTube, Snapchat, Bilibili, commentaire...).
     * Le titre est le texte qui surmonte de pres « Récompense » (jamais une ligne de la liste visible derriere la fenetre).
     */
    static int prSheetState(String[] t, int[] cy, float k) {
        int rec = -1, cmp = -1;
        for (int i = 0; i < t.length; i++) {
            if (t[i].equals("récompense") && rec < 0) rec = i;
            else if (t[i].equals("compte") && cmp < 0) cmp = i;
        }
        if (rec < 0 || cmp < 0 || Math.abs(cy[cmp] - cy[rec]) > 40) return 0;
        boolean titleLike = false;
        for (int i = 0; i < t.length; i++) {
            if (i == rec || t[i].isEmpty()) continue;
            int dy = cy[rec] - cy[i];
            if (dy < 80 * k || dy > 260 * k) continue;
            String x = t[i];
            if (x.length() < 6 || x.startsWith("@") || x.startsWith("en ") || x.equals("récompense") || x.equals("compte") || x.startsWith("places") || x.startsWith("début")) continue;
            if (isPrRowTitle(x)) return 1;
            if (x.contains(" sur ") || x.contains(" on ")) titleLike = true;
        }
        return titleLike ? 2 : 1;
    }

    /** Titre d'une ligne de la liste : « Abonnement sur Instagram ». */
    /** PR.SOCIAL : type d'une ligne de tache : 2 = J'aime, 1 = abonnement. */
    static int prRowKind(String t) {
        if (isXLikeTitle(t) || t.startsWith("j'aime sur") || t.startsWith("aimez") || t.startsWith("like on")) return 2;
        return 1;
    }

    static boolean isPrRowTitle(String t) {
        return t.startsWith("abonnement sur instagram") || t.startsWith("j'aime sur instagram")
                || t.startsWith("suivez-nous sur instagram") || t.startsWith("suivez nous sur instagram")
                || t.startsWith("suivez sur instagram") || t.startsWith("abonnez-vous sur instagram")
                || t.startsWith("aimez sur instagram") || t.startsWith("aimez-nous sur instagram")
                || t.startsWith("follow us on instagram") || t.startsWith("follow on instagram")
                || t.startsWith("like on instagram") || t.startsWith("subscription on instagram")
                || t.startsWith("abonnement sur tiktok") || t.startsWith("j'aime sur tiktok") || t.startsWith("suivez-nous sur tiktok")
                || t.startsWith("follow on tiktok") || t.startsWith("like on tiktok") || t.startsWith("follow us on tiktok")
                || isXTitle(t);
    }

    /** Sous-titre d'une vraie tache de la liste : « @compte · places : 22,000 » (les lignes de l'historique n'ont pas « places : »). */
    static boolean isPrPlaces(String t) {
        return t.matches(".*places\\s*:\\s*\\d.*")
                || t.matches(".*\\d[\\s\u00a0\\u202f]*restants?(?!e).*")            // « @compte· 4 655 restants »
                || t.matches(".*\\d[\\s\u00a0\\u202f]*(left|remaining).*");}

    static boolean isContinue(String t) { return t.equals("continuer") || t.equals("continuer \u2192"); }

    /** Bandeau « Tâche en cours » (page actualisee) avec le bouton « Continuer ». */
    static boolean isPrRunningBanner(String t) { return t.startsWith("tâche en cours") || t.startsWith("tache en cours"); }

    static boolean isPrHandle(String t) { return t.matches("@[a-z0-9_.]{1,30}"); }

    /** « @elenaher08 · places : 22,000 » -> « elenaher08 » ; « » si le texte ne commence pas par un @compte. */
    static String prHandleOf(String t) {
        if (t == null || t.length() < 2 || t.charAt(0) != '@') return "";
        int i = 1;
        while (i < t.length() && i <= 30) {
            char c = t.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '_' || c == '.') i++; else break;
        }
        String h = t.substring(1, i);
        while (h.endsWith(".")) h = h.substring(0, h.length() - 1);
        return h;
    }

    /** « 143 tâches · @lyear60 » -> « lyear60 » (notre propre compte, a ne jamais ouvrir) ; « » sinon. */
    static String prOwnHandle(String t) {
        int k = t.indexOf("tâches \u00b7");
        if (k < 0) k = t.indexOf("taches \u00b7");
        if (k < 0) return "";
        int a = t.indexOf('@', k);
        return a < 0 ? "" : prHandleOf(t.substring(a));
    }

    /** Entete de la page « Tâches » (liste) : compteur, filtres Type / Tri. */
    static boolean isPrListHead(String t) {
        return t.contains("tâches \u00b7") || t.contains("taches \u00b7") || t.equals("tri") || t.equals("type")
                || t.equals("les mieux payées") || t.startsWith("tri ") || t.startsWith("type ");
    }

    /** Page PR.SOCIAL reconnaissable (liste, fenetre de tache, barre du bas). Mots trop generiques (Type, Tri) exclus. */
    static boolean isPrMarker(String t) {
        return isPrRowTitle(t) || isNext(t) || isVerify(t) || isStart(t) || isPrRunningBanner(t)
                || t.contains("tâches \u00b7") || t.contains("taches \u00b7")
                || t.equals("portefeuille") || t.equals("mes tâches") || t.equals("mes taches")
                || t.equals("récompense") || t.equals("places restantes")
                || t.startsWith("nous vérifions nous-mêmes") || t.startsWith("en vérification")
                || t.startsWith("ouvrez le profil") || t.startsWith("confirmez votre")
                || isBrokenLink(t) || isCancelTask(t) || isConfirmCancel(t) || isConfirmReport(t) || isKeep(t);
    }

    /** Signature de contenu : les chiffres sont masques (minuteur, compteurs) pour ne pas changer a chaque seconde. */
    static String sigText(String t) {
        StringBuilder b = new StringBuilder(t.length());
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            b.append(c >= '0' && c <= '9' ? '#' : c);
        }
        return b.toString();
    }
}
