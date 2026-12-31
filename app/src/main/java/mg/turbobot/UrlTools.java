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

    // ------------------------------------------------------------------ v1.10.57 : économiseur de données (forfait du client)
    private static final String[] VIDEO_EXT = {"mp4", "webm", "m4s", "m3u8", "mpd", "mov", "m4v", "mkv", "3gp", "flv"};
    private static final String[] IMAGE_EXT = {"jpg", "jpeg", "png", "webp", "gif", "avif", "heic", "bmp"};

    private static boolean in(String[] list, String v) { for (String x : list) if (x.equals(v)) return true; return false; }

    /** Adresse sans « ?requête » ni « #ancre », en minuscules ; null si ce n'est pas du http(s). */
    private static String base(String url) {
        if (url == null) return null;
        String u = url.trim().toLowerCase(java.util.Locale.ROOT);
        if (!(u.startsWith("http://") || u.startsWith("https://"))) return null;
        int q = u.indexOf('?'); if (q >= 0) u = u.substring(0, q);
        int h = u.indexOf('#'); if (h >= 0) u = u.substring(0, h);
        return u;
    }

    private static String ext(String base) {
        int sl = base.lastIndexOf('/');
        String last = sl < 0 ? base : base.substring(sl + 1);
        int d = last.lastIndexOf('.');
        return d < 0 ? "" : last.substring(d + 1);
    }

    private static String host(String base) {
        int a = base.indexOf("://") + 3;
        int b = base.indexOf('/', a);
        String h = b < 0 ? base.substring(a) : base.substring(a, b);
        int at = h.lastIndexOf('@'); if (at >= 0) h = h.substring(at + 1);
        int c = h.indexOf(':'); if (c >= 0) h = h.substring(0, c);
        return h;
    }

    /**
     * Faut-il COUPER cette requête pour économiser les données mobiles ? Vidéos (partout) ; sur Instagram aussi les images des serveurs
     * d'Instagram / Facebook (cdninstagram.com, fbcdn.net). Jamais les scripts, styles, polices, JSON, pages : le site continue de fonctionner.
     */
    static boolean heavyMedia(String url, boolean instagram) {
        String b = base(url);
        if (b == null) return false;
        String e = ext(b);
        if (in(VIDEO_EXT, e)) return true;
        if (!instagram) return false;
        String h = host(b);
        if (!(h.equals("cdninstagram.com") || h.endsWith(".cdninstagram.com") || h.equals("fbcdn.net") || h.endsWith(".fbcdn.net"))) return false;
        if (b.contains("/o1/v/") || b.contains("/v/t16") || b.contains("/v/t2/")) return true;     // chemins des vidéos d'Instagram
        return in(IMAGE_EXT, e);
    }
}
