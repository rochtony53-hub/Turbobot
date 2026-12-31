package mg.turbobot;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.os.Debug;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.net.wifi.WifiManager;

import org.json.JSONObject;

/**
 * v1.10.47 — Service au premier plan d'UN navigateur intégré (WebBot1..4, chacun dans son propre processus Android « :wbN »).
 * Il garde le processus en vie quand l'écran de l'application est fermé, héberge les WebView dans une mini-fenêtre flottante (WebHost)
 * et fait tourner le cerveau (assets/webbrain : le vrai moteur de TurboPR PC). L'état est renvoyé à l'écran « Navigateurs intégrés » par diffusion (WEBBOT_STATE).
 * Ce service ne touche ni à la licence ni au service d'accessibilité : la date limite du jeton (licUntil) lui est simplement transmise.
 */
public abstract class WebBotService extends Service implements WebHost.Listener {
    static final String ACTION_START = "mg.turbobot.wb.START", ACTION_STOP = "mg.turbobot.wb.STOP", ACTION_PAUSE = "mg.turbobot.wb.PAUSE",
            ACTION_RESUME = "mg.turbobot.wb.RESUME", ACTION_UPDATE = "mg.turbobot.wb.UPDATE";
    static final String STATE_ACTION = "mg.turbobot.WEBBOT_STATE", PING_ACTION = "mg.turbobot.WEBBOT_PING";
    private static final String CH_RUN = "webbots_run", CH_END = "webbots_end";

    /** Un seul navigateur par processus : vrai tant que le robot de CE processus tourne. */
    static volatile boolean running;

    abstract int idx();

    private final Handler h = new Handler(Looper.getMainLooper());
    private WebHost host;
    private PowerManager.WakeLock wake;
    private WifiManager.WifiLock wifi;
    private volatile long lastEventAt;
    private long lastTickAt;
    private long lastResetAt;
    private boolean launchPending;
    private int wdResets;
    private boolean wdNudged;
    private long wakeAt;
    private boolean stopping, shut, rxOn;
    private String lastSettings = "{}", click = "auto", site = "pr", lastText = "Démarrage…";
    private String display = "ghost";
    private boolean keepOn;
    private long licUntil;
    private long lastNotif;
    private int restarts;
    // v1.10.54 : mise en attente automatique quand le téléphone manque de mémoire (voir MemGov)
    private final MemGov gov = new MemGov();
    private boolean memGuard = true, blanked;
    private volatile long lastTrimAt;
    private volatile int lastTrimLevel;
    private long memFree = -1;
    private boolean memLow;
    private long brainAt;                                   // instant où le cerveau a reçu Brain.init / Brain.start (0 = pas encore)

