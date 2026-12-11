package mg.turbobot;

import android.content.Context;
import android.content.SharedPreferences;
import android.provider.Settings;
import android.util.Base64;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.util.Arrays;
import java.util.Locale;
import java.util.UUID;

/**
 * Etat local de la licence.
 *
 * - Un jeton signe par l'application Admin est verifie avec la cle publique (assets/license_pubkey.txt).
 * - Un jeton = une date limite absolue + un appareil ; l'activation compare la date a l'heure EN LIGNE.
 * - Reinstaller l'application ou reculer l'horloge ne redonne aucun jour.
 * - Si l'horloge du telephone est reculee, la licence est suspendue jusqu'au retour a l'heure.
 * - L'heure en ligne est relevee de temps en temps : si elle depasse la fin, la licence expire.
 * - Les donnees sont scellees (empreinte) pour detecter une modification directe du fichier.
 */
final class LicenseManager {

    // Etats de la licence
    static final int NONE = LicenseLogic.NONE;        // aucun jeton active
    static final int ACTIVE = LicenseLogic.ACTIVE;
    static final int EXPIRED = LicenseLogic.EXPIRED;
    static final int CLOCK = LicenseLogic.CLOCK;      // horloge reculee
    static final int NO_KEY = 4;      // cle publique absente : verrouille par securite
    static final int TAMPERED = 5;    // donnees de licence alterees

    // Resultats d'une activation
    static final int A_OK = 0;
    static final int A_BAD_FORMAT = 1;
    static final int A_BAD_SIGNATURE = 2;
    static final int A_WRONG_DEVICE = LicenseLogic.A_WRONG_DEVICE;
    static final int A_ALREADY_USED = LicenseLogic.A_ALREADY_USED;
    static final int A_CLOCK = LicenseLogic.A_CLOCK;
    static final int A_DATE_PASSED = LicenseLogic.A_DATE_PASSED;
    static final int A_NO_KEY = 6;
    static final int A_OLD_TOKEN = LicenseLogic.A_OLD_TOKEN;
    static final int A_NOT_BOUND = LicenseLogic.A_NOT_BOUND;
    static final int A_PUBLIC_LONG = LicenseLogic.A_PUBLIC_LONG;
    static final int A_NO_NET = LicenseLogic.A_NO_NET;

    static final long DAY_MS = LicenseLogic.DAY_MS;
    private static final String FILE = "turbobot_license";
    private static final String SALT = "turbobot-license-seal-v1";
    private static final Object LOCK = new Object();

    private static PublicKey cachedKey;
    private static boolean keyLoaded;

    private final Context ctx;
    private final SharedPreferences sp;

    LicenseManager(Context c) {
        ctx = c.getApplicationContext();
        sp = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    // =====================================================================
    //  Cle publique
    // =====================================================================

    private PublicKey publicKey() {
        synchronized (LOCK) {
            if (keyLoaded) return cachedKey;
            keyLoaded = true;
            try (InputStream in = ctx.getAssets().open("license_pubkey.txt")) {
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                byte[] buf = new byte[1024];
                int n;
                while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
                String b64 = new String(bo.toByteArray(), StandardCharsets.UTF_8).replaceAll("\\s+", "");
                if (b64.isEmpty() || b64.startsWith("NON_CONFIGUREE")) return null;
                byte[] der = Base64.decode(b64, Base64.DEFAULT);
                cachedKey = KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(der));
            } catch (Throwable t) {
                cachedKey = null;
            }
            return cachedKey;
        }
    }

    // =====================================================================
    //  Code appareil
    // =====================================================================

    private byte[] deviceTag() {
        String seed = null;
        try {
            seed = Settings.Secure.getString(ctx.getContentResolver(), Settings.Secure.ANDROID_ID);
        } catch (Throwable ignored) { }
        if (seed == null || seed.isEmpty()) {
            seed = sp.getString("fallback_id", null);
            if (seed == null) {
                seed = UUID.randomUUID().toString();
                sp.edit().putString("fallback_id", seed).apply();
            }
        }
        return LicenseCodec.deviceTag(seed);
    }

