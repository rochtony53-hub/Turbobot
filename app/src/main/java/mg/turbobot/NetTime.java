package mg.turbobot;

import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Heure « officielle » lue en ligne (en-tete HTTP « Date » d'un serveur HTTPS public).
 * Sert uniquement a verifier la date de licence : ni donnee personnelle ni jeton n'est envoye
 * (simple requete HEAD sans corps ni cookie). A appeler hors du thread principal.
 */
final class NetTime {

    private static final String[] HOSTS = {
            "https://www.google.com/",
            "https://www.cloudflare.com/",
            "https://github.com/"
    };

    private NetTime() {}

    /** Heure du serveur en ms (epoch), ou -1 si aucun serveur n'a repondu. */
    static long fetch() {
        for (String h : HOSTS) {
            long t = fetchOne(h);
            if (t > 0L) return t;
        }
        return -1L;
    }

    private static long fetchOne(String url) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setRequestMethod("HEAD");
            c.setInstanceFollowRedirects(false);
            c.setUseCaches(false);
            c.setConnectTimeout(5000);
            c.setReadTimeout(5000);
            c.setRequestProperty("Connection", "close");
            c.getResponseCode();                       // ouvre la connexion (la reponse peut etre une redirection)
            return parseHttpDate(c.getHeaderField("Date"));
        } catch (Throwable e) {
            return -1L;
        } finally {
            if (c != null) {
                try { c.disconnect(); } catch (Throwable ignored) { }
            }
        }
    }

    /** « Tue, 08 Dec 2026 02:39:00 GMT » -> ms epoch ; -1 si illisible. */
    static long parseHttpDate(String s) {
        if (s == null) return -1L;
        try {
            SimpleDateFormat f = new SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", Locale.US);
            f.setTimeZone(TimeZone.getTimeZone("GMT"));
            f.setLenient(false);
            return f.parse(s.trim()).getTime();
        } catch (Throwable e) {
            return -1L;
        }
    }
}