    private final BroadcastReceiver pingRx = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { heartbeat(); if (host != null && host.brainReady()) host.pushState(); }
    };

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (level >= 10) { lastTrimLevel = Math.max(level, now() - lastTrimAt > 20000L ? 0 : lastTrimLevel); lastTrimAt = now(); }
        if (running && level >= 10) {                       // TRIM_MEMORY_RUNNING_LOW (10), RUNNING_CRITICAL (15), puis les niveaux « en cache »
            send("{\"t\":\"error\",\"id\":" + idx() + ",\"msg\":\"Android manque de mémoire (niveau " + level + ") : un navigateur risque d'être arrêté\"}");
        }
    }

    private static long now() { return SystemClock.elapsedRealtime(); }

    @Override public void onLowMemory() {
        super.onLowMemory();
        if (running) send("{\"t\":\"error\",\"id\":" + idx() + ",\"msg\":\"Android manque de mémoire (alerte système)\"}");
    }

    @Override public void onCreate() {
        super.onCreate();
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            NotificationChannel c1 = new NotificationChannel(CH_RUN, "Navigateurs intégrés (en marche)", NotificationManager.IMPORTANCE_LOW);
            c1.setShowBadge(false);
            nm.createNotificationChannel(c1);
            nm.createNotificationChannel(new NotificationChannel(CH_END, "Navigateurs intégrés (arrêt)", NotificationManager.IMPORTANCE_DEFAULT));
        }
    }

    /** État du robot de CE processus, gardé sur disque : si Android tue le processus (mémoire, batterie), le service redémarre (START_STICKY) et reprend tout seul. */
    private SharedPreferences rp() { return getSharedPreferences("wbrun" + idx(), MODE_PRIVATE); }

    private void saveRun() {
        try {
            rp().edit().putBoolean("want", true).putString("settings", lastSettings).putString("click", click).putString("display", display)
                    .putBoolean("keepOn", keepOn).putLong("licUntil", licUntil).apply();
        } catch (Throwable ignored) { }
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        String a = intent == null ? null : intent.getAction();
        if (intent == null) return restoreAfterKill(startId);
        if (ACTION_START.equals(a)) {
            goForeground("Navigateur " + idx() + " : démarrage…");
            if (running) { applyUpdate(intent); return START_STICKY; }
            try { rp().edit().putInt("restN", 0).putLong("restT0", 0L).apply(); } catch (Throwable ignored) { }      // départ voulu par l'utilisateur : on remet le compteur de reprises à zéro
            begin(intent);
            return START_STICKY;
        }
        if (!running) { stopSelf(startId); return START_NOT_STICKY; }          // ordre reçu alors que rien ne tourne : on ne montre aucune notification
        if (ACTION_STOP.equals(a)) requestStop();
        else if (ACTION_PAUSE.equals(a) && host != null) host.callBrain("Brain.pause()");
        else if (ACTION_RESUME.equals(a) && host != null) { if (gov.held) releaseMem(true); host.callBrain("Brain.resume()"); }
        else if (ACTION_UPDATE.equals(a)) applyUpdate(intent);
        return START_STICKY;
    }

    /** Intent nul = Android a tué le processus puis relance le service. On reprend seulement si le robot tournait et n'avait pas été arrêté par l'utilisateur. */
    private int restoreAfterKill(int startId) {
        SharedPreferences p = rp();
        long lu = p.getLong("licUntil", 0L), now = System.currentTimeMillis();
        if (running) return START_STICKY;
        long t0 = p.getLong("restT0", 0L);
        int n = Resilience.windowCount(t0, now, p.getInt("restN", 0));
        int verdict = Resilience.restoreVerdict(p.getBoolean("want", false), lu, now, n);
        if (verdict == Resilience.NO) { stopSelf(startId); return START_NOT_STICKY; }
        t0 = Resilience.windowStart(t0, now);
        n++;
        p.edit().putLong("restT0", t0).putInt("restN", n).apply();
        if (verdict == Resilience.TOO_OFTEN) {
            p.edit().putBoolean("want", false).apply();
            endNotice("Android a arrêté le navigateur " + idx() + " trop souvent (mémoire ou batterie) : relancez-le à la main.");
            stopSelf(startId); return START_NOT_STICKY;
        }
        try {
            if (!WebHost.canOverlay(this)) throw new IllegalStateException("overlay");
            goForeground("Navigateur " + idx() + " : reprise après un arrêt d'Android…");
            Intent r = new Intent().putExtra("settings", p.getString("settings", "{}")).putExtra("click", p.getString("click", "auto"))
                    .putExtra("display", p.getString("display", "ghost")).putExtra("keepOn", p.getBoolean("keepOn", false)).putExtra("licUntil", lu);
            begin(r);
            send("{\"t\":\"error\",\"id\":" + idx() + ",\"msg\":\"Android avait arrêté ce navigateur (mémoire / batterie) : reprise automatique " + n + "\"}");
            return START_STICKY;
        } catch (Throwable t) {
            endNotice("Android a arrêté le navigateur " + idx() + " et n'autorise pas la reprise automatique : touchez pour le relancer.");
            shutdown();                                                    // remet aussi « want » à faux et arrête le service
            return START_NOT_STICKY;
        }
    }

    // ------------------------------------------------------------------ démarrage
    private void begin(Intent in) {
        running = true; stopping = false; shut = false; restarts = 0;
        lastSettings = in.getStringExtra("settings") == null ? "{}" : in.getStringExtra("settings");
        click = in.getStringExtra("click") == null ? "auto" : in.getStringExtra("click");
        display = in.getStringExtra("display") == null ? "ghost" : in.getStringExtra("display");
        keepOn = in.getBooleanExtra("keepOn", false);
        licUntil = in.getLongExtra("licUntil", 0L);
        try { site = new JSONObject(lastSettings).optString("site", "pr"); } catch (Throwable ignored) { site = "pr"; }
        memGuard = guardFrom(lastSettings); gov.reset(); blanked = false; brainAt = 0; lastTrimAt = 0; lastTrimLevel = 0;
        saveRun();
        lastEventAt = SystemClock.elapsedRealtime(); lastTickAt = 0; wdResets = 0; wdNudged = false;
        acquireWake();
        if (!rxOn) {
            IntentFilter f = new IntentFilter(PING_ACTION);
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(pingRx, f, Context.RECEIVER_NOT_EXPORTED); else registerReceiver(pingRx, f);
            rxOn = true;
        }
        host = WebHost.get(this, idx());
        host.setListener(this);
        host.setHomes("turbo".equals(site) ? "https://app.turboabonnes.com/tasks" : "https://pr.social/tasks", "https://www.instagram.com/");
        host.ensureViews();
        host.setLite(liteFrom(lastSettings));
        host.setDataSaver(saverFrom(lastSettings));
        String err = host.showOverlay(display, keepOn);
        if (err != null) { fail(err); return; }
        host.nudge();
        // plusieurs navigateurs démarrés ensemble : on les décale (2,5 s par rang) pour ne pas charger 4 moteurs à la fois
        final long stagger = (idx() - 1) * 2500L;
        if (stagger > 0) { send("{\"t\":\"error\",\"id\":" + idx() + ",\"msg\":\"Démarrage décalé de " + (stagger / 1000.0) + " s (économie de mémoire)\"}"); h.postDelayed(new Runnable() { @Override public void run() { if (running && !stopping && !shut) launchBrain(); } }, stagger); }
        else launchBrain();
        h.postDelayed(tick, 3000);
    }

    private static boolean guardFrom(String settings) { try { return new JSONObject(settings).optBoolean("memGuard", true); } catch (Throwable t) { return true; } }

    private static boolean saverFrom(String settings) { try { return new JSONObject(settings).optBoolean("dataSaver", true); } catch (Throwable t) { return true; } }

    private static boolean liteFrom(String settings) { try { return new JSONObject(settings).optBoolean("liteOn", false); } catch (Throwable t) { return false; } }

    private String cfgJson() {
        try {
            JSONObject c = new JSONObject();
            c.put("id", idx());
            c.put("settings", new JSONObject(lastSettings));
            c.put("licUntil", licUntil);
            c.put("clock", 1);
            c.put("clickMode", click);
            return c.toString().replace("\u2028", "\\u2028").replace("\u2029", "\\u2029");
        } catch (Throwable t) { return "{\"id\":" + idx() + "}"; }
    }

    private void launchBrain() {
        final WebHost hh = host;
        if (hh == null) return;
        hh.whenBrainReady(new Runnable() {
            @Override public void run() {
                if (!running || stopping || host != hh) return;
                lastEventAt = SystemClock.elapsedRealtime();
                hh.callBrain("Brain.init(" + cfgJson() + ");Brain.start();");
                brainAt = SystemClock.elapsedRealtime();
            }
        }, new Runnable() { @Override public void run() { fail("Le cerveau du navigateur ne s'est pas chargé"); } }, 80);
    }

    private void applyUpdate(Intent in) {
        if (in.hasExtra("settings")) {
            lastSettings = in.getStringExtra("settings");
            if (host != null) { host.callBrain("Brain.update(" + lastSettings + ")"); host.setLite(liteFrom(lastSettings)); host.setDataSaver(saverFrom(lastSettings)); }
            memGuard = guardFrom(lastSettings);
            if (!memGuard && gov.held) releaseMem(false);
        }
        if (in.hasExtra("licUntil")) {
            licUntil = in.getLongExtra("licUntil", 0L);
            if (host != null) host.callBrain("Brain.setLicense(" + licUntil + ")");
        }
        if (running) saveRun();
    }

    private void requestStop() {
        if (stopping) return;
        stopping = true;
        if (host != null) host.callBrain("try{Brain.stop()}catch(e){}");
        h.postDelayed(new Runnable() { @Override public void run() { shutdown(); } }, 7000);      // sécurité si le cerveau ne répond pas
    }

    private void fail(String msg) {
        lastText = msg;
        send("{\"t\":\"ended\",\"id\":" + idx() + ",\"status\":" + JSONObject.quote(msg) + "}");
        endNotice(msg);
        shutdown();
    }

    // ------------------------------------------------------------------ WebHost.Listener (appelé depuis n'importe quel thread)
    @Override public void onBrainEvent(final String json) {
        lastEventAt = SystemClock.elapsedRealtime();
        send(json);
        String t = "", status = "";
        int today = 0, hour = 0;
        boolean mem = false;
        try {
            JSONObject o = new JSONObject(json);
            t = o.optString("t"); status = o.optString("status"); today = o.optInt("today"); hour = o.optInt("hour"); mem = o.optBoolean("mem");
        } catch (Throwable ignored) { }
        final String ft = t, fs = status; final int fd = today, fh = hour; final boolean fm = mem;
        h.post(new Runnable() {
            @Override public void run() {
                if (shut) return;
                if ("ended".equals(ft)) {
                    lastText = fs.isEmpty() ? "Terminé" : fs;
                    endNotice(lastText);
                    h.postDelayed(new Runnable() { @Override public void run() { shutdown(); } }, 1500);
                } else if ("state".equals(ft)) {
                    if (fm && gov.held && !blanked && host != null) { blanked = true; host.memBlank(); }          // le robot est en attente (point sûr atteint) : on vide les pages
                    lastText = fs + "  ·  aujourd'hui " + fd + "  ·  dernière heure " + fh;
                    long now = SystemClock.elapsedRealtime();
                    if (now - lastNotif > 4000) { lastNotif = now; notifyRun(lastText); }
                }
            }
        });
    }

    @Override public void onHostError(String msg) {
        send("{\"t\":\"error\",\"id\":" + idx() + ",\"msg\":" + JSONObject.quote(msg) + "}");
    }

    @Override public void onEngineReset() {
        // le moteur WebView a planté : le cerveau est perdu. Le compteur du jour / de l'heure est conservé (stockage du cerveau), on relance le robot.
        if (!running || stopping || shut) return;
        gov.reset(); blanked = false; brainAt = 0;                                      // nouveau cerveau : plus rien n'est en attente
        long now = SystemClock.elapsedRealtime();
        if (now - lastResetAt > Resilience.RESET_DECAY_MS) restarts = 0;              // stable depuis 10 min : on repart de zéro
        lastResetAt = now;
        restarts++;
        long wait = Resilience.engineRetryDelayMs(restarts);
        if (wait < 0) { fail("Le moteur du navigateur plante sans arrêt (mémoire insuffisante : fermez d'autres applis ou réduisez le nombre de navigateurs) : arrêt"); return; }
        if (wait > 0) onHostError("Mémoire insuffisante : nouvelle tentative dans " + (wait / 1000) + " s (" + restarts + ")");
        lastEventAt = now + wait;                                                     // le chien de garde ne doit pas se déclencher pendant l'attente
        if (launchPending) return;
        launchPending = true;
        h.postDelayed(new Runnable() { @Override public void run() { launchPending = false; if (running && !stopping && !shut) launchBrain(); } }, wait);
    }

    // ------------------------------------------------------------------ diffusion vers l'écran principal
    private void send(String json) {
        try {
            sendBroadcast(new Intent(STATE_ACTION).setPackage(getPackageName()).putExtra("idx", idx()).putExtra("json", json));
        } catch (Throwable ignored) { }
    }

    private void sampleMem() {
        try { android.app.ActivityManager.MemoryInfo mi = new android.app.ActivityManager.MemoryInfo(); ((android.app.ActivityManager) getSystemService(ACTIVITY_SERVICE)).getMemoryInfo(mi); memFree = mi.availMem / 1048576L; memLow = mi.lowMemory; } catch (Throwable ignored) { memFree = -1; memLow = false; }
    }

    /** Navigateurs 2 à 4 : se mettent en attente (robot en pause, pages vidées) quand le téléphone manque de mémoire, au lieu de se faire tuer par Android ; reprennent seuls ensuite. */
    private void govern(long nowT) {
        if (!memGuard || !running || stopping || shut || launchPending || idx() <= 1 || host == null || !host.brainReady() || WebBrowserActivity.open) return;
        if (brainAt == 0 || nowT - brainAt < 6000L) return;                              // le robot n'a pas encore démarré : rien à mettre en attente
        int trim = nowT - lastTrimAt < 20000L ? lastTrimLevel : 0;
        int a = gov.step(idx(), memFree, memLow, trim, nowT);
        if (a == MemGov.YIELD) {
            blanked = false;
            host.callBrain("Brain.setMem(true)");
            note("Mémoire du téléphone basse (" + memFree + " Mo libres) : ce navigateur se met en attente, il reprendra tout seul");
        } else if (a == MemGov.RELEASE) {
            releaseMem(false);
            note("Mémoire du téléphone revenue (" + memFree + " Mo libres) : reprise");
        }
    }

    /** Fin de l'attente mémoire (retour de la mémoire, « Reprendre » manuel ou protection désactivée). */
    private void releaseMem(boolean manualForce) {
        if (manualForce) gov.force(now()); else gov.reset();
        if (host == null) return;
        if (blanked) host.memRestore();
        blanked = false;
        host.callBrain("Brain.setMem(false)");
    }

    private void note(String msg) { send("{\"t\":\"note\",\"id\":" + idx() + ",\"msg\":" + JSONObject.quote(msg) + "}"); }

    private void heartbeat() {
        long pss = 0;
        try { pss = Debug.getPss() / 1024L; } catch (Throwable ignored) { }
        sampleMem();
        long freeMb = memFree; boolean low = memLow;
        long upSec = 0;
        try { upSec = (SystemClock.elapsedRealtime() - android.os.Process.getStartElapsedRealtime()) / 1000L; } catch (Throwable ignored) { }
        long quietSec = lastEventAt == 0 ? 0 : Math.max(0, (SystemClock.elapsedRealtime() - lastEventAt) / 1000L);
        send("{\"t\":\"hb\",\"id\":" + idx() + ",\"mb\":" + pss + ",\"free\":" + freeMb + ",\"low\":" + low + ",\"up\":" + upSec + ",\"quiet\":" + quietSec + ",\"hold\":" + gov.held + ",\"wd\":" + wdResets + ",\"rs\":" + restarts + ",\"overlay\":" + (host != null && host.overlayOn()) + ",\"brain\":" + (host != null && host.brainReady()) + "}");
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (shut) return;
            heartbeat();
            long nowT = SystemClock.elapsedRealtime();
            if (lastTickAt != 0 && nowT - lastTickAt > 15000L) lastEventAt = nowT;      // le téléphone dormait (Doze) : on laisse au cerveau le temps de se réveiller
            lastTickAt = nowT;
            if (nowT - wakeAt > 10 * 60 * 1000L) acquireWake();
            govern(nowT);
            watchdog(nowT);
            h.postDelayed(this, 3000);
        }
    };

    /** Le cerveau envoie un état toutes les 2 s tant que le robot tourne. Silence = timers gelés (écran éteint, économie d'énergie) ou moteur mort : on réveille, puis en dernier recours on refait les WebView. */
    private void watchdog(long now) {
        if (!running || stopping || shut || host == null || !host.brainReady()) return;
        long quiet = now - lastEventAt;
        int act = Resilience.watchdogAction(quiet, wdNudged);
        if (quiet < Resilience.NUDGE_AFTER_MS) wdNudged = false;
        if (act == Resilience.NONE) return;
        if (act == Resilience.NUDGE) { wdNudged = true; host.nudge(); onHostError("Le robot est silencieux depuis " + (quiet / 1000) + " s : je réveille le navigateur"); return; }
        if (++wdResets > 6) { fail("Le robot ne répond plus après plusieurs relances : arrêt (relancez-le ; si cela revient, autorisez la batterie « sans restriction » et gardez l'écran allumé)"); return; }
        lastEventAt = now; wdNudged = false;
        onHostError("Le robot ne répond plus depuis " + (quiet / 1000) + " s : je refais le navigateur (" + wdResets + "/6)");
        host.forceReset();
    }

    // ------------------------------------------------------------------ premier plan, notifications, verrou d'éveil
    private void goForeground(String text) {
        Notification n = buildRun(text);
        if (Build.VERSION.SDK_INT >= 34) startForeground(4100 + idx(), n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        else startForeground(4100 + idx(), n);
    }

    private Notification buildRun(String text) {
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, CH_RUN) : new Notification.Builder(this);
        b.setSmallIcon(R.drawable.ic_hud_play).setContentTitle("Navigateur " + idx() + " (" + Wx.accentName(idx()).toLowerCase(java.util.Locale.ROOT) + ") · " + ("turbo".equals(site) ? "TurboAbonnés" : "PR.SOCIAL")).setContentText(text).setColor(Wx.accent(idx()))
                .setOngoing(true).setOnlyAlertOnce(true).setShowWhen(false);
        Intent open = new Intent(this, WebBotsActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        b.setContentIntent(PendingIntent.getActivity(this, idx(), open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
        Intent stop = new Intent(this, getClass()).setAction(ACTION_STOP);
        PendingIntent ps = PendingIntent.getService(this, 10 + idx(), stop, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        b.addAction(new Notification.Action.Builder(Icon.createWithResource(this, R.drawable.ic_hud_stop), "Arrêter", ps).build());
        return b.build();
    }

    private void notifyRun(String text) {
        try { ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(4100 + idx(), buildRun(text)); } catch (Throwable ignored) { }
    }

    private void endNotice(String text) {
        try {
            Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, CH_END) : new Notification.Builder(this);
            b.setSmallIcon(R.drawable.ic_hud_stop).setContentTitle("Navigateur " + idx() + " arrêté").setContentText(text).setAutoCancel(true);
            Intent open = new Intent(this, WebBotsActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            b.setContentIntent(PendingIntent.getActivity(this, 20 + idx(), open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
            ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).notify(4200 + idx(), b.build());
        } catch (Throwable ignored) { }
    }

    private void acquireWake() {
        try {
            if (wake == null) { wake = ((PowerManager) getSystemService(POWER_SERVICE)).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "turbobot:wb" + idx()); wake.setReferenceCounted(false); }
            wake.acquire(20 * 60 * 1000L);
            wakeAt = SystemClock.elapsedRealtime();
        } catch (Throwable ignored) { }
        try {
            if (wifi == null) {
                wifi = ((WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE)).createWifiLock(Build.VERSION.SDK_INT >= 29 ? WifiManager.WIFI_MODE_FULL_LOW_LATENCY : WifiManager.WIFI_MODE_FULL_HIGH_PERF, "turbobot:wbwifi" + idx());
                wifi.setReferenceCounted(false);
            }
            if (!wifi.isHeld()) wifi.acquire();
        } catch (Throwable ignored) { }
    }

    // ------------------------------------------------------------------ fin
    private void shutdown() {
        if (shut) return;
        shut = true; running = false;
        try { rp().edit().putBoolean("want", false).apply(); } catch (Throwable ignored) { }
        h.removeCallbacksAndMessages(null);
        try {
            if (host != null) {
                host.setListener(null);
                host.hideOverlay();
                if (!WebBrowserActivity.open) host.destroy();
            }
        } catch (Throwable ignored) { }
        host = null;
        try { if (wake != null && wake.isHeld()) wake.release(); } catch (Throwable ignored) { }
        try { if (wifi != null && wifi.isHeld()) wifi.release(); } catch (Throwable ignored) { }
        if (rxOn) { try { unregisterReceiver(pingRx); } catch (Throwable ignored) { } rxOn = false; }
        try { stopForeground(true); } catch (Throwable ignored) { }
        stopSelf();
    }

    @Override public void onDestroy() {
        if (!shut) shutdown();
        super.onDestroy();
    }
}