    /** Code a communiquer a l'administrateur, ex. "TB-A1B2-C3D4" (le « TB- » designe TurboBot). */
    String deviceCode() {
        return "TB-" + LicenseCodec.deviceCode(deviceTag());      // « TB- » : l'administrateur reconnait un code TurboBot
    }

    // =====================================================================
    //  Etat persistant (scelle)
    // =====================================================================

    /** Etat persistant : les regles sont dans LicenseLogic ; ici on ajoute le drapeau d'alteration. */
    private static final class State {
        final LicenseLogic.State v = new LicenseLogic.State();
        boolean tampered;
    }

    private String seal(State s) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            // « net » n'entre dans l'empreinte que s'il est renseigne : les licences enregistrees avant 1.9.20 restent valides
            String data = s.v.exp + "|" + s.v.act + "|" + s.v.last + "|" + s.v.used + "|" + deviceCode()
                    + (s.v.net != 0L ? "|net" + s.v.net : "") + "|" + SALT;
            byte[] h = md.digest(data.getBytes(StandardCharsets.UTF_8));
            return LicenseCodec.hex(Arrays.copyOf(h, 16));
        } catch (Throwable t) {
            return "";
        }
    }

    /** null = aucune donnee ; sinon l'etat (tampered = vrai si l'empreinte ne correspond pas). */
    private State load() {
        if (!sp.contains("exp") && !sp.contains("used")) return null;
        State s = new State();
        s.v.exp = sp.getLong("exp", 0L);
        s.v.act = sp.getLong("act", 0L);
        s.v.last = sp.getLong("last", 0L);
        s.v.used = sp.getString("used", "");
        s.v.net = sp.getLong("net", 0L);
        String mac = sp.getString("mac", "");
        s.tampered = !mac.equals(seal(s));
        return s;
    }

    private void save(State s) {
        sp.edit()
                .putLong("exp", s.v.exp)
                .putLong("act", s.v.act)
                .putLong("last", s.v.last)
                .putString("used", s.v.used)
                .putLong("net", s.v.net)
                .putString("mac", seal(s))
                .apply();
    }

    // =====================================================================
    //  Etat de la licence
    // =====================================================================

    int status() {
        synchronized (LOCK) {
            if (publicKey() == null) return NO_KEY;
            State s = load();
            if (s == null) return NONE;
            if (s.tampered) return TAMPERED;
            long before = s.v.last;
            int st = LicenseLogic.status(s.v, System.currentTimeMillis());
            if (s.v.last > before + 60000L) save(s);     // on retient le dernier instant vu
            syncAsync();
            return st;
        }
    }

    boolean isActive() {
        return status() == ACTIVE;
    }

    long expiresAt() {
        synchronized (LOCK) {
            State s = load();
            return s == null ? 0L : s.v.exp;
        }
    }

    long remainingMs() {
        long left = expiresAt() - System.currentTimeMillis();
        return Math.max(0L, left);
    }

    // =====================================================================
    //  Activation d'un jeton
    // =====================================================================

    /**
     * Active un jeton. DOIT etre appele hors du thread principal (lit l'heure en ligne).
     * La date limite est comparee a l'heure EN LIGNE, pas a celle du telephone : reculer l'horloge
     * ou reinstaller l'application ne permet donc jamais de reutiliser un jeton expire.
     */
    int activate(String tokenText) {
        PublicKey pk;
        LicenseCodec.Result r;
        synchronized (LOCK) {
            pk = publicKey();
            if (pk == null) return A_NO_KEY;
            r = LicenseCodec.verify(pk, tokenText);
            if (r.code == LicenseCodec.BAD_FORMAT) return A_BAD_FORMAT;
            if (r.code != LicenseCodec.OK) return A_BAD_SIGNATURE;
            int pre = LicenseLogic.precheck(r.token, deviceTag());
            if (pre != LicenseLogic.A_OK) return pre;
        }
        long netNow = NetTime.fetch();                 // reseau : hors verrou
        synchronized (LOCK) {
            if (netNow <= 0L) return A_NO_NET;
            State s = load();
            if (s == null || s.tampered) s = new State();
            long tz = java.util.TimeZone.getDefault().getOffset(netNow);
            int res = LicenseLogic.activate(s.v, r.token, deviceTag(), netNow, tz);
            if (res == LicenseLogic.A_OK) save(s);
            return res;
        }
    }

    // =====================================================================
    //  Heure en ligne (releve periodique, en arriere-plan)
    // =====================================================================

    private static long nextSyncAt;        // SystemClock.elapsedRealtime()
    private static boolean syncing;

    /** Lit l'heure en ligne de temps en temps (max 1 fois / 30 min ; reessai apres 10 min si hors ligne). */
    private void syncAsync() {
        synchronized (LOCK) {
            long t = android.os.SystemClock.elapsedRealtime();
            if (syncing || t < nextSyncAt) return;
            State s = load();
            if (s == null || s.tampered || s.v.exp == 0L) return;
            syncing = true;
            nextSyncAt = t + 10 * 60000L;
        }
        Thread th = new Thread(new Runnable() {
            @Override public void run() {
                long net = -1L;
                try { net = NetTime.fetch(); } catch (Throwable ignored) { }
                synchronized (LOCK) {
                    syncing = false;
                    if (net > 0L) {
                        nextSyncAt = android.os.SystemClock.elapsedRealtime() + 30 * 60000L;
                        try {
                            State s = load();
                            if (s != null && !s.tampered && LicenseLogic.sync(s.v, net)) save(s);
                        } catch (Throwable ignored) { }
                    }
                }
            }
        }, "turbobot-nettime");
        th.setDaemon(true);
        th.start();
    }

    // =====================================================================
    //  Textes
    // =====================================================================

    static String describeActivation(int code) {
        switch (code) {
            case A_OK: return "Jeton accepté : licence activée.";
            case A_BAD_FORMAT: return "Jeton illisible. Copiez-le en entier, sans rien ajouter.";
            case A_BAD_SIGNATURE: return "Jeton invalide (il n'a pas été créé par l'administrateur).";
            case A_WRONG_DEVICE: return "Ce jeton est réservé à un autre appareil.";
            case A_ALREADY_USED: return "Ce jeton a déjà été utilisé. Demandez-en un nouveau.";
            case A_OLD_TOKEN: return "Ce jeton est d'un ancien format : cette version de TurboBot ne l'accepte plus. Demandez un nouveau jeton à l'administrateur (avec votre code appareil).";
            case A_NOT_BOUND: return "Ce jeton n'est lié à aucun appareil : il n'est plus accepté. Envoyez votre code appareil (affiché dans « Licence ») à l'administrateur pour recevoir un jeton personnel.";
            case A_PUBLIC_LONG: return "Ce jeton public est valable trop longtemps : il n'est pas accepté. Demandez un jeton personnel à l'administrateur.";
            case A_NO_NET: return "Connexion Internet nécessaire pour activer le jeton (vérification de la date). Connectez-vous puis réessayez.";
            case A_DATE_PASSED: return "Ce jeton n'est plus valable : sa date limite est dépassée. Demandez-en un nouveau.";
            case A_CLOCK: return "L'heure du téléphone a été reculée. Remettez l'heure exacte puis réessayez.";
            default: return "Licence non configurée dans cette version de l'application.";
        }
    }

    /** "12 j 5 h", "5 h 30 min", "12 min" (anglais : "12 d 5 h"). */
    static String formatRemaining(long ms) {
        long min = ms / 60000L;
        long d = min / (24 * 60);
        long h = (min % (24 * 60)) / 60;
        long m = min % 60;
        if (d > 0) return d + (" j ") + h + " h";
        if (h > 0) return h + " h " + m + " min";
        return Math.max(1, m) + " min";
    }

    static String formatDate(long ms) {
        return new java.text.SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.FRANCE).format(new java.util.Date(ms));
    }
}
