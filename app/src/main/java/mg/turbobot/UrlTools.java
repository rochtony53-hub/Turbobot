package mg.turbobot;

/** v1.10.51 — petits outils d'adresses sans dépendance Android (donc testables). */
final class UrlTools {
    private UrlTools() { }

    /**
     * Lien « intent://… » (Facebook, boîtes e-mail…) : l'application externe n'est jamais ouverte, mais si le lien porte
     * « S.browser_fallback_url=https%3A%2F%2F… » on renvoie cette adresse web (http / https seulement), sinon null.
     */
    static String intentFallback(String url) {
        if (url == null) return null;
        String low = url.toLowerCase(java.util.Locale.ROOT);
        if (!low.startsWith("intent:")) return null;
        String key = "s.browser_fallback_url=";
        int i = low.indexOf(key);
        if (i < 0) return null;
        int a = i + key.length();
        int b = url.indexOf(';', a);
        String v = b < 0 ? url.substring(a) : url.substring(a, b);
        try { v = java.net.URLDecoder.decode(v, "UTF-8"); } catch (Exception e) { return null; }
        String lv = v.toLowerCase(java.util.Locale.ROOT);
        return (lv.startsWith("http://") || lv.startsWith("https://")) ? v : null;
    }

    /** Adresse web sûre à ouvrir / copier depuis un appui long sur un lien (http / https seulement). */
    static boolean isWeb(String url) {
        if (url == null) return false;
        String l = url.trim().toLowerCase(java.util.Locale.ROOT);
        return l.startsWith("http://") || l.startsWith("https://");
    }
}
