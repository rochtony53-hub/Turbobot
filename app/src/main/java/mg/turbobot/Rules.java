package mg.turbobot;

import java.util.Locale;

/** Regles de reconnaissance de texte, sans dependance Android (testables sur une JVM). */
final class Rules {
    private Rules() {}

    static final String IG_PKG = "com.instagram.android";

    static String norm(CharSequence cs) {
        if (cs == null) return "";
        return cs.toString().replace('’', '\'').replace('‘', '\'')
                .replace(' ', ' ').replace(' ', ' ').trim().toLowerCase(Locale.ROOT);
    }

    static boolean isNext(String t) { return t.startsWith("tâche suivante") || t.startsWith("tache suivante"); }
    static boolean isVerify(String t) { return (t.startsWith("vérifier mon") || t.startsWith("verifier mon")) && t.length() <= 40; }

    /** 1 = abonnement, 2 = like, 0 = autre tache (inconnue). Depuis un texte de la fenetre de tache. */
    static int kindOf(String t) {
        if (t.contains("abonne-toi") || t.contains("confirme ton abonnement") || t.contains("mon abonnement")
                || t.contains("confirmez votre abonnement") || t.contains("suivez-le")) return 1;
        if (t.contains("like-la") || t.contains("confirme ton like") || t.contains("mon like")) return 2;
        return 0;
    }

    static int verifyKind(String t) { return kindOf(t); }

    static int rowKind(String t) {
        if (t.startsWith("s'abonner sur instagram")) return 1;
        if (t.startsWith("liker sur instagram")) return 2;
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
        if (t.contains("n'aime plus") || t.contains("unlike") || t.contains("aimé")) return false;
        return t.equals("j'aime") || t.equals("like") || t.equals("aimer") || t.startsWith("j'aime ") || t.startsWith("like ");
    }

    static boolean isLikedIg(String t) {
        return t.contains("n'aime plus") || t.contains("unlike") || t.equals("aimé") || t.equals("aimé(e)")
                || t.equals("liked") || t.contains("vous aimez");
    }
    static boolean isStart(String t) { return t.startsWith("commencer") && t.length() <= 30; }
    static boolean isTaskRow(String t) { return rowKind(t) != 0; }
    static boolean isLinkText(String t) { return t.contains("instagram.com/") && t.length() <= 80; }
    /** Textes propres a une fenetre de tache que le robot ne sait pas faire (story, capture d'ecran a envoyer...). */
    static boolean isUnknownSheetText(String t) {
        return t.startsWith("envoyer pour v") || t.contains("ajouter une capture") || t.startsWith("enregistrer ou partager")
                || t.startsWith("copie le texte") || t.startsWith("publie l'image");
    }
    /** Page « Mes taches » (historique) : les lignes « S'abonner sur Instagram » y sont des resultats, jamais des taches a ouvrir. */
    static boolean isHistoryMarker(String t) {
        return t.equals("approuvées") || t.equals("refusées") || t.startsWith("gagné :") || t.startsWith("gagné:")
                || t.equals("7 derniers jours") || t.equals("30 derniers jours");
    }

    static boolean isTasksTab(String t) { return t.equals("tâches") || t.equals("taches"); }
    /** « Le lien ne marche pas » (TurboAbonnes) / « Le lien ne fonctionne pas » (PR.SOCIAL) : INTERDIT, jamais touche. */
    static boolean isBrokenLink(String t) { return t.startsWith("le lien ne marche pas") || t.startsWith("le lien ne fonctionne pas"); }
    static boolean isCancelTask(String t) { return t.startsWith("annuler la tâche") || t.startsWith("annuler la tache"); }
    static boolean isCopy(String t) { return t.equals("copier") || t.startsWith("copier le lien") || t.equals("copy"); }

    /** Page TurboAbonnes reconnaissable (liste ou fenetre de tache). */
    static boolean isTurboMarker(String t) {
        return isUnknownSheetText(t) || isNext(t) || isVerify(t) || isStart(t) || isTaskRow(t) || isBrokenLink(t) || isConfirmCancel(t) || isConfirmReport(t) || isKeep(t) || isCancelTask(t)
                || t.startsWith("liker sur instagram")
                || t.equals("ouvertes") || t.startsWith("c'est noté") || t.startsWith("tous les réseaux");
    }

    static boolean isFollowBtn(String t) {
        return t.equals("suivre") || t.equals("follow") || t.equals("suivre en retour") || t.equals("follow back");
    }

    /** Etat "deja suivi" ou "demande envoyee" sur le profil Instagram. */
    static boolean isFollowedText(String t) {
        return t.equals("suivi(e)") || t.equals("suivi") || t.equals("abonné(e)") || t.equals("abonné")
                || t.equals("following") || t.equals("demande envoyée") || t.equals("demandé") || t.equals("requested")
                || t.equals("suivi(e) ˅");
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
                || t.contains("le lien sur lequel vous avez cliqué");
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

    /** Texte propre a une fenetre (feuille) de tache : tant qu'elle est la, on ne touche pas la liste. */
    static boolean isSheetText(String t) {
        return t.startsWith("en cours") || t.equals("récompense") || t.startsWith("confirme ton")
                || t.startsWith("ouvre le") || t.startsWith("ouvre la") || t.startsWith("envoi")
                || t.contains("pas de capture") || t.startsWith("depuis le compte") || t.equals("places restantes")
                || t.startsWith("commencée") || t.startsWith("c'est noté") || t.startsWith("annuler cette")
                || t.startsWith("le lien n'ouvre pas") || t.equals("compte")
                // PR.SOCIAL
                || t.startsWith("ouvrez le profil") || t.startsWith("confirmez votre") || t.startsWith("en vérification")
                || t.startsWith("nous vérifions") || t.startsWith("la vérification prend") || t.startsWith("la récompense est ajoutée");
    }


    // =====================================================================
    //  PR.SOCIAL (pr.social)
    // =====================================================================

    /** Titre d'une ligne de la liste : « Abonnement sur Instagram ». */
    static boolean isPrRowTitle(String t) { return t.startsWith("abonnement sur instagram"); }

    /** Sous-titre d'une vraie tache de la liste : « @compte · places : 22,000 » (les lignes de l'historique n'ont pas « places : »). */
    static boolean isPrPlaces(String t) { return t.matches(".*places\\s*:\\s*\\d.*"); }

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
