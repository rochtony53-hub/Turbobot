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
    static boolean isVerify(String t) { return t.startsWith("vérifier mon abonnement") || t.startsWith("verifier mon abonnement"); }
    static boolean isStart(String t) { return t.startsWith("commencer") && t.length() <= 30; }
    static boolean isTaskRow(String t) { return t.startsWith("s'abonner sur instagram"); }
    static boolean isLinkText(String t) { return t.contains("instagram.com/") && t.length() <= 80; }
    static boolean isBrokenLink(String t) { return t.startsWith("le lien ne marche pas"); }
    static boolean isCancelTask(String t) { return t.startsWith("annuler la tâche") || t.startsWith("annuler la tache"); }
    static boolean isCopy(String t) { return t.equals("copier"); }

    /** Page TurboAbonnes reconnaissable (liste ou fenetre de tache). */
    static boolean isTurboMarker(String t) {
        return isNext(t) || isVerify(t) || isStart(t) || isTaskRow(t) || isBrokenLink(t)
                || t.equals("ouvertes") || t.startsWith("c'est noté") || t.startsWith("tous les réseaux");
    }

    static boolean isFollowBtn(String t) { return t.equals("suivre") || t.equals("follow"); }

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
}
