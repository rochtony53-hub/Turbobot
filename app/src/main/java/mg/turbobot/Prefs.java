package mg.turbobot;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Reglages et compteurs persistants (valeurs lues toujours bornees). */
final class Prefs {
    private static final String FILE = "turbobot";
    static final int DEF_MAX_PER_HOUR = 0;     // 0 = illimite (v1.10.46)
    static final int DEF_MAX_PER_DAY = 0;      // 0 = illimite (v1.8.0)
    static final int DEF_MIN_GAP_S = 3;
    static final int DEF_MAX_GAP_S = 6;
    static final int DEF_PAUSE_EVERY = 40;
    static final int DEF_PAUSE_MIN_S = 60;
    static final int DEF_PAUSE_MAX_S = 120;

    private final SharedPreferences sp;
    private final Context ctx;
    private java.util.Set<String> homePkgs = new java.util.HashSet<>();
    private long homePkgsAt;

    Prefs(Context c) {
        ctx = c.getApplicationContext();
        sp = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE);
        if (sp.getInt("mig_v180", 0) < 1) {        // v1.8.0 : limite de taches par jour = 0 (illimite) par defaut, une seule fois
            sp.edit().remove("max_day").putInt("mig_v180", 1).apply();
        }
        if (sp.getInt("mig_v1126", 0) < 1) {       // v1.10.26 : TOUS les reseaux et types de taches (abonnement, J'aime, commentaire X) recoches par defaut, une seule fois
            SharedPreferences.Editor ed = sp.edit();
            for (String k : sp.getAll().keySet()) {
                if (k.startsWith("net_") || k.startsWith("kind_") || k.equals("x_comment")) ed.remove(k);
            }
            ed.putInt("mig_v1126", 1).apply();
        }
    }

    /**
     * Ecran d'accueil du telephone (« Lanceur d'applications », launcher MIUI...), systeme ou notre propre appli :
     * jamais un navigateur ni l'appli du site. Memoriser un tel paquet faisait « ouvrir le site » = ouvrir l'ecran d'accueil.
     */
    boolean isBadHost(String pkg) {
        if (pkg == null || pkg.isEmpty()) return false;
        if (pkg.equals(ctx.getPackageName()) || pkg.startsWith("com.android.systemui") || pkg.equals("android")
                || pkg.contains("launcher")) return true;
        long now = System.currentTimeMillis();
        if (now - homePkgsAt > 60000L) {
            homePkgsAt = now;
            java.util.Set<String> set = new java.util.HashSet<>();
            try {
                PackageManager pm = ctx.getPackageManager();
                Intent h = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
                for (ResolveInfo ri : pm.queryIntentActivities(h, 0)) {
                    if (ri.activityInfo != null && ri.activityInfo.packageName != null) set.add(ri.activityInfo.packageName);
                }
                ResolveInfo def = pm.resolveActivity(h, PackageManager.MATCH_DEFAULT_ONLY);
                if (def != null && def.activityInfo != null && def.activityInfo.packageName != null) set.add(def.activityInfo.packageName);
            } catch (Throwable ignored) { }
            homePkgs = set;
        }
        return homePkgs.contains(pkg);
    }

    private static int clamp(int v, int lo, int hi) { return Math.max(lo, Math.min(hi, v)); }

    int maxPerHour() { return clamp(sp.getInt("max_hour", DEF_MAX_PER_HOUR), 0, 10000); }
    void setMaxPerHour(int v) { sp.edit().putInt("max_hour", clamp(v, 0, 10000)).apply(); }
    /** Dates (ms, horloge murale) des dernieres validations, sur 60 min au plus. */
    synchronized long[] hourStamps(long now) {
        String raw = sp.getString("hour_log", "");
        java.util.ArrayList<Long> l = new java.util.ArrayList<Long>();
        if (raw != null && !raw.isEmpty()) for (String x : raw.split(",")) {
            try { long t = Long.parseLong(x.trim()); if (t > now - Rules.HOUR_MS && t <= now + 60000L) l.add(t); } catch (NumberFormatException ignored) { }
        }
        long[] r = new long[l.size()];
        for (int i = 0; i < r.length; i++) r[i] = l.get(i);
        return r;
    }
    int doneLastHour() { return Rules.hourCount(hourStamps(System.currentTimeMillis()), System.currentTimeMillis()); }
    /** 0 = on peut commencer une tache ; sinon ms a attendre (limite par heure atteinte). */
    long hourWaitMs() { long now = System.currentTimeMillis(); return Rules.hourWaitMs(hourStamps(now), maxPerHour(), now); }
    int maxPerDay() { return clamp(sp.getInt("max_day", DEF_MAX_PER_DAY), 0, 100000); }
    int minGapS() { return clamp(sp.getInt("min_gap", DEF_MIN_GAP_S), 1, 3600); }
    int maxGapS() { return Math.max(minGapS(), clamp(sp.getInt("max_gap", DEF_MAX_GAP_S), 1, 7200)); }
    int pauseEvery() { return clamp(sp.getInt("pause_every", DEF_PAUSE_EVERY), 0, 10000); }
    int pauseMinS() { return clamp(sp.getInt("pause_min", DEF_PAUSE_MIN_S), 1, 3600); }
    int pauseMaxS() { return Math.max(pauseMinS(), clamp(sp.getInt("pause_max", DEF_PAUSE_MAX_S), 1, 7200)); }
    // ---- Commentaires Instagram (un par ligne) pour les taches « Commenter » ----
    /** Modele de 35 commentaires anglais (positifs ou neutres, sans lien ni @) : charges par le bouton des Reglages, jamais actifs par defaut. */
    static final String SAMPLE_COMMENTS = "Great post, really enjoyed this!\nLove the vibe of this one.\nNice shot, the colors are beautiful.\nThis is really well done, keep it up!\nAmazing content, thanks for sharing.\nSuch a cool idea, I like it a lot.\nVery inspiring, great work!\nThis made my day, well done.\nSolid post, looking forward to more.\nBeautiful composition, great job.\nThanks for sharing this, really nice.\nWow, this looks fantastic!\nReally like the style here.\nClean and simple, well done.\nThis is exactly what I needed to see today.\nGreat energy in this one.\nSuper quality, keep going!\nSuch a nice moment captured.\nImpressive work, congrats!\nNice content, I will follow for more.\nThe details here are great.\nReally creative, I like your approach.\nGood vibes all around.\nWell put together, thank you!\nThis is a great one, thanks.\nLooks awesome, nice job.\nHonestly one of the best I have seen today.\nLovely post, have a great day!\nVery cool, great job on this.\nFresh and original, I like it.\nGreat picture, love the light.\nThanks for the inspiration!\nThis is really good, well done.\nNice work, you should be proud.\nGreat message, thanks for posting.";
    static final String DEF_COMMENTS = "";   // vide par defaut : les taches « Commenter » sont ignorees (comme en 1.5.2) tant que vous ne saisissez pas de commentaires
    String comments() { return sp.getString("comments", DEF_COMMENTS); }
    void setComments(String v) { sp.edit().putString("comments", v == null ? "" : v).apply(); }
    java.util.List<String> commentList() {
        java.util.List<String> out = new java.util.ArrayList<>();
        for (String l : comments().split("\\r?\\n")) { String t = l.trim(); if (t.length() > 0) out.add(t); }
        return out;
    }
    boolean commentsOn() { return !commentList().isEmpty(); }
    String pickComment() {
        java.util.List<String> l = commentList();
        if (l.isEmpty()) return "";
        return l.get(new java.util.Random().nextInt(l.size()));
    }
    // ---- Site : TurboAbonnes ou PR.SOCIAL (chacun garde son propre navigateur / appli) ----
    static final String SITE_TURBO = "turbo";
    static final String SITE_PR = "pr";
    static final int DEF_SPEED = 2;

    String site() { return SITE_PR.equals(sp.getString("site", SITE_TURBO)) ? SITE_PR : SITE_TURBO; }
    boolean isPr() { return SITE_PR.equals(site()); }
    void setSite(String s) { sp.edit().putString("site", SITE_PR.equals(s) ? SITE_PR : SITE_TURBO).apply(); }
    String siteName() { return isPr() ? "PR.SOCIAL" : "TurboAbonnes"; }

    private String browserKey() { return isPr() ? "browser_pr" : "browser"; }
    /** v1.10.1 : reseaux des taches (les deux sites) : Instagram et TikTok coches par defaut. */
    boolean netIg() { return sp.getBoolean("net_ig", true); }
    boolean netTt() { return sp.getBoolean("net_tt", true); }
    void setNetIg(boolean v) { sp.edit().putBoolean("net_ig", v).apply(); }
    void setNetTt(boolean v) { sp.edit().putBoolean("net_tt", v).apply(); }
    /** "all" (les deux, defaut), "ig" ou "tt". */
    String net() { boolean a = netIg(), b = netTt(); return a == b ? (a ? "all" : "none") : b ? "tt" : "ig"; }
    /** v1.10.3 : X (PR.SOCIAL : abonnement + J'aime) et Facebook (TurboAbonnes : S'abonner), coches par defaut. */
    boolean netX() { return sp.getBoolean("net_x", true); }
    boolean netFb() { return sp.getBoolean("net_fb", true); }
    /** v1.10.16 : types de taches (menu du bloc flottant) : Abonnement et J'aime, coches par defaut. */
    boolean kindFollow() { return sp.getBoolean("kind_follow", true); }
    boolean kindLike() { return sp.getBoolean("kind_like", true); }
    void setKindFollow(boolean v) { sp.edit().putBoolean("kind_follow", v).apply(); }
    void setKindLike(boolean v) { sp.edit().putBoolean("kind_like", v).apply(); }
    /** v1.10.17 : types par reseau (menu du bloc flottant) : net = ig / tt / x / fb ; k = 1 abonnement, 2 J'aime, 3 commentaire (X). Valeur par defaut = ancien reglage global (v1.10.16). */
    boolean kindOn(String net, int k) {
        if ("x".equals(net) && k == 3) return xComment();
        return sp.getBoolean("kind_" + net + "_" + k, k == 1 ? kindFollow() : k == 2 ? kindLike() : true);
    }
    void setKind(String net, int k, boolean v) {
        if ("x".equals(net) && k == 3) { setXComment(v); return; }
        sp.edit().putBoolean("kind_" + net + "_" + k, v).apply();
    }
    /** v1.10.27 : @compte X du robot (appris a la premiere reponse retrouvee) : sert a reconnaitre MA reponse parmi d'autres. */
    String xHandle() { return sp.getString("x_handle", ""); }
    void setXHandle(String h) { sp.edit().putString("x_handle", h == null ? "" : h).apply(); }
    /** v1.10.4 : « Commenter sur X » (PR.SOCIAL), coche par defaut. */
    boolean xComment() { return sp.getBoolean("x_comment", true); }
    void setXComment(boolean v) { sp.edit().putBoolean("x_comment", v).apply(); }
    void setNetX(boolean v) { sp.edit().putBoolean("net_x", v).apply(); }
    void setNetFb(boolean v) { sp.edit().putBoolean("net_fb", v).apply(); }

    /** v1.10.0 : TurboAbonnes s'ouvre dans la WebView de TurboPR (lecture par script, plus par l'arbre de Chrome). */
    /** v1.10.54 : l'Accueil utilise le navigateur intégré (arrière-plan) au lieu de l'application du site. Par défaut : PR.SOCIAL oui, TurboAbonnés non (il garde son mode WebView). */
    boolean integrated() { return sp.getBoolean("integ_" + site(), isPr()); }
    void setIntegrated(boolean v) { sp.edit().putBoolean("integ_" + site(), v).apply(); }

    boolean turboWeb() { return sp.getBoolean("turbo_web", true); }
    void setTurboWeb(boolean v) { sp.edit().putBoolean("turbo_web", v).apply(); }

    String browserPkg() {
        String p = sp.getString(browserKey(), "");
        if (!p.isEmpty() && isBadHost(p)) {            // memorisation fausse (ecran d'accueil) : effacee, l'appli est re-detectee
            sp.edit().putString(browserKey(), "").putBoolean(browserKey() + "_manual", false).apply();
            return "";
        }
        return p;
    }
    boolean browserManual() { return sp.getBoolean(browserKey() + "_manual", false); }
    void setBrowserManual(boolean v) { sp.edit().putBoolean(browserKey() + "_manual", v).apply(); }
    void setBrowserPkg(String p) { sp.edit().putString(browserKey(), p == null || isBadHost(p) ? "" : p).apply(); }

    // ---- Vitesse du robot (1 Prudent .. 5 Ultra Pro) ----
    int speed() { return clamp(sp.getInt("speed", DEF_SPEED), 1, 5); }
    void setSpeed(int v) { sp.edit().putInt("speed", clamp(v, 1, 5)).apply(); }
    static float speedFactor(int level) {
        switch (clamp(level, 1, 5)) {
            case 1: return 0.65f;
            case 2: return 1.0f;
            case 3: return 1.5f;
            case 4: return 2.2f;
            default: return 5.0f;       // v1.10.49 : Ultra Pro x5 (x3.5 en 1.10.43) ; la lecture et la verification de chaque etape ne changent pas
        }
    }
    static String speedName(int level) {
        switch (clamp(level, 1, 5)) {
            case 1: return "Prudent";
            case 2: return "Normal";
            case 3: return "Rapide";
            case 4: return "Turbo";
            default: return "Ultra Pro";
        }
    }

    // ---- Panneau flottant (mouvement du robot) ----
    boolean hud() { return sp.getBoolean("hud", true); }
    void setHud(boolean v) { sp.edit().putBoolean("hud", v).apply(); }
    /** v1.10.34 : le panneau flottant est un petit carre par defaut ; « AFFICHER » l'agrandit (choix memorise). */
    boolean hudBig() { return sp.getBoolean("hud_big", false); }
    void setHudBig(boolean v) { sp.edit().putBoolean("hud_big", v).apply(); }
    /** v1.10.53 : palette du HUD (sombre, or) par defaut, comme l'espace multi-compte ; le mode clair reste disponible dans les Parametres (choix deja enregistre = conserve). */
    boolean uiLight() { return sp.getBoolean("ui_light", false); }
    void setUiLight(boolean v) { sp.edit().putBoolean("ui_light", v).apply(); }
    boolean cursor() { return sp.getBoolean("cursor", true); }
    void setCursor(boolean v) { sp.edit().putBoolean("cursor", v).apply(); }
    int dockX() { return sp.getInt("dock_x", -1); }
    int dockY() { return sp.getInt("dock_y", -1); }
    void setDock(int x, int y) { sp.edit().putInt("dock_x", x).putInt("dock_y", y).apply(); }
    void resetDock() { sp.edit().remove("dock_x").remove("dock_y").apply(); }

    void save(int maxDay, int minGap, int maxGap, int pauseEvery, int pauseMin, int pauseMax) {
        sp.edit().putInt("max_day", maxDay).putInt("min_gap", minGap).putInt("max_gap", maxGap)
                .putInt("pause_every", pauseEvery).putInt("pause_min", pauseMin).putInt("pause_max", pauseMax).apply();
    }

    void resetDefaults() {
        setMaxPerHour(DEF_MAX_PER_HOUR);
        save(DEF_MAX_PER_DAY, DEF_MIN_GAP_S, DEF_MAX_GAP_S, DEF_PAUSE_EVERY, DEF_PAUSE_MIN_S, DEF_PAUSE_MAX_S);
    }

    // ---- Outils : notifications, mode test ----
    boolean notif() { return sp.getBoolean("notif", true); }
    /** v1.10.29 : « Ne pas deranger » (alarmes seules) pendant que le robot tourne ; sans effet tant que l'autorisation Android n'est pas accordee. */
    boolean dnd() { return sp.getBoolean("dnd", true); }
    void setDnd(boolean v) { sp.edit().putBoolean("dnd", v).apply(); }
    /** vrai = c'est NOUS qui avons active « Ne pas deranger » (a retablir meme apres un arret brutal). */
    boolean dndSet() { return sp.getBoolean("dnd_set", false); }
    void setDndSet(boolean v) { sp.edit().putBoolean("dnd_set", v).apply(); }
    void setNotif(boolean v) { sp.edit().putBoolean("notif", v).apply(); }
    boolean testMode() { return sp.getBoolean("test_mode", false); }
    void setTestMode(boolean v) { sp.edit().putBoolean("test_mode", v).apply(); }

    // ---- Statistiques par jour et par site : done,abonnements,likes,commentaires,annulees,ignorees,gain(micro) ----
    static final int ST_DONE = 0, ST_FOLLOW = 1, ST_LIKE = 2, ST_COMMENT = 3, ST_CANCEL = 4, ST_SKIP = 5, ST_EARN = 6;
    private String stKey(String site, String day) { return "st_" + site + "_" + day; }
    private long[] stGet(String key) {
        long[] a = new long[7];
        String[] p = sp.getString(key, "").split(",");
        for (int i = 0; i < 7 && i < p.length; i++) { try { a[i] = Long.parseLong(p[i].trim()); } catch (Throwable ignored) { } }
        return a;
    }
    private void stAdd(int idx, long n) {
        String k = stKey(site(), today());
        long[] a = stGet(k);
        a[idx] += n;
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 7; i++) { if (i > 0) b.append(','); b.append(a[i]); }
        sp.edit().putString(k, b.toString()).apply();
    }
    void statAdd(int idx) { stAdd(idx, 1); }
    void statDone(int kind) { stAdd(ST_DONE, 1); if (kind == 1) stAdd(ST_FOLLOW, 1); else if (kind == 2) stAdd(ST_LIKE, 1); else if (kind == 3) stAdd(ST_COMMENT, 1); }
    void statEarn(double amount) { if (amount > 0 && amount < 1000) stAdd(ST_EARN, Math.round(amount * 1000000d)); }
    /** 7 derniers jours du site choisi. */
    String statsText() {
        StringBuilder out = new StringBuilder();
        String cur = isPr() ? "$" : "€";
        java.util.Calendar cal = java.util.Calendar.getInstance();
        long td = 0, tc = 0, ts = 0, te = 0;
        SimpleDateFormat key = new SimpleDateFormat("yyyyMMdd", Locale.US);
        SimpleDateFormat show = new SimpleDateFormat("dd/MM", Locale.US);
        for (int i = 0; i < 7; i++) {
            long[] a = stGet(stKey(site(), key.format(cal.getTime())));
            td += a[0]; tc += a[4]; ts += a[5]; te += a[6];
            out.append(i == 0 ? "Aujourd'hui" : show.format(cal.getTime())).append(" : ").append(a[0]).append(" ✓");
            if (a[0] > 0) out.append(" (").append(a[1]).append(" abonn., ").append(a[2]).append(" likes, ").append(a[3]).append(" comm.)");
            if (a[4] > 0) out.append(" · ").append(a[4]).append(" annulée(s)");
            if (a[5] > 0) out.append(" · ").append(a[5]).append(" ignorée(s)");
            if (a[6] > 0) out.append(" · +").append(String.format(Locale.US, "%.4f", a[6] / 1000000d)).append(' ').append(cur);
            out.append('\n');
            cal.add(java.util.Calendar.DAY_OF_YEAR, -1);
        }
        out.append("7 jours : ").append(td).append(" validées, ").append(tc).append(" annulées, ").append(ts).append(" ignorées, gain ≈ ")
                .append(String.format(Locale.US, "%.4f", te / 1000000d)).append(' ').append(cur);
        return out.toString();
    }

    // ---- Compteurs ----
    private static String today() { return new SimpleDateFormat("yyyyMMdd", Locale.US).format(new Date()); }
    int doneToday() { return today().equals(sp.getString("day", "")) ? sp.getInt("day_count", 0) : 0; }
    long total() { return sp.getLong("total", 0L); }
    void addDone() {
        long now = System.currentTimeMillis();
        StringBuilder sb = new StringBuilder();
        for (long t : hourStamps(now)) sb.append(t).append(',');
        sb.append(now);
        sp.edit().putString("day", today()).putInt("day_count", doneToday() + 1).putLong("total", total() + 1).putString("hour_log", sb.toString()).apply();
    }
}
