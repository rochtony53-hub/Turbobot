package mg.turbobot;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.accessibilityservice.GestureDescription;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.PorterDuff;
import android.graphics.Shader;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.text.TextUtils;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * Service d'accessibilite de TurboBot.
 *
 * Boucle (sans etat cache : chaque etape lit l'ecran) :
 *   TurboAbonnes : tache -> Commencer -> ouvrir le lien Instagram
 *   Instagram    : Suivre -> retour vers le navigateur
 *   TurboAbonnes : Verifier mon abonnement -> Tache suivante -> ...
 * Il n'agit que si la tache est activee, avec une limite quotidienne et des pauses.
 *
 * Deux sites : TurboAbonnes et PR.SOCIAL (choix dans l'appli). PR.SOCIAL : ligne « Abonnement sur Instagram »
 * -> Commencer -> lien -> Suivre -> retour -> (Continuer si la page a ete actualisee) -> Verifier mon abonnement
 * -> Tache suivante. Le robot ne touche jamais « Le lien ne fonctionne pas ».
 */
public class TurboBotService extends AccessibilityService {

    private static final String TAG = "TurboBot";
    private static final int MAX_NODES = 2500;
    private static final int MAX_DEPTH = 70;

    // ---------- Etat partage avec l'interface ----------
    static volatile TurboBotService instance;
    static volatile String status = "Inactif";
    static volatile int sessionDone;
    static volatile long sessionStartMs;
    /** Etape en cours pour l'affichage (0 TACHE, 1 COMMENCER, 2 INSTAGRAM, 3 VERIFIER, 4 SUIVANTE ; -1 = arret). */
    static volatile int phase = -1;
    static volatile boolean prMode;
    static final String[] PHASES = {"TÂCHE", "COMMENCER", "LIEN", "VÉRIFIER", "SUIVANTE"};
    private static final ArrayDeque<String> EVENTS = new ArrayDeque<>();
    private static final ArrayDeque<String> LOG = new ArrayDeque<>();

    // ---------- Etat interne ----------
    private Handler handler;
    private Prefs prefs;
    private LicenseManager license;
    private long lastLicenseCheck;
    private final Random rnd = new Random();
    private volatile boolean running;
    private int errors, gestureFails, nullRoots;
    private boolean gestureBusy;
    private long lastGestureAt;
    private boolean tapRefused;
    private long lastReturnAt;
    private int returnCycles;
    private int linkUnstable;
    private int unkScrolls;
    private int returnWait;
    private final List<Rect> danger = new ArrayList<>();
    private long gestureStartedAt;
    // Panneau flottant : bouton d'arret (touchable) + panneau de mouvement (non touchable)
    private View stopBtn;
    private WindowManager.LayoutParams stopLp;
    private View hudPanel;
    // v1.10.34 : petit carre (action en cours + pause + AFFICHER) ; le grand panneau (hudPanel) s'ouvre avec « AFFICHER »
    private View hudCompact;
    private ImageView hudCPauseIv;
    private TextView hudCPhase, hudCCount;
    private int hudCState = -2;
    private static final int HUD_SQ = 108;    // cote du carre (dp)
    private TextView hudMode, hudCount, hudMsg, hudMsg2;
    private final TextView[] hudSteps = new TextView[5];
    private int hudAccent;
    private long lastHudAt;
    private boolean deferredGesture;
    // Site (TurboAbonnes / PR.SOCIAL) et vitesse
    private boolean pr;
    private float speedF = 1f;
    private boolean paused;
    private int verifyWakes;
    private boolean noScaleNext;
    private String taskHandle = "";      // @compte a suivre (PR.SOCIAL), sans le @
    private String ownHandle = "";       // notre propre compte PR.SOCIAL (jamais ouvert)
    private String lastStartKey = "";
    private int startTries;
    private long startClickAt;
    private int startRetry;
    private int waitBtnTicks;
    private int splashTicks;
    private boolean prRefreshPending;
    private long lastExamineAt;
    private long lastSkipClearAt;
    private final java.util.HashSet<String> skipHandles = new java.util.HashSet<>();

    // Etat de la tache en cours
    private boolean taskStarted;     // « Commencer » touche pour la tache en cours (fenetre ouverte)
    private int startWakes;
    private boolean igVisited;       // Instagram reellement ouvert depuis « Commencer »
    private boolean followDone;      // Suivre effectue (ou deja suivi) : il faut verifier
    private boolean followClicked;
    private boolean igSubTrap;       // v1.10.32 : « S'abonner » (abonnement payant) a ete ouvert par erreur sur ce profil : on ne le retouche plus
    private int igSubBacks;
    private long igSubAt;
    private boolean failedLink;      // lien/profil inutilisable : declarer "le lien ne marche pas"
    private boolean waitingIg;
    private long linkAt;
    private int linkTries, linkWait, verifyTries, followRetries, igTicks, returnTries, idleTicks;
    private long lastCountAt;
    private long nextSeenAt;
    // ---- v1.6.0 : preuve par capture, selecteur de photos, commentaires ----
    private boolean otherLogged, abortDumped, noTaskNotified;
    private long lastAutoDumpAt, noTaskSince, lastBtnRefreshAt;
    private boolean nextCounted;
    private double rewardPending;
    private boolean needProof, shotTaken, picking, pickTapped, cmTyped, cmSent;
    private int shotPhase, pickTaps, pickOk, sendTries, addTries, cmSendTries, cmTypeTries;
    private long shotAt, pickAt, cmAt, lastRefreshAt, staleAt;
    private int shotFails, staleTries;
    private String commentText = "";
    private boolean xcCopied;            // v1.10.4 : « Commenter sur X » : icone « copier » du commentaire touchee
    private int xcCopyTries, xcReadTries;
    private boolean cmPasteTried, cmPasteChecked, xcMineClicked;   // v1.10.22 : « Commenter sur X » : collage, ma reponse touchee
    private int cmSendPhase, xLikeRetries;
    private String xLikeBtnText = "";
    private float xLikeBtnY;
    private int proofScrolls;            // v1.10.5 : defilements de la fenetre pour trouver « Ajouter » / « Envoyer »
    private long proofScrollAt, proofLogAt;
    /** Attente apres « C'est note » avant « Tache suivante » (modifiable par les tests). */
    static long NEXT_WAIT_MS = 5000;
    /** PR.SOCIAL : la verification est faite par le site (jusqu'a 25 min), « Tache suivante » apparait tout de suite. */
    static long PR_NEXT_WAIT_MS = 1200;
    private long lastZoomFixAt;
    private int zoomFixes;
    private int curKind;             // 1 = abonnement, 2 = like, 0 = inconnu
    private int intent;              // 0 rien, 1 annuler la tache, 2 signaler le lien
    private long linkSeenAt;
    private int noRowTicks;
    // Discipline "regarder -> agir -> attendre le changement d'ecran"
    private long lastSig, actSig;
    private int stableCount;
    private boolean actPending;
    private long actAt, actTimeout = 2200L, recentsUntil;
    private int sheetStuck;
    private boolean abortTask;       // Instagram n'a pas repondu : on annule la tache proprement (sans la signaler)
    private long igSince;
    private String curLinkKey = "";
    private final java.util.HashSet<String> badLinks = new java.util.HashSet<>();

    private final Runnable tick = new Runnable() { @Override public void run() { onTick(); } };
    private final Runnable dumpTask = new Runnable() { @Override public void run() { doDump(); } };

    // =====================================================================
    //  API statique (MainActivity)
    // =====================================================================

    static boolean isConnected() { return instance != null; }

    static boolean isRunning() {
        TurboBotService s = instance;
        return s != null && s.running;
    }

    static boolean startBot() {
        TurboBotService s = instance;
        return s != null && s.startInternal();
    }

    static void stopBot(String why) {
        TurboBotService s = instance;
        if (s != null) s.stopInternal(why);
    }

    static boolean scheduleDump(int seconds) {
        TurboBotService s = instance;
        if (s == null || s.handler == null) return false;
        s.handler.removeCallbacks(s.dumpTask);
        s.handler.postDelayed(s.dumpTask, Math.max(1, seconds) * 1000L);
        log("Dump programmé dans " + seconds + " s");
        return true;
    }

    /** Dernieres actions du robot, la plus recente en premier (affichage). */
    static String[] recentEvents() {
        synchronized (EVENTS) { return EVENTS.toArray(new String[0]); }
    }

    static String logText() {
        StringBuilder sb = new StringBuilder();
        synchronized (LOG) {
            for (String l : LOG) sb.append(l).append('\n');
        }
        return sb.toString();
    }

    static File dumpFile(Context c) { return new File(c.getFilesDir(), "dump.txt"); }

    private static void log(String msg) {
        String line = new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date()) + "  " + msg;
        synchronized (LOG) {
            LOG.addLast(line);
            while (LOG.size() > 150) LOG.removeFirst();
        }
        Log.d(TAG, msg);
    }

    private void setStatus(String s) {
        if (!s.equals(status)) {
            status = s;
            log(s);
            pushEvent(s);
        }
    }

    /** Ajoute une ligne au panneau de mouvement (sans doublon consecutif). */
    private void pushEvent(String m) {
        if (m == null || m.isEmpty()) return;
        synchronized (EVENTS) {
            if (!EVENTS.isEmpty() && EVENTS.peekFirst().equals(m)) return;
            EVENTS.addFirst(m);
            while (EVENTS.size() > 5) EVENTS.removeLast();
        }
        hudRefresh(true);
    }

    /** Pause / reprise (bouton du bloc flottant). */
    private void togglePause() {
        paused = !paused;
        long now = SystemClock.uptimeMillis();
        if (!paused) {
            actPending = false;
            lastProgressAt = now;
            lastGestureAt = now;
            lastWatchdogAt = now;
        }
        log(paused ? "Pause" : "Reprise");
        pushEvent(paused ? "En pause : touchez le bouton lecture pour reprendre" : "Reprise");
        hudRefresh(true);
    }

    /** Change la vitesse en direct (bouton du bloc flottant) ; memorisee aussi dans les parametres. */
    private void setSpeedLevel(int lv) {
        prefs.setSpeed(lv);
        speedF = Prefs.speedFactor(prefs.speed());
        pushEvent("Vitesse : " + Prefs.speedName(prefs.speed()) + " (×" + speedF + ")");
        hudRefresh(true);
    }

    private void setPhase(int p) {
        if (phase != p) {
            phase = p;
            hudRefresh(true);
        }
    }

    /** Raccourcit les petites attentes selon la vitesse choisie (les longues pauses de protection ne changent jamais). */
    private long fast(long ms) {
        if (speedF == 1f || ms >= 3000) return ms;
        return Math.max(90L, Math.round(ms / speedF));
    }

    /** Attente apres « Verification validee » : plus courte aux vitesses elevees, avec un plancher. */
    private long nextWaitMs() {
        long base = pr ? PR_NEXT_WAIT_MS : NEXT_WAIT_MS;
        long floor = pr ? 400L : 2500L;
        if (speedF <= 1f) return base;
        return Math.max(Math.min(base, floor), Math.round(base / speedF));
    }

    // =====================================================================
    //  Cycle de vie
    // =====================================================================

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        handler = new Handler(Looper.getMainLooper());
        prefs = new Prefs(this);
        license = new LicenseManager(this);
        instance = this;
        status = "Service prêt";
        log("Service d'accessibilité connecté");
        try {      // v1.10.40 : lecture des fenetres secondaires (toast X dans sa propre fenetre) ; sans effet si refuse
            AccessibilityServiceInfo si = getServiceInfo();
            if (si != null && (si.flags & AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS) == 0) {
                si.flags |= AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
                setServiceInfo(si);
            }
        } catch (Throwable ignored) { }
        dndOff();            // v1.10.29 : si un arret brutal avait laisse « Ne pas deranger » active par nous, on le retablit
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        // v1.10.40 : le toast X « Voir le post » ne reste que 1 a 2 s : on le touche DES qu'il apparait, sans attendre le tick suivant
        // ni deux lectures identiques de l'ecran. Rien d'autre n'est fait ici (une lecture seulement si une reponse vient d'etre envoyee sur X).
        if (!running || paused || !cmSent) return;
        try {
            if (event != null) {
                CharSequence ep = event.getPackageName();
                if (ep != null && !Rules.isX(ep.toString())) return;
            }
            xcToastFast("événement");
        } catch (Throwable ignored) { }
    }
    @Override public void onInterrupt() { }

    @Override
    public boolean onUnbind(Intent intent) {
        log("Android a désactivé/arrêté le service (économiseur de batterie ?)");
        stopInternal("service désactivé par le système");
        instance = null;
        status = "Service d'accessibilité désactivé";
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        stopInternal("service détruit");
        instance = null;
        super.onDestroy();
    }

    private boolean startInternal() {
        if (handler == null || prefs == null) return false;
        if (running) return true;
        // Licence : sans jeton valable (non expire, appareil et date verifies), la tache ne demarre pas
        if (license == null) license = new LicenseManager(this);
        if (!license.isActive()) {
            status = "Licence requise ou expirée";
            log("Démarrage refusé : licence requise ou expirée");
            return false;
        }
        lastLicenseCheck = SystemClock.uptimeMillis();
        running = true;
        dndOn();
        resetTask();
        pr = prefs.isPr();
        prMode = pr;
        speedF = Prefs.speedFactor(prefs.speed());
        noScaleNext = false;
        phase = 0;
        synchronized (EVENTS) { EVENTS.clear(); }
        skipHandles.clear();
        taskHandle = "";
        ownHandle = "";
        lastStartKey = "";
        startTries = 0;
        errors = 0;
        gestureFails = 0;
        nullRoots = 0;
        gestureBusy = false;
        lastCountAt = -100000L;
        lastSig = 0L;
        stableCount = 0;
        actPending = false;
        recentsUntil = 0L;
        if (!autoRestarting) { sessionDone = 0; sessionStartMs = SystemClock.elapsedRealtime(); }
        autoRestarting = false;
        ttLikesHidden = false;
        showOverlay();
        status = "Démarrage…";
        paused = false;
        log("Tâche activée : " + prefs.siteName() + ", vitesse " + Prefs.speedName(prefs.speed()) + " (x" + speedF + ")");
        handler.removeCallbacks(tick);
        handler.postDelayed(tick, 800);
        return true;
    }

    // v1.9.1 : arrets « de parcours » (page introuvable, gestes refuses, erreurs internes) -> le robot se relance seul au lieu de quitter.
    private boolean autoRestarting;
    private final ArrayList<Long> restartTimes = new ArrayList<>();

    private void scheduleAutoRestart(String why) {
        if (handler == null || why == null) return;
        boolean recoverable = why.startsWith("trop d'erreurs") || why.startsWith("gestes refusés") || why.startsWith("impossible de revenir");
        if (!recoverable) return;
        long now = SystemClock.elapsedRealtime();
        for (int i = restartTimes.size() - 1; i >= 0; i--) if (now - restartTimes.get(i) > 1800000L) restartTimes.remove(i);
        if (restartTimes.size() >= 4) { log("Relance automatique : 4 essais en 30 min, le robot reste arrêté"); return; }
        restartTimes.add(now);
        log("Relance automatique dans 20 s (" + restartTimes.size() + "/4) après : " + why);
        handler.postDelayed(new Runnable() {
            @Override public void run() {
                if (running) return;
                autoRestarting = true;
                if (!startInternal()) autoRestarting = false;
            }
        }, 20000L);
    }

    private boolean dndSet;

    /** v1.10.29 : pendant le robot : « Ne pas deranger » (alarmes seules) : plus de bannieres de notification dans les captures. Jamais si l'utilisateur a deja son propre mode. */
    private void dndOn() {
        try {
            if (prefs == null || !prefs.dnd() || Build.VERSION.SDK_INT < 23) return;
            android.app.NotificationManager nm = (android.app.NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            if (!nm.isNotificationPolicyAccessGranted()) { log("Ne pas déranger : autorisation non accordée (Outils de l'appli)"); return; }
            if (nm.getCurrentInterruptionFilter() != android.app.NotificationManager.INTERRUPTION_FILTER_ALL) return;   // mode deja choisi par l'utilisateur : intact
            nm.setInterruptionFilter(android.app.NotificationManager.INTERRUPTION_FILTER_ALARMS);
            dndSet = true;
            prefs.setDndSet(true);
            log("Ne pas déranger : activé pendant le robot");
        } catch (Throwable ignored) { }
    }

    private void dndOff() {
        try {
            if (prefs == null || !(dndSet || prefs.dndSet())) return;
            dndSet = false;
            prefs.setDndSet(false);
            if (Build.VERSION.SDK_INT < 23) return;
            android.app.NotificationManager nm = (android.app.NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null && nm.isNotificationPolicyAccessGranted()
                    && nm.getCurrentInterruptionFilter() == android.app.NotificationManager.INTERRUPTION_FILTER_ALARMS) {
                nm.setInterruptionFilter(android.app.NotificationManager.INTERRUPTION_FILTER_ALL);
                log("Ne pas déranger : rétabli");
            }
        } catch (Throwable ignored) { }
    }

    private void stopInternal(String why) {
        boolean was = running;
        if (was) dndOff();       // d'abord : l'alerte « TurboPR arrêté » doit pouvoir sonner
        if (was && !why.startsWith("service") && !why.startsWith("arrêt manuel")) {
            autoDump("arrêt : " + why);
            notifyAlert(why.startsWith("mode test") ? "TurboPR : mode test" : "TurboPR arrêté", why);
        }
        if (was && !why.startsWith("service")) {
            // Diagnostic : ce que le robot voyait au moment de l'arret (aide a corriger sans deviner)
            Screen ds = null;
            AccessibilityNodeInfo dr = null;
            try {
                dr = getRootInActiveWindow();
                if (dr != null) {
                    CharSequence pc = dr.getPackageName();
                    ds = scan(dr);
                    log("Écran à l'arrêt (" + (pc == null ? "?" : pc) + ", " + ds.items.size() + " él.) : " + ds.sample(30));
                }
            } catch (Throwable ignored) {
            } finally {
                if (ds != null) ds.release();
                safeRecycle(dr);
            }
        }
        running = false;
        phase = -1;
        if (handler != null) handler.removeCallbacks(tick);
        hideOverlay();
        if (was) {
            status = "Arrêté : " + why;
            log("Tâche arrêtée : " + why);
            scheduleAutoRestart(why);
        }
    }

    private void resetTask() {
        clipStage = 0;
        clipFull = "";
        restartTries = 0;
        abandonSwipes = 0;
        cancelSearchSteps = 0;
        cancelLogged = false;
        blockLogged = false;
        proofNoShot = 0;
        ttBack = false;
        ttRelinks = 0;
        ttClickAt = 0L;
        igClickAt = 0L;
        ttFollowRetry = 0;
        likeTapped = false;
        ttMsgSince = 0L;
        fbFavTries = 0;
        fbSheetBacks = 0;
        fbMoreTries = 0;
        fbMenuClicks = 0;
        fbMoreAt = 0L;
        stabY = -1;
        waitBtnTicks = 0;
        startClickAt = 0L;
        nextSeenAt = 0L;
        abortDumped = false;
        intentBroken = false;
        intentLaunchedAt = 0L;
        if (shotPhase != 0 || pickHidden || xcHudHold) { pickHidden = false; xcHudHold = false; setOverlayHidden(false); }
        ttColorReset();
        unknownLogged = false;
        shotFails = 0; staleTries = 0;
        prNoCap = false;
        needProof = false; shotTaken = false; shotPhase = 0; picking = false; pickTapped = false;
        pickTaps = 0; pickOk = 0; sendTries = 0; addTries = 0; commentText = ""; cmTyped = false; cmSent = false; xcCopied = false; xcCopyTries = 0; xcReadTries = 0; proofScrolls = 0;
        cmPasteTried = false; cmPasteChecked = false; xcMineClicked = false; cmSendPhase = 0; xLikeRetries = 0; xLikeBtnText = ""; xcViewAt = 0L; xcDupSeen = false; xcReopened = false; xcResetState();
        cmSendTries = 0; cmTypeTries = 0; cmAt = 0L;
        softRetries = 0;
        followDone = false;
        igVisited = false;
        taskStarted = false;
        followClicked = false;
        igSubTrap = false; igSubBacks = 0;
        failedLink = false;
        waitingIg = false;
        linkAt = 0L;
        linkTries = 0;
        linkWait = 0;
        verifyTries = 0;
        intentTries = 0;
        followRetries = 0;
        igTicks = 0;
        returnTries = 0;
        idleTicks = 0;
        curKind = 0;
        intent = 0;
        linkSeenAt = 0L;
        sheetStuck = 0;
        abortTask = false;
        igSince = 0L;
        igFindScrolls = 0; igDoubleTapped = false; heartGuess = false; igFindAt = 0L; igHeartReset();
    }

    /** Note qu'une action vient d'etre faite : on n'agit plus tant que l'ecran n'a pas change (ou delai depasse). */
    // ---- v1.10.40 : toast X « Voir le post » : touche immediatement ----
    private long xcToastTryAt;

    private static final class ToastHit {
        AccessibilityNodeInfo node, clk;
        Rect r = new Rect();
        String t = "";
        boolean visible;
    }

    /** Racines a lire : la fenetre active, puis (si Android les donne) les autres fenetres de X. */
    private List<AccessibilityNodeInfo> xcToastRoots() {
        List<AccessibilityNodeInfo> roots = new ArrayList<AccessibilityNodeInfo>();
        AccessibilityNodeInfo a = null;
        try { a = getRootInActiveWindow(); } catch (Throwable ignored) { }
        if (a != null) roots.add(a);
        try {
            List<AccessibilityWindowInfo> ws = getWindows();
            if (ws != null) {
                for (AccessibilityWindowInfo w : ws) {
                    if (w == null) continue;
                    AccessibilityNodeInfo r = w.getRoot();
                    if (r != null && r != a) roots.add(r);
                }
            }
        } catch (Throwable ignored) { }
        return roots;
    }

    private void xcToastFind(AccessibilityNodeInfo n, AccessibilityNodeInfo clkAnc, int depth, int screenH, ToastHit hit, int[] counter) {
        if (n == null || hit.node != null || depth > MAX_DEPTH || counter[0] >= MAX_NODES) return;
        counter[0]++;
        AccessibilityNodeInfo clk = n.isClickable() ? n : clkAnc;
        String t = Rules.norm(n.getText());
        if (t.isEmpty()) t = Rules.norm(n.getContentDescription());
        if (!t.isEmpty() && !n.isEditable()) {
            Rect b = new Rect();
            n.getBoundsInScreen(b);
            if (b.width() > 0 && b.height() > 0 && Rules.isXToastView(t, b.centerY() > screenH * 0.45f)) {
                hit.node = n; hit.clk = clk; hit.r.set(b); hit.t = t; hit.visible = n.isVisibleToUser();
                return;
            }
        }
        int cc = n.getChildCount();
        for (int k = 0; k < cc && hit.node == null; k++) {
            AccessibilityNodeInfo c = n.getChild(k);
            if (c == null) continue;
            xcToastFind(c, clk, depth + 1, screenH, hit, counter);
        }
    }

    /**
     * Cherche le bouton du toast « Voir le post » (reponse X venant d'etre envoyee) et le touche tout de suite :
     * clic d'accessibilite d'abord (instantane, aucune coordonnee), sinon tap direct SANS glissement de curseur.
     * Vrai si un clic a ete envoye.
     */
    private boolean xcToastFast(String why) {
        long now = SystemClock.uptimeMillis();
        if (!running || paused || !cmSent || xcDupSeen) return false;
        if (now - cmAt >= 12000L || now - xcViewAt <= 3000L) return false;
        if (now - xcToastTryAt < 60L) return false;
        xcToastTryAt = now;
        int sh = screen()[1];
        for (AccessibilityNodeInfo root : xcToastRoots()) {
            CharSequence pc = root.getPackageName();
            if (pc == null || !Rules.isX(pc.toString())) continue;
            ToastHit h = new ToastHit();
            xcToastFind(root, null, 0, sh, h, new int[]{0});
            if (h.node == null) continue;
            boolean ok = false;
            if (h.clk != null) { try { ok = h.clk.performAction(AccessibilityNodeInfo.ACTION_CLICK); } catch (Throwable ignored) { } }
            String how = "clic d'accessibilité";
            if (!ok && h.visible) {
                how = "tap direct";
                cursorReady = true;       // pas de glissement de curseur : chaque 100 ms compte
                try { ok = tapForce(h.r.centerX(), h.r.centerY()); } finally { cursorReady = false; }
            }
            if (ok) {
                xcViewAt = now;
                lastGestureAt = now;
                log("X : « " + Rules.clip(h.t, 20) + " » touché aussitôt (" + why + ", " + how + ", " + (now - cmAt) + " ms après l'envoi)");
                return true;
            }
        }
        return false;
    }

    private void markAct(long timeoutMs) {
        actPending = true;
        actSig = lastSig;
        actAt = SystemClock.uptimeMillis();
        actTimeout = timeoutMs;
    }

    // =====================================================================
    //  Boucle principale
    // =====================================================================

    private void onTick() {
        if (!running) return;
        long nowTick = SystemClock.uptimeMillis();
        if (nowTick - lastLicenseCheck >= 15000L) {          // la licence peut expirer en cours de route
            lastLicenseCheck = nowTick;
            if (license == null || !license.isActive()) {
                stopInternal("licence expirée ou invalide");
                return;
            }
        }
        if (paused) {            // PAUSE : on ne lit ni n'agit ; l'ecran reste allume et le bloc flottant reste actif
            lastProgressAt = SystemClock.uptimeMillis();
            hudRefresh(false);
            handler.postDelayed(tick, 400);
            return;
        }
        long next;
        try {
            next = step();
            errors = 0;
            errorResets = 0;
        } catch (Throwable t) {
            errors++;
            log("Erreur interne : " + t.getClass().getSimpleName() + " " + t.getMessage());
            if (errors >= 8) {
                // v1.10.14 : on ne s'arrete pas pour une erreur interne : on repart de zero sur la tache (arret seulement apres 6 reprises de suite)
                errors = 0;
                errorResets++;
                if (errorResets >= 6) {
                    stopInternal("trop d'erreurs internes (6 reprises)");
                    return;
                }
                log("Trop d'erreurs internes : remise à zéro de la tâche (" + errorResets + "/6)");
                try { resetTask(); } catch (Throwable ignored) { }
            }
            next = 2000;
        }
        if (running) {
            long d = noScaleNext ? next : fast(next);
            noScaleNext = false;
            hudRefresh(false);
            handler.postDelayed(tick, Math.max(speedF >= 2f ? 80L : 120L, d));
        }
    }

    private long step() {
        Rules.net = prefs.net();
        Rules.netX = prefs.isPr() && prefs.netX();
        Rules.netFb = !prefs.isPr() && prefs.netFb();
        long now = SystemClock.uptimeMillis();
        sitePageNow = false;
        // v1.10.40 : AVANT tous les garde-fous (geste en cours, 450 ms entre deux gestes, deux lectures identiques) : le toast « Voir le post » est fugitif
        if (cmSent && xcToastFast("tick")) return 700;
        if (xcHudHold && now - xcHudHoldAt > 120000L) {        // securite : jamais masque plus de 2 min (le bouton ARRÊT doit rester atteignable)
            xcHudHold = false;
            setOverlayHidden(false);
            log("X : bloc flottant remis (délai de sécurité)");
        }
        if (gestureBusy) {
            if (now - gestureStartedAt > 4000) {
                gestureBusy = false;
                gestureFails++;
                log("Geste sans réponse");
            } else {
                return 250;
            }
        }
        if (gestureFails >= 10) {
            // v1.10.14 : pas d'arret : pause de 6 s puis on retente (arret seulement apres 4 series de 10 echecs)
            gestureFails = 0;
            gestureCycles++;
            if (gestureCycles >= 4) {
                stopInternal("gestes refusés (vérifiez les réglages d'accessibilité)");
                return 1000;
            }
            log("Gestes sans réponse : pause 6 s puis nouvel essai (" + gestureCycles + "/4)");
            return 6000;
        }
        // jamais deux gestes rapproches (zoom par double-tap de Chrome) ; plancher 450 ms meme a la vitesse maximale
        if (now - lastGestureAt < Math.max(450L, Math.round(900 / Math.max(1f, speedF)))) return 250;
        resetMagnification(now);
        AccessibilityNodeInfo root = getRootInActiveWindow();
        // v1.9.7 : relecture SANS le cache d'Android (le cache gardait l'ancienne page de Chrome)
        if (root != null) { try { root.refresh(); } catch (Throwable ignored) { } }
        if (root == null) {
            nullRoots++;
            setStatus("Écran illisible, nouvel essai…");
            // Chrome met du temps a rendre sa page lisible apres le retour : on laisse 15 s avant d'escalader
            if (nullRoots > 6 && (followDone || failedLink || abortTask) && now - lastReturnAt > 15000) return goBack();
            return 1000;
        }
        Screen s = null;
        try {
            nullRoots = 0;
            CharSequence pc = root.getPackageName();
            String pkg = pc == null ? "" : pc.toString();
            if (webOn() && pkg.equals(getPackageName())) s = TurboWebActivity.isResumed() ? scanWeb() : new Screen();
            else s = scan(root);
            computeDanger(s);
            long sig = sigOf(pkg, s);
            if (sig == lastSig) stableCount++; else { lastSig = sig; stableCount = 1; lastProgressAt = now; stuckLevel = 0; }
            // v1.10.1 : page de connexion TurboAbonnes : le robot ne touche a RIEN, il attend que l'utilisateur se connecte
            if (!pr && isLoginScreen(s)) {
                lastProgressAt = now;
                lastGestureAt = now;
                lastWatchdogAt = now;
                actPending = false;
                setStatus("Connectez-vous à " + prefs.siteName() + " : j'attends…");
                if (!loginLogged) { loginLogged = true; log("Page de connexion : le robot attend"); pushEvent("Connexion requise : j'attends"); }
                return 1500;
            }
            loginLogged = false;
            // v1.10.17 : fenetre systeme « Ouvrir avec » (deux « Facebook ») : « Se souvenir de mon choix » est coche D'ABORD, puis on choisit le PREMIER (v1.10.24)
            long owr = stepOpenWith(s);
            if (owr > 0) return owr;
            // Reconnaissance STRICTE du site choisi : jamais de melange TurboAbonnes / PR.SOCIAL
            // v1.9.1 : certains navigateurs ont une barre d'onglets permanente (puce « Fermer l'onglet … ») : ce n'est la grille d'onglets
            // que si AUCUN texte de la page du site n'est lisible (la grille ne montre que des vignettes).
            boolean tabSw = Rules.isKnownBrowser(pkg) && s.has(TAB_SW) && !s.has(pr ? PR_MARK : MARK);
            boolean hasT = pr ? s.has(T_STRICT) : s.has(T_ONLY), hasP = s.has(P_ONLY);   // PR : « abonne-toi » / « confirme ton » sont aussi ses textes
            boolean sameSite = pr ? hasP : hasT;
            boolean otherSite = pr ? hasT : hasP;
            boolean hostOk = pkg.equals(siteHost()) || hostKindOk(pkg);
            if (!tabSw && sameSite && !otherSite && !pkg.equals(siteHost()) && hostOk && autoPkgOk(pkg)
                    && !(pr && !prefs.browserManual() && Rules.isKnownBrowser(pkg) && !pwaPkgCached().isEmpty())) {
                prefs.setBrowserPkg(pkg);
                log("Application du site mémorisée : " + pkg);
            }
            boolean ours = !tabSw && hostOk && ((sameSite && !otherSite) || (!hasT && !hasP && s.has(SHARED) && pkg.equals(siteHost())));
            if (xcHudHold && ours && pr) {
                xcHudHold = false;
                setOverlayHidden(false);
                log("Retour sur PR.SOCIAL : bloc flottant remis");
            }
            // Chrome met 2 a 5 s a reconstruire la page apres un changement d'onglet : « non reconnu » ne vaut pas « mauvaise page »
            if (ours || tabSw) notOursSince = 0L; else if (notOursSince == 0L) notOursSince = now;
            boolean inBrowser = pkg.equals(siteHost()) || ours;
            sitePageNow = inBrowser;
            // Chien de garde : rien ne s'est passe depuis 20 s sur la page web -> on relance (dezoom puis relecture)
            if (inBrowser && nextSeenAt == 0L && now - Math.max(lastProgressAt, lastGestureAt) > 20000 && now - lastWatchdogAt > 20000) {
                lastWatchdogAt = now;
                actPending = false;
                needDezoom = false;      // PR.SOCIAL : pas de pincement preventif, seulement une nouvelle lecture
                log("Aucune action depuis 20 s : relance (" + (pr ? "nouvelle lecture" : "dézoom puis nouvelle lecture") + ")");
                pushEvent("Aucune action depuis 20 s : relance");
            }
            // Recuperation progressive : l'ecran n'a PAS change depuis 30 s (hors Instagram) -> on monte d'un cran a chaque fois
            if (!Rules.isSocial(pkg) && nextSeenAt == 0L && now - lastProgressAt > 30000 && now - lastStuckAt > 20000) {
                lastStuckAt = now;
                stuckLevel++;
                actPending = false;
                logSample("blocage " + stuckLevel, s);
                pushEvent("Écran figé : récupération " + ((stuckLevel - 1) % 4 + 1) + "/4");
                switch ((stuckLevel - 1) % 4) {
                    case 0: {
                        Item tab = findTasksTab(s);
                        if (tab != null) { setStatus("Récupération : onglet Tâches"); clickWeb(tab); return 1500; }
                        break;
                    }
                    case 1:
                        setStatus("Récupération : touche Retour");
                        performGlobalAction(GLOBAL_ACTION_BACK);
                        markAct(1500);
                        return 1500;
                    case 2:
                        setStatus("Récupération : réouverture de " + prefs.siteName());
                        launchSiteApp(siteHost());
                        return 2000;
                    default:
                        setStatus("Récupération : nouvelle tâche");
                        resetTask();
                        skipHandles.clear();
                        return 1000;
                }
            }
            // Nouvelle page (retour d'une autre appli, ou changement d'ecran de tache) : dezoom AVANT de lire / agir
            int scrKind = s.has(NEXT) ? 3 : s.has(VERIFY) ? 2 : s.has(START) ? 1 : s.has(CONFIRM_CANCEL) ? 4 : 0;
            if (inBrowser && !pr) {
                boolean pkgChanged = !lastPkgSeen.equals(pkg);
                if (false && (pkgChanged || scrKind != lastScreenKind)) {   // v1.4.13 : plus de pincement preventif (comme PR) ; fixZoomIfNeeded corrige un vrai zoom
                    needDezoom = true;
                    dezoomLeft = (pkgChanged || lastScreenKind == 3) ? 2 : 1;   // apres Instagram / Tache suivante : 2 pincements
                }
                lastScreenKind = scrKind;
            }
            lastPkgSeen = pkg;
            if (needDezoom && inBrowser && !gestureBusy && now - lastDezoomAt > (dezoomLeft >= 2 ? 2000 : 900) && !Rules.isSocial(pkg)) {
                if (dezoomLeft <= 0) dezoomLeft = 1;
                dezoomLeft--;
                if (dezoomLeft <= 0) needDezoom = false;
                lastDezoomAt = now;
                log("Nouvelle page : dézoom préventif (" + (dezoomLeft == 0 ? "dernier" : "1er") + " pincement)");
                setStatus("Dézoom de la page…");
                pinchIn();
                markAct(1500);
                return 1000;
            }
            if (Rules.isIg(pkg) && s.has(BLOCKED)) return stepInstagram(s);   // arret de securite immediat
            if (actPending) {
                if (sig != actSig) {
                    actPending = false;           // l'ecran a reagi : on regarde d'abord, sans agir
                    return 250;
                }
                if (!pr && inBrowser && !gestureBusy && verifyWakes < 3 && (webKey.startsWith("vérifier") || webKey.startsWith("verifier"))
                        && now - actAt > 1500L + verifyWakes * 1800L) {
                    // Apres « Verifier » Chrome tarde a publier la nouvelle fenetre (« C'est note / Tache suivante ») : appui neutre = relecture
                    verifyWakes++;
                    int[] scv = screen();
                    long keepAt = actAt, keepT = actTimeout;
                    log("Réveil de la page après Vérifier (" + verifyWakes + "/3)");
                    wakePage(s);
                    markAct(Math.max(1500L, keepT - (SystemClock.uptimeMillis() - keepAt)));
                    actAt = keepAt;
                    return 400;
                }
                if (now - actAt < actTimeout) return 250;
                actPending = false;               // pas de reaction : nouvel essai (autre methode)
                log("Sans réaction, nouvel essai");
                pushEvent("Sans réaction : nouvel essai");
                if (!pr && inBrowser && !gestureBusy) {
                    // Chrome n'a pas mis a jour son arbre d'acces : un petit defilement le reveille, puis on relit avant de retaper
                    int[] scw = screen();
                    if (webKey.startsWith("vérifier") || webKey.startsWith("verifier")) {
                        // Fenetre « Verifier » / « C'est note » : un appui sur du texte neutre (jamais un bouton) reveille l'arbre de Chrome
                        wakePage(s);
                        log("Réveil de la page (texte neutre)");
                    } else {
                        swipe(scw[0] * 0.5f, scw[1] * 0.64f, scw[0] * 0.5f, scw[1] * 0.56f);
                        log("Réveil de la page (petit défilement)");
                    }
                    actPending = false;   // le reveil ne doit pas relancer « Sans reaction » en boucle
                    return 1200;
                }
            }
            if (stableCount < 2) return 250;      // l'ecran bouge encore (animation) : on attend qu'il soit stable
            // v1.10.43 : reseau / type DECOCHE dans le menu (≡) alors qu'une tache de ce reseau est ouverte (choisie avant la decoche, reprise, fenetre sans titre lisible...) : on ne fait RIEN, on abandonne la tache
            if (!abortTask && !followDone) {
                String blockedNet = appNetBlocked(pkg);
                if (blockedNet != null) {
                    abortTask = true;
                    log("Réseau / type décoché dans le menu (" + blockedNet + (curKind != 0 ? ", type " + curKind : "") + ") : tâche abandonnée, aucune action");
                    pushEvent("Décoché : tâche abandonnée");
                }
            }
            if (Rules.isTt(pkg)) return stepTikTok(s);
            if (Rules.isX(pkg)) return stepX(s);
            if (Rules.isFb(pkg)) return stepFacebook(s);
            if (Rules.isIg(pkg)) return stepInstagram(s);
            if (shotPhase == 2) return stepShot();                                   // capture en cours (SystemUI peut passer devant)
            if (picking && needProof && !ours && looksLikePicker(pkg, s)) {
                // v1.10.15 : capture deja dans la galerie : on masque le bloc flottant (ARRET compris) pour que l'appui sur « OK » ne tombe jamais sur ■ ARRET
                if (!pickHidden) { pickHidden = true; setOverlayHidden(true); log("Sélecteur de photos : bloc flottant masqué"); }
                sitePageNow = false;        // v1.10.28 : la galerie n'est pas la page du site : son « OK » (en haut a droite) doit rester touchable
                return stepPicker(s);
            }
            if (pickHidden && shotPhase == 0) { pickHidden = false; setOverlayHidden(false); }
            if (hopUntil != 0L && (ours || (webOn() && pkg.equals(getPackageName())))) {
                // v1.10.8 : pause sur un autre onglet (Portefeuille...) avant de revenir a la page Taches
                if (now < hopUntil) {
                    setStatus("Autre onglet : pause avant de revenir aux tâches…");
                    lastProgressAt = now;
                    return 600;
                }
                hopUntil = 0L;
            }
            if (ours) {
                long zr = fixZoomIfNeeded(s, now);
                if (zr > 0) return zr;
                tabScroll = 0;
                igBacks = 0;
                return stepSite(s);
            }
            if (tabSw && !pr) {
                // v1.8.0 : le robot ne cherche plus le site dans les onglets. Liste des onglets ouverte par erreur : simple Retour.
                if (now - lastRecoverAt > 2200) {
                    lastRecoverAt = now;
                    setStatus("Liste des onglets : fermeture (Retour)");
                    performGlobalAction(GLOBAL_ACTION_BACK);
                    markAct(1500);
                }
                return 900;
            }
            return stepElsewhere(pkg, s, otherSite);
        } finally {
            if (s != null) s.release();
            safeRecycle(root);
        }
    }

    // =====================================================================
    //  Ecran TurboAbonnes
    // =====================================================================

    /** Reconnaissance de la page selon le site choisi. */
    /** Le paquet est du bon type pour le site choisi : PR.SOCIAL = appli PWA (pas un navigateur), Turbo = navigateur. */
    private boolean hostKindOk(String pkg) {
        if (pkg.isEmpty() || Rules.isSocial(pkg) || pkg.equals(getPackageName())) return false;
        if (pkg.startsWith("com.android.systemui") || pkg.contains("launcher") || prefs.isBadHost(pkg)) return false;
        return true;   // une PWA (WebAPK) s'affiche dans le paquet de Chrome : c'est le CONTENU qui decide du site
    }

    private boolean autoPkgOk(String pkg) {
        if (pkg.isEmpty() || Rules.isSocial(pkg) || pkg.equals(getPackageName()) || prefs.browserManual()) return false;
        if (pkg.startsWith("com.android.systemui") || pkg.contains("launcher") || prefs.isBadHost(pkg)) return false;
        return pr ? !Rules.isKnownBrowser(pkg) : Rules.isKnownBrowser(pkg);
    }

    private long stepSite(Screen s) {
        unknownTaskSince = 0L;
        turboUnkRounds = 0;
        webUnk = 0;
        returnTries = 0;
        returnCycles = 0;
        returnWait = 0;
        waitingIgCheck();
        long now = SystemClock.uptimeMillis();
        if (pr) trackOwnHandle(s);

        // v1.10.46 : limite par heure atteinte -> aucune NOUVELLE tache : pause, reprise automatique quand une place se libere (fenetre glissante de 60 min)
        {
            long hw = hourGate(s, now);
            if (hw > 0L) return hw;
        }

        // 0. Fenetres de confirmation (\"Oui, l'annuler\" / \"Oui, le signaler\" / \"Garder la tache\")
        //    Le robot est le seul a toucher « Annuler la tache » : si la fenetre « Annuler cette tache ? » est la, on confirme TOUJOURS
        //    « Oui, l'annuler ». On ne remet rien a zero tant que la fenetre est visible (un tap rate est simplement refait).
        Item it = s.first(CONFIRM_CANCEL);
        if (it != null && intent != 1 && !cancelConfirming) {
            // v1.7.4 : fenetre « Annuler cette tache ? » ouverte par un faux appui (page pas a jour) : on GARDE la tache
            Item kp = s.first(KEEP);
            if (kp != null) {
                log("Annulation non voulue par le robot : « Garder la tâche »");
                clickWeb(kp);
                return guardBlocked ? 500 : 1200;
            }
        }
        if (it != null) {
            if (!cancelConfirming) log("Confirmation d'annulation : « Oui, l'annuler »");
            cancelConfirming = true;
            intent = 1;
            clickWeb(it);
            return guardBlocked ? 500 : 1300;
        }
        if (cancelConfirming) {
            cancelConfirming = false;
            log("Tâche annulée (fenêtre de confirmation fermée)");
            resetTask();
            return 1000;
        }
        // Fenetre « Le lien n'ouvre pas la bonne page ? » deja ouverte : on va jusqu'au bout (« Oui, le signaler »).
        // Le robot n'ouvre JAMAIS cette fenetre de lui-meme : « Le lien ne marche pas » reste interdit.
        it = s.first(CONFIRM_REPORT);
        if (it != null) {
            if (!reportConfirming) log("Fenêtre « signaler » ouverte : confirmation « Oui, le signaler »");
            reportConfirming = true;
            allowReport = true;
            try { clickWeb(it); } finally { allowReport = false; }
            return guardBlocked ? 500 : 1300;
        }
        if (reportConfirming) {
            reportConfirming = false;
            log("Tâche signalée (fenêtre fermée) : on passe à la suivante");
            resetTask();
            return 1000;
        }

        // 1. Ecran "C'est note" : compter puis tache suivante
        it = s.first(NEXT);
        if (it != null) {
            boolean placesTaken = false;
            for (Item x : s.items) if (x.t.startsWith("toutes les places sont prises")) { placesTaken = true; break; }
            if (!nextCounted && placesTaken) {
                nextCounted = true;
                log("« Toutes les places sont prises » : tâche non comptée, on passe à la suivante");
            }
            if (!nextCounted) {   // compte UNE seule fois par ecran « C'est note » (meme si le tap sur « Tache suivante » est refait)
                nextCounted = true;
                prefs.addDone();
                prefs.statDone(curKind);
                if (rewardPending > 0) { prefs.statEarn(rewardPending); rewardPending = 0; }
                sessionDone++;
                lastCountAt = now;
                log("Tâche validée (" + prefs.doneToday() + " aujourd'hui)");
            }
            int cap = prefs.maxPerDay();
            if (cap > 0 && prefs.doneToday() >= cap) {
                stopInternal("limite quotidienne atteinte (" + cap + ")");
                return 1000;
            }
            // Apres la verification, le site a besoin de quelques secondes : on patiente avant « Tache suivante »
            setPhase(4);
            if (nextSeenAt == 0L) nextSeenAt = now;
            long nw = nextWaitMs();
            if (now - nextSeenAt < nw) {
                setStatus(pr ? "En vérification côté PR.SOCIAL, tâche suivante…" : "Vérification validée, attente avant la tâche suivante…");
                return 500;
            }
            setStatus("Tâche suivante…");
            clickWeb(it);
            if (guardBlocked) return 500;        // bouton deplace : on relit, on ne passe PAS a la liste sans l'avoir touche
            nextSeenAt = 0L;
            resetTask();
            taskHandle = "";
            return gapAfterTask();
        }
        nextSeenAt = 0L;                          // plus de « Tache suivante » a l'ecran
        nextCounted = false;

        // 1b. PR.SOCIAL : « Vous avez une autre tâche en cours » -> on ouvre CETTE tâche pour la terminer (verification)
        if (pr) {
            Item oo = s.first(OPEN_OTHER);
            if (oo != null) {
                if (!otherLogged) { otherLogged = true; log("Autre tâche en cours : « Ouvrir l'autre tâche » pour la terminer"); pushEvent("Reprise de la tâche en cours"); }
                setStatus("Reprise de l'autre tâche en cours…");
                clickWeb(oo);
                return 1500;
            }
            otherLogged = false;
            // « Vous avez déjà pris cette tâche » -> « Ouvrir « Mes tâches » » (puis retour a l'onglet Tâches)
            if (s.has(HAVE_TAKEN)) {
                Item mb = s.first(OPEN_MY);
                if (mb != null) {
                    String hk = !taskHandle.isEmpty() ? taskHandle : rowKeyL;
                    if (!hk.isEmpty()) skipHandles.add(hk);
                    log("Tâche déjà prise : « Ouvrir Mes tâches »");
                    setStatus("Tâche déjà prise : Mes tâches…");
                    resetTask();
                    clickWeb(mb);
                    return 1500;
                }
            }
        }

        // 1c-U. v1.10.9 : tache INCONNUE (titre que le robot ne sait pas faire) ou d'un reseau decoche : jamais faite, jamais gardee.
        //      Fenetre « Commencer » -> on la ferme (rejet) ; tache deja en cours -> « Annuler la tâche » puis « Oui, l'annuler », puis on cherche une autre tache.
        if (pr && prSheetUnknown(s)) {
            String uk = !taskHandle.isEmpty() ? taskHandle : rowKeyL;
            if (!uk.isEmpty()) skipHandles.add(uk);
            if (s.first(START) != null) {
                log("Tâche inconnue : rejetée (fenêtre fermée), recherche d'une autre tâche");
                pushEvent("Tâche inconnue : rejetée");
                prefs.statAdd(Prefs.ST_SKIP);
                resetTask();
                closeSheet(s);
                prRefreshPending = true;
                return 1200;
            }
            if (!unknownLogged) { unknownLogged = true; log("Tâche inconnue en cours : annulation (« Annuler la tâche »)"); pushEvent("Tâche inconnue : annulée"); }
            return abandonTask(s, "tâche inconnue");
        }
        if (pr && s.first(START) == null) {
            Item pt = prSheetTitle(s);
            if (pt != null && prForeignTitle(pt.t)) {
                String fk = prSheetHandle(s);
                if (!fk.isEmpty()) skipHandles.add(fk);
                if (!unknownLogged) { unknownLogged = true; log("Tâche d'un réseau non coché / désactivé : annulation (« " + Rules.clip(pt.raw, 28) + " »)"); pushEvent("Tâche non prise en charge : annulée"); }
                return abandonTask(s, "tâche non prise en charge");
            }
        }
        if (pr && s.first(START) != null) {
            // v1.10.43 : fenetre « Commencer » (tache pas encore commencee, ex. ouverte par « Tâche suivante » du site) d'un reseau / type DECOCHE dans le menu : jamais commencee, fermee
            Item st0 = prSheetTitleStrict(s);
            if (st0 != null && prForeignTitle(st0.t)) {
                String fk0 = prSheetHandle(s);
                if (!fk0.isEmpty()) skipHandles.add(fk0);
                log("Tâche d'un type / réseau décoché : jamais commencée, fermeture (« " + Rules.clip(st0.raw, 28) + " »)");
                pushEvent("Type décoché : tâche ignorée");
                prefs.statAdd(Prefs.ST_SKIP);
                resetTask();
                closeSheet(s);
                prRefreshPending = true;
                return 1200;
            }
        }
        if (!pr) {
            // v1.10.22 : TurboAbonnes : fenetre d'une tache dont le type / le reseau est decoche (menu ≡ ou Reglages) : jamais commencee (croix X) ; deja en cours : « Annuler la tâche »
            Item tts = turboSheetTitle(s);
            if (tts != null) {
                String tn = Rules.rowNet(tts.t);
                int tk = Rules.rowKind(tts.t);
                if (!netAllows(tn) || !kindAllows(tn, tk)) {
                    if (s.first(START) != null) {
                        log("Tâche d'un type / réseau décoché : jamais commencée, fermeture (« " + Rules.clip(tts.raw, 28) + " »)");
                        pushEvent("Type décoché : tâche ignorée");
                        prefs.statAdd(Prefs.ST_SKIP);
                        resetTask();
                        closeSheet(s);
                        return 1200;
                    }
                    if (!unknownLogged) { unknownLogged = true; log("Tâche d'un type / réseau décoché en cours : annulation (« Annuler la tâche », « " + Rules.clip(tts.raw, 28) + " »)"); pushEvent("Type décoché : tâche annulée"); }
                    return abandonTask(s, "type décoché");
                }
            }
        }
        if (s.first(START) == null && s.first(PROOF_ADD) != null && sheetIsTtLike(s)) {
            // v1.10.9 : « J'aime sur TikTok » qui demande une capture d'ecran : « Annuler la tâche » puis « Oui, l'annuler » (sans capture : la tache est faite normalement)
            ttLikeBlockUntil = SystemClock.uptimeMillis() + 600000L;
            log("J'aime TikTok : capture d'écran demandée → tâche annulée (les J'aime TikTok avec capture sont ignorés 10 min)");
            pushEvent("J'aime TikTok : capture demandée, annulée");
            return abandonTask(s, "J'aime TikTok : capture d'écran demandée");
        }

        // 1c. Preuve par capture d'ecran (« Ajouter une capture » / « Envoyer pour verification »), TurboAbonnes et PR.SOCIAL
        // v1.10.34 : si la fiche PR.SOCIAL dit « Aucune capture d'écran n'est nécessaire », on ne passe JAMAIS par la preuve (ni capture, ni « Envoyer pour vérification »)
        if (pr) {
            if (s.first(START) != null) prNoCap = s.has(PR_NOCAP);        // fiche pas encore commencee : le texte dit si une capture est requise
            else if (s.has(PR_NOCAP)) { if (!prNoCap) log("PR.SOCIAL : « Aucune capture d'écran n'est nécessaire » : pas de preuve par capture"); prNoCap = true; }
        }
        if (s.first(START) == null && !(pr && prNoCap)) {
            Item pAdd = bestProofAdd(s), pSend = s.first(PROOF_SEND), pAtt = s.first(PROOF_ATT);
            if (pAtt == null && pSend != null) {
                // PR.SOCIAL : capture jointe = « Screenshot_... / 532 Ko / Changer » + « Envoyer pour vérification »
                for (Item x : s.items) if (!x.t.isEmpty() && !x.edit && Rules.isProofFileHint(x.t) && x.r.top > 0) { pAtt = x; break; }
            }
            if (pAdd != null || pSend != null || pAtt != null) return stepProof(s, pAdd, pSend, pAtt);
        }

        // 1d. v1.9.1 : tache devenue inactive (« Cette tâche n'est plus active » + « Recommencer ») : on la recommence, 3 fois au plus, puis on la quitte
        if (s.first(START) == null) {
            Item rs = s.first(RESTART);
            if (rs != null) {
                restartTries++;
                if (restartTries > 3) return abandonTask(s, "tâche inactive après 3 « Recommencer »");
                setStatus("Tâche inactive : « Recommencer » (essai " + restartTries + "/3)");
                log("Tâche inactive : « Recommencer » (" + restartTries + "/3)");
                pushEvent("Recommencer la tâche");
                softReset();
                clickWeb(rs);
                if (guardBlocked) { restartTries--; return 500; }
                markAct(3000);
                return 1200;
            }
        }

        // 2. Fenetre "En cours" (bouton Verifier present)
        it = s.first(VERIFY);
        if (it != null) {
            startClickAt = 0;
            idleTicks = 0;
            noRowTicks = 0;
            if (ttBack) {
                // TikTok s'est ouvert sur le fil « Pour toi » : on rouvre le lien UNE fois, puis on laisse la page se charger
                ttBack = false;
                followClicked = false;
                intentTries = 0;
                intentBroken = false;
                intentLaunchedAt = 0L;
                igSince = 0L;
                igFindScrolls = 0; igDoubleTapped = false; heartGuess = false; igFindAt = 0L; igHeartReset();
                igTicks = 0;
                linkTries = 0;
                linkWait = 0;
                waitingIg = false;
                stabY = -1;
                log("TikTok : réouverture du lien (1 seule fois)");
            }
            int k = Rules.verifyKind(it.t);
            if (k == 0) k = s.kind();
            if (k != 0) curKind = k;
            if (s.has(OTHER_LINK) && !s.has(LINK)) { prefs.statAdd(Prefs.ST_SKIP); return hardCancel(s, "autre réseau (TikTok, YouTube…) : non pris en charge"); }
            if (curKind == 0) return cancelTask(s, "tâche inconnue");
            if (abortTask) return cancelTask(s, "Instagram n'a pas répondu");
            grabReward(s);
            if (pr && s.has(LIKES_HIDDEN)) {
                if (!ttLikesHidden) { ttLikesHidden = true; log("PR.SOCIAL : vos J'aime TikTok sont masqués (Profil → Paramètres → Confidentialité → Vidéos aimées → Tout le monde)"); pushEvent("J'aime TikTok masqués"); }
            }
            // « Revérifier » (apres un echec) : le lien n'est plus affiche, on ne rouvre PAS TikTok : on revérifie 3 fois puis on quitte la tâche
            if (!followDone && Rules.isRecheck(it.t) && !s.has(LINK)) {
                verifyTries++;
                if (verifyTries > (ttLikesHidden ? 2 : 3)) return abandonTask(s, ttLikesHidden ? "J'aime TikTok masqués : vérification impossible" : "vérification sans résultat après 3 essais");
                setStatus("Revérifier (essai " + verifyTries + "/3)");
                verifyWakes = 0;
                clickWeb(it);
                if (guardBlocked) { verifyTries--; return 500; }
                markAct(8000);
                return 500;
            }
            if (followDone && !igVisited) {
                followDone = false;
                log("Vérifier ignoré : Instagram pas encore ouvert pour cette tâche");
            }
            if (followDone) {
                setPhase(3);
                if (s.has(TOOFAST)) {
                    long tn = SystemClock.uptimeMillis();
                    if (tooFastAt == 0L) tooFastAt = tn;
                    if (tn - tooFastAt < 6500) {
                        setStatus("« Un peu trop vite » : attente avant de revérifier…");
                        return 600;
                    }
                    tooFastAt = 0L;
                }
                if (prefs.testMode()) { stopInternal("mode test : prêt à vérifier, rien envoyé"); return 1000; }
                verifyTries++;
                if (verifyTries > 3) return abandonTask(s, ttLikesHidden ? "J'aime TikTok masqués : vérification impossible" : "vérification sans résultat après 3 essais");
                setStatus("Vérification… (essai " + verifyTries + "/3)");
                verifyWakes = 0;
                clickWeb(it);
                if (guardBlocked) { verifyTries--; return 500; }   // bouton deplace / page zoomee : on relit sans compter l'essai
                markAct(8000);                              // le site met plusieurs secondes a verifier
                return 500;
            }
            return openLink(s);
        }

        // 2b. Annulation en cours sans bouton Verifier (page chargee a moitie)
        if (intent == 1) {
            Item c = s.first(CANCEL);
            if (c != null) { clickWeb(c); return 1000; }
        }

        // 3. Fenetre "Commencer"
        it = s.first(START);
        if (it == null && pr) it = bareStart(s);
        if (it != null) {
            if (pr) {
                // v1.10.20 : tache (connue) d'un reseau / d'un type decoche dans l'appli ou dans le menu : on ne la commence JAMAIS, croix X
                Item pt0 = prSheetTitle(s);
                if (pt0 != null && prForeignTitle(pt0.t)) {
                    String fk0 = prSheetHandle(s);
                    if (!fk0.isEmpty()) skipHandles.add(fk0);
                    log("Tâche d'un type / réseau décoché : jamais commencée, fermeture (« " + Rules.clip(pt0.raw, 28) + " »)");
                    pushEvent("Type décoché : tâche ignorée");
                    prefs.statAdd(Prefs.ST_SKIP);
                    resetTask();
                    closeSheet(s);
                    return 1200;
                }
            }
            idleTicks = 0;
            noRowTicks = 0;
            int k = s.kind();
            if (k != 0) curKind = k;
            if (pr && k == 0 && prSheetIsXComment(s)) { curKind = 3; if (!prefs.testMode()) log("« Commenter sur X » : tâche prise (copier, répondre, capture)"); }
            if (pr && k == 0 && s.has(PR_COMMENT) && curKind != 3) {
                // PR.SOCIAL « Commentaire sur Instagram » : jamais prise (capture + texte), on ferme avec la croix X
                String ck = prSheetHandle(s);
                if (ck.isEmpty()) ck = !taskHandle.isEmpty() ? taskHandle : rowKeyL;
                if (!ck.isEmpty()) skipHandles.add(ck);
                log("Tâche « Commentaire » PR.SOCIAL ignorée : fermeture (X)");
                prefs.statAdd(Prefs.ST_SKIP);
                setStatus("Commentaire PR.SOCIAL : fermeture");
                resetTask();
                closeSheet(s);
                return 1200;
            }
            if (!pr && curKind == 3 && !prefs.commentsOn()) {
                log("Tâche « Commenter » ignorée : aucun commentaire dans les réglages");
                prefs.statAdd(Prefs.ST_SKIP);
                resetTask();
                closeSheet(s);
                return 1200;
            }
            if (pr && curKind == 0) curKind = 1;        // PR.SOCIAL : seules les taches d'abonnement / like arrivent ici (commentaires deja ecartes)
            if (s.has(WAITBTN) && waitBtnTicks++ < 60) {
                // « Take a breath : next task in 1 s » : le bouton n'est pas encore actif, on patiente sans compter d'essai (jamais d'annulation)
                setStatus(pr ? "PR.SOCIAL : le bouton Commencer s'active…" : "« Take a breath » : j'attends que Commencer s'active…");
                startClickAt = 0;
                webStartAt = 0;
                actPending = false;
                return 450;
            }
            if (curKind == 0) {
                // Tache que le robot ne sait pas faire : on ferme la fenetre sans la commencer
                log("Tâche inconnue ignorée");
                prefs.statAdd(Prefs.ST_SKIP);
                resetTask();
                closeSheet(s);
                return 1200;
            }
            int cap = prefs.maxPerDay();
            if (cap > 0 && prefs.doneToday() >= cap) {
                stopInternal("limite quotidienne atteinte (" + cap + ")");
                return 1000;
            }
            grabReward(s);
            if (pr) {
                // Le @compte a suivre est lu dans la fenetre (jamais le « COMPTE » = notre propre compte).
                String h = prSheetHandle(s);
                if (!h.isEmpty()) taskHandle = h;
                String stKey = !taskHandle.isEmpty() ? taskHandle : rowKeyL;
                if (!stKey.isEmpty()) {
                    if (stKey.equals(lastStartKey)) startTries++; else { lastStartKey = stKey; startTries = 1; }
                    if (startTries > 6) {
                        // « Commencer » ne fait rien (plus de places, tache prise...) : on ferme et on ignore cette tache
                        skipHandles.add(stKey);
                        log("« Commencer » sans effet sur " + stKey + " : tâche ignorée");
                        pushEvent(stKey + " indisponible : ignorée");
                        startTries = 0;
                        lastStartKey = "";
                        prRefreshPending = true;
                        resetTask();
                        closeSheet(s);
                        return 1200;
                    }
                }
            }
            if (!pr && webReady()) {
                // WebView : coordonnees exactes (pas d'arbre en retard) -> on peut retaper « Commencer » s'il est toujours la, sans jamais annuler
                long tnow = SystemClock.uptimeMillis();
                long since = webStartAt > 0 ? tnow - webStartAt : Long.MAX_VALUE;
                if (since < 3500) {
                    setStatus("Attente de la fenêtre « En cours »…");
                    actPending = false;
                    return 700;
                } else if (since < 8000) {
                    webStartTries++;
                    if (webStartTries > 6) {
                        log("« Commencer » sans effet après 6 essais : tâche ignorée (non annulée)");
                        pushEvent("Commencer sans effet : tâche ignorée");
                        prefs.statAdd(Prefs.ST_SKIP);
                        webStartTries = 0;
                        webStartAt = 0;
                        resetTask();
                        closeSheet(s);
                        return 1500;
                    }
                } else webStartTries = 0;
            }
            if (!pr && !webReady()) {
                long tnow = SystemClock.uptimeMillis();
                if (startClickAt > 0 && tnow - startClickAt < 60000) {
                    // v1.7.4 : « Commencer » deja touche : Chrome n'a peut-etre pas encore publie la fenetre « En cours ».
                    // On ne retape JAMAIS ces coordonnees (elles tombent sur « Verifier » / « Annuler la tache ») : reveil + attente.
                    long el = tnow - startClickAt;
                    if (el < 9000 || startRetry >= 2) {
                        if (!gestureBusy && el > 2500) {
                            int[] sw = screen();
                            swipe(sw[0] * 0.5f, sw[1] * 0.64f, sw[0] * 0.5f, sw[1] * 0.56f);
                            log("Attente de la fenêtre « En cours » (réveil de la page)");
                        }
                        actPending = false;
                        setStatus("Attente de la fenêtre « En cours »…");
                        return 1500;
                    }
                    startRetry++;
                    startClickAt = tnow - 9000;
                    log("« Commencer » encore affiché : essai " + startRetry + "/2 (accessibilité seulement)");
                    boolean okc = false;
                    if (it.clk != null && stillThere(it)) {
                        try { okc = it.clk.performAction(AccessibilityNodeInfo.ACTION_CLICK); } catch (Throwable ignored) { }
                    }
                    markAct(5000);
                    return okc ? 1500 : 1200;
                }
            }
            int keep = curKind;
            resetTask();
            curKind = keep;
            if (!pr) { startClickAt = SystemClock.uptimeMillis(); startRetry = 0; webStartAt = startClickAt; }
            setPhase(1);
            setStatus(pr ? "Commencer" + (taskHandle.isEmpty() ? "" : " : @" + taskHandle)
                    : curKind == 2 ? "Début d'une tâche « Liker »…" : "Début d'une tâche « S'abonner »…");
            taskStarted = true;
            startWakes = 0;
            clickWeb(it);
            if (pr && guardBlocked && startTries > 0) startTries--;
            return pr ? 600 : 1100;
        }

        // 2c. PR.SOCIAL (v1.9.1) : on revient d'Instagram / TikTok, la fenetre « En cours » est fermee et la liste montre le bandeau
        //     « Tâche en cours · Continuer » : on touche « Continuer » AVANT toute autre action, puis « Vérifier mon abonnement ».
        if (s.has(PR_BANNER) && !s.has(START) && !s.has(PR_SHEET) && (pr || (!s.has(VERIFY) && !s.has(NEXT)))) {
            Item cont = s.first(CONTINUE);
            if (cont == null) {
                for (Item x : s.items) {                       // repli : bouton lu dans le meme noeud que le bandeau (« ... continuer »)
                    if (!x.t.isEmpty() && !x.edit && x.t.startsWith("continuer")) { cont = x; break; }
                }
            }
            if (cont == null) {
                Item ban = s.first(PR_BANNER);
                if (ban != null && ban.r.top > 0 && now - lastBannerTapAt > 2500L) {
                    lastBannerTapAt = now;
                    int[] scb = screen();
                    log("Bandeau « Tâche en cours » : « Continuer » touché par position");
                    setStatus("Page actualisée : « Continuer » la tâche en cours");
                    tap(scb[0] * 0.83f, ban.r.centerY());
                    markAct(1500);
                    return 1200;
                }
            } else {
                idleTicks = 0;
                noRowTicks = 0;
                setPhase(followDone && igVisited ? 3 : 1);
                setStatus("Retour : « Continuer » la tâche en cours");
                if (!bannerLogged) { bannerLogged = true; log("Bandeau « Tâche en cours » : « Continuer »"); pushEvent("Continuer la tâche en cours"); }
                clickWeb(cont);
                return 1100;
            }
        } else if (!s.has(PR_BANNER)) {
            bannerLogged = false;
        }

        // 3a. Tache que le robot ne sait pas faire deja ouverte (partager en story / sur le profil...) :
        //     on l'annule proprement, en faisant defiler la fenetre jusqu'a « Annuler la tache » si besoin
        if (s.has(UNKSHEET) && s.kind() == 0) {
            Item c = s.first(CANCEL);
            if (c != null) {
                if (intent != 1) log("Tâche inconnue en cours (story/profil) : annulation");
                intent = 1;
                unkScrolls = 0;
                clickWeb(c);
                return 1000;
            }
            unkScrolls++;
            int[] sc = screen();
            setStatus("Tâche inconnue : recherche du bouton Annuler (défilement)…");
            if (unkScrolls <= 10) swipe(sc[0] * 0.62f, sc[1] * 0.86f, sc[0] * 0.62f, sc[1] * 0.42f);
            else if (unkScrolls <= 14) swipe(sc[0] * 0.62f, sc[1] * 0.40f, sc[0] * 0.62f, sc[1] * 0.80f);
            else { unkScrolls = 0; }
            return 900;
        }
        unkScrolls = 0;

        // 3a'. Menu « Plus » ouvert (Déconnexion) : on le ferme en touchant la zone sombre au-dessus (JAMAIS « Déconnexion »)
        if (s.has(LOGOUT)) {
            setStatus("Menu ouvert : fermeture…");
            performGlobalAction(GLOBAL_ACTION_BACK);      // v1.10.27 : Retour (l'ancien appui en haut de page touchait les icônes du site)
            markAct(1500);
            return 1300;
        }

        // 3a''. Page « Mes tâches » (historique) : jamais de tache a ouvrir ici, retour a l'onglet « Tâches » du bas
        if (s.has(HISTORY) && !s.has(START) ) {
            Item tab = findTasksTab(s);
            setStatus("Page historique : retour à l'onglet Tâches…");
            if (tab != null && now - lastTabAt > 3000) { lastTabAt = now; clickWeb(tab); }
            return 1500;
        }

        // 3a-bis. Boutons de relance (« Afficher d'autres tâches » / « Réessayer ») : tâche deja faite ou erreur -> on les touche
        Item retry = s.first(RETRY);
        if (retry != null) {
            setStatus("« " + Rules.clip(retry.raw.isEmpty() ? retry.t : retry.raw, 28) + " »");
            if (pr) {
                String hh = prSheetHandle(s);
                if (!hh.isEmpty() && skipHandles.add(hh)) pushEvent("@" + hh + " déjà envoyée : ignorée");
            }
            clickWeb(retry);
            return 1500;
        }

        // 3b. Une feuille de tache est ouverte mais rien d'actionnable : on attend, on ne touche JAMAIS la liste derriere
        if (s.has(pr ? PR_SHEET : SHEET)) {
            sheetStuck++;
            setStatus("Fenêtre de tâche en cours de chargement…");
            if (sheetStuck == 20) logSample("fenêtre", s);
            if (sheetStuck > 60) {
                // v1.10.14 : jamais d'attente sans fin : decision = « Annuler la tâche » (cherche le bouton en faisant defiler), puis « Oui, l'annuler »
                if (sheetStuck == 61) { log("Fenêtre de tâche sans action possible depuis 25 s : annulation"); pushEvent("Fenêtre bloquée : tâche annulée"); }
                return hardCancel(s, "fenêtre de tâche illisible ou bloquée");
            }
            return 400;
        }
        sheetStuck = 0;

        // 3c'. PR.SOCIAL : page actualisee -> bandeau « Tâche en cours » + « Continuer ». On continue AVANT de toucher la liste,
        //      puis « Verifier mon abonnement ».
        if (s.has(PR_BANNER) && (pr || (!s.has(VERIFY) && !s.has(NEXT) && !s.has(START)))) {
            Item cont = s.first(CONTINUE);
            if (cont != null) {
                idleTicks = 0;
                noRowTicks = 0;
                setPhase(followDone && igVisited ? 3 : 1);
                setStatus("Page actualisée : « Continuer » la tâche en cours");
                clickWeb(cont);
                return 1100;
            }
        }

        // 3c. Page « Mes taches » (historique) : on n'y touche a rien, on revient a l'onglet « Taches » du bas
        if (s.has(HISTORY)) {
            Item tab = findTasksTab(s);
            setStatus("Page historique : retour à l'onglet Tâches…");
            if (tab != null) { clickWeb(tab); return 1500; }
            return 1500;
        }

        // 4-pre. PR.SOCIAL (v1.9.1) : une tache attend sa verification (follow / like fait) mais le bandeau « Tâche en cours » n'est pas encore
        //        affiche : on NE touche AUCUNE ligne (cela effacerait la tache en cours). On laisse 8 s, puis on actualise une fois.
        if (!(followDone && igVisited) || s.has(PR_BANNER)) { awaitBannerSince = 0L; awaitScrolls = 0; }
        if (!pr && followDone && igVisited && !s.has(PR_BANNER) && !s.has(NOTASKS) && !s.has(VERIFY) && !s.has(RESTART) && !s.has(NEXT) && !s.has(START)) {
            // v1.10.2 : retour d'Instagram / TikTok / autre reseau : ni fenetre « Vérifier » ni bandeau visible -> on defile vers le haut puis vers le bas
            // pour retrouver « Tâche en cours · Continuer » (sans toucher aucune ligne de la liste)
            if (awaitBannerSince == 0L) awaitBannerSince = now;
            long since = now - awaitBannerSince;
            if (since < 1500L) { setStatus("Retour : recherche de « Continuer »…"); return 500; }
            if (since > 90000L) {
                log("Bandeau « Continuer » introuvable depuis 90 s : tâche abandonnée côté robot");
                pushEvent("Bandeau introuvable : tâche ignorée");
                awaitBannerSince = 0L;
                awaitScrolls = 0;
                resetTask();
                return 800;
            }
            if (since > 40000L && webReady() && now - lastRefreshAt > 25000L) {
                lastRefreshAt = now;
                log("Bandeau « Continuer » introuvable : rechargement de la page Tâches");
                TurboWebActivity.openTasks();
                markAct(3000);
                return 3000;
            }
            int[] scw = screen();
            int cyc = awaitScrolls++ % 14;
            if (cyc < 7) {
                setStatus("Retour : défilement vers le haut pour trouver « Continuer »…");
                swipe(scw[0] * 0.5f, scw[1] * 0.36f, scw[0] * 0.5f, scw[1] * 0.80f);
            } else {
                setStatus("Retour : défilement vers le bas pour trouver « Continuer »…");
                swipe(scw[0] * 0.5f, scw[1] * 0.78f, scw[0] * 0.5f, scw[1] * 0.34f);
            }
            return 900;
        }
        if (pr && followDone && igVisited && !s.has(PR_BANNER) && !s.has(NOTASKS) && !s.has(VERIFY) && !s.has(RESTART)) {
            if (awaitBannerSince == 0L) awaitBannerSince = now;
            long since = now - awaitBannerSince;
            if (since < 8000L) { setStatus("Retour : attente du bandeau « Tâche en cours »…"); return 600; }
            if (since < 30000L && now - lastRefreshAt > 9000L) {
                lastRefreshAt = now;
                log("Bandeau « Tâche en cours » absent : actualisation");
                prRefresh();
                return 2500;
            }
            if (since < 30000L) return 800;
        }

        // 3z. v1.10.30 : puces de reseau de PR.SOCIAL (Tous / Instagram / TikTok / X) : seulement si UN SEUL reseau est coche dans l'appli
        if (pr && s.has(PR_HEAD)) {
            long chip = prChipStep(s, now);
            if (chip > 0L) return chip;
        }
        // 4. Liste : premiere tache connue (S'abonner / Liker ; PR.SOCIAL : Abonnement sur Instagram) visible
        Item best = null;
        String rowH = "";
        if (pr) {
            best = prBestRow(s);
            rowH = rowHandle;
        } else {
            for (Item x : s.items) {
                if (!Rules.isTurboRow(x.t) || x.r.top <= 0) continue;
                if (Rules.rowKind(x.t) == 3) continue;                            // v1.9.1 : jamais « Commenter » : seulement S'abonner et Liker
                if (!netAllows(Rules.rowNet(x.t)) || !kindAllows(Rules.rowNet(x.t), Rules.rowKind(x.t))) continue;                    // v1.10.16 : type decoche dans le menu du bloc flottant (v1.10.45 : et reseau decoche)
                if (plainBlockUntil > now && Rules.rowKind(x.t) == plainBlockKind && !x.t.contains("instagram") && !x.t.contains("tiktok") && !x.t.contains("facebook")) continue;   // v1.10.43 : ligne sans nom de reseau deja annulee (type decoche)
                if (ttLikeBlockUntil > SystemClock.uptimeMillis() && Rules.rowKind(x.t) == 2 && "tt".equals(Rules.rowNet(x.t))) continue;   // J'aime TikTok avec capture
                if (!rowIsInstagram(s, x)) continue;                              // TikTok, YouTube, Max... : jamais touchés
                if (best == null || x.r.top < best.r.top) best = x;
            }
        }
        if (pr && prRefreshPending && !s.has(PR_SHEET)) {
            prRefreshPending = false;
            log("Actualisation de la page (nouvelles tâches)");
            prRefresh();
            return 2500;
        }
        if (pr && best == null && (s.has(PR_HEAD) || s.has(PR_PAGEINFO)) && !s.has(NOTASKS) && now - lastRefreshAt > 9000 && idleTicks >= 2) {
            lastRefreshAt = now;
            log("Aucune tâche utilisable visible : actualisation");
            prRefresh();
            return 2500;
        }
        if (pr && best == null && !skipHandles.isEmpty() && now - lastSkipClearAt > 8000 && !s.has(NOTASKS)) {
            lastSkipClearAt = now;                 // les taches « indisponibles » sont reessayees : le robot reclique toujours les lignes
            skipHandles.clear();
            best = prBestRow(s);
            rowH = rowHandle;
        }
        if (best == null && s.has(NOTASKS)) {
            // « Aucune tâche pour le moment » : on attend calmement (pas de défilement), petit rafraîchissement de temps en temps
            idleTicks = 0;
            noRowTicks = 0;
            lastProgressAt = now;
            actPending = false;
            if (noTaskSince == 0L) noTaskSince = now;
            if (!noTaskNotified && now - noTaskSince > 600000L) {
                noTaskNotified = true;
                notifyAlert("TurboPR : pas de tâche", "Aucune tâche disponible depuis 10 min sur " + prefs.siteName() + ". Le robot attend.");
            }
            setStatus("Aucune tâche pour le moment : en attente…");
            if (now - noTaskSince > 6000L) {
                long hp = tabHop(s, now);
                if (hp > 0L) return hp;
            }
            if (now - lastBtnRefreshAt > 20000L) {
                // Page vide avec un bouton « Actualiser / Rafraîchir / Recharger » : on le touche (au plus toutes les 20 s)
                for (Item x : s.items) {
                    if (x.edit || x.t.isEmpty() || x.r.top <= 0) continue;
                    if (x.t.equals("actualiser") || x.t.equals("rafraîchir") || x.t.equals("rafraichir") || x.t.equals("recharger")
                            || x.t.equals("refresh") || x.t.equals("actualiser la page")) {
                        lastBtnRefreshAt = now;
                        log("Page vide : bouton « " + Rules.clip(x.t, 20) + " »");
                        clickWeb(x);
                        return 2500;
                    }
                }
            }
            if (now - lastRefreshAt > 120000L) {
                lastRefreshAt = now;
                int[] scr = screen();
                swipe(scr[0] * 0.5f, scr[1] * 0.38f, scr[0] * 0.5f, scr[1] * 0.74f);   // tirer pour actualiser
                return 3000;
            }
            return 5000;
        }
        if (best != null) {
            scanDown = true;
            noTaskSince = 0L;
            noTaskNotified = false;
            idleTicks = 0;
            noRowTicks = 0;
            pgReset();
            int kk = pr ? 1 : Rules.rowKind(best.t);
            resetTask();
            curKind = kk;
            curNet = Rules.rowNet(best.t);
            taskHandle = rowH;
            setPhase(0);
            setStatus(pr && !rowH.isEmpty() ? "Ouverture de la tâche @" + rowH : "Ouverture d'une tâche…");
            String rk = best.t + "@" + best.r.top;
            if (rk.equals(lastRowKey)) rowTries++; else { lastRowKey = rk; rowTries = 1; }
            Item target = best;
            if (pr && rowTries >= 3) {
                // La ligne ne reagit pas : on ACTUALISE la page (tirer vers le bas) au lieu de toucher un montant
                rowTries = 0;
                lastRowKey = "";
                log("La tâche ne s'ouvre pas : actualisation de la page");
                prRefresh();
                return 2500;
            }
            if (!pr && rowTries >= 3) {
                // La ligne ne reagit pas au toucher du titre : on touche le montant (€ / $) de la meme ligne
                for (Item x : s.items) {
                    if (x.t.isEmpty() || !x.t.matches(".*(\\d[,.]\\d+\\s*[€$]|[€$]\\s*\\d[,.]?\\d*).*")) continue;
                    if (x.r.centerX() > screen()[0] * 0.6f && Math.abs(x.r.centerY() - best.r.centerY()) < best.r.height() * 2 + 40) { target = x; break; }
                }
                if (rowTries >= 6) rowTries = 0;
            }
            clickWeb(target);
            return pr ? 450 : 900;
        }

        // 4b. PR.SOCIAL : pas sur la page « Tâches » (Accueil, Mes tâches, Portefeuille...) : onglet « Tâches » de la barre du bas
        // v1.10.33 : la page est la liste des taches meme si « Tous les réseaux » n'est pas lisible (bandeau « Limite horaire », cartes 10 / 200, « ouvertes »...)
        // v1.10.34 : PR.SOCIAL : l'entete (« Instagram 65 tâches · », Type / Tri) peut etre defilee hors de l'ecran : « 1–10 sur 65 » (pied de la liste) prouve que c'est la liste
        boolean wallet = !pr && s.has(WALLET);      // v1.10.46 : page Portefeuille = PAS la liste des taches
        boolean headOk = !wallet && (s.has(pr ? PR_HEAD : T_HEAD) || (pr ? s.has(PR_PAGEINFO) : (s.has(T_LISTX) || s.has(PR_PAGEINFO) || (s.has(T_OPEN) && s.has(T_TODAY)))));
        if (!headOk && !wallet && (tabTries >= 6 || noTabTicks >= 12) && now >= tabGiveUpUntil) {
            // 6 essais d'onglet / de rechargement sans reconnaitre la liste : on ne boucle plus sur l'onglet, on DEFILE la page pour y chercher des taches
            tabGiveUpUntil = now + 90000L;
            tabTries = 0;
            noTabTicks = 0;
            log("Onglet Tâches : 6 essais sans reconnaître la liste : je la parcours quand même (défilement)");
            pushEvent("Liste non reconnue : défilement");
        }
        if (wallet) tabGiveUpUntil = 0L;
        if (!headOk && now >= tabGiveUpUntil) {
            if (webReady() && tabTries < 4) {
                // v1.10.0 : en WebView on revient a la page Tâches par son adresse (plus fiable que l'onglet du bas)
                if (now - lastTabAt > 6000) {
                    lastTabAt = now;
                    tabTries++;
                    setStatus("Retour à la page Tâches…");
                    log("WebView : ouverture de la page Tâches (essai " + tabTries + ")");
                    TurboWebActivity.openTasks();
                    markAct(2500);
                }
                return 1500;
            }
            Item tab = findTasksTab(s);
            if (tab != null) {
                noTabTicks = 0;
                if (now - lastTabAt > 3500) {
                    lastTabAt = now;
                    tabTries++;
                    setStatus("Retour à l'onglet Tâches…");
                    if (tabTries % 3 == 0) {
                        // v1.9.5 : l'appui sur le libelle ne change pas de page : on touche l'ICONE, au-dessus du libelle
                        int[] sci = screen();
                        log("Onglet Tâches : appui sur l'icône (essai " + tabTries + ")");
                        tapForce(tab.r.centerX(), tab.r.centerY() - sci[1] * 0.028f);
                        markAct(1500);
                    } else clickWeb(tab);
                }
                return 1200;
            }
            noTabTicks++;
            setStatus(prefs.siteName() + " : onglet Tâches introuvable…");
            if (noTabTicks == 3) logSample("page", s);
            if (noTabTicks == 2 || (noTabTicks >= 5 && noTabTicks % 3 == 2)) {
                // Contenu de la page non expose par Chrome : un petit defilement le reveille
                int[] sc1 = screen();
                if ((noTabTicks / 3) % 2 == 0) swipe(sc1[0] * 0.5f, sc1[1] * 0.62f, sc1[0] * 0.5f, sc1[1] * 0.48f);
                else swipe(sc1[0] * 0.5f, sc1[1] * 0.48f, sc1[0] * 0.5f, sc1[1] * 0.62f);
                setStatus(prefs.siteName() + " : lecture de la page (défilement)…");
                return 1200;
            }
            if (noTabTicks >= 8 && noTabTicks % 8 == 0) {
                performGlobalAction(GLOBAL_ACTION_BACK);     // v1.10.27 : ferme une fenetre ouverte par erreur (plus d'appui en haut de page)
                markAct(1500);
            }
            return 1500;
        }
        noTabTicks = 0;
        tabTries = 0;

        // 4c. Turbo : la fenetre de la tache est ouverte (Commencer touche) mais Chrome ne l'expose pas encore.
        //     On NE fait JAMAIS defiler la liste derriere : un appui neutre sur du texte de la fenetre reveille l'arbre, puis on relit.
        if (!pr && taskStarted && startWakes < 5) {
            startWakes++;
            setStatus("Fenêtre de la tâche : lecture en cours…");
            log("Fenêtre de tâche non lue : réveil (texte neutre) " + startWakes + "/5");
            wakePage(s);
            actPending = false;
            return 1800;
        }

        // 5. Aucune tache connue visible (la liste contient beaucoup de taches inconnues : YouTube, Bilibili, Snapchat...) : on descend la liste
        //    JUSQU'A SA FIN (ecran qui ne bouge plus), puis page suivante / autre onglet puis retour aux taches / remontee.
        idleTicks++;
        noRowTicks++;
        int[] sc = screen();
        if (pgWrap) {
            // retour a la 1re page en cours : pas de balayage des pages deja parcourues
            if (clickNextPage(s)) { noRowTicks = 0; return 1500; }
        }
        if (pgTop > 0) {
            // v1.10.41 : nouvelle page de la liste : on REMONTE d'abord (le pied de liste, ou la fleche, laisse la vue en bas), puis on la descend en cherchant
            pgTop--;
            setStatus("Nouvelle page : je remonte au début de la liste…");
            swipe(sc[0] * 0.5f, sc[1] * 0.26f, sc[0] * 0.5f, sc[1] * 0.80f);
            if (pgTop == 0) { noRowTicks = 0; scanDown = true; }
            return 800;
        }
        boolean atEnd = noRowTicks > 3 && stableCount >= 3;
        if (scanDown && !atEnd && noRowTicks <= 70) {
            setStatus("Recherche d'une tâche connue (défilement " + noRowTicks + ")…");
            swipe(sc[0] * 0.5f, sc[1] * 0.74f, sc[0] * 0.5f, sc[1] * 0.34f);
            return 900;
        }
        if (scanDown) {
            scanDown = false;
            scanUpLeft = 10;
            log("Liste parcourue (" + noRowTicks + " défilements) : aucune tâche connue");
        }
        if (clickNextPage(s)) { scanDown = true; noRowTicks = 0; return 1800; }
        if (scanUpLeft > 0) {
            // v1.10.33 : on REMONTE la liste (grands defilements) AVANT de passer par Portefeuille : bas, puis haut, puis autre onglet
            scanUpLeft--;
            setStatus("Aucune tâche connue : remontée de la liste (" + (scanUpLeft + 1) + ")…");
            swipe(sc[0] * 0.5f, sc[1] * 0.26f, sc[0] * 0.5f, sc[1] * 0.80f);
            return 700;
        }
        {
            long hp = tabHop(s, now);
            if (hp > 0L) { scanDown = true; return hp; }
        }
        scanDown = true;
        noRowTicks = 1;
        setStatus("Aucune tâche connue visible, en attente…");
        return 4000;
    }

    /**
     * v1.10.8 : plus de tache (page vide ou rien d'utilisable apres defilement) : on ouvre un AUTRE onglet de la barre du bas
     * (Portefeuille, Accueil, Profil...), on y reste quelques secondes, puis la logique habituelle revient a « Tâches » et recherche.
     * Retourne le delai (ms) si l'onglet a ete touche, sinon -1.
     */
    private long tabHop(Screen s, long now) {
        if (true) return -1L;      // v1.10.46 : on ne quitte JAMAIS la page « Tâches » (plus de passage par Portefeuille...) : page suivante, remontee, attente
        if (followDone || taskStarted || needProof || s.has(PR_BANNER) || now - lastHopAt < 15000L) return -1L;
        int[] sc = screen();
        String[] order = {"portefeuille", "accueil", "vues", "profil", "mes tâches", "mes taches"};
        for (int k = 0; k < order.length; k++) {
            int idx = (hopIdx + k) % order.length;
            Item tab = null;
            for (Item x : s.items) {
                if (x.edit || x.t.isEmpty() || x.r.top <= 0 || x.r.centerY() < sc[1] * 0.78f) continue;
                if (x.t.equals(order[idx])) { tab = x; break; }
            }
            if (tab == null) continue;
            hopIdx = idx + 1;
            lastHopAt = now;
            hopUntil = now + 3500L;
            lastProgressAt = now;
            noRowTicks = 0;
            idleTicks = 0;
            tabTries = 0;
            tabGiveUpUntil = 0L;       // v1.10.33 : on est sur un autre onglet : le retour a « Tâches » reprend la main
            log("Aucune tâche : passage par l'onglet « " + Rules.clip(tab.raw, 16) + " » puis retour aux tâches");
            setStatus("Aucune tâche : j'ouvre « " + Rules.clip(tab.raw, 16) + " »…");
            clickWeb(tab);
            markAct(1500);
            return 1500L;
        }
        return -1L;
    }

    private void waitingIgCheck() {
        // De retour sur la page : le lien n'a pas ouvert Instagram -> on laisse openLink reessayer.
        if (waitingIg && SystemClock.uptimeMillis() - linkAt > 2800) {
            waitingIg = false;
            pushEvent("Instagram non ouvert : nouvel essai");
        }
    }

    /** Ferme la fenetre "Commencer" d'une tache inconnue (croix, sinon zone sombre au-dessus). */
    private void closeSheet(Screen s) {
        boolean notStarted = s.first(START) != null && !s.has(CANCEL) && !s.has(PROOF_SEND) && !s.has(PROOF_ATT) && !s.has(VERIFY) && !s.has(RESTART);   // v1.10.17 : « Commencer » visible = pas commencee (le titre « Ajoutez une capture d'écran » ne compte pas)
        if (!notStarted && taskLooksRunning(s)) {
            // v1.10.14 : JAMAIS la croix X (« Quitter ») sur une tache deja prise : elle reste « En cours » et le bandeau « Continuer » la rouvre en boucle.
            log("Fermeture refusée : la tâche est en cours, « Annuler la tâche » à la place");
            searchCancelStep(s);
            return;
        }
        int[] sc = screen();
        Item x = null;
        for (Item i : s.items) {
            if (!i.isClk()) continue;
            if (!i.t.isEmpty() && !(i.t.equals("fermer") || i.t.equals("close") || i.t.equals("quitter") || i.t.equals("×") || i.t.equals("✕") || i.t.equals("x"))) continue;   // croix : sans texte ou « Fermer / Quitter »
            if (i.r.centerX() < sc[0] * 0.85f || i.r.centerY() < sc[1] * 0.25f) continue;   // v1.10.17 : 0,25 (la croix d'une fenetre haute est a ~33 %)
            if (x == null || i.r.centerY() < x.r.centerY()) x = i;
        }
        if (x != null) clickWeb(x); else tap(sc[0] * 0.5f, sc[1] * 0.20f);
    }

    private int openWithTries, openWithAlways;
    private boolean openWithRemembered;

    /** v1.10.17 : « Ouvrir avec » : Facebook (Katana / Lite) apparait deux fois : on touche le premier (en haut, puis a gauche). 0 = pas cette fenetre. */
    private long stepOpenWith(Screen s) {
        boolean title = false;
        for (Item x : s.items) if (Rules.isOpenWithTitle(x.t)) { title = true; break; }
        if (!title) { openWithTries = 0; openWithRemembered = false; openWithAlways = 0; return 0L; }
        Item first = null;
        for (Item x : s.items) {
            if (x.edit || x.t.isEmpty() || !Rules.isOpenWithApp(x.t, curNet)) continue;
            if (first == null || x.r.top < first.r.top - 20 || (Math.abs(x.r.top - first.r.top) <= 20 && x.r.left < first.r.left)) first = x;
        }
        if (first == null) return 0L;
        // « Se souvenir de mon choix » : on le coche UNE seule fois (jamais deux : un 2e appui le decocherait), puis on choisit le 1er Facebook
        if (!openWithRemembered) {
            openWithRemembered = true;
            Item rem = null;
            for (Item x : s.items) if (!x.edit && !x.t.isEmpty() && Rules.isOpenWithRemember(x.t)) { rem = x; break; }
            if (rem != null) {
                boolean checked = false;
                try { checked = (rem.node != null && rem.node.isChecked()) || (rem.clk != null && rem.clk.isChecked()); } catch (Throwable ignored) { }
                if (!checked) {
                    log("Ouvrir avec : « Se souvenir de mon choix » coché");
                    click(rem);
                    markAct(1200);
                    return 700L;
                }
            }
        }
        // Variante Android « pur » : apres le choix d'une appli, boutons « Toujours » / « Une seule fois » : on touche « Toujours » (3 fois au plus)
        if (openWithTries > 0 && openWithAlways < 3) {
            for (Item x : s.items) {
                if (x.edit || x.t.isEmpty() || x.r.top <= 0 || !Rules.isOpenWithAlways(x.t)) continue;
                boolean en = true;
                try { en = x.clk == null || x.clk.isEnabled(); } catch (Throwable ignored) { }
                if (!en) continue;
                openWithAlways++;
                log("Ouvrir avec : « " + Rules.clip(x.raw, 14) + " » (" + openWithAlways + "/3)");
                click(x);
                markAct(1500);
                return 900L;
            }
        }
        openWithTries++;
        if (openWithTries > 8) return 0L;
        log("Ouvrir avec : le premier « " + Rules.clip(first.raw, 16) + " » (réseau « " + curNet + " », " + openWithTries + "/8)");
        setStatus("Ouvrir avec : " + Rules.clip(first.raw, 16) + " (le premier)");
        click(first);
        markAct(2000);
        return 900L;
    }

    private int softRetries, stuckLevel, errorResets, gestureCycles;
    private long lastStuckAt;

    /** Remet a zero l'etat de la tache en cours (sans toucher au site) pour la refaire depuis le debut. */
    private void softReset() {
        clipStage = 0;
        clipFull = "";
        followDone = false;
        igVisited = false;
        taskStarted = false;
        followClicked = false;
        igSubTrap = false; igSubBacks = 0;
        if (shotPhase != 0 || pickHidden || xcHudHold) { pickHidden = false; xcHudHold = false; setOverlayHidden(false); }
        ttColorReset();
        shotTaken = false; shotPhase = 0; picking = false; sendTries = 0; addTries = 0; cmTyped = false; cmSent = false; cmSendTries = 0; shotFails = 0; staleTries = 0; cmPasteTried = false; cmPasteChecked = false; cmSendPhase = 0;
        // v1.10.35 : « Commenter sur X » refait depuis le debut : texte relu, recopie, reponse recherchee a nouveau (avant, l'ancien etat restait)
        commentText = ""; xcCopied = false; xcCopyTries = 0; xcReadTries = 0; xcMineClicked = false; xcViewAt = 0L; xcDupSeen = false; xcReopened = false; xcResetState();
        proofNoShot = 0;
        failedLink = false;
        abortTask = false;
        waitingIg = false;
        linkAt = 0L;
        linkTries = 0;
        linkWait = 0;
        verifyTries = 0;
        intentTries = 0;
        intentBroken = false;
        intentLaunchedAt = 0L;
        followRetries = 0;
        igTicks = 0;
        linkSeenAt = 0L;
        linkUnstable = 0;
        igSince = 0L;
        igFindScrolls = 0; igDoubleTapped = false; heartGuess = false; igFindAt = 0L; igHeartReset();
        intent = 0;
        setPhase(1);
    }

    /**
     * On n'annule JAMAIS une tache connue : on refait le cycle (lien -> Instagram -> verifier).
     * Seule une tache inconnue est annulee ; derniere extremite apres 3 reprises complètes.
     */
    private long cancelTask(Screen s, String why) {
        autoDump("annulation / reprise : " + why);
        if (curKind == 0 || softRetries >= 3) return hardCancel(s, why);
        softRetries++;
        log("Reprise de la tâche (" + softRetries + "/3) : " + why);
        pushEvent("Reprise : " + why);
        softReset();
        setPhase(1);
        return 1500;
    }

    /** La fenetre montre une tache DEJA prise (bouton « Annuler la tâche », capture a joindre, « Vérifier »...) : elle ne se ferme jamais par la croix. */
    /** v1.10.22 : TurboAbonnes : titre de la fenetre de tache ouverte (« S'abonner sur Facebook »…), le plus proche au-dessus de « Récompense ». */
    private Item turboSheetTitle(Screen s) {
        int[] sc = screen();
        Item rew = null;
        for (Item x : s.items) if (x.r.top > 0 && !x.edit && x.t.startsWith("récompense") && (rew == null || x.r.top < rew.r.top)) rew = x;
        if (rew == null) return null;
        Item best = null;
        for (Item x : s.items) {
            if (x.r.top <= 0 || x.edit || x.r.bottom > rew.r.top) continue;
            if (rew.r.top - x.r.bottom > sc[1] * 0.25f) continue;
            if (x.t.length() > 60 || Rules.rowKind(x.t) == 0) continue;
            if (!(x.t.startsWith("s'abonner sur") || x.t.startsWith("liker sur") || x.t.startsWith("aimer sur"))) continue;
            if (best == null || x.r.top > best.r.top) best = x;
        }
        return best;
    }

    private boolean hourPaused;

    /** Limite « N taches par heure » : retourne le delai (ms) si on doit attendre, 0 sinon. Ne bloque jamais une tache deja commencee. */
    private long hourGate(Screen s, long now) {
        long w = prefs.hourWaitMs();
        if (w <= 0L) {
            if (hourPaused) { hourPaused = false; log("Limite par heure : une place s'est libérée, reprise"); pushEvent("Limite horaire : reprise"); }
            return 0L;
        }
        if (followDone || taskStarted || needProof || s.has(PR_BANNER) || taskLooksRunning(s)) return 0L;
        int cap = prefs.maxPerHour();
        if (!hourPaused) {
            hourPaused = true;
            log("Limite par heure atteinte (" + prefs.doneLastHour() + "/" + cap + ") : pause, reprise dans " + Rules.clock(w));
            pushEvent("Limite " + cap + "/h : pause " + Rules.clock(w));
        }
        setStatus("Limite " + cap + " tâches/heure atteinte : reprise dans " + Rules.clock(w));
        lastProgressAt = now;
        return Math.min(w, 2000L);
    }

    private boolean taskLooksRunning(Screen s) {
        return s.has(CANCEL) || s.has(PROOF_ADD) || s.has(PROOF_SEND) || s.has(PROOF_ATT) || s.has(VERIFY) || s.has(RESTART);
    }

    /** « DÉBUT » seul : repli uniquement si la fenetre ne montre AUCUN signe de tache deja prise et qu'un element cliquable porte ce texte. */
    private Item bareStart(Screen s) {
        if (taskLooksRunning(s) || s.has(NEXT) || s.has(CONTINUE) || s.has(PR_BANNER)) return null;
        for (Item x : s.items) {
            if (x.t.isEmpty() || x.edit || !x.isClk() || x.r.top <= 0) continue;
            if (Rules.isBareStart(x.t) && x.r.height() >= 40) return x;
        }
        return null;
    }

    private int cancelSearchSteps, cancelReloads, proofNoShot;
    private boolean cancelLogged;

    /**
     * Cherche « Annuler la tâche » quand le bouton n'est pas visible : defilement vers le bas puis vers le haut, puis rechargement de la page
     * (le bandeau « Continuer » rouvre la tache, on recommence la recherche). Ne ferme JAMAIS la fenetre avec la croix.
     */
    private long searchCancelStep(Screen s) {
        Item c = s.first(CANCEL);
        if (c != null) {
            intent = 1;
            cancelSearchSteps = 0;
            clickWeb(c);
            return guardBlocked ? 500 : 1000;
        }
        // Si une confirmation est la, stepSite la traite avant : ici seulement la recherche
        cancelSearchSteps++;
        int[] sc = screen();
        if (cancelSearchSteps % 40 == 0) {
            cancelReloads++;
            log("« Annuler la tâche » introuvable : actualisation de la page (" + cancelReloads + ")");
            if (webReady()) TurboWebActivity.openTasks(); else prRefresh();
            markAct(3000);
            return 3000;
        }
        setStatus("Annulation : recherche de « Annuler la tâche »…");
        int ph = (cancelSearchSteps / 6) % 2;
        if (ph == 0) swipe(sc[0] * 0.5f, sc[1] * 0.80f, sc[0] * 0.5f, sc[1] * 0.45f);
        else swipe(sc[0] * 0.5f, sc[1] * 0.45f, sc[0] * 0.5f, sc[1] * 0.80f);
        return 900;
    }

    /**
     * Quitte une tache qui ne passe pas : TOUJOURS « Annuler la tâche » puis « Oui, l'annuler » (jamais la croix X / « Quitter », qui la laisse « En cours »
     * et la rouvre par « Continuer »). Si le bouton n'est pas visible, on le cherche en faisant defiler la fenetre.
     */
    private long abandonTask(Screen s, String why) {
        String ph = prSheetHandle(s);
        String hk = !taskHandle.isEmpty() ? taskHandle : (!ph.isEmpty() ? ph : rowKeyL);
        if (!hk.isEmpty()) skipHandles.add(hk);
        return hardCancel(s, why);
    }

    private long hardCancel(Screen s, String why) {
        if (!cancelLogged) {
            cancelLogged = true;
            String ph0 = prSheetHandle(s);
            String hk0 = !taskHandle.isEmpty() ? taskHandle : (!ph0.isEmpty() ? ph0 : rowKeyL);
            if (!hk0.isEmpty()) skipHandles.add(hk0);
            log("Annulation de la tâche : " + why);
            pushEvent("Annulation : " + why);
            prefs.statAdd(Prefs.ST_CANCEL);
        }
        intent = 1;
        return searchCancelStep(s);
    }

    /**
     * Reveille l'arbre d'accessibilite de Chrome SANS coordonnees fixes (elles tombaient sur « Le lien ne marche pas » selon le telephone) :
     * focus d'accessibilite + appui sur un TEXTE non cliquable lu dans l'arbre (au bord gauche de ce texte) ; sinon petit defilement.
     */
    private void wakePage(Screen s) {
        if (webReady()) return;        // WebView : la page est lue par script, rien a reveiller
        int[] sc = screen();
        Item best = null;
        if (s != null) {
            for (Item x : s.items) {
                if (x.edit || x.t.isEmpty() || x.clk != null || x.node == null) continue;       // texte NON cliquable seulement
                if (x.r.width() < 30 || x.r.height() < 20 || x.r.left < 0 || x.r.right > sc[0]) continue;
                int cy = x.r.centerY();
                if (cy < sc[1] * 0.22f || cy > sc[1] * 0.88f) continue;
                if (Rules.isBrokenLink(x.t) || Rules.isCancelTask(x.t) || Rules.isStart(x.t) || Rules.isVerify(x.t) || Rules.isNext(x.t)) continue;
                if (inDanger(x.r.left + 12, cy) || inDanger(x.r.centerX(), cy)) continue;
                if (best == null || Math.abs(cy - sc[1] * 0.6f) < Math.abs(best.r.centerY() - sc[1] * 0.6f)) best = x;
            }
        }
        if (best != null) {
            try { best.node.performAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS); } catch (Throwable ignored) { }
            tapForce(best.r.left + Math.min(Math.max(8f, best.r.width() * 0.15f), 36f), best.r.centerY());
            return;
        }
        // Aucun texte lisible : petit defilement vertical (un defilement ne « clique » jamais un bouton)
        swipe(sc[0] * 0.06f, sc[1] * 0.60f, sc[0] * 0.06f, sc[1] * 0.55f);
    }

    /** Tirer la liste vers le bas (actualisation). Le geste part sous l'entete (jamais sur le montant du haut). */
    private void prRefresh() {
        int[] sc = screen();
        swipe(sc[0] * 0.5f, sc[1] * 0.42f, sc[0] * 0.5f, sc[1] * 0.80f);
    }

    private boolean blockLogged;
    private int plainBlockKind;
    private long plainBlockUntil;

    /**
     * v1.10.43 : le reseau du lien (lu dans son adresse) ou le type de la tache est-il decoche dans le menu / les Reglages ?
     * null = rien a bloquer (adresse illisible : aucune decision, comme avant).
     */
    private String menuBlockReason(Screen s, Item link) {
        String raw = link == null || link.raw == null ? "" : link.raw.toLowerCase(Locale.ROOT);
        String ln = raw.contains("tiktok.com") ? "tt" : raw.contains("instagram.com") ? "ig" : "";
        if (ln.isEmpty()) return null;
        if (!netAllows(ln)) return "réseau décoché";
        int k = 0;
        if (pr) {
            Item t = prSheetTitleStrict(s);
            if (t != null && !Rules.isXCommentTitle(t.t)) k = Rules.prRowKind(t.t);
        } else {
            Item t = turboSheetTitle(s);
            if (t != null) k = Rules.rowKind(t.t);
            if (k == 0) k = curKind;
        }
        if ((k == 1 || k == 2) && !kindAllows(ln, k)) return "type décoché";
        return null;
    }

    private long openLink(Screen s) {
        Item link = s.first(LINK);
        long now = SystemClock.uptimeMillis();
        setPhase(2);
        if (pr) {
            String h = prSheetHandle(s);
            if (!h.isEmpty()) taskHandle = h;
            curNet = prSheetNet(s);
        }
        if (link == null) {
            linkWait++;
            // PR.SOCIAL : le @compte est connu meme si le lien n'est pas encore affiche -> ouverture directe
            if (pr && linkWait >= 3 && !taskHandle.isEmpty() && intentTries < 2 && !intentBroken) {
                intentTries++;
                if (openLinkByIntent(null, taskHandle)) {
                    intentLaunchedAt = now;
                    markAct(5000);
                    setStatus("Ouverture d'Instagram : @" + taskHandle);
                    waitingIg = true;
                    linkAt = now;
                    return 800;
                }
            }
            if (needProof && (linkWait == 2 || linkWait == 4)) {
                // fenetre « preuve » plus haute : le lien est peut-etre hors de l'ecran -> petit defilement de la fenetre
                int[] scl = screen();
                if (linkWait == 2) swipe(scl[0] * 0.5f, scl[1] * 0.60f, scl[0] * 0.5f, scl[1] * 0.82f);
                else swipe(scl[0] * 0.5f, scl[1] * 0.80f, scl[0] * 0.5f, scl[1] * 0.58f);
                return 1000;
            }
            if (linkWait == 3) logSample("Lien introuvable", s);
            if (linkWait > 6) return cancelTask(s, "lien introuvable");
            return 1000;
        }
        curLinkKey = pr && !taskHandle.isEmpty() ? "@" + taskHandle : link.t;
        {
            // v1.10.43 : dernier garde-fou : le lien lu (tiktok.com / instagram.com) est d'un reseau ou d'un type DECOCHE dans le menu : tache annulee, jamais faite
            String why0 = menuBlockReason(s, link);
            if (why0 != null) {
                if (!pr && !blockLogged) {
                    Item bt = turboSheetTitle(s);
                    if (bt == null || (!bt.t.contains("instagram") && !bt.t.contains("tiktok") && !bt.t.contains("facebook"))) {
                        plainBlockKind = curKind;                       // ligne « S'abonner » / « Liker » sans nom de reseau : on ne la reprend pas pendant 2 min
                        plainBlockUntil = now + 120000L;
                    }
                }
                if (!blockLogged) {
                    blockLogged = true;
                    log("Menu : " + why0 + " → tâche annulée (lien " + Rules.clip(link.t, 30) + ")");
                    pushEvent("Menu : tâche décochée annulée");
                }
                return abandonTask(s, why0);
            }
        }
        if (badLinks.contains(link.t)) return cancelTask(s, "lien déjà reconnu inutilisable");
        if (linkSeenAt == 0L) { linkSeenAt = now; return 800; }   // laisse la fenetre se stabiliser
        if (now - linkSeenAt < 800) return 400;
        // v1.9.5 : lien AFFICHE tronque (« instagram.com/p/Dg5jnJ… », « vt.tiktok.com/ZSGB... ») : on touche « Copier » puis on lit le lien COMPLET
        {
            String rawL = link.raw == null ? "" : link.raw;
            boolean trunc = rawL.contains("\u2026") || rawL.trim().endsWith("...");
            if (trunc && clipFull.isEmpty() && clipStage < 2) {
                if (clipStage == 0) {
                    clipStage = 1;
                    Item cp = s.first(COPY);
                    if (cp == null && pr) {
                        int[] scc = screen();
                        for (Item x : s.items) {          // PR.SOCIAL : icone « copier » sans texte, a droite de la ligne du lien
                            if (!x.t.isEmpty() || !x.isClk()) continue;
                            if (x.r.centerX() < scc[0] * 0.85f || Math.abs(x.r.centerY() - link.r.centerY()) > link.r.height()) continue;
                            cp = x; break;
                        }
                    }
                    if (cp != null) {
                        log("Lien tronqué : « Copier » pour lire le lien complet");
                        clickWeb(cp);
                        markAct(1200);
                        return 900;
                    }
                    clipStage = 2;
                } else {
                    clipStage = 2;
                    String cl = readClipLink();
                    if (!cl.isEmpty()) { clipFull = cl; log("Lien complet lu : " + Rules.clip(cl, 50)); }
                    else log("Lien complet illisible (presse-papiers refusé par Android) : on touche le lien");
                }
            }
        }
        Item linkFull = link;
        if (!clipFull.isEmpty()) {
            linkFull = new Item();
            linkFull.raw = clipFull;
            linkFull.t = Rules.norm(clipFull);
            linkFull.r.set(link.r);
        }
        // Methode 1 (la plus fiable) : ouvrir le lien directement dans l'appli Instagram, sans taper l'icone.
        // Deux essais au maximum ; ensuite on retombe sur les taps (icone, lien...).
        if (intentLaunchedAt != 0L && now - intentLaunchedAt > 3500) {
            intentLaunchedAt = 0L;
            intentBroken = true;
            log("L'ouverture directe n'a pas lancé Instagram (Xiaomi : activer « Afficher des fenêtres pop-up en arrière-plan » pour TurboPR). On passe aux taps.");
            pushEvent("Instagram non ouvert (direct) : on touche le lien");
        }
        if (intentTries < 2 && !intentBroken) {
            intentTries++;
            if (openLinkByIntent(linkFull, pr ? taskHandle : "")) {
                intentLaunchedAt = now;
                markAct(5000);
                setStatus("Ouverture d'Instagram…");
                waitingIg = true;
                linkAt = now;
                return 800;
            }
        }
        linkTries++;
        if (linkTries > 18) return cancelTask(s, "impossible d'ouvrir le lien");
        int[] sc = screen();
        float w = sc[0];
        // Fin reelle du texte du lien. Le noeud englobe parfois l'icone ou tout le cadre : on calcule la largeur
        // a partir des lettres (police du site, mesuree sur les captures : ~36 px a 1080 px de large), puis on plafonne
        // pour rester avant « Copier » (cas du lien tronque « Dge527auWq… »).
        Item copier = s.first(COPY);
        float right = link.r.right;
        if (!pr) {
            float em = w * 0.0334f;
            float modelW = textWidthEm(link.raw == null || link.raw.isEmpty() ? link.t : link.raw) * em;
            if (Math.abs(link.r.width() - modelW) > modelW * 0.12f) right = Math.min(link.r.right, link.r.left + modelW);   // jamais au-dela du noeud lu (polices differentes selon le telephone)
        }
        if (copier != null) right = Math.min(right, copier.r.left - w * 0.13f);
        if (pr) right = Math.min(right, w * 0.78f);   // PR.SOCIAL : l'icone « copier » (a droite) n'a pas de texte, on reste a gauche
        float cy = link.r.centerY();
        {
            // Le noeud du lien englobe parfois tout le cadre (« Ouvre la publication... » + ligne du lien) : le centre tomberait
            // sur le texte d'instruction. On cale la hauteur sur la ligne « lien + Copier » ou sur le bas du noeud.
            float lineH = Math.max(w * 0.05f, 40f);
            if (copier != null && Math.abs(copier.r.centerY() - link.r.centerY()) <= link.r.height()) {
                cy = copier.r.centerY();
            } else if (link.r.height() > lineH * 1.7f) {
                cy = link.r.bottom - lineH * 0.8f;
            }
        }
        Item icon = null;
        for (Item x : s.items) {
            if (!x.t.isEmpty() || !x.isClk()) continue;
            if (x.r.left < link.r.left || Math.abs(x.r.centerY() - cy) > link.r.height()) continue;
            if (pr && x.r.centerX() > w * 0.85f) continue;     // PR.SOCIAL : tout a droite = « copier »
            if (icon == null || x.r.left < icon.r.left) icon = x;
        }
        // Cadre entier "instagram.com/xxx ↗ ... Copier" : on clique d'abord le cadre du lien lui-meme
        // (jamais le bouton Copier), puis l'icone, puis des points voisins.
        float frameX = link.r.centerX(), frameY = cy;
        if (link.clk != null) {
            Rect cb = new Rect();
            try { link.clk.getBoundsInScreen(cb); } catch (Throwable ignored) { }
            boolean okFrame = cb.width() > 0 && cb.height() > 0 && cb.contains(link.r.centerX(), link.r.centerY())
                    && cb.height() <= link.r.height() * 1.8f && cb.width() <= w * 0.95f
                    && Math.abs(cb.centerY() - cy) <= link.r.height() * 0.5f
                    && !inDanger(cb.centerX(), cb.centerY())
                    && (copier == null || !cb.contains(copier.r.centerX(), copier.r.centerY()));
            if (okFrame) { frameX = cb.centerX(); frameY = cb.centerY(); }
        }
        if (copier != null && frameX > copier.r.left - w * 0.02f) frameX = link.r.left + (right - link.r.left) * 0.5f;
        // Dernier controle : la page n'a-t-elle pas bouge depuis la lecture (barre Chrome, zoom, chargement) ?
        if (!stillAt(link)) {
            linkTries--;
            if (++linkUnstable > 10) { linkUnstable = 0; return cancelTask(s, "page instable (le lien bouge sans cesse)"); }
            log("Page en mouvement, nouvelle lecture avant de toucher le lien");
            return 450;
        }
        linkUnstable = 0;
        tapRefused = false;
        // Icone ↗ = environ 0,034 x largeur apres la fin du texte (37 px sur 1080). On balaie autour de ce point :
        // chaque essai est suivi d'une attente + verification (Instagram est-il ouvert ?) avant le suivant.
        final float[] sweep = {0.034f, 0.026f, 0.043f, 0.018f, 0.052f, 0.060f};
        int k = (linkTries - 1) % 6;
        if (pr) {
            // PR.SOCIAL : icone ↗ si elle existe, puis le texte du lien, puis des points a droite du texte (jamais « copier »)
            final float[] prx = {0f, 0.5f, 0.2f, 0.06f, 0.12f, 0.20f};
            if (k == 0 && icon != null) click(icon);
            else if (k <= 2) tapLong(link.r.left + link.r.width() * (k == 0 ? 0.5f : prx[k]), cy);
            else tapLong(Math.min(right + w * prx[k], w * 0.82f), cy);
        } else {
            // TurboAbonnes : on essaie dans l'ordre le noeud du lien (ACTION_CLICK), le centre du texte, l'icone, puis des points voisins.
            float tl = link.r.left, tw = Math.max(link.r.width(), 1f);
            switch (k) {
                case 0:
                    if (icon != null) click(icon);
                    else if (!clickNode(link)) tapLong(tl + Math.min(tw, right - tl) * 0.5f, cy);
                    break;
                case 1: if (!clickNode(link)) tapLong(tl + Math.min(tw, right - tl) * 0.5f, cy); break;      // action d'accessibilite : aucune coordonnee
                case 2: tapLong(tl + Math.min(tw, right - tl) * 0.5f, cy); break;
                case 3: tapLong(right + w * 0.034f, cy); break;
                case 4: tapLong(tl + Math.min(tw, right - tl) * 0.3f, cy); break;
                default: tapLong(right + w * 0.026f, cy); break;
            }
        }
        if (tapRefused) { tapRefused = false; return 300; }   // point dangereux : on passe a la methode suivante
        markAct(4500);
        log("Lien : essai " + linkTries + " sur « " + Rules.clip(link.t, 34) + " »");
        setStatus("Je touche le lien Instagram (essai " + linkTries + ")");
        waitingIg = true;
        linkAt = now;
        return 500;
    }

    /** Lit le presse-papiers (apres « Copier ») : renvoie le lien complet s'il contient instagram.com / tiktok.com, sinon vide. */
    private String readClipLink() {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm == null || !cm.hasPrimaryClip()) return "";
            ClipData cd = cm.getPrimaryClip();
            if (cd == null || cd.getItemCount() == 0) return "";
            CharSequence t = cd.getItemAt(0).coerceToText(this);
            if (t == null) return "";
            String v = t.toString().trim();
            for (String tok : v.split("\\s+")) {
                String lo = tok.toLowerCase(Locale.ROOT);
                if ((lo.contains("instagram.com/") || lo.contains("tiktok.com/") || lo.matches(Rules.X_LINK) || lo.matches(Rules.FB_LINK)) && !tok.contains("\u2026") && !tok.endsWith("...")) return tok;
            }
        } catch (Throwable ignored) { }
        return "";
    }

    /** Largeur approchee d'un texte en « em » (police geometrique type Poppins, calee sur les captures du site). */
    private static float textWidthEm(String t) {
        float sum = 0f;
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            float v;
            switch (c) {
                case 'i': case 'l': case 'j': v = 0.25f; break;
                case 'I': v = 0.30f; break;
                case 'f': case 't': v = 0.36f; break;
                case 'r': v = 0.38f; break;
                case '.': case ',': case ':': v = 0.27f; break;
                case '/': case '-': v = 0.39f; break;
                case 's': case 'z': case 'x': case 'k': v = 0.52f; break;
                case 'm': v = 0.95f; break;
                case 'w': v = 0.85f; break;
                case 'M': case 'W': v = 0.95f; break;
                case 'a': case 'e': case 'u': case 'n': case 'h': case 'o': case 'b': case 'd': case 'g': case 'p': case 'q': v = 0.64f; break;
                case 'c': case 'v': case 'y': v = 0.57f; break;
                case '_': v = 0.50f; break;
                case '\u2026': v = 0.90f; break;
                default:
                    if (c >= '0' && c <= '9') v = 0.64f;
                    else if (c >= 'A' && c <= 'Z') v = 0.74f;
                    else v = 0.60f;
            }
            sum += v;
        }
        return sum;
    }

    private int intentTries;
    private long intentLaunchedAt;
    private boolean intentBroken;

    /**
     * Ouvre le lien instagram.com/... directement dans l'appli Instagram (aucun tap). Retourne false si impossible.
     * Si le lien est tronque (« www.instagram.com/el... » sur PR.SOCIAL), on utilise le @compte lu dans la fenetre.
     */
    private boolean openTikTokByIntent(Item link, String handle) {
        try {
            String url = "";
            String raw = link == null || link.raw == null ? "" : link.raw.trim();
            String rawLo = raw.toLowerCase(Locale.ROOT);
            int kShort = Math.max(rawLo.indexOf("vt.tiktok.com/"), rawLo.indexOf("vm.tiktok.com/"));
            if (kShort >= 0 && !raw.contains("\u2026") && !raw.endsWith("...")) {
                String sh = raw.substring(kShort).trim();
                if (sh.matches("[A-Za-z0-9_.\\-/?=&%@:]+")) url = "https://" + sh;
            }
            int k = url.isEmpty() ? rawLo.indexOf("tiktok.com/") : -1;
            if (k >= 0) {
                String r = raw.substring(k + "tiktok.com/".length()).trim();
                if (!r.isEmpty() && !r.contains("\u2026") && !r.endsWith("...") && !r.equals("@") && r.matches("[A-Za-z0-9_.\\-/?=&%@]+")) {
                    url = "https://www.tiktok.com/" + r;
                } else {
                    log("Lien TikTok tronqué : " + Rules.clip(raw, 40));
                }
            }
            if (url.isEmpty() && handle != null && !handle.isEmpty() && curKind != 2 && handle.matches("[A-Za-z0-9_.]+")) {
                url = "https://www.tiktok.com/@" + handle;
                log("Compte lu dans la fenêtre : @" + handle);
            }
            if (url.isEmpty()) return false;
            String[] pk = {"com.zhiliaoapp.musically", "com.ss.android.ugc.trill", "com.zhiliaoapp.musically.go"};
            String use = "";
            for (String p : pk) {
                try { getPackageManager().getPackageInfo(p, 0); use = p; break; } catch (Throwable ignored) { }
            }
            if (use.isEmpty()) return false;
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            i.setPackage(use);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
            log("Lien ouvert directement dans TikTok (essai " + intentTries + ") : " + Rules.clip(url, 50));
            pushEvent("TikTok ouvert");
            return true;
        } catch (Throwable t) {
            log("Ouverture TikTok impossible : " + t.getClass().getSimpleName());
            return false;
        }
    }

    /** Le lien de la tache est-il un lien TikTok ? (reseau unique choisi, sinon on lit l'adresse du lien). */
    private boolean linkIsTikTok(Item link) {
        String n = prefs.net();
        if ("tt".equals(n)) return true;
        if ("ig".equals(n)) return false;
        String raw = link == null || link.raw == null ? "" : link.raw.toLowerCase(Locale.ROOT);
        return raw.contains("tiktok.com") && !raw.contains("instagram.com");
    }

    /** Reseau du lien (« ig », « tt », « x », « fb ») : par l'adresse affichee, sinon par la tache en cours. */
    private String linkNetOf(Item link) {
        String raw = link == null || link.raw == null ? "" : link.raw.toLowerCase(Locale.ROOT);
        if (raw.contains("instagram.com")) return "ig";
        if (raw.contains("tiktok.com")) return "tt";
        if (raw.matches(Rules.X_LINK)) return "x";
        if (raw.matches(Rules.FB_LINK)) return "fb";
        if (!curNet.isEmpty()) return curNet;
        return "tt".equals(prefs.net()) ? "tt" : "ig";
    }

    private String installedPkg(String[] pk) {
        for (String p : pk) {
            try { getPackageManager().getPackageInfo(p, 0); return p; } catch (Throwable ignored) { }
        }
        return "";
    }

    /** Ouvre https://x.com/... directement dans l'appli X (abonnement : @compte lu dans la fenetre si le lien est tronque). */
    private boolean openXByIntent(Item link, String handle) {
        try {
            String raw = link == null || link.raw == null ? "" : link.raw.trim();
            String lo = raw.toLowerCase(Locale.ROOT);
            int k = Math.max(lo.indexOf("x.com/"), lo.indexOf("twitter.com/"));
            String url = "";
            if (k >= 0) {
                String r = raw.substring(raw.indexOf('/', k) + 1).trim();
                if (!r.isEmpty() && !r.contains("\u2026") && !r.endsWith("...") && r.matches("[A-Za-z0-9_.\\-/?=&%@]+")) url = "https://x.com/" + r;
                else log("Lien X tronqué : " + Rules.clip(raw, 40));
            }
            if (url.isEmpty() && handle != null && !handle.isEmpty() && curKind == 1 && handle.matches("[A-Za-z0-9_]+")) {
                url = "https://x.com/" + handle;
                log("Compte lu dans la fenêtre : @" + handle);
            }
            if (url.isEmpty()) return false;
            String use = installedPkg(new String[]{"com.twitter.android", "com.twitter.android.lite"});
            if (use.isEmpty()) return false;
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            i.setPackage(use);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
            xPostUrl = url;
            log("Lien ouvert directement dans X (essai " + intentTries + ") : " + Rules.clip(url, 50));
            pushEvent("X ouvert");
            return true;
        } catch (Throwable t) {
            log("Ouverture X impossible : " + t.getClass().getSimpleName());
            return false;
        }
    }

    /** Ouvre le profil Facebook directement dans l'appli Facebook (seulement si le lien affiche est complet). */
    private boolean openFbByIntent(Item link, String handle) {
        try {
            String raw = link == null || link.raw == null ? "" : link.raw.trim();
            String lo = raw.toLowerCase(Locale.ROOT);
            int k = Math.max(lo.indexOf("facebook.com/"), lo.indexOf("fb.com/"));
            String url = "";
            if (k >= 0) {
                String r = raw.substring(raw.indexOf('/', k) + 1).trim();
                if (!r.isEmpty() && !r.contains("\u2026") && !r.endsWith("...") && r.matches("[A-Za-z0-9_.\\-/?=&%@]+")) url = "https://www.facebook.com/" + r;
                else log("Lien Facebook tronqué : " + Rules.clip(raw, 40));
            }
            if (url.isEmpty()) return false;
            String use = installedPkg(new String[]{"com.facebook.katana", "com.facebook.lite"});
            if (use.isEmpty()) return false;
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            i.setPackage(use);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
            log("Lien ouvert directement dans Facebook (essai " + intentTries + ") : " + Rules.clip(url, 50));
            pushEvent("Facebook ouvert");
            return true;
        } catch (Throwable t) {
            log("Ouverture Facebook impossible : " + t.getClass().getSimpleName());
            return false;
        }
    }

    private boolean openLinkByIntent(Item link, String handle) {
        try {
            String ln = linkNetOf(link);
            if ("tt".equals(ln)) return openTikTokByIntent(link, handle);
            if ("x".equals(ln)) return openXByIntent(link, handle);
            if ("fb".equals(ln)) return openFbByIntent(link, handle);
            String rest = "";
            String raw = link == null || link.raw == null ? "" : link.raw.trim();
            int k = raw.toLowerCase(Locale.ROOT).indexOf("instagram.com/");
            if (k >= 0) {
                String r = raw.substring(k + "instagram.com/".length()).trim();
                if (!r.isEmpty() && !r.contains("\u2026") && !r.endsWith("...") && r.matches("[A-Za-z0-9_.\\-/?=&%]+")) {
                    rest = r;
                } else {
                    log("Lien tronqué ou illisible : " + Rules.clip(raw, 40));
                }
            }
            if (rest.isEmpty() && handle != null && !handle.isEmpty() && handle.matches("[A-Za-z0-9_.]+")) {
                rest = handle;
                log("Compte lu dans la fenêtre : @" + handle);
            }
            if (rest.isEmpty()) return false;
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.instagram.com/" + rest));
            String igP = Rules.IG_PKG;
            try { getPackageManager().getPackageInfo(Rules.IG_PKG, 0); }
            catch (Throwable nf) {
                try { getPackageManager().getPackageInfo(Rules.IG_LITE, 0); igP = Rules.IG_LITE; } catch (Throwable ignored) { }
            }
            i.setPackage(igP);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
            log("Lien ouvert directement dans Instagram (essai " + intentTries + ") : " + Rules.clip(rest, 40));
            pushEvent("Instagram ouvert : " + Rules.clip(rest, 28));
            return true;
        } catch (Throwable t) {
            log("Ouverture directe impossible : " + t.getClass().getSimpleName());
            return false;
        }
    }

    /** Relit l'ecran : le lien est-il toujours exactement au meme endroit (a quelques pixels pres) ? */
    private boolean stillAt(Item link) {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return false;
        Screen f = null;
        try {
            f = scan(root);
            computeDanger(f);
            Item l2 = f.first(LINK);
            if (l2 == null) return false;
            int tol = Math.max(8, link.r.height() / 5);
            return Math.abs(l2.r.centerX() - link.r.centerX()) <= tol && Math.abs(l2.r.centerY() - link.r.centerY()) <= tol
                    && l2.t.equals(link.t);
        } finally {
            if (f != null) f.release();
            safeRecycle(root);
        }
    }

    // ---------- PR.SOCIAL : lecture de la liste et de la fenetre ----------

    private String rowHandle = "";

    /** Memorise notre propre compte (« 143 tâches · @lyear60 ») : on ne l'ouvre jamais. */
    private void trackOwnHandle(Screen s) {
        for (Item i : s.items) {
            if (i.t.isEmpty()) continue;
            String h = Rules.prOwnHandle(i.t);
            if (!h.isEmpty()) { ownHandle = h; return; }
        }
    }

    /**
     * Premiere vraie tache « Abonnement sur Instagram » de la liste : sous l'entete, au-dessus de la barre du bas,
     * avec « places : N » dans la meme ligne (les lignes de l'historique n'en ont pas), jamais notre compte ni une tache ignoree.
     */
    private Item prBestRow(Screen s) {
        int[] sc = screen();
        float k = sc[0] / 1080f;
        Item best = null;
        String bestH = "", bestL = "";
        for (Item x : s.items) {
            if (!Rules.isPrRowTitle(x.t)) continue;
            if (!netAllows(Rules.rowNet(x.t))) continue;                                           // reseaux choisis dans l'appli
            if (!kindAllows(Rules.rowNet(x.t), Rules.isXCommentTitle(x.t) ? 3 : Rules.prRowKind(x.t))) continue;                                       // v1.10.16 : type decoche dans le menu du bloc flottant
            if (ttLikeBlockUntil > SystemClock.uptimeMillis() && x.t.contains("tiktok") && (x.t.startsWith("j'aime") || x.t.startsWith("like"))) continue;   // J'aime TikTok : capture demandee
            if (Rules.isXCommentTitle(x.t) && !prefs.xComment()) continue;                           // « Commenter sur X » decoche
            if (ttLikesHidden && x.t.contains("j'aime") && x.t.contains("tiktok")) continue;   // J'aime masqués : verification impossible
            if (x.r.top <= sc[1] * 0.10f || x.r.centerY() > sc[1] * 0.86f) continue;
            boolean places = Rules.isPrPlaces(x.t);
            String h = "";
            int at = x.t.indexOf('@');
            if (at >= 0) h = Rules.prHandleOf(x.t.substring(at));
            for (Item y : s.items) {
                if (y == x || y.t.isEmpty()) continue;
                int dy = y.r.centerY() - x.r.centerY();
                if (dy < -20 * k || dy > 110 * k) continue;      // la ligne suivante est a ~170 px
                if (Rules.isPrPlaces(y.t)) places = true;
                if (h.isEmpty()) h = Rules.prHandleOf(y.t);
            }
            if (!places) continue;
            String lk = "";
            if (h.isEmpty()) {
                // « J'aime sur Instagram » : pas de @compte, on identifie la ligne par son nombre de places
                for (Item y : s.items) {
                    if (y == x || !Rules.isPrPlaces(y.t)) continue;
                    if (Math.abs(y.r.centerY() - x.r.centerY()) > 110 * k) continue;
                    lk = "#" + y.t.replaceAll("[^0-9]", "");
                    break;
                }
                if (skipHandles.contains(lk)) continue;
            }
            if (!h.isEmpty() && (h.equals(ownHandle) || skipHandles.contains(h))) continue;
            if (best == null || x.r.top < best.r.top) { best = x; bestH = h; bestL = lk; }
        }
        rowHandle = bestH;
        rowKeyL = bestL;
        if (best != null) curNet = Rules.rowNet(best.t);
        return best;
    }

    /** v1.10.16 : le type de tache (1 abonnement, 2 J'aime) est-il coche dans le menu du bloc flottant ? */
    private boolean kindAllows(String net, int k) {
        if (k == 1 || k == 2 || k == 3) return prefs.kindOn(net, k);
        return true;
    }

    /** v1.10.43 : reseau de l'appli au premier plan (« tt », « x », « fb », « ig ») si lui ou le type de la tache en cours est DECOCHE dans le menu ; sinon null. */
    private String appNetBlocked(String pkg) {
        if (!(Rules.isTt(pkg) || Rules.isX(pkg) || Rules.isFb(pkg) || Rules.isIg(pkg))) return null;
        String net = Rules.isTt(pkg) ? "tt" : Rules.isX(pkg) ? "x" : Rules.isFb(pkg) ? "fb" : "ig";
        return (!netAllows(net) || (curKind != 0 && !kindAllows(net, curKind))) ? net : null;
    }

    private void setNetPref(String net, boolean v) {
        if ("tt".equals(net)) prefs.setNetTt(v); else if ("x".equals(net)) prefs.setNetX(v); else if ("fb".equals(net)) prefs.setNetFb(v); else prefs.setNetIg(v);
    }

    /** Le reseau d'une ligne (« ig », « tt », « x », « fb ») est-il coche dans l'appli ? */
    private boolean netAllows(String rn) {
        if ("tt".equals(rn)) return prefs.netTt();
        if ("x".equals(rn)) return prefs.isPr() && prefs.netX();
        if ("fb".equals(rn)) return !prefs.isPr() && prefs.netFb();
        return prefs.netIg();
    }

    /** v1.10.9 : « Récompense » de la fenetre ouverte, et les textes qui la surmontent de pres (le titre de la fenetre, jamais une ligne de la liste derriere). */
    private List<Item> prSheetHeadTexts(Screen s, Item recomp) {
        int[] sc = screen();
        float k = sc[0] / 1080f;
        List<Item> out = new ArrayList<>();
        for (Item i : s.items) {
            if (i.t.isEmpty() || i.edit || i == recomp) continue;
            int dy = recomp.r.centerY() - i.r.centerY();
            if (dy < 80 * k || dy > 260 * k) continue;
            String t = i.t;
            if (t.length() < 6 || t.startsWith("@") || t.startsWith("en ") || t.equals("récompense") || t.equals("compte") || t.startsWith("places") || t.startsWith("début")) continue;
            out.add(i);
        }
        return out;
    }

    /** Fenetre PR.SOCIAL ouverte dont le titre n'est PAS une tache connue (commentaire Instagram, YouTube, partage...). */
    private boolean prSheetUnknown(Screen s) {
        int n = 0;
        for (Item i : s.items) if (!i.t.isEmpty() && !i.edit) n++;
        String[] t = new String[n];
        int[] cy = new int[n];
        int j = 0;
        for (Item i : s.items) {
            if (i.t.isEmpty() || i.edit) continue;
            t[j] = i.t;
            cy[j] = i.r.centerY();
            j++;
        }
        return Rules.prSheetState(t, cy, screen()[0] / 1080f) == 2;
    }

    /** Tache connue mais d'un reseau decoche dans l'appli (ou « Commenter sur X » decoche) : jamais gardee. */
    private boolean prForeignTitle(String t) {
        if (!netAllows(Rules.rowNet(t))) return true;
        if (!kindAllows(Rules.rowNet(t), Rules.isXCommentTitle(t) ? 3 : Rules.prRowKind(t))) return true;   // v1.10.20 : type decoche dans le menu : jamais fait
        return Rules.isXCommentTitle(t) && !prefs.xComment();
    }

    /** « J'aime sur TikTok » (PR.SOCIAL) / « Liker sur TikTok » (TurboAbonnes) : la tache en cours est un J'aime TikTok. */
    private boolean sheetIsTtLike(Screen s) {
        if (pr) {
            Item t = prSheetTitle(s);
            return t != null && t.t.contains("tiktok") && (t.t.startsWith("j'aime") || t.t.startsWith("like"));
        }
        return "tt".equals(curNet) && curKind == 2;
    }

    /** Bouton « Ajouter une capture d'écran » (le vrai bouton du bas, pas le titre « Ajoutez une capture ») : verbe a l'infinitif, cliquable, le plus bas. */
    private Item bestProofAdd(Screen s) {
        Item best = null;
        int bs = -1;
        for (Item x : s.items) {
            if (x.t.isEmpty() || x.edit || !Rules.isProofAdd(x.t)) continue;
            int sc = (x.t.contains("ajouter une capture") ? 20 : 10) + (x.isClk() ? 5 : 0);
            if (best == null || sc > bs || (sc == bs && x.r.top > best.r.top)) { best = x; bs = sc; }
        }
        return best;
    }

    /** Titre de la fenetre PR.SOCIAL ouverte (le plus bas, au-dessus de « Récompense »), ou null. */
    private Item prSheetTitle(Screen s) {
        Item recomp = null;
        for (Item i : s.items) if (i.t.equals("récompense")) { recomp = i; break; }
        if (recomp != null) {
            Item known = null;
            for (Item h : prSheetHeadTexts(s, recomp)) if (Rules.isPrRowTitle(h.t) && (known == null || h.r.top < known.r.top)) known = h;
            if (known != null) return known;
            if (prSheetUnknown(s)) return null;      // titre inconnu : jamais le titre d'une ligne de la liste derriere la fenetre
        }
        Item title = null;
        for (Item i : s.items) {
            if (!Rules.isPrRowTitle(i.t)) continue;
            if (recomp != null && i.r.top >= recomp.r.top) continue;
            if (title == null || i.r.top > title.r.top) title = i;
        }
        return recomp == null ? null : title;      // sans « Récompense » a l'ecran, le titre pourrait etre celui d'une ligne de la liste
    }

    /** v1.10.43 : titre de la fenetre PR.SOCIAL, lecture STRICTE : seulement un titre connu juste au-dessus de « Récompense » (jamais une ligne de la liste derriere). */
    private Item prSheetTitleStrict(Screen s) {
        Item recomp = null;
        for (Item i : s.items) if (i.t.equals("récompense")) { recomp = i; break; }
        if (recomp == null) return null;
        Item known = null;
        for (Item h : prSheetHeadTexts(s, recomp)) if (Rules.isPrRowTitle(h.t) && (known == null || h.r.top < known.r.top)) known = h;
        return known;
    }

    /** Reseau de la tache dans la fenetre PR.SOCIAL (sinon celui memorise a l'ouverture de la ligne). */
    private String prSheetNet(Screen s) {
        Item t = prSheetTitle(s);
        if (t != null) return Rules.rowNet(t.t);
        return curNet.isEmpty() ? "ig" : curNet;
    }

    /** Fenetre « Commenter sur X » (si les commentaires X sont coches dans l'appli). */
    private boolean prSheetIsXComment(Screen s) {
        if (!pr || !prefs.xComment() || !prefs.netX()) return false;
        Item t = prSheetTitle(s);
        if (t != null) return Rules.isXCommentTitle(t.t);
        return "x".equals(curNet) && s.has(PR_COMMENT);
    }

    private boolean prSheetIsXLike(Screen s) {
        Item t = prSheetTitle(s);
        if (t != null) return Rules.isXLikeTitle(t.t);
        return "x".equals(curNet) && (curKind == 2 || s.kind() == 2);
    }

    /** @compte de la tache dans la fenetre ouverte : celui qui suit le titre, jamais la colonne « COMPTE » ni notre compte. */
    private String prSheetHandle(Screen s) {
        if (prSheetUnknown(s)) return "";        // titre inconnu : le @compte lu serait celui d'une ligne de la liste derriere la fenetre
        int[] sc = screen();
        float k = sc[0] / 1080f;
        Item recomp = null;
        for (Item i : s.items) if (i.t.equals("récompense")) { recomp = i; break; }
        Item title = null;
        for (Item i : s.items) {
            if (!Rules.isPrRowTitle(i.t)) continue;
            if (recomp != null && i.r.top >= recomp.r.top) continue;
            if (title == null || i.r.top > title.r.top) title = i;     // le titre de la fenetre est le plus bas (les lignes derriere sont au-dessus)
        }
        if (title == null) return "";
        String best = "";
        int bestDy = Integer.MAX_VALUE;
        for (Item i : s.items) {
            if (!Rules.isPrHandle(i.t)) continue;
            String h = i.t.substring(1);
            if (h.equals(ownHandle)) continue;
            int dy = i.r.centerY() - title.r.centerY();
            if (dy < -10 * k || dy > 130 * k) continue;
            if (recomp != null && i.r.top >= recomp.r.top) continue;
            if (dy < bestDy) { bestDy = dy; best = h; }
        }
        return best;
    }

    /** Pause apres une tache : delai aleatoire, ou longue pause toutes les N taches. */
    private long gapAfterTask() {
        noScaleNext = true;   // la protection du compte ne depend pas de la vitesse du robot
        int pe = prefs.pauseEvery();
        if (pe > 0 && sessionDone > 0 && sessionDone % pe == 0) {
            long ms = (prefs.pauseMinS() + rnd.nextInt(prefs.pauseMaxS() - prefs.pauseMinS() + 1)) * 1000L;
            setStatus("Pause de " + (ms / 1000) + " s (protection du compte)");
            return ms;
        }
        int a = prefs.minGapS(), b = prefs.maxGapS();
        long ms = (a + rnd.nextInt(b - a + 1)) * 1000L + rnd.nextInt(500);
        setStatus("En cours · prochaine tâche dans " + (ms / 1000) + " s");
        return ms;
    }

    // =====================================================================
    //  Ecran Instagram
    // =====================================================================

    private boolean ttBack;
    private boolean pickHidden;            // v1.10.15 : bloc flottant masque pendant le selecteur de photos
    private String curNet = "";            // v1.10.3 : reseau de la tache en cours ("ig", "tt", "x", "fb")
    private long ttLikeBlockUntil;         // v1.10.9 : « J'aime sur TikTok » avec capture : lignes ignorees jusqu'a cette heure
    private boolean unknownLogged;
    private long ttMsgSince;               // v1.10.3 : TikTok « Message » vu depuis
    private int ttRelinks;
    private long ttClickAt;
    private long igClickAt;            // v1.10.31 : instant du dernier appui Suivre / J'aime Instagram
    private int ttFollowRetry;

    private void doubleTapForce(float x, float y) {
        try {
            Path p1 = new Path(); p1.moveTo(x, y);
            Path p2 = new Path(); p2.moveTo(x, y);
            GestureDescription.Builder b = new GestureDescription.Builder();
            b.addStroke(new GestureDescription.StrokeDescription(p1, 0, 50));
            b.addStroke(new GestureDescription.StrokeDescription(p2, 140, 50));
            markAct(2500);
            dispatchGesture(b.build(), null, null);
        } catch (Throwable t) { log("Double appui impossible : " + t.getClass().getSimpleName()); }
    }

    // ---- v1.10.16 : couleur du coeur TikTok (rouge = aime, blanc = pas encore) lue sur une capture d'ecran de l'accessibilite (Android 11+) ----
    private boolean ttShotUnsupported;
    private volatile boolean ttShotBusy;
    private volatile int ttSampleState;        // 0 inconnu, 1 blanc, 2 rouge
    private volatile long ttSampleAt;          // heure de la derniere lecture reussie
    private long ttSampleReqAt, ttPreSince;
    private int ttTaps, ttShotFails;
    private Rect ttHeartRect;

    private boolean ttColorSupported() { return Build.VERSION.SDK_INT >= 30 && !ttShotUnsupported; }

    private void ttColorReset() {
        ttSampleState = 0; ttSampleAt = 0L; ttPreSince = 0L; ttTaps = 0; ttHeartRect = null;
    }

    /** Lance (au plus une fois par 1,1 s) la lecture de la couleur du coeur dans le rectangle donne. */
    private void ttRequest(Rect rr, long now) {
        if (!ttColorSupported() || ttShotBusy || now - ttSampleReqAt < 1100L || rr == null) return;
        final Rect r = new Rect(rr);
        ttSampleReqAt = now;
        ttShotBusy = true;
        try {
            takeScreenshot(android.view.Display.DEFAULT_DISPLAY, getMainExecutor(), new AccessibilityService.TakeScreenshotCallback() {
                @Override public void onSuccess(AccessibilityService.ScreenshotResult res) {
                    try {
                        android.graphics.Bitmap hw = android.graphics.Bitmap.wrapHardwareBuffer(res.getHardwareBuffer(), res.getColorSpace());
                        android.graphics.Bitmap bmp = hw == null ? null : hw.copy(android.graphics.Bitmap.Config.ARGB_8888, false);
                        try { res.getHardwareBuffer().close(); } catch (Throwable ignored) { }
                        if (bmp != null) {
                            int red = 0, white = 0, tot = 0;
                            int x0 = Math.max(0, r.left), x1 = Math.min(bmp.getWidth() - 1, r.right);
                            int y0 = Math.max(0, r.top), y1 = Math.min(bmp.getHeight() - 1, r.bottom);
                            for (int y = y0; y <= y1; y += 3) {
                                for (int x = x0; x <= x1; x += 3) {
                                    int p = bmp.getPixel(x, y);
                                    int cr = (p >> 16) & 255, cg = (p >> 8) & 255, cb = p & 255;
                                    tot++;
                                    if (cr > 200 && cg < 110 && cb < 140 && cr - cg > 110) red++;
                                    else if (cr > 215 && cg > 215 && cb > 215) white++;
                                }
                            }
                            bmp.recycle();
                            double rr2 = tot == 0 ? 0 : red / (double) tot, ww = tot == 0 ? 0 : white / (double) tot;
                            int st = rr2 >= 0.02 ? 2 : (ww >= 0.03 && rr2 < 0.005 ? 1 : 0);
                            ttSampleState = st;
                            ttSampleAt = SystemClock.uptimeMillis();
                            ttShotFails = 0;
                            log("Cœur : couleur : rouge " + Math.round(rr2 * 100) + " % · blanc " + Math.round(ww * 100) + " % -> " + (st == 2 ? "ROUGE (aimé)" : st == 1 ? "BLANC (pas aimé)" : "indécis"));
                        }
                    } catch (Throwable t) {
                        log("TikTok : lecture de la couleur impossible : " + t.getClass().getSimpleName());
                        if (++ttShotFails >= 3) ttShotUnsupported = true;
                    } finally {
                        ttShotBusy = false;
                    }
                }
                @Override public void onFailure(int code) {
                    ttShotBusy = false;
                    if (code == 3) return;                                   // intervalle trop court : on reessaiera
                    ttShotFails++;
                    if (code == 2 || ttShotFails >= 3) {
                        ttShotUnsupported = true;
                        log("TikTok : capture de couleur refusée (code " + code + ") : appui simple sans lecture de couleur"
                                + (code == 2 ? " ; désactivez puis réactivez le service d'accessibilité TurboBot une fois" : ""));
                    }
                }
            });
        } catch (Throwable t) {
            ttShotBusy = false;
            ttShotUnsupported = true;
            log("TikTok : capture de couleur indisponible : " + t.getClass().getSimpleName());
        }
    }

    /** Apres l'appui sur le coeur : vrai quand le J'aime est confirme (rouge) ou qu'on abandonne la lecture ; renvoie faux en attendant, ou apres un nouvel appui si le coeur est reste blanc. */
    private boolean ttLikeSettled(long now) {
        long el = now - ttClickAt;
        if (ttHeartRect == null || !ttColorSupported()) return el > 1500L;
        if (el < 1200L) return false;
        if (ttSampleAt > ttClickAt + 1100L) {
            if (ttSampleState == 2) { log("TikTok : cœur ROUGE : J'aime confirmé"); return true; }
            if (ttSampleState == 1 && ttTaps < 3) {
                // blanc POSITIVEMENT reconnu : un nouvel appui ne peut pas retirer un J'aime
                ttTaps++;
                ttClickAt = now;
                log("TikTok : cœur encore BLANC : nouvel appui (" + ttTaps + "/3)");
                pushEvent("TikTok : nouvel appui sur le cœur (" + ttTaps + "/3)");
                tapForce(ttHeartRect.centerX(), ttHeartRect.centerY());
                markAct(2000);
                return false;
            }
            return el > 3000L;                       // indecis ou 3 appuis faits : la verification du site decide
        }
        ttRequest(ttHeartRect, now);
        return el > 6000L;
    }

    /** TikTok (ou TikTok Lite) : « Suivre » ou le coeur « J'aime », UNE seule fois, une fois le profil / la video charge. */
    private long stepTikTok(Screen s) {
        igTicks++;
        igVisited = true;
        setPhase(2);
        intentLaunchedAt = 0L;
        waitingIg = false;
        long now = SystemClock.uptimeMillis();
        if (igSince == 0L) igSince = now;
        long age = now - igSince;
        if (followDone && needProof && !shotTaken && !failedLink && !abortTask && !ttBack) return stepShot();     // PR.SOCIAL TikTok : capture du profil suivi
        if (followDone || failedLink || abortTask || ttBack) return goBack();
        if (s.has(UNAVAIL)) {
            abortTask = true;
            log("TikTok : profil / vidéo indisponible : tâche annulée (jamais « Le lien ne fonctionne pas »)");
            return goBack();
        }
        int[] sc = screen();
        boolean feed = false;
        for (Item x : s.items) if (x.t.equals("pour toi") || x.t.equals("for you")) { feed = true; break; }
        if (feed && age > 2500L) {
            if (ttRelinks < 1) {
                ttRelinks++;
                ttBack = true;
                log("TikTok : fil « Pour toi » au lieu de la cible : retour, le lien sera rouvert une seule fois");
                return goBack();
            }
            abortTask = true;
            log("TikTok : la cible ne s'ouvre pas (2e fois) : tâche annulée (pas de vérification)");
            pushEvent("TikTok : cible introuvable, tâche annulée");
            return goBack();
        }
        if (age > 45000L) {
            abortTask = true;
            log("TikTok illisible après 45 s : tâche annulée");
            return goBack();
        }
        if (age >= 9000L) logSample("tiktok", s);
        if (followClicked) {
            // Une seule action. On laisse 1,5 a 2,5 s a TikTok pour l'afficher, puis retour (la vérification du site décide).
            boolean done;
            if (curKind == 2) done = ttLikeSettled(now);
            else {
                // v1.10.31 : le suivi doit se VOIR (« Abonné(e) » ou « Message ») ; si « Suivre » est toujours la apres 7 s : un nouvel appui, puis tâche annulée
                done = s.has(FOLLOWED);
                if (!done) {
                    boolean fol2 = false, msg2 = false;
                    for (Item x : s.items) {
                        if (x.r.top <= 0) continue;
                        if (Rules.isTtFollowBtn(x.t) && x.r.width() >= sc[0] * 0.2f) fol2 = true;
                        if (Rules.isTtMessageBtn(x.t) && x.r.centerY() < sc[1] * 0.75f && x.r.width() >= sc[0] * 0.12f) msg2 = true;
                    }
                    if (msg2 && !fol2) done = true;
                    else if (now - ttClickAt > 7000L) {
                        if (fol2) {
                            if (ttFollowRetry < 1) { ttFollowRetry++; followClicked = false; log("TikTok : Suivre sans effet après 7 s, nouvel appui"); return 400; }
                            abortTask = true;
                            log("TikTok : Suivre sans effet après 2 essais : tâche annulée (pas de vérification)");
                            pushEvent("TikTok : suivre sans effet, annulé");
                            return 400;
                        }
                        done = true;   // plus de bouton Suivre visible : la vérification du site décide
                    }
                }
            }
            if (done) {
                followDone = true;
                setPhase(3);
                setStatus("TikTok : fait, retour à " + prefs.siteName() + "…");
                return 300;
            }
            return 300;
        }
        if (curKind == 2) {
            // v1.10.15 : on n'attend plus que la VIDEO s'affiche : des que le coeur est lu, on agit (blanc = pas encore aime -> un appui ; rouge = deja aime -> aucun appui)
            if (age < 1200L) { setStatus("TikTok : j'attends l'écran…"); return 300; }
            Item h = null;
            for (Item x : s.items) {
                if (!Rules.isTtHeartNode(x.t)) continue;
                if (x.r.centerX() < sc[0] * 0.72f || x.r.centerY() < sc[1] * 0.28f || x.r.centerY() > sc[1] * 0.85f) continue;
                if (h == null || x.r.top < h.r.top) h = x;
            }
            if (h != null) {
                if (ttPreSince == 0L) ttPreSince = now;
                boolean liked = Rules.isTtLikedNode(h.t);
                if (!liked && ttColorSupported()) {
                    // TikTok n'ecrit pas « aime / pas aime » : on lit la COULEUR du coeur (rouge = aime, blanc = pas encore)
                    if (!(ttSampleAt > ttPreSince)) {
                        ttRequest(h.r, now);
                        if (now - ttPreSince < 3500L) { setStatus("TikTok : lecture de la couleur du cœur…"); return 250; }
                        // delai depasse : on appuie quand meme (une video neuve n'est pas deja aimee)
                    } else if (ttSampleState == 2) liked = true;
                }
                if (liked) {
                    // cœur rouge : un appui retirerait le J'aime -> on ne touche RIEN, retour direct a la verification
                    followDone = true;
                    setPhase(3);
                    log("TikTok : cœur déjà rouge, aucun appui : retour à " + prefs.siteName() + " pour vérifier");
                    setStatus("TikTok : déjà aimé, retour à " + prefs.siteName() + "…");
                    return 300;
                }
                if (!igStable(h)) { setStatus("TikTok : j'attends que le cœur arrête de bouger…"); return 250; }
                click(h);
                ttHeartRect = new Rect(h.r);
                ttTaps = 1;
                log("TikTok : J'aime (coeur)");
            } else if (age >= 7000L) {
                doubleTapForce(sc[0] * 0.5f, sc[1] * 0.42f);
                log("TikTok : cœur introuvable, double appui sur la vidéo");
            } else {
                setStatus("TikTok : recherche du cœur…");
                return 400;
            }
            followClicked = true;
            ttClickAt = now;
            setStatus("TikTok : J'aime");
            return 800;
        }
        if (s.has(FOLLOWED)) {
            followDone = true;
            setPhase(3);
            setStatus("TikTok : déjà suivi, retour à " + prefs.siteName() + "…");
            return 300;
        }
        {
            // v1.10.3 : le bouton « Suivre » est devenu « Message » (profil deja suivi) : on retourne a la verification
            boolean fol = false, msg = false;
            for (Item x : s.items) {
                if (x.r.top <= 0) continue;
                if (Rules.isTtFollowBtn(x.t) && x.r.width() >= sc[0] * 0.2f) fol = true;
                if (Rules.isTtMessageBtn(x.t) && x.r.centerY() < sc[1] * 0.75f && x.r.width() >= sc[0] * 0.12f) msg = true;
            }
            if (msg && !fol && !feed && age >= 2500L) {
                if (ttMsgSince == 0L) ttMsgSince = now;
                if (now - ttMsgSince >= 1200L) {
                    followDone = true;
                    setPhase(3);
                    log("TikTok : « Message » à la place de « Suivre » : abonnement fait, retour pour vérifier");
                    setStatus("TikTok : déjà suivi (Message), retour à " + prefs.siteName() + "…");
                    return 300;
                }
                setStatus("TikTok : « Message » vu, je confirme…");
                return 300;
            }
            ttMsgSince = 0L;
        }
        Item f = null;
        for (Item x : s.items) {
            if (!Rules.isTtFollowBtn(x.t) || x.r.top <= 0) continue;
            if (x.r.width() < sc[0] * 0.2f) continue;           // le petit « + » de l'avatar dans le fil : jamais
            if (f == null || x.r.width() > f.r.width()) f = x;
        }
        if (f != null) {
            if (age < 2000L || !igStable(f)) { setStatus("TikTok : j'attends que le profil arrête de bouger…"); return 250; }
            click(f);
            followClicked = true;
            ttClickAt = now;
            setStatus("TikTok : Suivre" + (!taskHandle.isEmpty() ? " @" + taskHandle : ""));
            return 800;
        }
        setStatus("TikTok : j'attends le profil…");
        return 400;
    }

    /** « Commenter sur X » : lit le texte a publier dans la fenetre et touche l'icone « copier » (une fois). Retourne 0 si pret. */
    private long xcPrepare(Screen s) {
        Item head = null, foot = null;
        for (Item x : s.items) {
            if (x.r.top <= 0) continue;
            if (x.t.startsWith("copiez le commentaire") && (head == null || x.r.top < head.r.top)) head = x;
            if (x.t.startsWith("publiez-le exactement") && (foot == null || x.r.top < foot.r.top)) foot = x;
        }
        if (xcAcct.isEmpty() && head != null) {
            // v1.10.36 : colonne COMPTE de la fenetre = le compte X qui doit publier (sert a reconnaitre MA reponse parmi des reponses identiques d'autres comptes)
            for (int ix = 0; ix < s.items.size() - 1 && xcAcct.isEmpty(); ix++) {
                Item x = s.items.get(ix);
                if (x.edit || !x.t.equals("compte")) continue;
                for (int j = ix + 1; j < Math.min(ix + 4, s.items.size()); j++) {
                    String h = s.items.get(j).t;
                    if (h.matches("@[a-z0-9_]{1,15}")) { xcAcct = h.substring(1); break; }
                }
            }
            if (!xcAcct.isEmpty()) {
                log("X : compte de la tâche : @" + xcAcct);
                if (!xcAcct.equals(prefs.xHandle())) prefs.setXHandle(xcAcct);
            }
        }
        if (commentText.isEmpty()) {
            // v1.10.22 : le commentaire = UNIQUEMENT le texte du cadre « Copiez le commentaire » (celui qui porte le bouton copier) ; sinon la tâche est rejetée
            if (head == null || foot == null) {
                xcReadTries++;
                if (xcReadTries > 6) return abandonTask(s, "texte du commentaire X introuvable (cadre « Copiez le commentaire »)");
                setStatus("Commentaire X : j'attends le texte…");
                if (xcReadTries == 3) {
                    int[] sw = screen();
                    swipe(sw[0] * 0.5f, sw[1] * 0.45f, sw[0] * 0.5f, sw[1] * 0.70f);   // fenetre defilee : on remonte
                }
                return 600;
            }
            int[] sw0 = screen();
            long nowR = SystemClock.uptimeMillis();
            // v1.10.35 : la fenetre vient de s'ouvrir (animation) : on attend que « Copiez le commentaire » / « Publiez-le » ne bougent plus
            // (sinon des textes de la page derriere la fenetre, ex. « Rémunération plus élevée 7 tâches… », etaient lus a la place du commentaire)
            String sigR = head.r.top + "," + foot.r.top;
            if (xcWaitN < 20) {
                if (!sigR.equals(xcSheetSig)) {
                    xcSheetSig = sigR; xcSheetAt = nowR; xcReadPrev = ""; xcWaitN++;
                    setStatus("Commentaire X : j'attends que la fenêtre se stabilise…");
                    return 350;
                }
                if (nowR - xcSheetAt < 800L) return 250;
            }
            int ih = s.items.indexOf(head), iF = s.items.indexOf(foot);
            boolean ordered = ih >= 0 && iF > ih;      // ordre de lecture : le commentaire est APRES « Copiez le commentaire » et AVANT « Publiez-le »
            xcCand.clear();
            java.util.List<Item> parts = new java.util.ArrayList<Item>();
            java.util.List<Item> geo = new java.util.ArrayList<Item>();
            for (int ix = 0; ix < s.items.size(); ix++) {
                Item x = s.items.get(ix);
                if (x.edit || x.t.length() < 2 || x.r.top <= 0) continue;
                if (x.r.top < head.r.bottom - 6 || x.r.bottom > foot.r.top + 6) continue;
                if (x.t.startsWith("copiez le commentaire") || x.t.startsWith("publiez-le") || x.t.startsWith("le texte apparaît") || x.t.startsWith("copier") || x.t.startsWith("copy")) continue;
                if (x.t.startsWith("commenter sur") || x.t.startsWith("commentaire sur") || x.t.startsWith("ouvrez la publication") || x.t.contains(" places :")
                        || x.t.startsWith("x.com/") || x.t.startsWith("twitter.com/") || x.t.startsWith("https://")) continue;
                if (x.r.width() > sw0[0] * 0.95f) continue;
                String ca = alnumOnly(x.t);
                if (!ca.isEmpty()) xcCand.add(ca);
                geo.add(x);
                if (ordered && (ix <= ih || ix >= iF)) continue;      // texte de la page derriere la fenetre : jamais
                parts.add(x);
            }
            // v1.10.36 : si l'ordre de lecture ne donne rien (structure differente), on revient a la lecture par position (comme avant)
            if (ordered && parts.isEmpty() && !geo.isEmpty()) { parts.addAll(geo); ordered = false; }
            xcReadHigh = ordered;
            // si le texte est donne par lignes, on garde les morceaux non inclus dans un autre, dans l'ordre de lecture
            java.util.List<Item> keep = new java.util.ArrayList<Item>();
            for (int i = 0; i < parts.size(); i++) {
                String pa = alnumOnly(parts.get(i).t);
                boolean sub = pa.isEmpty();
                for (int j = 0; j < parts.size() && !sub; j++) {
                    if (i == j) continue;
                    String pb = alnumOnly(parts.get(j).t);
                    if (pb.length() > pa.length() && pb.contains(pa)) sub = true;
                    else if (pb.equals(pa) && j < i) sub = true;
                }
                if (!sub) keep.add(parts.get(i));
            }
            java.util.Collections.sort(keep, new java.util.Comparator<Item>() {
                @Override public int compare(Item p, Item q) {
                    int d = p.r.top - q.r.top;
                    return d != 0 ? d : p.r.left - q.r.left;
                }
            });
            StringBuilder sbc = new StringBuilder();
            for (Item x : keep) {
                String piece = (x.raw == null || x.raw.isEmpty() ? x.t : x.raw).trim();
                if (piece.isEmpty()) continue;
                if (sbc.length() > 0) sbc.append(' ');
                sbc.append(piece);
            }
            if (sbc.length() > 0) {
                String txtR = sbc.toString().trim();
                if (xcWaitN < 20 && !txtR.equals(xcReadPrev)) {
                    // double lecture : le texte doit etre identique deux fois de suite
                    xcReadPrev = txtR;
                    xcWaitN++;
                    setStatus("Commentaire X : lecture du texte…");
                    return 400;
                }
                commentText = txtR;
                log("Commentaire X lu : " + Rules.clip(commentText, 40) + (ordered ? "" : " (ordre de lecture non vérifié)"));
            } else {
                xcReadTries++;
                if (xcReadTries > 6) return abandonTask(s, "texte du commentaire X illisible");
                setStatus("Commentaire X : lecture du texte…");
                return 700;
            }
        }
        if (!xcCopied) {
            Item icon = null;
            int[] sc = screen();
            if (head != null) {
                for (Item x : s.items) {
                    if (!(x.t.isEmpty() || x.t.startsWith("copier") || x.t.startsWith("copy")) || !x.isClk() || x.r.top <= 0) continue;
                    if (x.r.centerX() < sc[0] * 0.8f || x.r.centerY() < head.r.bottom || (foot != null && x.r.centerY() > foot.r.top)) continue;
                    if (icon == null || x.r.top < icon.r.top) icon = x;
                }
            }
            xcCopyTries++;
            if (icon == null && head != null && foot != null && xcCopyTries >= 2) {
                // v1.10.22 : icone « copier » non exposee : on touche a l'endroit ou elle se trouve (a droite, au milieu du cadre du commentaire)
                xcCopied = true;
                float cx = sc[0] * 0.873f, cy = (head.r.bottom + foot.r.top) / 2f;
                log("Commentaire X : « copier » touché (position)");
                setStatus("Commentaire X : copie du texte");
                xcClipMark();
                tap(cx, cy);
                markAct(1500);
                return 1000;
            }
            if (icon != null) {
                xcCopied = true;
                log("Commentaire X : « copier » touché");
                setStatus("Commentaire X : copie du texte");
                xcClipMark();
                click(icon);
                markAct(1500);
                return 1000;
            }
            if (xcCopyTries >= 3) { xcCopied = true; log("Commentaire X : icône « copier » introuvable (le texte sera saisi directement)"); }
            else return 500;
        }
        return 0;
    }

    /** v1.10.27 : rouvre la publication X de la tâche dans l'appli X (une seule fois par tâche). */
    private boolean xcReopenPost() {
        if (xcReopened || xPostUrl.isEmpty()) return false;
        xcReopened = true;
        try {
            String use = installedPkg(new String[]{"com.twitter.android", "com.twitter.android.lite"});
            if (use.isEmpty()) return false;
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(xPostUrl));
            i.setPackage(use);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
            log("X : publication rouverte : " + Rules.clip(xPostUrl, 50));
            markAct(2500);
            return true;
        } catch (Throwable t) {
            log("X : réouverture impossible : " + t.getClass().getSimpleName());
            return false;
        }
    }

    /** Appli X : « Postez votre réponse » -> champ -> texte -> « Répondre » -> la réponse doit apparaitre (puis capture). */
    private long stepXComment(Screen s, long now, long age, int[] sc) {
        if (commentText.isEmpty()) {
            abortTask = true;
            log("Commentaire X : texte inconnu (non lu dans PR.SOCIAL) : tâche abandonnée");
            return 500;
        }
        String key = Rules.norm(commentText);
        String probe = alnumOnly(key);
        if (probe.length() > 16) probe = probe.substring(0, 16);
        // champ de saisie = zone d'edition en HAUT de l'ecran (ecran de redaction) ; la barre « Postez votre réponse » du bas n'est qu'un bouton d'ouverture
        Item field = null, lowEdit = null;
        for (Item x : s.items) {
            if (!x.edit || x.r.top <= 0) continue;
            if (x.r.centerY() > sc[1] * 0.6f) { if (lowEdit == null) lowEdit = x; }
            else if (field == null) field = x;
        }
        if (cmSent) {
            // v1.10.27 : « Post non envoyé · Vous l'avez déjà dit » : cette réponse EXISTE déjà (X refuse les doublons) : on rouvre la publication
            // pour retrouver ma réponse (la bonne, celle dont le texte est identique), puis capture.
            if (!xcDupSeen) {
                for (Item x : s.items) {
                    if (x.t.startsWith("post non envoyé") || x.t.startsWith("post non envoye") || x.t.contains("déjà dit") || x.t.contains("deja dit") || x.t.contains("already said")) {
                        xcDupSeen = true;
                        log("X : « déjà dit » : ma réponse existe déjà, je rouvre la publication pour la retrouver");
                        setStatus("X : réponse déjà publiée, je la retrouve…");
                        cmAt = now;
                        xcReopenPost();
                        return 1800;
                    }
                }
            }
            // 1. toast « Réponse envoyée · Voir le post » : il disparait vite, on le touche tout de suite (ouvre notre réponse)
            if (now - cmAt < 12000L && now - xcViewAt > 3000L) {
                for (Item x : s.items) {
                    if (x.edit || x.r.top <= 0) continue;
                    if (x.t.equals("voir le post") || x.t.equals("voir la publication") || x.t.equals("voir le tweet") || x.t.equals("view post")
                            || x.t.equals("view") || x.t.equals("afficher")) {
                        xcViewAt = now;
                        log("X : « " + Rules.clip(x.raw, 20) + " » touché (ma réponse)");
                        click(x);
                        return 900;
                    }
                }
            }
            // 1b. v1.10.35 : page « Post » de MA reponse (X n'expose pas le texte du post affiche) : l'horodatage « 20:55 • 18 déc. 26 » est celui de maintenant
            if (field == null) {
                String stamp = xcMyDetailStamp(s);
                if (stamp != null) {
                    if (xcDetailAt == 0L) xcDetailAt = now;
                    // le bouton « Booster » n'existe que sur MES publications : on l'attend jusqu'a 3 s (autre langue / absent : on continue apres)
                    boolean own = false;
                    for (Item x : s.items) {
                        if (x.edit) continue;
                        if (x.t.equals("booster") || x.t.equals("boost") || x.t.equals("promote") || x.t.equals("promouvoir")) { own = true; break; }
                    }
                    if (now - xcDetailAt < (own ? 1000L : 3000L)) { setStatus("X : ma réponse est ouverte, j'attends qu'elle s'affiche…"); return 300; }
                    followDone = true;
                    setPhase(3);
                    log("X : page de ma réponse reconnue (« " + Rules.clip(stamp, 24) + " ») " + (own ? "« Booster » vu" : "propriétaire non confirmé") + " : capture");
                    setStatus("X : réponse publiée, capture…");
                    return 600;
                }
                xcDetailAt = 0L;
            }
            // 2. notre reponse est visible (page « Post » de la reponse, ou sous la publication)
            if (field == null) {
                Item mine = null;
                boolean shortTxt = probe.length() < 8;
                String myH = xcMyHandle();
                for (int ix = 0; ix < s.items.size(); ix++) {
                    Item x = s.items.get(ix);
                    if (x.edit || x.r.top <= 0) continue;
                    String a = alnumOnly(x.t);
                    boolean ok = shortTxt ? (a.equals(probe) || (a.endsWith(probe) && a.length() < probe.length() + 40)) : a.contains(probe);
                    if (!ok) continue;
                    if (x.r.centerY() < sc[1] * 0.14f || x.r.centerY() > sc[1] * 0.80f) continue;
                    // v1.10.36 : d'autres comptes publient le MEME texte : on prend la reponse dont le @compte est le mien
                    String ch = xcCellHandle(s, ix);
                    if (!myH.isEmpty() && ch.equals(myH)) { mine = x; break; }
                    if (!myH.isEmpty() && !ch.isEmpty() && now - cmAt < 10000L) continue;     // reponse d'un autre compte : ignoree (10 s, puis on prend la 1re)
                    if (mine == null) mine = x;
                }
                if (mine != null) {
                    if (!igStable(mine)) { setStatus("X : j'attends que la réponse se stabilise…"); return 300; }
                    if (!xcMineClicked && xcViewAt == 0L) {
                        xcMineClicked = true;
                        xcMineClickAt = now;
                        log("X : ma réponse est apparue : touchée");
                        setStatus("X : j'ouvre ma réponse…");
                        xcOpenCell(mine, false);
                        return 1300;
                    }
                    if (xcViewAt == 0L && xcMineClickAt != 0L && now - xcMineClickAt < 3500L) {
                        setStatus("X : j'attends l'ouverture de ma réponse…");
                        return 400;
                    }
                    if (xcViewAt == 0L && xcMineClickAt != 0L && xcMineRetries < 1) {
                        // la page de ma reponse ne s'est pas ouverte : un 2e essai, par un appui au debut du texte
                        xcMineRetries++;
                        xcMineClickAt = now;
                        log("X : ma réponse ne s'est pas ouverte : 2e essai");
                        xcOpenCell(mine, true);
                        return 1300;
                    }
                    if (xcViewAt == 0L && xcMineClickAt != 0L && now - xcMineClickAt < 3500L) return 400;
                    followDone = true;
                    setPhase(3);
                    log("X : réponse visible : capture");
                    setStatus("X : réponse publiée, capture…");
                    return 600;
                }
            }
            long since = now - cmAt;
            if (since < 2500L) { setStatus("X : envoi de la réponse…"); return 250; }
            if (since > 12000L) logSample("x-réponse", s);
            if (since > 30000L) {
                abortTask = true;
                log("X : réponse non retrouvée après 30 s : tâche abandonnée");
                return 500;
            }
            if (since > 9000L && field == null && !xcReopened && xcReopenPost()) {
                // ma réponse n'est pas visible (l'écran est revenu sur le fil ?) : on rouvre la publication une fois
                cmAt = now;
                return 1800;
            }
            if (since > 9000L && field == null && now - xcScrollAt > 1800L) {
                xcScrollAt = now;
                setStatus("X : je cherche ma réponse…");
                swipe(sc[0] * 0.5f, sc[1] * 0.72f, sc[0] * 0.5f, sc[1] * 0.46f);
            }
            return 350;
        }
        if (field == null) {
            Item open = null;
            for (Item x : s.items) {
                if (x.edit || x.r.top <= 0) continue;
                if (x.t.startsWith("postez votre réponse") || x.t.startsWith("postez votre reponse") || x.t.startsWith("post your reply")) { open = x; break; }
            }
            if (open == null && lowEdit != null) open = lowEdit;
            if (open == null && age > 6000L) {
                for (Item x : s.items) {
                    if (x.edit || x.r.top <= sc[1] * 0.25f) continue;
                    if (x.t.endsWith("répondre") || x.t.endsWith(". reply") || x.t.equals("répondre") || x.t.equals("reply")) {
                        if (open == null || x.r.top < open.r.top) open = x;
                    }
                }
            }
            if (open != null && now - cmAt > 2200L) {
                cmAt = now;
                setStatus("X : ouverture de la réponse");
                click(open);
                return 1100;
            }
            if (age > 12000L) logSample("x-commentaire", s);
            setStatus("X : j'attends la publication…");
            return 700;
        }
        if (!cmTyped) {
            if (xcCopied && !cmPasteTried) {
                // v1.10.22 : on COLLE le texte copie dans PR.SOCIAL (comme une personne : champ -> coller)
                cmPasteTried = true;
                boolean pasted = false;
                try {
                    if (field.node != null) {
                        field.node.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
                        pasted = field.node.performAction(AccessibilityNodeInfo.ACTION_PASTE);
                    }
                } catch (Throwable ignored) { }
                cmAt = now;
                log("Commentaire X : collage du texte copié (" + (pasted ? "ok" : "refusé") + ")");
                setStatus("X : collage du commentaire");
                return 900;
            }
            if (cmPasteTried && !cmPasteChecked) {
                cmPasteChecked = true;
                String paste = alnumOnly(field.t);
                if (paste.equals(alnumOnly(key))) {
                    cmTyped = true;
                    cmAt = now;
                    log("Commentaire X collé : texte identique, vérifié");
                    return 500;
                }
                // v1.10.35 : le texte colle vient du bouton « copier » de la fenetre ; s'il est identique a un texte lu DANS le cadre du commentaire,
                // c'est lui le bon (la lecture avait pris un mauvais morceau) : on le garde au lieu de taper le texte lu
                boolean markerLeft = paste.contains("turbocopieenattente");
                boolean known = false;
                if (!markerLeft && paste.length() >= 6) {
                    for (String cd : xcCand) { if (cd.equals(paste)) { known = true; break; } }
                }
                if (known) {
                    if (field.raw != null && !field.raw.trim().isEmpty()) commentText = field.raw.trim();
                    cmTyped = true;
                    cmAt = now;
                    log("Commentaire X collé : texte du cadre « Copiez le commentaire » (lecture corrigée), vérifié");
                    return 500;
                }
                if (markerLeft) log("Commentaire X : la copie n'a pas abouti (presse-papiers inchangé) : saisie directe du texte lu");
                else log("Commentaire X : le collage ne donne pas le texte attendu : saisie directe du texte lu");
            }
            setStatus("X : saisie du commentaire");
            if (setEditText(field, commentText)) {
                cmTyped = true;
                cmAt = now;
                log("Commentaire X saisi : " + Rules.clip(commentText, 30));
                return 1100;
            }
            cmTypeTries++;
            if (cmTypeTries > 4) { abortTask = true; log("Saisie du commentaire X impossible : tâche abandonnée"); }
            return 700;
        }
        if (prefs.testMode()) { stopInternal("mode test : commentaire saisi, non envoyé"); return 1000; }
        Item send = null;
        for (Item x : s.items) {
            if (x.edit || x.r.top <= 0 || x.r.centerX() < sc[0] * 0.55f || x.r.centerY() > sc[1] * 0.25f) continue;
            if (x.t.equals("répondre") || x.t.equals("reply") || x.t.equals("poster") || x.t.equals("publier")) { send = x; break; }
        }
        setStatus("X : envoi de la réponse");
        if (cmSendPhase == 0) {
            // v1.10.22 : « Répondre » est en haut a droite, SOUS le bouton ARRÊT du bloc flottant : on masque le bloc, on touche, puis on le remontre
            cmSendPhase = 1;
            setOverlayHidden(true);
            xcHudHold = true;
            xcHudHoldAt = now;
            log("X : bloc flottant masqué (jusqu'au retour sur PR.SOCIAL) pour toucher « Répondre »");
            return 450;
        }
        boolean sentOk = false;
        if (send != null && send.clk != null) {
            try { sentOk = send.clk.performAction(AccessibilityNodeInfo.ACTION_CLICK); } catch (Throwable ignored) { }
        }
        if (!sentOk) { if (send != null) click(send); else tap(sc[0] * 0.84f, sc[1] * 0.079f); }
        cmSent = true;
        cmAt = now;
        cmSendPhase = 0;
        // v1.10.26 : le bloc reste masque (toast « Voir le post », ma reponse, capture) ; il revient a l'arrivee sur PR.SOCIAL
        return 250;
    }

    private long prChipAt;
    private int prChipTries;
    private String prChipLast = "";

    /**
     * v1.10.30 : si UN SEUL reseau est coche (Instagram, TikTok ou X), on touche sa puce en haut de la liste PR.SOCIAL : la liste ne montre que ce reseau.
     * Avec plusieurs reseaux coches, on ne touche a rien (liste « Tous » comme avant) ; si une puce avait ete touchee avant, on remet « Tous ».
     * Prudent : puce reconnue par son texte seulement, 3 essais au plus par 10 min, jamais si la puce est introuvable. Retourne 0 = rien fait.
     */
    private long prChipStep(Screen s, long now) {
        int ng = (prefs.netIg() ? 1 : 0) + (prefs.netTt() ? 1 : 0) + (prefs.netX() ? 1 : 0);
        String want = ng != 1 ? "tous" : prefs.netIg() ? "ig" : prefs.netTt() ? "tt" : "x";
        if (want.equals("tous") && (prChipLast.isEmpty() || prChipLast.equals("tous"))) return 0L;   // rien a changer
        if (want.equals(prChipLast) && now - prChipAt < 600000L) return 0L;                           // deja fait (reverifie toutes les 10 min)
        if (now - prChipAt > 600000L) prChipTries = 0;
        if (prChipTries >= 3 || now - prChipAt < 4000L) return 0L;
        int[] sc = screen();
        Item chip = null;
        for (Item x : s.items) {
            if (x.edit || x.t.isEmpty() || x.r.top <= 0) continue;
            if (x.r.centerY() < sc[1] * 0.14f || x.r.centerY() > sc[1] * 0.31f || x.r.width() > sc[0] * 0.30f) continue;
            if (!x.isClk() && x.node == null) continue;
            if (Rules.prChipNet(x.t).equals(want)) { chip = x; break; }
        }
        if (chip == null) return 0L;
        prChipTries++;
        prChipAt = now;
        prChipLast = want;
        log("Filtre réseau : puce « " + Rules.clip(chip.t, 16) + " » touchée (" + (want.equals("tous") ? "retour à Tous" : "un seul réseau coché") + ")");
        setStatus("Filtre réseau : " + Rules.clip(chip.t, 16));
        clickWeb(chip);
        return 1600L;
    }

    private long xcScrollAt, xcViewAt;
    private boolean sitePageNow;     // v1.10.27 : le tour courant se joue sur la page du site (navigateur / WebView), pas dans X / Instagram / TikTok
    private String xPostUrl = "";   // v1.10.27 : derniere publication X ouverte (pour la rouvrir si « Vous l'avez deja dit »)
    private boolean xcDupSeen, xcReopened;
    // v1.10.35 : lecture fiable du commentaire X (fenetre stable, ordre de lecture, double lecture) et page de MA reponse (heure)
    private String xcSheetSig = "", xcReadPrev = "";
    private long xcSheetAt, xcDetailAt;
    private int xcWaitN;
    private boolean xcReadHigh;
    private final java.util.List<String> xcCand = new java.util.ArrayList<String>();

    private String xcAcct = "";                 // v1.10.36 : @compte de la tache (colonne COMPTE de la fenetre PR.SOCIAL) = le compte X qui doit publier
    private long xcMineClickAt;
    private int xcMineRetries;

    private void xcResetState() {
        xcSheetSig = ""; xcReadPrev = ""; xcSheetAt = 0L; xcDetailAt = 0L; xcWaitN = 0; xcReadHigh = false; xcCand.clear();
        xcMineClickAt = 0L; xcMineRetries = 0;
        xcAcct = "";      // le @compte est relu dans la fenetre de CHAQUE tache (chaque utilisateur a son compte ; rien n'est code en dur)
    }

    private String xcMyHandle() {
        return !xcAcct.isEmpty() ? xcAcct : prefs.xHandle().toLowerCase(Locale.ROOT);
    }

    /** @compte de la cellule du fil dont le texte est a l'index idx : le dernier « @xxx » seul AVANT le texte (sans remonter dans la cellule precedente, qui finit par « partager »). */
    private String xcCellHandle(Screen s, int idx) {
        for (int j = idx - 1; j >= 0 && j >= idx - 8; j--) {
            String t = s.items.get(j).t;
            if (t.equals("partager") || t.equals("share")) break;
            if (t.matches("@[a-z0-9_]{1,15}")) return t.substring(1);
        }
        return "";
    }

    /**
     * Ouvre une reponse du fil. D'abord un clic sur la CELLULE (ancetre cliquable) : aucun risque de toucher un #hashtag, une @mention ou un lien du texte.
     * Sinon (ou si force) un appui au DEBUT de la 1re ligne, jamais au milieu du texte.
     */
    private void xcOpenCell(Item it, boolean forceTap) {
        boolean ok = false;
        if (!forceTap && it.clk != null) {
            try { ok = it.clk.performAction(AccessibilityNodeInfo.ACTION_CLICK); } catch (Throwable ignored) { }
        }
        log("Clic « " + Rules.clip(it.t, 24) + " » " + (ok ? "(cellule)" : "(début du texte)") + " " + it.r.centerX() + "," + it.r.top);
        if (ok) { markAct(2200); return; }
        float px = it.r.left + Math.min(it.r.width() * 0.12f, 70f);
        float py = it.r.top + Math.min(it.r.height() * 0.25f, 40f);
        tap(px, py);
        markAct(2200);
    }

    /** Remplace le presse-papiers par un marqueur juste avant « copier » : si le collage donne le marqueur, la copie n'a pas abouti. */
    private void xcClipMark() {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("c", "turbo-copie-en-attente"));
        } catch (Throwable ignored) { }
    }

    /** v1.10.35 : page « Post » de MA reponse : un horodatage « 20:55 • 18 déc. 26 » egal a l'heure de maintenant (texte du post non expose par X). Retourne le texte ou null. */
    private String xcMyDetailStamp(Screen s) {
        java.util.Calendar c = java.util.Calendar.getInstance();
        int nowMin = c.get(java.util.Calendar.HOUR_OF_DAY) * 60 + c.get(java.util.Calendar.MINUTE);
        int nowDay = c.get(java.util.Calendar.DAY_OF_MONTH);
        for (Item x : s.items) {
            if (x.edit || x.r.top <= 0 || x.t.isEmpty()) continue;
            if (Rules.stampIsNow(x.t, nowMin, nowDay, 8)) return x.raw.isEmpty() ? x.t : x.raw;
        }
        return null;
    }
    private boolean xcHudHold;      // v1.10.26 : bloc flottant masque depuis « Répondre » (X) jusqu'au retour sur PR.SOCIAL
    private long xcHudHoldAt;
    private long hopUntil, lastHopAt;
    private boolean scanDown = true;
    private boolean prNoCap;        // v1.10.34 : la fiche PR.SOCIAL dit « Aucune capture d'écran n'est nécessaire » : jamais de preuve par capture
    private long tabGiveUpUntil;         // v1.10.33 : « Tâches » non reconnue apres 6 essais : on parcourt la page quand meme jusqu'a cette heure
    private int scanUpLeft;
    private int hopIdx;

    /** Lettres et chiffres seulement (apostrophes, ponctuation et espaces ignores) : comparaison tolerante des textes. */
    private static String alnumOnly(String t) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < t.length(); i++) { char c = t.charAt(i); if (Character.isLetterOrDigit(c)) b.append(c); }
        return b.toString();
    }

    /** v1.10.3 : appli X (PR.SOCIAL) : « Suivre » -> « Abonné », ou coeur « J'aime ». Jamais de repost / commentaire / partage. */
    private long stepX(Screen s) {
        igTicks++;
        igVisited = true;
        setPhase(2);
        intentLaunchedAt = 0L;
        waitingIg = false;
        long now = SystemClock.uptimeMillis();
        if (igSince == 0L) igSince = now;
        long age = now - igSince;
        if (followDone && needProof && !shotTaken && !failedLink && !abortTask) return stepShot();
        if (followDone || failedLink || abortTask) return goBack();
        for (Item x : s.items) {
            if (Rules.isXUnavailable(x.t)) {
                abortTask = true;
                log("X : compte / publication indisponible : tâche annulée (jamais « Le lien ne marche pas »)");
                return goBack();
            }
        }
        if (age > (curKind == 3 ? 75000L : 40000L)) {
            abortTask = true;
            log("X illisible après " + (curKind == 3 ? 75 : 40) + " s : tâche annulée");
            return goBack();
        }
        if (age >= 9000L) logSample("x", s);
        int[] sc = screen();
        if (curKind == 3) return stepXComment(s, now, age, sc);
        if (followClicked) {
            boolean done = false;
            if (curKind == 2) {
                // v1.10.22 : J'aime X VERIFIE : le coeur doit passer a « Aimé » (ou son texte changer) ; sinon un 2e essai, puis la tache est annulee
                for (Item x : s.items) {
                    if (x.r.top <= 0 || x.r.centerY() < sc[1] * 0.10f || x.r.centerY() > sc[1] * 0.92f) continue;
                    if (Rules.isXLiked(x.t)) { done = true; break; }
                }
                if (!done && now - ttClickAt > 1400L) {
                    boolean still = false;
                    for (Item x : s.items) {
                        if (x.r.top > 0 && x.t.equals(xLikeBtnText) && Math.abs(x.r.centerY() - xLikeBtnY) < sc[1] * 0.04f) { still = true; break; }
                    }
                    if (!still) done = true;
                }
                if (done) log("X : J'aime vérifié (le coeur a changé)");
                else if (now - ttClickAt > 5000L) {
                    if (xLikeRetries < 1) {
                        xLikeRetries++;
                        followClicked = false;
                        log("X : J'aime non confirmé : nouvel essai");
                        return 400;
                    }
                    abortTask = true;
                    log("X : J'aime non confirmé après 2 essais : tâche annulée");
                    return goBack();
                }
            } else {
                done = now - ttClickAt > 2200L;
                if (!done) for (Item x : s.items) if (Rules.isXFollowed(x.t) && x.r.top > 0) { done = true; break; }
            }
            if (done) {
                followDone = true;
                setPhase(3);
                setStatus("X : fait, retour à " + prefs.siteName() + "…");
                return 300;
            }
            return 300;
        }
        if (curKind == 2) {
            if (age < 2500L) { setStatus("X : j'attends que la publication se charge…"); return 300; }
            for (Item x : s.items) {
                if (Rules.isXLiked(x.t) && x.r.top > 0 && x.r.centerY() > sc[1] * 0.10f && x.r.centerY() < sc[1] * 0.92f) {
                    followDone = true;
                    log("X : publication déjà aimée");
                    return 300;
                }
            }
            Item h = null;
            for (Item x : s.items) {
                if (!Rules.isXLikeBtn(x.t) || x.r.top <= 0) continue;
                if (x.r.centerY() < sc[1] * 0.12f || x.r.centerY() > sc[1] * 0.92f) continue;
                if (h == null || x.r.top < h.r.top) h = x;
            }
            if (h != null) {
                if (!igStable(h)) { setStatus("X : j'attends que la publication arrête de bouger…"); return 250; }
                xLikeBtnText = h.t;
                xLikeBtnY = h.r.centerY();
                click(h);
                followClicked = true;
                ttClickAt = now;
                log("X : J'aime (coeur)");
                setStatus("X : J'aime");
                return 800;
            }
            setStatus("X : recherche du coeur…");
            return 500;
        }
        for (Item x : s.items) {
            if (Rules.isXFollowed(x.t) && x.r.top > 0 && x.r.centerY() > sc[1] * 0.08f && x.r.centerY() < sc[1] * 0.6f && x.r.width() >= sc[0] * 0.05f) {
                followDone = true;
                setPhase(3);
                setStatus("X : déjà abonné, retour à " + prefs.siteName() + "…");
                return 300;
            }
        }
        Item f = null;
        for (Item x : s.items) {
            if (!Rules.isXFollowBtn(x.t) || x.r.top <= 0) continue;
            if (x.r.centerY() < sc[1] * 0.10f || x.r.centerY() > sc[1] * 0.70f) continue;
            if (x.r.width() < sc[0] * 0.05f) continue;
            if (f == null || x.r.top < f.r.top) f = x;
        }
        if (f != null) {
            if (age < 2000L || !igStable(f)) { setStatus("X : j'attends que le profil arrête de bouger…"); return 250; }
            click(f);
            followClicked = true;
            ttClickAt = now;
            log("X : Suivre" + (!taskHandle.isEmpty() ? " @" + taskHandle : ""));
            setStatus("X : Suivre" + (!taskHandle.isEmpty() ? " @" + taskHandle : ""));
            return 800;
        }
        setStatus("X : j'attends le profil…");
        return 500;
    }

    /** v1.10.3 : appli Facebook (TurboAbonnes) : « Suivre » (si fenetre d'options : « Favoris »), puis capture du profil. Jamais « Ne plus suivre ». */
    private long stepFacebook(Screen s) {
        igTicks++;
        igVisited = true;
        setPhase(2);
        intentLaunchedAt = 0L;
        waitingIg = false;
        long now = SystemClock.uptimeMillis();
        if (igSince == 0L) igSince = now;
        long age = now - igSince;
        // v1.10.24 : fenetre « Paramètres de suivi » / « Dans votre fil : Par défaut, Favoris, Ne plus suivre » : elle n'existe QUE pour un profil
        // deja suivi (souvent ouverte par un 2e appui sur « Suivi(e) »). Le suivi est donc acquis : on la ferme par Retour, sans rien toucher dedans
        // (jamais « Ne plus suivre », jamais « Favoris »), puis la capture du profil est prise une fois la fenetre fermee.
        boolean optSheet = false;
        for (Item x : s.items) if (Rules.isFbOptionsSheet(x.t)) { optSheet = true; break; }
        if (optSheet && !failedLink && !abortTask) {
            if (!followDone) { followDone = true; setPhase(3); }
            if (fbSheetBacks < 5) {
                fbSheetBacks++;
                log("Facebook : fenêtre d'options de suivi (profil déjà suivi) : fermée par Retour (" + fbSheetBacks + "/5), rien touché dedans");
                setStatus("Facebook : suivi acquis, je ferme la fenêtre d'options…");
                performGlobalAction(GLOBAL_ACTION_BACK);
                markAct(1500);
                return 1100;
            }
        }
        if (followDone && needProof && !shotTaken && !failedLink && !abortTask) return stepShot();
        if (followDone || failedLink || abortTask) return goBack();
        for (Item x : s.items) {
            if (Rules.isFbUnavailable(x.t)) {
                abortTask = true;
                log("Facebook : page indisponible : tâche annulée (jamais « Le lien ne marche pas »)");
                return goBack();
            }
        }
        if (age > 45000L) {
            abortTask = true;
            log("Facebook illisible après 45 s : tâche annulée");
            return goBack();
        }
        if (age >= 9000L) logSample("facebook", s);
        int[] sc = screen();
        Item done = null;
        for (Item x : s.items) {
            if (!Rules.isFbFollowed(x.t) || x.r.top <= 0) continue;
            if (x.r.centerY() < sc[1] * 0.12f || x.r.centerY() > sc[1] * 0.72f) continue;
            if (x.r.width() < sc[0] * 0.12f) continue;
            done = x;
            break;
        }
        if (done != null) {
            if (followClicked && now - ttClickAt < 1500L) { setStatus("Facebook : j'attends l'affichage de « " + Rules.clip(done.raw, 12) + " »…"); return 300; }
            followDone = true;
            setPhase(3);
            log("Facebook : « " + Rules.clip(done.raw, 14) + " » affiché : " + (needProof ? "capture du profil" : "retour"));
            setStatus("Facebook : fait, " + (needProof ? "capture du profil…" : "retour à " + prefs.siteName() + "…"));
            return 400;
        }
        Item f = null;
        for (Item x : s.items) {
            if (!Rules.isFbFollowBtn(x.t) || x.r.top <= 0) continue;
            if (x.r.width() < sc[0] * 0.45f) continue;                       // les petits « Suivre » = suggestions : jamais
            if (x.r.centerY() < sc[1] * 0.12f || x.r.centerY() > sc[1] * 0.80f) continue;
            if (f == null || x.r.width() > f.r.width()) f = x;
        }
        if (f == null) {
            // v1.10.17 : Page / profil avec « Suivre » a cote de « Appeler maintenant » / « Message » (Katana, Lite) : bouton de 22 a 45 % de la largeur, dans l'en-tete, le plus haut
            for (Item x : s.items) {
                if (!Rules.isFbFollowBtn(x.t) || x.r.top <= 0) continue;
                if (x.r.width() < sc[0] * 0.22f) continue;
                if (x.r.centerY() < sc[1] * 0.12f || x.r.centerY() > sc[1] * 0.66f) continue;
                if (f == null || x.r.top < f.r.top) f = x;
            }
        }
        if (f != null) {
            if (followClicked && now - ttClickAt < 6000L) { setStatus("Facebook : j'attends le résultat…"); return 400; }
            if (followClicked) {
                followRetries++;
                if (followRetries >= 3) { abortTask = true; log("Facebook : Suivre sans effet après 3 essais : tâche annulée (pas de vérification)"); pushEvent("Facebook : suivre sans effet, annulé"); return 400; }
            }
            if (age < 2000L || !igStable(f)) { setStatus("Facebook : j'attends que le profil arrête de bouger…"); return 250; }
            click(f);
            followClicked = true;
            ttClickAt = now;
            log("Facebook : Suivre");
            setStatus("Facebook : Suivre");
            return 900;
        }
        // v1.10.12 : « Pas de bouton Suivre ? Appuie sur ··· puis Suivre » (profil personnel) : on ouvre le menu « ··· » puis on touche « Suivre »
        if (fbMoreTries > 0 && now - fbMoreAt < 15000L) {
            Item mf = null;
            boolean menuOpen = false;
            for (Item x : s.items) {
                if (x.t.startsWith("bloquer") || x.t.startsWith("signaler") || x.t.contains("copier le lien") || x.t.startsWith("block") || x.t.startsWith("report")
                        || x.t.contains("copy link") || x.t.startsWith("ne plus suivre") || x.t.startsWith("unfollow")) { menuOpen = true; break; }
            }
            for (Item x : s.items) {
                if (!menuOpen) break;                                           // menu pas ouvert : jamais le « Suivre » des suggestions
                if (x.edit || x.r.top <= 0 || !Rules.isFbMenuFollow(x.t)) continue;
                if (x.r.centerY() < sc[1] * 0.30f || x.r.centerY() > sc[1] * 0.97f || x.r.width() < sc[0] * 0.45f) continue;   // lignes du menu : pleine largeur
                if (mf == null || x.r.top > mf.r.top) mf = x;
            }
            if (mf != null && fbMenuClicks < 3) {
                fbMenuClicks++;
                click(mf);
                followClicked = true;
                ttClickAt = now;
                log("Facebook : menu « ··· » → « " + Rules.clip(mf.raw, 20) + " »");
                setStatus("Facebook : Suivre (menu)");
                return 1000;
            }
        }
        if (age > 6000L && fbMoreTries < 3 && now - fbMoreAt > 5000L) {
            Item more = null;
            for (Item x : s.items) {
                if (x.edit || x.r.top <= 0 || !Rules.isFbMoreBtn(x.t)) continue;
                if (x.r.centerY() < sc[1] * 0.05f || x.r.centerY() > sc[1] * 0.62f || x.r.width() > sc[0] * 0.30f) continue;
                if (more == null || Math.abs(x.r.centerY() - sc[1] * 0.45f) < Math.abs(more.r.centerY() - sc[1] * 0.45f)) more = x;
            }
            if (more != null) {
                fbMoreTries++;
                fbMoreAt = now;
                fbMenuClicks = 0;
                click(more);
                log("Facebook : pas de bouton « Suivre » : menu « " + Rules.clip(more.raw, 14) + " » (" + fbMoreTries + "/3)");
                setStatus("Facebook : menu « ··· »");
                return 1200;
            }
            if (age > 9000L) logSample("facebook-sans-suivre", s);
        }
        setStatus("Facebook : j'attends le profil…");
        return 500;
    }

    private int fbFavTries, fbSheetBacks, fbMoreTries, fbMenuClicks;
    private long fbMoreAt;

    private int stabY = -1;
    private long stabSince;

    /** Le bouton a-t-il cesse de bouger (profil en chargement : la page monte / descend) ? Stable = meme hauteur >= 0,8 s. */
    private boolean igStable(Item t) {
        long n = SystemClock.uptimeMillis();
        int y = t.r.centerY();
        if (stabY < 0 || Math.abs(y - stabY) > 8) { stabY = y; stabSince = n; return false; }
        return n - stabSince >= 800L;
    }

    private long stepInstagram(Screen s) {
        igTicks++;
        igVisited = true;
        setPhase(2);
        intentLaunchedAt = 0L;   // Instagram est bien au premier plan
        waitingIg = false;
        long nowIg = SystemClock.uptimeMillis();
        if (igSince == 0L) igSince = nowIg;
        long igAge = nowIg - igSince;
        if (s.has(BLOCKED)) {
            stopInternal("Instagram a limité l'action (réessayez plus tard, baissez la limite/jour)");
            return 1000;
        }
        if (abortTask && !abortDumped) { abortDumped = true; autoDump("Instagram : tâche abandonnée (écran Instagram)"); }
        if (followDone && needProof && !shotTaken && !failedLink && !abortTask) return stepShot();
        if (followDone || failedLink || abortTask) return goBack();
        if (s.has(UNAVAIL)) {
            if (!curLinkKey.isEmpty()) badLinks.add(curLinkKey);
            abortTask = true;
            log("Profil/publication indisponible : tâche annulée (jamais « Le lien ne marche pas »)");
            return goBack();
        }
        // v1.10.42 : profil restreint (« Vous devez avoir au moins 20 ans pour voir ce profil ») : tache impossible, retour tout de suite (avant : 30 s d'attente puis blocage)
        if (s.has(RESTRICTED)) {
            if (!curLinkKey.isEmpty()) badLinks.add(curLinkKey);
            abortTask = true;
            log("Profil restreint (âge minimum / accès limité) : tâche laissée, retour (jamais « Le lien ne marche pas »)");
            pushEvent("Profil restreint : tâche laissée");
            return goBack();
        }
        if (curKind == 2) return stepInstagramLike(s);
        if (curKind == 3) return stepInstagramComment(s);

        // v1.10.42 : feuille « Connaissez-vous X ? » (apres « Suivre ») : on CONFIRME avec « Suivre quand même », JAMAIS « Annuler »
        for (Item x : s.items) {
            if (x.t.isEmpty() || x.r.top <= 0 || !Rules.isFollowAnyway(x.t)) continue;
            if (nowIg - lastExamineAt > 1200L) {
                lastExamineAt = nowIg;
                log("« Connaissez-vous… ? » : Suivre quand même");
                click(x);
                followClicked = true;
                igClickAt = nowIg;
                setStatus("Instagram : Suivre quand même (confirmation)");
                return 700;
            }
            return 350;
        }

        // v1.10.32 : page / fenetre d'ABONNEMENT PAYANT ouverte par erreur (« S'abonner ») : OK, retour au profil, puis « Suivre »
        long subWait = igSubscribeRecovery(s, nowIg);
        if (subWait > 0) return subWait;
        Item f = null;
        boolean examine = s.has(EXAMINE);
        for (Item x : s.items) {
            if (!Rules.isFollowBtn(x.t) || x.r.top <= 0) continue;
            if (Rules.isSubscribeWord(x.t) && !examine) {
                if (igSubTrap) continue;                                       // deja piege une fois : jamais plus « S'abonner » sur ce profil
                if (suivreOnSameRow(s, x)) continue;                           // « Suivre » est sur la meme ligne : c'est lui le vrai bouton
            }
            if (examine) { if (f == null || x.r.top > f.r.top) f = x; }      // fenetre « Examinez ce compte » : le gros bouton Suivre du BAS (jamais « Annuler »)
            else if (f == null || x.r.top < f.r.top) f = x;
        }
        boolean followed = s.has(FOLLOWED) && !examine;
        if (followed) {
            // Deja suivi (ou demande envoyee) : on ne touche JAMAIS un bouton « Suivre » restant (ce sont les suggestions)
            followDone = true;
            setPhase(3);
            setStatus(followClicked ? "Abonnement effectué, retour à " + prefs.siteName() + "…"
                    : "Déjà suivi, retour à " + prefs.siteName() + "…");
            return 300 + rnd.nextInt(300);
        }
        if (examine && f != null) {
            // « Examinez ce compte avant de le suivre » : on touche son bouton Suivre chaque fois qu'elle apparait (anti-double appui 1,2 s)
            if (!igStable(f)) { setStatus("Instagram : j'attends que la fenêtre se stabilise…"); return 250; }
            if (nowIg - lastExamineAt > 1200L) {
                lastExamineAt = nowIg;
                log("« Examinez ce compte » : Suivre");
                click(f);
                followClicked = true;
                igClickAt = nowIg;
                setStatus("Instagram : Suivre (fenêtre « Examinez ce compte »)");
                return 600;
            }
            return 350;
        }
        if (f != null && !followClicked) {
            if (igAge < 1500L || !igStable(f)) { setStatus("Instagram : j'attends que le profil arrête de bouger…"); return 250; }
            click(f);
            followClicked = true;
            igClickAt = nowIg;
            setStatus("Instagram : Suivre" + (pr && !taskHandle.isEmpty() ? " @" + taskHandle : ""));
            return 700 + rnd.nextInt(400);
        }
        if (f != null && followClicked) {
            // v1.10.31 : on laisse 6 s a Instagram pour afficher « Abonné(e) » ; JAMAIS de « Vérifier » si le bouton Suivre est toujours la
            if (nowIg - igClickAt < 6000L) { setStatus("Instagram : j'attends que le suivi s'affiche…"); return 400; }
            followRetries++;
            if (followRetries < 2) { followClicked = false; log("Suivre : sans effet après 6 s, nouvel appui"); }
            else {
                logSample("instagram", s);
                abortTask = true;
                log("Suivre : sans effet après 2 essais : tâche annulée (pas de vérification)");
                pushEvent("Suivre sans effet : tâche annulée");
            }
            return 700;
        }
        if (igAge >= 8000) logSample("instagram", s);
        if (igAge > 30000) {
            abortTask = true;
            log("Profil Instagram illisible après 30 s : tâche annulée");
        }
        return 800;
    }

    /** Un bouton « Suivre » (ou equivalent, jamais « S'abonner ») est sur la meme ligne que ce « S'abonner » : profil de createur (abonnement payant a cote). */
    private boolean suivreOnSameRow(Screen s, Item sub) {
        for (Item y : s.items) {
            if (y == sub || y.t.isEmpty() || y.r.top <= 0) continue;
            if (!Rules.isFollowBtn(y.t) || Rules.isSubscribeWord(y.t)) continue;
            if (Math.abs(y.r.centerY() - sub.r.centerY()) <= Math.max(70, sub.r.height())) return true;
        }
        return false;
    }

    /**
     * v1.10.32 : « S'abonner » a ouvert l'abonnement PAYANT (page « Abonnement à… », « Essai gratuit pendant 14 jours », erreur Google Play « Code d'erreur : 4 »).
     * Decision : « OK » sur l'erreur, sinon Retour ; on revient au profil, on note le piege (plus jamais « S'abonner ») et on touche « Suivre ».
     * Retourne un delai (> 0) si une action a ete faite ou si on attend, 0 si l'ecran n'est pas cette page.
     */
    private long igSubscribeRecovery(Screen s, long nowIg) {
        boolean err = false, sub = false;
        int subN = 0;
        Item ok = null;
        for (Item x : s.items) {
            if (x.t.isEmpty()) continue;
            if (Rules.isIgSubError(x.t)) err = true;
            if (Rules.isIgSubPage(x.t) && ++subN >= 2) sub = true;        // 2 textes au moins : une bio qui dit « contenu exclusif » ne suffit pas
            if ((x.t.equals("ok") || x.t.equals("d'accord")) && x.r.top > 0 && ok == null) ok = x;
        }
        if (!sub && !(err && ok != null)) return 0L;
        if (!igSubTrap) {
            igSubTrap = true;
            followClicked = false;
            followRetries = 0;
            log("Abonnement payant ouvert par erreur (« S'abonner ») : retour au profil puis « Suivre »");
            pushEvent("Abonnement payant ouvert : retour, puis Suivre");
        }
        if (nowIg - igSubAt < 900L) return 300;
        igSubAt = nowIg;
        igSubBacks++;
        if (igSubBacks > 6) {
            abortTask = true;
            log("Abonnement payant : impossible de revenir au profil après 6 essais, tâche annulée");
            return 600;
        }
        if (err && ok != null) {
            setStatus("Instagram : erreur d'abonnement, « OK »");
            click(ok);
            return 900;
        }
        setStatus("Instagram : page d'abonnement, retour au profil");
        performGlobalAction(GLOBAL_ACTION_BACK);
        markAct(1500);
        return 1000;
    }

    /**
     * Coeur du POST : celui qui est dans la barre d'actions (a cote de « Commenter » / « Partager »...),
     * jamais le coeur d'un commentaire. liked=false -> coeur « J'aime », liked=true -> « Je n'aime plus ».
     */
    private Item postHeart(Screen s, boolean liked) {
        int[] sc = screen();
        float w = sc[0];
        Item best = null;
        for (Item x : s.items) {
            if (x.r.top <= 0) continue;
            boolean match = liked ? Rules.isLikedIg(x.t) : Rules.isLikeBtn(x.t);
            if (!match) continue;
            boolean bar = false;
            for (Item y : s.items) {
                if (y == x || y.t.isEmpty()) continue;
                String t = y.t;
                if (!(t.startsWith("commenter") || t.startsWith("partager") || t.startsWith("envoyer") || t.startsWith("comment")
                        || t.startsWith("share") || t.startsWith("repartager"))) continue;
                boolean sameRow = Math.abs(y.r.centerY() - x.r.centerY()) <= 120;
                boolean sameCol = Math.abs(y.r.centerX() - x.r.centerX()) <= 90 && Math.abs(y.r.centerY() - x.r.centerY()) <= 420;
                if (sameRow || sameCol) { bar = true; break; }
            }
            if (!bar) continue;
            if (best == null || x.r.top < best.r.top) best = x;
        }
        if (best == null && !liked) {
            // Repli : aucun coeur « barre d'actions » reconnu -> le coeur le plus HAUT sous l'entete (les commentaires sont plus bas)
            int minTop = Math.round(sc[1] * 0.12f);
            for (Item x : s.items) {
                if (!Rules.isLikeBtn(x.t) || x.r.top <= minTop) continue;
                if (best == null || x.r.top < best.r.top) best = x;
            }
        }
        if (!liked) {
            heartGuess = false;
            if (best == null) { best = guessHeart(s); heartGuess = best != null; }
        }
        if (best != null && !liked) log("Coeur du post" + (heartGuess ? " (deviné à côté de « Commenter »)" : "") + " : " + best.r.centerX() + "," + best.r.centerY());
        return best;
    }

    private boolean heartGuess;          // v1.10.41 : coeur trouve par sa position (sans libelle) : etat inconnu, un seul appui
    private int igFindScrolls;

    /** Reel / photo : « Commenter » est visible mais aucun coeur ne porte de libelle : le coeur est l'icone juste AU-DESSUS (reel, colonne de droite) ou juste A GAUCHE (barre sous la photo). */
    private Item guessHeart(Screen s) {
        int[] sc = screen();
        Item cm = null;
        for (Item x : s.items) {
            if (x.r.top <= sc[1] * 0.10f || x.t.isEmpty() || !Rules.isCommentBtn(x.t)) continue;
            if (cm == null || x.r.top < cm.r.top) cm = x;
        }
        if (cm == null) return null;
        boolean reel = cm.r.centerX() > sc[0] * 0.70f;
        Item best = null;
        for (Item y : s.items) {
            if (y == cm || y.edit || y.r.top <= 0 || y.r.width() > sc[0] * 0.30f) continue;
            boolean okText = y.t.isEmpty() || Rules.isLikeBtn(y.t);       // jamais un coeur deja aime (« Je n'aime plus ») : un appui le RETIRERAIT
            if (!okText || !y.isClk()) continue;
            int dy = cm.r.centerY() - y.r.centerY(), dx = cm.r.centerX() - y.r.centerX();
            if (reel) {
                if (Math.abs(dx) > 90 || dy < 60 || dy > 320) continue;                        // colonne de droite : au-dessus de « Commenter »
                if (best == null || y.r.centerY() > best.r.centerY()) best = y;               // le plus proche (le coeur est juste au-dessus)
            } else {
                if (Math.abs(dy) > 70 || dx < 40 || dx > 330) continue;                        // barre sous la photo : a gauche de « Commenter »
                if (best == null || y.r.centerX() > best.r.centerX()) best = y;
            }
        }
        return best;
    }

    /** Publication Instagram : appuie sur le coeur (une seule fois) puis retourne. */
    private boolean igRetryTap;          // 2e appui autorise : le 1er n'a pas pris (cœur blanc lu / compteur inchangé)
    private boolean likeTapped;          // v1.10.43 : le coeur a deja ete touche pour CETTE tache (reste vrai si on rouvre le lien apres une verification ratee)
    private int igCountBefore = -1;      // compteur de J'aime lu AVANT l'appui
    private long igHeartSeenAt;          // premiere fois que le coeur est vu pendant cette visite

    private void igHeartReset() { igCountBefore = -1; igHeartSeenAt = 0L; igRetryTap = false; }

    /** Dernier nombre d'un texte normalise : « j'aime, 53 » -> 53, « 3 653 » -> 3653 ; -1 si aucun ou arrondi (« 1,2 k »). */
    static int parseCountText(String t) {
        if (t == null) return -1;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d[\\d\\s.,\u202f\u00a0]*)\\s*([km])?\\s*$").matcher(t);
        if (!m.find()) return -1;
        String num = m.group(1).replaceAll("[\\s\u202f\u00a0]", "");
        try {
            if (m.group(2) != null) return -1;                      // « 12,3 k » : arrondi, un J'aime de plus ne se voit pas
            return Integer.parseInt(num.replaceAll("[.,]", ""));
        } catch (Exception e) { return -1; }
    }

    /** Compteur de J'aime du coeur : dans son libelle (« J'aime, 53 ») ou le texte-nombre juste dessous (reel). -1 = illisible. */
    private int heartCount(Screen s, Item h) {
        int c = parseCountText(h.t);
        if (c >= 0) return c;
        Item best = null;
        for (Item x : s.items) {
            if (x == h || x.r.top <= 0 || !Rules.isCountText(x.t)) continue;
            int dy = x.r.centerY() - h.r.centerY(), dx = Math.abs(x.r.centerX() - h.r.centerX());
            if (dx > 110 || dy <= 0 || dy > 200) continue;
            if (best == null || dy < best.r.centerY() - h.r.centerY()) best = x;
        }
        return best == null ? -1 : parseCountText(best.t);
    }

    private long stepInstagramLike(Screen s) {
        long nowL = SystemClock.uptimeMillis();
        Item h = postHeart(s, false);       // coeur du post pas encore aime
        Item likedItem = postHeart(s, true); // coeur du post deja aime
        boolean liked = likedItem != null || (h == null && s.has(LIKED));
        if (liked && (followClicked || h == null || (heartGuess && likedItem != null))) {
            followDone = true;
            setStatus("Like effectué, retour à TurboAbonnes…");
            return 300 + rnd.nextInt(300);
        }
        // v1.10.43 : le libelle du coeur ne change pas toujours apres le J'aime (« J'aime » reste) -> on lit AUSSI la couleur (rouge) et le compteur (+1) ;
        // un 2e appui n'est donne que si le coeur est POSITIVEMENT reste blanc / le compteur n'a pas bouge, jamais sur un etat illisible (il RETIRERAIT le J'aime)
        int cnt = -1, st = 0;
        if (h != null) {
            if (igHeartSeenAt == 0L) igHeartSeenAt = nowL;
            cnt = heartCount(s, h);
            if (!followClicked && cnt >= 0) igCountBefore = cnt;
            ttRequest(h.r, nowL);
            if (ttSampleAt > Math.max(igHeartSeenAt, igClickAt)) st = ttSampleState;
        }
        boolean likedNow = st == 2 || (followClicked && igCountBefore >= 0 && cnt > igCountBefore);
        if (h != null && !followClicked) {
            if (st == 2) {
                followDone = true;
                log("J'aime : cœur déjà rouge, aucun appui : retour à " + prefs.siteName() + " pour vérifier");
                return 300;
            }
            if ((nowL - igSince) < 1500L || !igStable(h)) { setStatus("Instagram : j'attends que la publication arrête de bouger…"); return 250; }
            if (st == 0 && ttColorSupported() && nowL - igHeartSeenAt < (likeTapped ? 3500L : 2000L)) { setStatus("Instagram : lecture de la couleur du cœur…"); return 250; }
            if (likeTapped && st != 1 && !igRetryTap) {
                // deja touche pour cette tache et le coeur n'est pas positivement blanc : un appui le retirerait peut-etre
                followDone = true;
                log("J'aime : cœur déjà touché pour cette tâche (état illisible), aucun nouvel appui : retour à " + prefs.siteName() + " pour vérifier");
                return 300;
            }
            click(h);
            followClicked = true;
            likeTapped = true;
            igRetryTap = false;
            igClickAt = SystemClock.uptimeMillis();
            setStatus("Instagram : J'aime");
            return 700 + rnd.nextInt(400);
        }
        if (h != null && followClicked) {
            long el = nowL - igClickAt;
            if (likedNow) {
                followDone = true;
                log("J'aime : confirmé (" + (st == 2 ? "cœur rouge" : "compteur " + igCountBefore + " → " + cnt) + "), retour à " + prefs.siteName() + " pour vérifier");
                return 300;
            }
            if (el < 2500L) { setStatus("Instagram : j'attends que le J'aime s'affiche…"); return 400; }
            boolean notMoved = st == 1 || (st == 0 && igCountBefore >= 0 && cnt == igCountBefore);   // blanc lu, ou compteur identique : le J'aime n'a pas pris
            if (!notMoved) {
                // etat illisible (libelle fixe, pas de compteur, pas de couleur) : UN SEUL appui, la verification du site decide
                if (el < ((heartGuess || !ttColorSupported()) ? 2500L : 4500L)) { setStatus("Instagram : j'attends que le J'aime s'affiche…"); return 400; }
                followDone = true;
                log("J'aime : état du cœur illisible, un seul appui fait : retour à " + prefs.siteName() + " pour vérifier");
                return 300;
            }
            if (el < 4500L) { setStatus("Instagram : j'attends que le J'aime s'affiche…"); return 400; }
            followRetries++;
            if (followRetries < 2) { followClicked = false; igRetryTap = true; log("J'aime : sans effet après 4,5 s (" + (st == 1 ? "cœur blanc" : "compteur inchangé") + "), nouvel appui"); }
            else {
                abortTask = true;
                log("J'aime : sans effet après 2 essais : tâche annulée (pas de vérification)");
                pushEvent("J'aime sans effet : tâche annulée");
            }
            return 700;
        }
        long igAgeL = SystemClock.uptimeMillis() - igSince;
        if (h == null && !followClicked) {
            int[] sc = screen();
            boolean reel = false;
            for (Item x : s.items) if (x.r.top > 0 && !x.t.isEmpty() && Rules.isCommentBtn(x.t) && x.r.centerX() > sc[0] * 0.70f) { reel = true; break; }
            // photo dont la barre d'actions est sous le bord de l'ecran : on descend un peu (jamais sur un reel : le glissement changerait de video)
            if (!reel && igAgeL >= 3500L && igAgeL < 16000L && igFindScrolls < 4 && SystemClock.uptimeMillis() - igFindAt >= 1700L) {
                igFindAt = SystemClock.uptimeMillis();
                igFindScrolls++;
                setStatus("Instagram : je descends pour trouver le coeur…");
                swipe(sc[0] * 0.5f, sc[1] * 0.74f, sc[0] * 0.5f, sc[1] * 0.40f);
                return 900;
            }
            // dernier recours : double appui sur la publication (Instagram ne retire JAMAIS un J'aime par double appui)
            if (igAgeL >= 14000L && !igDoubleTapped) {
                igDoubleTapped = true;
                doubleTapForce(sc[0] * 0.5f, sc[1] * (reel ? 0.45f : 0.36f));
                log("J'aime : coeur introuvable, double appui sur la publication");
                pushEvent("J'aime : double appui");
                igClickAt = SystemClock.uptimeMillis();
                return 1200;
            }
            if (igDoubleTapped && SystemClock.uptimeMillis() - igClickAt >= 2500L) {
                followDone = true;
                log("J'aime : double appui fait, retour à " + prefs.siteName() + " pour vérifier");
                return 300;
            }
        }
        if (igAgeL >= 8000) logSample("instagram", s);
        if (igAgeL > 30000) {
            abortTask = true;
            log("Publication Instagram illisible après 30 s : tâche annulée");
        }
        return 800;
    }

    private long igFindAt;
    private boolean igDoubleTapped;


    // =====================================================================
    //  v1.6.0 : preuve par capture d'ecran, selecteur de photos, commentaires
    // =====================================================================

    /** Feuille de preuve : Instagram -> capture -> « Ajouter une capture » -> selecteur -> « Envoyer pour verification ». */
    private long stepProof(Screen s, Item add, Item send, Item att) {
        long now = SystemClock.uptimeMillis();
        idleTicks = 0;
        noRowTicks = 0;
        int k = s.kind();
        if (k != 0) curKind = k;
        for (Item x : s.items) {
            if (!x.edit && Rules.isSendFailed(x.t)) {
                // v1.10.20 : message rouge « L'envoi a échoué… » : on ne réessaie pas, « Annuler la tâche »
                if (!unknownLogged) { unknownLogged = true; log("Envoi de la capture échoué (« " + Rules.clip(x.raw, 40) + " ») : annulation (« Annuler la tâche »)"); pushEvent("Envoi échoué : tâche annulée"); }
                return abandonTask(s, "envoi de la capture échoué");
            }
        }
        if (s.has(OTHER_LINK) && !s.has(LINK)) { prefs.statAdd(Prefs.ST_SKIP); return hardCancel(s, "autre réseau (TikTok, YouTube…) : non pris en charge"); }
        if (curKind == 0 && prSheetIsXComment(s)) curKind = 3;
        if (curKind == 0) return cancelTask(s, "tâche inconnue (capture)");
        grabReward(s);
        if (!needProof) { logSample("preuve", s); }
        if (!needProof) { needProof = true; log("Tâche avec capture d'écran requise"); pushEvent("Capture d'écran requise"); }
        if (curKind == 0 && prSheetIsXComment(s)) curKind = 3;
        if (abortTask) return cancelTask(s, "Instagram n'a pas répondu");
        if (pr && curKind == 3 && !followDone) { long xr = xcPrepare(s); if (xr > 0) return xr; }
        if (followDone && !igVisited) { followDone = false; log("Capture : Instagram pas encore ouvert pour cette tâche"); }
        if (!followDone || !igVisited) {
            if (att == null) return openLink(s);          // 1) lien -> Instagram (action + capture la-bas)
        }
        if (!shotTaken && att == null) {
            // retour sans capture (ne devrait pas arriver) : on refait le reseau, 2 fois au plus, puis decision : annulation de la tache
            proofNoShot++;
            if (proofNoShot > 2) return cancelTask(s, "capture d'écran jamais prise après 2 retours");
            followDone = false;
            log("Retour sans capture : on rouvre le réseau (" + proofNoShot + "/2)");
            return openLink(s);
        }
        setPhase(3);
        if (now - proofLogAt > 6000L) {
            proofLogAt = now;
            log("Preuve : followDone=" + followDone + " capture=" + shotTaken + " ajouter=" + (add != null) + " jointe=" + (att != null) + " envoyer=" + (send != null) + " essais=" + addTries + "/" + sendTries);
        }
        if (att != null) {
            // capture jointe (« Appuie pour changer ») -> « Envoyer pour vérification »
            picking = false;
            if (staleTries < 2 && now - staleAt > 5000L) {
                // v1.10.13 : si le nom du fichier joint (« Screenshot_2026-12-16-05-54-52… ») est horodate et vieux de plus de 8 min, ce n'est pas la capture qu'on vient de prendre
                long st = -1L;
                for (Item x : s.items) {
                    if (x.t.isEmpty() || x.edit) continue;
                    long v = Rules.parseShotStamp(x.t);
                    if (v > 0) { st = v; break; }
                }
                if (st > 0 && Math.abs(System.currentTimeMillis() - st) > 480000L) {
                    staleTries++;
                    staleAt = now;
                    Item chg = null;
                    for (Item x : s.items) if (x.t.equals("changer") && !x.edit && x.r.top > 0) { chg = x; break; }
                    if (chg == null) chg = att;
                    log("Capture jointe trop ancienne (" + ((System.currentTimeMillis() - st) / 60000L) + " min) : je rechoisis la plus récente (" + staleTries + "/2)");
                    pickTapped = false; pickOk = 0; pickTaps = 0;
                    picking = true;
                    pickAt = now;
                    clickWeb(chg);
                    markAct(3000);
                    return 900;
                }
            }
            if (send == null || !btnSafe(send)) {
                // le bouton est sous la ligne de flottaison, cache en partie sous la barre Android, ou au-dessus : on fait defiler la fenetre
                setStatus("Capture jointe : je cherche « Envoyer pour vérification »…");
                if (now - proofScrollAt > 1300L) {
                    proofScrollAt = now;
                    proofScrolls++;
                    int[] sw = screen();
                    if (send != null) scrollTowardsButton(send);
                    else if ((proofScrolls / 4) % 2 == 0) swipe(sw[0] * 0.5f, sw[1] * 0.78f, sw[0] * 0.5f, sw[1] * 0.42f);
                    else swipe(sw[0] * 0.5f, sw[1] * 0.42f, sw[0] * 0.5f, sw[1] * 0.78f);
                }
                return 600;
            }
            proofScrolls = 0;
            if (prefs.testMode()) { stopInternal("mode test : capture jointe, « Envoyer » non touché"); return 1000; }
            sendTries++;
            if (sendTries > 5) return cancelTask(s, "envoi de la capture sans résultat");
            setStatus("Envoyer pour vérification (essai " + sendTries + "/5)");
            clickWeb(send);
            if (guardBlocked) { sendTries--; return 500; }
            markAct(6000);
            return 700;
        }
        if (picking && now - pickAt < 7000) {
            setStatus("Sélecteur de photos : choix de la capture…");
            return 500;
        }
        if (add == null || !btnSafe(add)) {
            setStatus("Preuve : je cherche « Ajouter une capture »…");
            if (now - proofScrollAt > 1500L) {
                proofScrollAt = now;
                proofScrolls++;
                int[] sw = screen();
                boolean down = (proofScrolls / 3) % 2 == 0;
                if (add != null) scrollTowardsButton(add);
                else if (down) swipe(sw[0] * 0.5f, sw[1] * 0.78f, sw[0] * 0.5f, sw[1] * 0.42f);
                else swipe(sw[0] * 0.5f, sw[1] * 0.42f, sw[0] * 0.5f, sw[1] * 0.78f);
            }
            return 700;
        }
        addTries++;
        if (addTries > 6) return cancelTask(s, "ajout de la capture impossible");
        setStatus("Ajouter une capture (essai " + addTries + "/6)");
        pickTapped = false; pickOk = 0; pickTaps = 0;
        clickWeb(add);
        if (guardBlocked) { addTries--; return 500; }
        picking = true;
        pickAt = now;
        markAct(3000);
        return 900;
    }

    /** v1.10.12 : bouton entierement dans la zone tactile de la page (ni sous la barre de navigation Android, ni sous l'entete du navigateur). */
    private boolean btnSafe(Item it) {
        int[] sc = screen();
        return it.r.centerY() >= sc[1] * 0.10f && it.r.centerY() <= sc[1] * 0.90f && it.r.bottom <= sc[1] * 0.935f;
    }

    /** Fait defiler la fenetre de tache pour amener un bouton partiellement cache dans la zone sure (dans le bon sens). */
    private void scrollTowardsButton(Item it) {
        int[] sw = screen();
        if (it != null && it.r.centerY() < sw[1] * 0.10f) swipe(sw[0] * 0.5f, sw[1] * 0.42f, sw[0] * 0.5f, sw[1] * 0.78f);
        else swipe(sw[0] * 0.5f, sw[1] * 0.78f, sw[0] * 0.5f, sw[1] * 0.42f);
    }

    /** Masque (ou remet) le bloc flottant et le curseur : ils ne doivent pas figurer sur la capture. */
    private void setOverlayHidden(final boolean hide) {
        if (handler == null) return;
        handler.post(new Runnable() {
            @Override public void run() {
                try {
                    int v = hide ? View.INVISIBLE : View.VISIBLE;
                    if (stopBtn != null) stopBtn.setVisibility(v);
                    if (cursorView != null) cursorView.setVisibility(v);
                } catch (Throwable ignored) { }
            }
        });
    }

    /** Capture d'ecran SANS quitter Instagram (action globale Android 9+), avec le bloc flottant masque. */
    private long stepShot() {
        long now = SystemClock.uptimeMillis();
        noScaleNext = true;
        if (shotPhase == 0) {
            shotPhase = 1;
            shotAt = now;
            setOverlayHidden(true);
            setStatus("Capture d'écran…");
            return 700;
        }
        if (shotPhase == 1) {
            boolean ok = false;
            if (Build.VERSION.SDK_INT >= 28) {
                try { ok = performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT); } catch (Throwable ignored) { }
            }
            log("Capture d'écran : " + (ok ? "prise" : "refusée par Android (version < 9 ?)"));
            pushEvent(ok ? "Capture d'écran prise" : "Capture d'écran refusée");
            if (!ok) {
                // v1.10.13 : pas de capture = pas d'envoi (sinon une ANCIENNE photo serait jointe a la place) : 3 essais, puis la tache est abandonnee
                shotFails++;
                if (shotFails >= 3) {
                    shotFails = 0;
                    shotPhase = 0;
                    setOverlayHidden(false);
                    abortTask = true;
                    log("Capture d'écran impossible (3 refus) : tâche abandonnée, aucune ancienne photo ne sera envoyée");
                    return 500;
                }
                return 1500;
            }
            shotFails = 0;
            shotPhase = 2;
            shotAt = now;
            return 1500;
        }
        if (now - shotAt < 3000) return 400;       // laisse Android enregistrer la photo
        if (!xcHudHold) setOverlayHidden(false);
        shotPhase = 0;
        shotTaken = true;
        return 300;
    }

    private boolean looksLikePicker(String pkg, Screen s) {
        if (Rules.isPickerPkg(pkg)) return true;
        boolean cam = false, sel = false;
        for (Item x : s.items) {
            if (x.t.isEmpty()) continue;
            if (Rules.isCameraTile(x.t)) cam = true;
            if (Rules.isPickerSel(x.t)) sel = true;
        }
        return cam || sel;
    }

    /** Selecteur de photos Android : 1re image (la plus recente = la capture) puis « OK ». */
    private long stepPicker(Screen s) {
        long now = SystemClock.uptimeMillis();
        int[] sc = screen();
        float W = sc[0], H = sc[1];
        Item sel = null, ok = null, prev = null;
        List<Item> oks = new ArrayList<>();
        for (Item x : s.items) {
            if (x.t.isEmpty()) continue;
            if (Rules.isPickerSel(x.t)) sel = x;
            else if (Rules.isPickerPreview(x.t)) prev = x;
            else if (Rules.isOkBtn(x.t)) oks.add(x);
        }
        if (!oks.isEmpty()) {
            // v1.10.38 : le « OK » n'est pas toujours en haut : selecteur Android 14+ / One UI = « × 1  Prévisualiser  [OK] » tout en BAS
            float[] cys = new float[oks.size()];
            for (int i = 0; i < cys.length; i++) cys[i] = oks.get(i).r.centerY();
            int oi = Rules.chooseOk(cys, prev != null ? (float) prev.r.centerY() : Float.NaN, H);
            if (oi >= 0) {
                ok = oks.get(oi);
                if (pickOk == 0 && ok.r.centerY() >= H * 0.5f) log("Sélecteur : bouton OK en bas de l'écran " + ok.r.centerX() + "," + ok.r.centerY());
            }
        }
        setStatus("Sélecteur de photos…");
        if (sel != null || pickTapped) {
            if (now - pickAt < 1300) return 300;
            // rien de choisi : on retente l'image. v1.10.39 : seulement si RIEN n'indique une selection (ni « N selectionne », ni « Previsualiser », ni bouton OK lu)
            // et si le bas de l'ecran ne montre aucun bouton cliquable : un 2e appui sur une image deja choisie la DESELECTIONNE (selecteur Android 14).
            if (sel == null && prev == null && ok == null && pickOk >= 2 && pickTaps < 3 && pickerBarButton(s, W, H) == null && pickOk < 4) { pickTapped = false; return 200; }
            if (pickOk >= 8) {
                log("Sélecteur : OK sans effet, retour");
                performGlobalAction(GLOBAL_ACTION_BACK);
                picking = false;
                markAct(1500);
                return 1500;
            }
            pickOk++;
            pickAt = now;
            setStatus("Capture choisie : « OK »");
            if (ok != null) {
                click(ok);
            } else {
                // v1.10.39 : OK non lu (certains telephones n'exposent pas son texte, voire pas du tout la barre du bas « × 1 Previsualiser [OK] ») :
                //  1. n'importe quel bouton cliquable a DROITE de la barre du bas (icone, texte inattendu) ;
                //  2. sinon points d'appui connus : meme ligne que « Previsualiser » (cote droit), puis la barre flottante du bas (~90 % de la hauteur), puis le OK d'en haut.
                Item bar = pickerBarButton(s, W, H);
                if (bar != null && pickOk % 3 != 0) {
                    log("Sélecteur : bouton du bas (sans texte « OK ») " + bar.r.centerX() + "," + bar.r.centerY());
                    click(bar);
                } else {
                    List<float[]> pts = new ArrayList<>();
                    if (prev != null) { pts.add(new float[]{W * 0.80f, prev.r.centerY()}); pts.add(new float[]{W * 0.90f, prev.r.centerY()}); }
                    pts.add(new float[]{W * 0.86f, H * 0.905f});
                    pts.add(new float[]{W * 0.86f, H * 0.880f});
                    pts.add(new float[]{W * 0.86f, H * 0.930f});
                    pts.add(new float[]{W * 0.92f, H * 0.075f});
                    float[] pt = pts.get((pickOk - 1) % pts.size());
                    log("Sélecteur : OK introuvable, appui à l'emplacement habituel " + Math.round(pt[0]) + "," + Math.round(pt[1]) + " (essai " + pickOk + ")");
                    tap(pt[0], pt[1]);
                }
            }
            markAct(2500);
            return 1200;
        }
        // 1re image de la grille (apres « Caméra » / « Parcourir »)
        List<Item> tiles = new ArrayList<>();
        for (Item x : s.items) {
            if (x.edit || x.r.top < H * 0.10f) continue;
            int w = x.r.width(), h = x.r.height();
            if (w < W * 0.16f || w > W * 0.42f || Math.abs(w - h) > w * 0.28f) continue;
            boolean dup = false;
            for (Item y : tiles) if (Math.abs(y.r.centerX() - x.r.centerX()) < 12 && Math.abs(y.r.centerY() - x.r.centerY()) < 12) { dup = true; break; }
            if (!dup) tiles.add(x);
        }
        java.util.Collections.sort(tiles, new java.util.Comparator<Item>() {
            @Override public int compare(Item a, Item b) {
                int ra = a.r.top / 40, rb = b.r.top / 40;
                if (ra != rb) return ra < rb ? -1 : 1;
                return a.r.left < b.r.left ? -1 : (a.r.left > b.r.left ? 1 : 0);
            }
        });
        Item pick = null, lastNamed = null, firstNamed = null;
        boolean namedSeen = false;
        for (Item tl : tiles) {
            boolean named = Rules.isCameraTile(tl.t);
            if (!named) for (Item y : s.items) {
                if (y.t.isEmpty() || !Rules.isCameraTile(y.t)) continue;
                if (tl.r.contains(y.r.centerX(), y.r.centerY())) { named = true; break; }
            }
            if (named) { namedSeen = true; lastNamed = tl; if (firstNamed == null) firstNamed = tl; continue; }
            pick = tl;
            break;
        }
        pickTaps++;
        if (pickTaps > 4) {
            log("Sélecteur : aucune image choisie, retour");
            performGlobalAction(GLOBAL_ACTION_BACK);
            picking = false;
            markAct(1500);
            return 1500;
        }
        pickTapped = true;
        pickAt = now;
        if (pick != null) {
            // 1re image de la grille (la plus recente), apres les eventuelles cellules « Caméra » / « Parcourir » : quel que soit le telephone
            log("Sélecteur : 1re image " + pick.r.centerX() + "," + pick.r.centerY() + (namedSeen ? "" : " (sans cellule caméra)"));
            tap(pick.r.centerX(), pick.r.centerY());
        } else if (lastNamed != null) {
            // images non lues : on vise la cellule qui suit la derniere cellule « Caméra / Parcourir » dans la grille
            int w = lastNamed.r.width(), h = lastNamed.r.height(), gap = Math.max(6, Math.round(W * 0.011f));
            float nx = lastNamed.r.right + gap + w / 2f, ny = lastNamed.r.centerY();
            if (nx + w / 2f > W * 1.01f) { nx = firstNamed.r.centerX(); ny = lastNamed.r.centerY() + h + gap; }
            log("Sélecteur : image non lue, cellule suivante de la grille " + Math.round(nx) + "," + Math.round(ny));
            tap(nx, ny);
        } else {
            log("Sélecteur : grille non lue, appui à l'emplacement habituel");
            tap(W * 0.83f, H * 0.185f);
        }
        markAct(2000);
        return 1000;
    }

    /** v1.10.39 : selecteur de photos : bouton cliquable le plus a droite dans la barre du bas (le « OK » quand son texte n'est pas lu). Null si aucun. */
    private Item pickerBarButton(Screen s, float W, float H) {
        Item best = null;
        for (Item x : s.items) {
            if (x.edit || !x.isClk() || x.r.top <= 0) continue;
            if (x.r.centerY() < H * 0.80f || x.r.centerY() > H * 0.97f || x.r.centerX() < W * 0.62f) continue;
            if (x.r.width() > W * 0.45f || x.r.width() < W * 0.05f) continue;
            if (!x.t.isEmpty() && (Rules.isPickerPreview(x.t) || x.t.equals("×") || x.t.equals("x") || x.t.startsWith("annuler") || x.t.startsWith("cancel") || x.t.startsWith("fermer"))) continue;
            if (best == null || x.r.centerX() > best.r.centerX()) best = x;
        }
        return best;
    }

    private boolean setEditText(Item f, String txt) {
        AccessibilityNodeInfo n = f.node;
        if (n == null) return false;
        try {
            n.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
            android.os.Bundle b = new android.os.Bundle();
            b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, txt);
            if (n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b)) return true;
            android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(android.content.ClipData.newPlainText("c", txt));
            return n.performAction(AccessibilityNodeInfo.ACTION_PASTE);
        } catch (Throwable t) {
            return false;
        }
    }

    /** Publication Instagram : ouvre la zone de commentaire, colle un commentaire des reglages, l'envoie. */
    private long stepInstagramComment(Screen s) {
        long now = SystemClock.uptimeMillis();
        int[] sc = screen();
        if (commentText.isEmpty()) commentText = prefs.pickComment();
        if (commentText.isEmpty()) {
            abortTask = true;
            log("Aucun commentaire dans les réglages : tâche annulée");
            return 500;
        }
        String key = Rules.norm(commentText);
        String probe = key.length() > 18 ? key.substring(0, 18) : key;
        Item field = null;
        for (Item x : s.items) if (x.edit && x.r.top > 0) { field = x; break; }
        if (cmSent) {
            for (Item x : s.items) {
                if (x.edit || x.r.top <= 0 || !x.t.contains(probe)) continue;
                followDone = true;
                setPhase(3);
                setStatus("Commentaire publié");
                log("Commentaire publié");
                return 700;
            }
            if (now - cmAt < 6500) return 500;
            cmSendTries++;
            if (cmSendTries >= 3) {
                followDone = true;
                log("Commentaire : publication non confirmée, retour (la vérification décidera)");
                return 500;
            }
            cmSent = false;
        }
        if (field == null) {
            Item open = null;
            for (Item x : s.items) {
                if (x.edit || x.r.top <= 0) continue;
                if (x.t.startsWith("ajoutez un commentaire") || x.t.startsWith("add a comment") || x.t.startsWith("qu'en pensez-vous")) { open = x; break; }
            }
            if (open == null) {
                for (Item x : s.items) {
                    if (x.edit || x.r.top <= sc[1] * 0.12f) continue;
                    if (x.t.startsWith("commenter") || x.t.equals("comment") || x.t.startsWith("comment,") || x.t.startsWith("comment ")) {   // fil (barre du bas) ou reel (colonne de droite)
                        if (open == null || x.r.top < open.r.top) open = x;
                    }
                }
            }
            if (open != null && now - cmAt > 2200) {
                cmAt = now;
                setStatus("Instagram : ouverture des commentaires");
                click(open);
                return 1000;
            }
            if (SystemClock.uptimeMillis() - igSince > 12000) logSample("commentaire", s);
            if (SystemClock.uptimeMillis() - igSince > 40000) { abortTask = true; log("Zone de commentaire introuvable : tâche annulée"); }
            return 800;
        }
        if (!cmTyped) {
            setStatus("Instagram : saisie du commentaire");
            if (setEditText(field, commentText)) {
                cmTyped = true;
                cmAt = now;
                log("Commentaire saisi : " + Rules.clip(commentText, 24));
                return 1100;
            }
            cmTypeTries++;
            if (cmTypeTries > 4) { abortTask = true; log("Saisie du commentaire impossible : tâche annulée"); }
            return 700;
        }
        if (prefs.testMode()) { stopInternal("mode test : commentaire collé, non envoyé"); return 1000; }
        Item send = null;
        for (Item x : s.items) {
            if (x.edit || x.r.centerX() < sc[0] * 0.65f || x.r.top <= 0) continue;
            if (x.t.equals("publier") || x.t.equals("post") || x.t.equals("envoyer") || x.t.equals("send") || x.t.startsWith("publier")) { send = x; break; }
        }
        setStatus("Instagram : envoi du commentaire");
        // la fleche bleue est a ~90 % de la largeur, sur la ligne du champ (fil et reel)
        if (send != null) click(send); else tap(sc[0] * 0.905f, field.r.centerY());
        cmSent = true;
        cmAt = now;
        return 1300;
    }

    // =====================================================================
    //  Retour vers le navigateur
    // =====================================================================

    private long lastLaunchAt;
    private String lastSample = "";
    private long lastSampleAt;

    /** Ecrit dans le journal ce que le robot voit (limite le bruit : 1 fois par ecran / 15 s). */
    private void logSample(String tag, Screen s) {
        String sm = s.sample(14);
        long now = SystemClock.uptimeMillis();
        if (sm.equals(lastSample) && now - lastSampleAt < 15000) return;
        lastSample = sm;
        lastSampleAt = now;
        log("Vu (" + tag + ", " + s.items.size() + " él.) : " + sm);
    }

    /** Onglet « Tâches » de la barre de navigation du bas (jamais un texte au milieu de la page). */
    private Item findTasksTab(Screen s) {
        int[] sc = screen();
        Item tab = null;
        for (Item x : s.items) {
            if (x.t.isEmpty() || !Rules.isTasksTab(x.t)) continue;
            if (x.r.centerY() < sc[1] * 0.80f) continue;
            if (tab == null || x.r.centerY() > tab.r.centerY()) tab = x;
        }
        if (tab != null) return tab;
        // Repli : « Tâches » est le 2e des 5 onglets du bas : on le deduit de « Mes tâches » (3e) et « Portefeuille » (4e)
        Item mes = null, port = null;
        for (Item x : s.items) {
            if (x.t.isEmpty() || x.r.centerY() < sc[1] * 0.80f) continue;
            if (x.t.equals("mes tâches") || x.t.equals("mes taches")) mes = x;
            else if (x.t.equals("portefeuille")) port = x;
        }
        if (mes != null && port != null && port.r.centerX() > mes.r.centerX()) {
            int dx = port.r.centerX() - mes.r.centerX();
            Item f = new Item();
            f.t = "tâches";
            f.raw = "Tâches";
            int cx = mes.r.centerX() - dx, cy = mes.r.centerY();
            f.r.set(cx - 40, cy - 40, cx + 40, cy + 40);
            return f;
        }
        return null;
    }

    private long stepElsewhere(String pkg, Screen s, boolean otherSite) {
        String bp = siteHost();
        long now = SystemClock.uptimeMillis();
        boolean returning = followDone || failedLink || abortTask || ttBack;
        boolean browserPkg = Rules.isKnownBrowser(pkg);
        // v1.9.5 : le lien « instagram.com/p/… » affiche dans la fenetre de TurboAbonnes ne prouve PAS qu'on est sur une page web Instagram
        boolean igWeb = s.has(OPEN_IG) || (s.has(IG_URL) && !s.has(MARK) && !s.has(PR_MARK));

        // Page web Instagram dans Chrome (« Découvrez le profil complet dans l'application ») : on ouvre l'appli, sauf au retour
        if (browserPkg && !returning && s.has(OPEN_IG)) {
            Item o = null;
            for (Item x : s.items) {
                if (x.t.equals("ouvrir instagram") || x.t.equals("open instagram")) { o = x; break; }
            }
            if (o == null) o = s.first(OPEN_IG);
            if (o != null && now - lastIgOpenAt > 3500) {
                lastIgOpenAt = now;
                setStatus("Page web Instagram : « Ouvrir Instagram »");
                clickWeb(o);
                waitingIg = false;
                linkAt = now;
                return 2000;
            }
            return 800;
        }

        // Page du navigateur pas (encore) reconnue, sans preuve que ce soit un autre site : on laisse 7 s a la page pour se lire
        if ((pkg.equals(bp) || browserPkg) && !igWeb && !otherSite && notOursSince != 0L && now - notOursSince < 7000) {
            setStatus("Lecture de la page " + prefs.siteName() + "…");
            return 800;
        }

        if (returning) {
            if (pkg.equals(bp) && !igWeb && !otherSite) {
                // Navigateur au premier plan, page pas encore lisible : on laisse le temps de charger
                returnTries = 0;
                returnWait++;
                setStatus("Retour effectué, chargement de " + prefs.siteName() + "…");
                if (returnWait == 6) logSample("retour", s);
                if (returnWait < 9) return 1000;
            }
            if (browserPkg && igWeb && igBacks < 3 && now - lastBackAt > 2500 && stableCount >= 3) {
                // Page web Instagram (onglet / fenetre Chrome) restee ouverte : on la ferme avec « Retour »
                igBacks++;
                lastBackAt = now;
                setStatus("Fermeture de la page web Instagram…");
                pushEvent("Retour : fermeture de la page Instagram");
                int[] scx = screen();
                Item xBtn = null;
                for (Item x : s.items) {
                    if (x.r.centerY() > scx[1] * 0.12f || x.r.centerX() > scx[0] * 0.25f) continue;
                    if (x.t.equals("fermer") || x.t.equals("close") || x.t.equals("fermer l'onglet") || x.t.equals("x") || x.t.equals("\u00d7")) { xBtn = x; break; }
                }
                if (xBtn != null && igBacks == 1) { clickWeb(xBtn); return 1500; }     // la croix X en haut a gauche
                performGlobalAction(GLOBAL_ACTION_BACK);
                markAct(2000);
                return 1500;
            }
            if (pkg.equals(bp) || browserPkg) {
                returnWait++;
                return recoverSite(pkg, s, bp, now);
            }
            return goBack();      // Instagram ou autre appli : retour direct vers le site
        }

        if (webOn() && pkg.equals(getPackageName()) && TurboWebActivity.isResumed()) return webUnknown(s);
        if (pkg.equals(getPackageName()) && !bp.isEmpty()) {
            if (now - lastLaunchAt > 6000) { lastLaunchAt = now; launchSiteApp(bp); }
            setStatus("Ouverture de " + prefs.siteName() + "…");
            return 1500;
        }
        if (pkg.equals(bp) || browserPkg) {
            // Le navigateur / la PWA est ouvert mais sur une autre page
            return recoverSite(pkg, s, bp, now);
        }
        if (now - lastLaunchAt > 8000 && !bp.isEmpty() && !Rules.isSocial(pkg)) {
            // Autre appli au premier plan : on ouvre le site choisi
            lastLaunchAt = now;
            launchSiteApp(bp);
            setStatus("Ouverture de " + prefs.siteName() + "…");
            return 1500;
        }
        setStatus("En pause : ouvrez " + prefs.siteName() + " (page Tâches). Écran lu : " + pkg);
        return 1500;
    }

    // =====================================================================
    //  Mode WebView (v1.10.0) : TurboAbonnes dans TurboPR, page lue par script
    // =====================================================================

    private boolean loginLogged;

    /** Page de connexion / d'inscription (au moins 2 textes typiques : « Se connecter », « Mot de passe »...). */
    private boolean isLoginScreen(Screen s) {
        int n = 0;
        for (Item x : s.items) {
            if (!x.t.isEmpty() && Rules.isLoginMarker(x.t)) n++;
            if (n >= 2) return true;
        }
        return false;
    }

    private int webUnk, webStartTries;
    private long webStartAt;
    private long lastWebSnapReq;

    /** Mode WebView actif pour le site choisi (TurboAbonnes seulement). */
    private boolean webOn() { return !pr && prefs.turboWeb(); }

    /** La WebView est ouverte au premier plan. */
    private boolean webReady() { return webOn() && TurboWebActivity.isResumed(); }

    /** Paquet qui heberge le site : TurboPR lui-meme en mode WebView, sinon le navigateur choisi. */
    private String siteHost() {
        if (webOn()) return getPackageName();
        String b = prefs.browserPkg();
        if (pr && !prefs.browserManual() && Rules.isKnownBrowser(b)) {
            // v1.10.31 : PR.SOCIAL : si la PWA est installee, le retour se fait TOUJOURS dans la PWA (jamais dans Chrome)
            String w = pwaPkgCached();
            if (!w.isEmpty()) { prefs.setBrowserPkg(w); return w; }
        }
        return b;
    }

    private Intent siteLaunchIntent(String bp) {
        if (webOn()) {
            Intent i = new Intent(this, TurboWebActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
            return i;
        }
        return getPackageManager().getLaunchIntentForPackage(bp);
    }

    /** Ecran lu par script : textes + positions de la page, converties en pixels d'ecran. */
    private Screen scanWeb() {
        Screen s = new Screen();
        TurboWebActivity w = TurboWebActivity.current();
        if (w == null) return s;
        long now = SystemClock.uptimeMillis();
        if (now - lastWebSnapReq > 250) { lastWebSnapReq = now; TurboWebActivity.requestSnap(); }
        String json = w.snapshotJson();
        if (json == null) return s;
        try {
            org.json.JSONObject o = new org.json.JSONObject(json);
            float dpr = (float) o.optDouble("dpr", 1.0);
            int ox = w.originX(), oy = w.originY();
            org.json.JSONArray a = o.getJSONArray("i");
            for (int k = 0; k < a.length(); k++) {
                org.json.JSONArray e = a.getJSONArray(k);
                Item i = new Item();
                i.raw = e.getString(0);
                i.t = Rules.norm(i.raw);
                i.r.set(ox + Math.round((float) e.getDouble(1) * dpr), oy + Math.round((float) e.getDouble(2) * dpr),
                        ox + Math.round((float) e.getDouble(3) * dpr), oy + Math.round((float) e.getDouble(4) * dpr));
                int fl = e.optInt(5, 0);
                i.webClk = (fl & 1) != 0;
                i.edit = (fl & 2) != 0;
                s.items.add(i);
            }
        } catch (Throwable t) {
            log("Lecture WebView illisible : " + t.getClass().getSimpleName());
        }
        return s;
    }

    /** Page de la WebView non reconnue (connexion, erreur, page inconnue) : on patiente, puis on recharge la page Tâches. */
    private long webUnknown(Screen s) {
        if (isLoginScreen(s)) { setStatus("Connectez-vous à " + prefs.siteName() + " : j'attends…"); return 1500; }
        webUnk++;
        setStatus("Page non reconnue (WebView) : " + s.sample(4));
        if (webUnk == 3 || webUnk % 10 == 0) logSample("WebView non reconnue " + TurboWebActivity.currentUrl(), s);
        if (webUnk % 4 == 0 && webUnk % 3 != 0 && webUnk % 8 != 0) {
            Item tb = findTasksTab(s);
            if (tb != null) {
                setStatus("Page inconnue : retour à l'onglet Tâches");
                log("WebView : page inconnue, onglet Tâches touché");
                clickWeb(tb);
                return 1500;
            }
        }
        if (webUnk % 3 == 0 && webUnk % 8 != 0) {
            // page des tâches dont la liste est sous la ligne de flottaison (bandeaux en haut) : on defile pour la reveler
            int[] sc = screen();
            if ((webUnk / 3) % 4 < 2) swipe(sc[0] * 0.5f, sc[1] * 0.74f, sc[0] * 0.5f, sc[1] * 0.34f);
            else swipe(sc[0] * 0.5f, sc[1] * 0.34f, sc[0] * 0.5f, sc[1] * 0.74f);
            return 1200;
        }
        if (webUnk % 8 == 0) {
            pushEvent("Rechargement de la page Tâches");
            log("WebView : page non reconnue depuis " + webUnk + " lectures, rechargement de la page Tâches");
            TurboWebActivity.openTasks();
            markAct(3000);
            return 3000;
        }
        return 1200;
    }

    /** Journal de diagnostic : tous les textes de l'arbre (« ~ » = noeud marque invisible), meme hors ecran. */
    private void logTreeDigest(String tag) {
        AccessibilityNodeInfo root = null;
        try {
            root = getRootInActiveWindow();
            if (root == null) { log("Arbre (" + tag + ") : aucune fenêtre lisible"); return; }
            StringBuilder sb = new StringBuilder();
            int[] cnt = {0, 0, 0, 0};          // noeuds, visibles, textes, marqueurs de fenetre invisibles
            digestNode(root, 0, sb, cnt);
            log("Arbre (" + tag + ") " + root.getPackageName() + " : " + cnt[0] + " nœuds, " + cnt[1] + " visibles, " + cnt[2] + " textes, "
                    + cnt[3] + " marqueur(s) de fenêtre invisible(s)");
            String d = sb.toString();
            for (int i = 0; i < d.length() && i < 3000; i += 300) log("  " + d.substring(i, Math.min(d.length(), i + 300)));
        } catch (Throwable t) {
            log("Arbre illisible : " + t.getClass().getSimpleName());
        } finally {
            safeRecycle(root);
        }
    }

    private void digestNode(AccessibilityNodeInfo n, int depth, StringBuilder sb, int[] cnt) {
        if (n == null || depth > MAX_DEPTH || cnt[0] >= MAX_NODES) return;
        cnt[0]++;
        boolean v = n.isVisibleToUser();
        if (v) cnt[1]++;
        String t = Rules.norm(n.getText());
        if (t.isEmpty()) t = Rules.norm(n.getContentDescription());
        if (!t.isEmpty()) {
            cnt[2]++;
            if (!v && (Rules.isTurboOnly(t) || Rules.isVerify(t) || Rules.isStart(t) || Rules.isNext(t))) cnt[3]++;
            if (sb.length() < 3000) {
                Rect b = new Rect();
                n.getBoundsInScreen(b);
                sb.append(v ? "" : "~").append(Rules.clip(t, 24)).append('@').append(b.centerY()).append(" | ");
            }
        }
        int cc = n.getChildCount();
        for (int k = 0; k < cc; k++) {
            AccessibilityNodeInfo c = n.getChild(k);
            if (c == null) continue;
            try { digestNode(c, depth + 1, sb, cnt); } finally { safeRecycle(c); }
        }
    }

    private void launchSiteApp(String bp) {
        try {
            Intent i = siteLaunchIntent(bp);
            if (i != null) {
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
                startActivity(i);
                log("Ouverture de " + prefs.siteName() + (webOn() ? " (WebView)" : ""));
                markAct(2500);
            }
        } catch (Throwable t) {
            log("Ouverture impossible : " + t.getClass().getSimpleName());
        }
    }

    /** Appli PWA « PR.SOCIAL » installee (WebAPK) retrouvee par son nom. */
    private String findPwaPkg() {
        try {
            Intent q = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            String webApk = "";
            for (android.content.pm.ResolveInfo ri : getPackageManager().queryIntentActivities(q, 0)) {
                CharSequence lb = ri.loadLabel(getPackageManager());
                if (lb == null) continue;
                // v1.10.31 : nom compare sans ponctuation ni espaces (« PR.SOCIAL », « PR Social », « PR.SOCIAL — Tâches »…)
                String n = lb.toString().toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]", "");
                if (n.contains("prsocial")) return ri.activityInfo.packageName;
                if (n.equals("pr") && ri.activityInfo.packageName.startsWith("org.chromium.webapk")) webApk = ri.activityInfo.packageName;
            }
            return webApk;
        } catch (Throwable ignored) { }
        return "";
    }

    private String pwaCache = "";
    private long pwaCacheAt;

    /** v1.10.31 : PWA PR.SOCIAL installee (recherche mise en cache 30 s). */
    private String pwaPkgCached() {
        long n = SystemClock.uptimeMillis();
        if (pwaCacheAt == 0L || n - pwaCacheAt > 30000L) { pwaCacheAt = n; pwaCache = findPwaPkg(); }
        return pwaCache;
    }

    /** On n'est pas sur le site choisi : PR.SOCIAL -> on relance la PWA ; TurboAbonnes -> on cherche son onglet dans Chrome. */
    private long recoverSite(String pkg, Screen s, String bp, long now) {
        if (webOn() && pkg.equals(getPackageName())) {
            if (TurboWebActivity.isResumed()) return webUnknown(s);
            if (now - lastLaunchAt > 4000) { lastLaunchAt = now; launchSiteApp(bp); }
            return 1500;
        }
        if (now - lastRecoverAt < 2200) return 600;
        diagSeen++;
        if (diagSeen % 3 == 1) logSample("non reconnue (" + pkg + ")", s);
        if (diagSeen % 3 == 1) pushEvent("Vu : " + s.sample(4));
        setStatus("Page non reconnue : " + s.sample(5));
        if (pr) {
            int texts = 0;
            for (Item x : s.items) if (!x.t.isEmpty()) texts++;
            if (!bp.isEmpty() && pkg.equals(bp) && texts <= 4 && splashTicks++ < 40) {
                // Ecran de demarrage de la PWA (gros logo « PR » / « connecté ») : on attend l'ouverture sans relancer ni toucher
                setStatus("PR.SOCIAL : démarrage de l'appli…");
                return 500;
            }
            if (texts > 4) splashTicks = 0;
            if (bp.isEmpty() || (Rules.isKnownBrowser(bp) && !prefs.browserManual())) {
                String w = findPwaPkg();
                if (!w.isEmpty()) { prefs.setBrowserPkg(w); bp = w; }
            }
            lastRecoverAt = now;
            setStatus("Ouverture de l'appli PR.SOCIAL…");
            pushEvent("Ouverture de PR.SOCIAL (appli)");
            if (!bp.isEmpty() && !pkg.equals(bp)) { launchSiteApp(bp); return 1800; }
            // deja dans l'appli mais page inconnue : onglet Tâches
            // v1.9.1 : tache en cours (fenetre ouverte) -> on ne touche PAS la barre du bas pendant 25 s : elle tombe sur « Annuler la tâche »
            if ((followDone || igVisited) && pkg.equals(bp)) {
                if (unknownTaskSince == 0L) unknownTaskSince = now;
                if (now - unknownTaskSince < 25000L) {
                    setStatus("Lecture de la page " + prefs.siteName() + "…");
                    logSample("page inconnue", s);
                    return 1200;
                }
            } else unknownTaskSince = 0L;
            Item tab = findTasksTab(s);
            if (tab != null) { clickWeb(tab); return 1500; }
            launchSiteApp(bp);
            return 1800;
        }
        // TurboAbonnes (Chrome)
        if (!Rules.isKnownBrowser(pkg)) {
            lastRecoverAt = now;
            if (!bp.isEmpty()) launchSiteApp(bp);
            return 1800;
        }
        // v1.9.4 : page non reconnue dans Chrome (l'arbre d'accessibilite est souvent en retard / ancien) : on la « reveille » puis on defile
        // vers le haut et vers le bas pour que Chrome publie la vraie page ; des que la liste est lue, la tache demarre. Pas de recherche d'onglet.
        lastRecoverAt = now;
        turboUnkRounds++;
        int[] scr = screen();
        // v1.9.6 : journal complet de l'arbre (texte + visible ou non) pour comprendre pourquoi la fenetre n'est pas lue
        if (turboUnkRounds == 3 || turboUnkRounds % 12 == 0) logTreeDigest("non reconnue " + turboUnkRounds);
        // v1.9.6 : l'arbre de Chrome reste fige (ancienne page) : on monte d'un cran toutes les ~25 s
        //   lecture 10, 30, 50... : retour a l'accueil puis reouverture de Chrome (il reconstruit son arbre)
        //   lecture 20, 40, 60... : rechargement de la page Tâches (nouvelle page = arbre neuf ; la tache en cours reste cote serveur)
        if (turboUnkRounds % 20 == 10) {
            setStatus("Page non reconnue : je rouvre Chrome…");
            pushEvent("Chrome : retour accueil puis réouverture");
            log("Page non reconnue depuis " + turboUnkRounds + " lectures : accueil puis réouverture de Chrome");
            performGlobalAction(GLOBAL_ACTION_HOME);
            markAct(1500);
            return 1800;
        }
        if (turboUnkRounds % 20 == 0) {
            setStatus("Page non reconnue : je recharge la page Tâches…");
            pushEvent("Rechargement de la page Tâches");
            log("Page non reconnue depuis " + turboUnkRounds + " lectures : rechargement de la page Tâches");
            try {
                Intent v = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://app.turboabonnes.com/tasks"));
                v.setPackage(pkg);
                v.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(v);
                markAct(3000);
            } catch (Throwable t) { log("Rechargement impossible : " + t.getClass().getSimpleName()); launchSiteApp(bp); }
            return 3000;
        }
        int phaseU = turboUnkRounds % 5;
        if (phaseU == 1) {
            setStatus("Page non reconnue : je la lis…");
            wakePage(s);
            return 1300;
        }
        if (phaseU == 2) {
            setStatus("Page non reconnue : défilement vers le bas…");
            swipe(scr[0] * 0.5f, scr[1] * 0.66f, scr[0] * 0.5f, scr[1] * 0.40f);
            return 1100;
        }
        if (phaseU == 3) {
            setStatus("Page non reconnue : défilement vers le haut…");
            swipe(scr[0] * 0.5f, scr[1] * 0.40f, scr[0] * 0.5f, scr[1] * 0.70f);
            return 1100;
        }
        if (phaseU == 4 && turboUnkRounds == 9) {          // un seul essai : la barre du bas peut etre cachee derriere la fenetre
            Item tab = findTasksTab(s);                      // onglet « Tâches » du site (barre du bas), jamais un onglet Chrome
            if (tab != null && !chromeBottomBar(s, tab)) {
                setStatus("Page non reconnue : onglet Tâches du site…");
                clickWeb(tab);
                return 1500;
            }
        }
        setStatus("Page non reconnue : j'attends la page Tâches de " + prefs.siteName() + "…");
        return 1200;
    }

    /** Barre d'outils Chrome placee en bas : un voisin (Accueil / + / menu) sur la meme ligne le prouve. */
    private boolean chromeBottomBar(Screen s, Item x) {
        for (Item y : s.items) {
            if (y == x || y.t.isEmpty()) continue;
            if (Math.abs(y.r.centerY() - x.r.centerY()) > 70) continue;
            String t = y.t;
            if (t.contains("nouvel onglet") || t.contains("new tab") || t.contains("accueil") || t.equals("home") || t.contains("plus d'options")
                    || t.contains("more options") || t.contains("personnaliser") || t.contains("customize") || t.equals("menu")
                    || t.contains("onglet") || t.contains("tabs")) return true;
        }
        return Rules.isTabButtonDesc(x.t);
    }

    private Item findTabButton(Screen s) {
        int[] sc = screen();
        Item num = null;
        for (Item x : s.items) {
            if (x.t.isEmpty()) continue;
            boolean top = x.r.centerY() <= sc[1] * 0.105f;
            boolean bottom = x.r.centerY() >= sc[1] * 0.90f && chromeBottomBar(s, x);
            if (!top && !bottom) continue;                     // barre Chrome (haut OU bas) seulement, pas les pastilles de la page
            if (Rules.isTabButtonDesc(x.t)) return x;
            if (x.t.matches("\\d{1,3}") && x.r.centerX() > sc[0] * 0.5f && (num == null || x.r.centerX() > num.r.centerX())) num = x;
        }
        return num;
    }

    /** Grille des onglets de Chrome : on cherche « Tâches · TurboAbonnes » (defilement bas, haut, bas...). */
    private long stepTabSwitcher(Screen s) {
        int[] sc = screen();
        Item best = null;
        for (Item x : s.items) {
            if (x.t.isEmpty() || !x.t.contains("turboab")) continue;
            if (x.t.contains("ferm") || x.t.contains("close") || x.t.contains("recherch")) continue;
            if (x.r.centerY() < sc[1] * 0.17f || x.r.centerY() > sc[1] * 0.93f) continue;
            if (best == null || x.t.startsWith("tâches") || x.t.startsWith("taches")) {
                if (best == null || !(best.t.startsWith("tâches") || best.t.startsWith("taches"))) best = x;
            }
        }
        if (best != null) {
            setStatus("Onglet TurboAbonnes trouvé");
            pushEvent("Onglet TurboAbonnes trouvé");
            tabScroll = 0;
            clickWeb(best);
            return 1800;
        }
        int p = tabScroll % 40;
        tabScroll++;
        if (tabScroll > 130) {
            // Onglet introuvable apres 3 tours : on ouvre la page Tâches dans un nouvel onglet
            tabScroll = 0;
            try {
                Intent v = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://app.turboabonnes.com/tasks"));
                if (!prefs.browserPkg().isEmpty()) v.setPackage(prefs.browserPkg());
                v.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(v);
                log("Onglet TurboAbonnes introuvable : ouverture de la page Tâches");
                pushEvent("Nouvel onglet TurboAbonnes");
            } catch (Throwable t) { log("Ouverture de la page impossible"); }
            return 2500;
        }
        setStatus("Recherche de l'onglet TurboAbonnes (défilement)…");
        if (p < 10 || p >= 26) swipe(sc[0] * 0.5f, sc[1] * 0.80f, sc[0] * 0.5f, sc[1] * 0.38f);
        else swipe(sc[0] * 0.5f, sc[1] * 0.36f, sc[0] * 0.5f, sc[1] * 0.82f);
        return 900;
    }

    private long lastTabAt;
    private int diagSeen;
    private long notOursSince, tooFastAt;
    private String rowKeyL = "";

    // v1.10.41 : pagination « 1–10 sur 74 » : la recherche de taches parcourt les pages une a une (fleche SUIVANTE seulement), sans jamais osciller entre 2 pages
    private String pgInfoPrev = "";
    private boolean pgClicked, pgWrap;
    private int pgSame, pgTop, pgSearch;

    private void pgReset() { pgInfoPrev = ""; pgClicked = false; pgWrap = false; pgSame = 0; pgTop = 0; pgSearch = 0; }

    private boolean arrowEnabled(Item x) {
        try { return x.clk == null || x.clk.isEnabled(); } catch (Throwable ignored) { return true; }
    }

    /** Fleche (suivante ou precedente) du pied de liste : par texte / description / nom d'icone, sinon bouton sans texte sur la ligne de « 1–10 sur 74 ». */
    private Item pagerArrow(Screen s, Item info, boolean next) {
        int[] sc = screen();
        Item best = null;
        for (Item x : s.items) {
            if (x.edit || x.t.isEmpty() || x.r.top <= 0 || !arrowEnabled(x)) continue;
            if (next ? Rules.isNextArrowText(x.t) : Rules.isPrevArrowText(x.t)) {
                if (best == null || x.r.centerY() > best.r.centerY()) best = x;       // la plus basse (pied de liste)
            }
        }
        if (best != null || info == null) return best;
        for (Item x : s.items) {
            if (x == info || x.edit || x.r.top <= 0 || !arrowEnabled(x)) continue;
            if (Math.abs(x.r.centerY() - info.r.centerY()) > info.r.height() * 2 + 60) continue;
            if (x.r.width() > sc[0] * 0.30f || x.r.height() > sc[1] * 0.12f) continue;
            if (!x.t.isEmpty() && !Rules.isNextArrowText(x.t) && !Rules.isPrevArrowText(x.t)) continue;     // un autre libelle n'est pas une fleche
            if (!x.t.isEmpty() && (next ? Rules.isPrevArrowText(x.t) : Rules.isNextArrowText(x.t))) continue;
            if (next) { if (x.r.centerX() > info.r.centerX() && (best == null || x.r.centerX() > best.r.centerX())) best = x; }
            else if (best == null || x.r.centerX() < best.r.centerX()) best = x;
        }
        return best;
    }

    /**
     * Rien d'acceptable sur cette page de la liste : « page suivante » (fleche de droite du pied de liste), page apres page, sans fin.
     * Derniere page (« 81–87 sur 87 ») : retour au debut par la fleche de gauche, puis on recommence. Faux = pas de fleche utilisable (autres moyens).
     */
    private boolean clickNextPage(Screen s) {
        Item info = null;
        for (Item x : s.items) if (!x.t.isEmpty() && Rules.isPageInfo(x.t)) { info = x; break; }
        String cur = info != null ? info.t : "";
        if (pgClicked) { if (!cur.isEmpty() && cur.equals(pgInfoPrev)) pgSame++; else pgSame = 0; }
        pgClicked = false;
        int[] nums = info != null ? Rules.pageNumbers(info.t) : null;
        boolean last = nums != null && nums[1] >= nums[2];
        boolean first = nums != null && nums[0] <= 1;
        if (last && !pgWrap && !first) {
            pgWrap = true;
            pgSame = 0;
            pgSearch = 0;
            log("Dernière page de la liste (" + Rules.clip(info.raw, 18) + ") : retour à la première page puis on recommence");
            pushEvent("Liste : retour à la 1re page");
        }
        if (pgWrap) {
            if (nums == null) {
                // pied de liste hors de l'ecran : on descend pour le retrouver (8 fois au plus)
                if (++pgSearch > 8) { pgWrap = false; pgSearch = 0; pgInfoPrev = ""; return false; }
                int[] sw = screen();
                swipe(sw[0] * 0.5f, sw[1] * 0.74f, sw[0] * 0.5f, sw[1] * 0.34f);
                return true;
            }
            pgSearch = 0;
            if (first) { pgWrap = false; pgSame = 0; pgInfoPrev = ""; pgTop = 3; log("Retour à la 1re page : on recommence la recherche"); return true; }
            Item pv = pagerArrow(s, info, false);
            if (pv == null || pgSame >= 3) { pgWrap = false; pgSame = 0; pgInfoPrev = ""; log("Retour à la 1re page : flèche de gauche inutilisable, j'utilise un autre onglet"); return false; }
            pgInfoPrev = cur; pgClicked = true;
            setStatus("Liste parcourue : retour à la première page (" + Rules.clip(info.raw, 16) + ")");
            clickWeb(pv);
            return true;
        }
        Item best = pagerArrow(s, info, true);
        if (best == null) return false;
        if (pgSame >= 3) { pgSame = 0; pgInfoPrev = ""; log("« Page suivante » sans effet (3 appuis) : autre moyen"); return false; }
        pgInfoPrev = cur; pgClicked = true;
        setStatus("Liste épuisée : page suivante" + (info != null ? " (" + Rules.clip(info.raw, 16) + ")" : ""));
        pushEvent("Liste : page suivante");
        clickWeb(best);
        pgTop = 3;                      // la nouvelle page commence en haut : on remonte avant de la descendre
        return true;
    }

    private String lastRowKey = "";
    private int rowTries;
    private int noTabTicks, tabScroll, tabSwRounds, igBacks;
    private long unknownTaskSince, lastBannerTapAt;
    private int restartTries, abandonSwipes, turboUnkRounds, tabTries, clipStage;
    private String clipFull = "";
    private boolean ttLikesHidden;
    private boolean bannerLogged;
    private long awaitBannerSince;
    private int awaitScrolls;
    private long lastBackAt;
    private long lastRecoverAt, lastIgOpenAt;

    /**
     * 1 = page zoomee (un bouton deborde de l'ecran), 0 = normale.
     * La mise en page "ordinateur" n'est plus traitee : on ne ZOOME JAMAIS, on ne fait que dezoomer.
     */
    private int zoomState(Screen s) {
        int[] sc = screen();
        float w = sc[0];
        for (Item i : s.items) {
            if (i.t.isEmpty()) continue;
            if (!(Rules.isStart(i.t) || Rules.isVerify(i.t) || Rules.isNext(i.t))) continue;
            if (i.r.width() > w * 1.12f || i.r.left < -w * 0.08f || i.r.right > w * 1.08f) {
                zoomWhy = "« " + Rules.clip(i.t, 20) + " » x=" + i.r.left + ".." + i.r.right + " écran=" + Math.round(w);
                return 1;
            }
        }
        return 0;
    }

    private long zoomWaitUntil;
    private boolean guardBlocked;
    private boolean cancelConfirming, reportConfirming, allowReport;
    private String lastPkgSeen = "";
    private int lastScreenKind = -1;
    private boolean needDezoom;
    private int dezoomLeft;
    private long lastDezoomAt, lastProgressAt, lastWatchdogAt;
    private String zoomWhy = "";

    /**
     * Si la page est zoomee : pincement a deux doigts (gauche + droite qui se rapprochent) pour revenir a la normale.
     * On n'agit pas sur une page zoomee (les taps tomberaient a cote). Apres 5 essais sans succes,
     * on laisse le robot continuer 30 s (evite de rester bloque sur une fausse detection), puis on reessaie.
     * Retourne le delai a attendre, ou 0 si le robot peut agir.
     */
    private long fixZoomIfNeeded(Screen s, long now) {
        int z = zoomState(s);
        if (z == 0) { zoomFixes = 0; zoomWaitUntil = 0; return 0; }
        if (now < zoomWaitUntil) return 0;
        if (now - lastZoomFixAt < 2500) return 500;   // laisser la page se stabiliser apres le pincement
        if (zoomFixes >= 5) {
            zoomFixes = 0;
            zoomWaitUntil = now + 30000;
            log("Zoom persistant après 5 pincements : on continue 30 s puis on réessaie");
            return 0;
        }
        lastZoomFixAt = now;
        zoomFixes++;
        log("Page zoomée détectée (" + zoomWhy + ") : pincement " + zoomFixes + "/5");
        setStatus("Remise de la page à la taille normale…");
        pinchIn();
        markAct(3000);
        return 1200;
    }

    /**
     * Dezoom : deux doigts a la meme hauteur (milieu de l'ecran), un a gauche et un a droite,
     * qui se rapprochent vers le centre (distance divisee par 2). Jamais d'ecartement.
     */
    private void pinchIn() {
        int[] sc = screen();
        float cx = sc[0] * 0.5f, y = sc[1] * 0.50f;
        float d0 = sc[0] * 0.86f;
        float d1 = d0 * 0.35f;
        Path a = new Path();
        a.moveTo(cx - d0 / 2, y);
        a.lineTo(cx - d1 / 2, y);
        Path b = new Path();
        b.moveTo(cx + d0 / 2, y);
        b.lineTo(cx + d1 / 2, y);
        GestureDescription.Builder g = new GestureDescription.Builder();
        g.addStroke(new GestureDescription.StrokeDescription(a, 0, 420));
        g.addStroke(new GestureDescription.StrokeDescription(b, 0, 420));
        gestureBusy = true;
        gestureStartedAt = SystemClock.uptimeMillis();
        lastGestureAt = gestureStartedAt;
        boolean accepted = false;
        try {
            accepted = dispatchGesture(g.build(), new GestureResultCallback() {
                @Override public void onCompleted(GestureDescription d) { gestureBusy = false; }
                @Override public void onCancelled(GestureDescription d) { gestureBusy = false; }
            }, handler);
        } catch (Throwable t) {
            log("Pincement impossible : " + t.getMessage());
        }
        if (!accepted) gestureBusy = false;
    }

    private static long sigOf(String pkg, Screen s) {
        long h = 0xcbf29ce484222325L;
        for (int i = 0; i < pkg.length(); i++) { h ^= pkg.charAt(i); h *= 0x100000001b3L; }
        for (Item it : s.items) {
            if (it.t.isEmpty()) continue;
            String t = Rules.sigText(it.t);
            for (int i = 0; i < t.length(); i++) { h ^= t.charAt(i); h *= 0x100000001b3L; }
            h ^= '|'; h *= 0x100000001b3L;
        }
        return h;
    }

    private long goBack() {
        if (SystemClock.uptimeMillis() < recentsUntil) return 300;
        setPhase(3);
        lastReturnAt = SystemClock.uptimeMillis();
        returnTries++;
        if (returnTries == 1) pushEvent("Retour vers " + prefs.siteName() + "…");
        if (returnTries > 12) {
            // Ne jamais abandonner d'un coup : longue attente puis nouveau cycle (4 cycles max)
            returnTries = 0;
            returnCycles++;
            if (returnCycles >= 4) {
                // v1.10.14 : jamais d'arret : longue pause puis on recommence les tentatives de retour
                returnCycles = 0;
                log("Retour impossible depuis 4 cycles : pause de 60 s puis on recommence");
                pushEvent("Retour impossible : nouvel essai dans 60 s");
                return 60000;
            }
            log("Retour difficile : pause de 20 s puis nouvel essai (" + returnCycles + "/4)");
            return 20000;
        }
        String bp = siteHost();
        int m = (returnTries - 1) % 3;
        if (m == 0 && !bp.isEmpty()) {
            try {
                Intent i = siteLaunchIntent(bp);
                if (i != null) {
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
                    startActivity(i);
                    log("Retour : ouverture du navigateur");
                    markAct(3000);
                    return 800;
                }
            } catch (Throwable t) {
                log("Retour direct impossible : " + t.getClass().getSimpleName());
            }
            m = 1;
        }
        if (m == 1) {
            performGlobalAction(GLOBAL_ACTION_RECENTS);
            recentsUntil = SystemClock.uptimeMillis() + 2600;
            final int[] sc = screen();
            handler.postDelayed(new Runnable() {
                @Override public void run() {
                    try {
                    if (!running) return;
                    // Ne touche l'ecran que si les applications recentes sont vraiment ouvertes (jamais dans le navigateur)
                    AccessibilityNodeInfo r2 = getRootInActiveWindow();
                    String p2 = "";
                    if (r2 != null) { CharSequence c2 = r2.getPackageName(); p2 = c2 == null ? "" : c2.toString(); safeRecycle(r2); }
                    if (!p2.isEmpty() && !p2.equals(siteHost()) && !Rules.isSocial(p2)) tapForce(sc[0] * 0.035f, sc[1] * 0.45f);
                    } catch (Throwable t) { log("Retour (récentes) : erreur " + t.getClass().getSimpleName()); }
                }
            }, 1100);
            log("Retour : applications récentes");
            return 2600;
        }
        performGlobalAction(GLOBAL_ACTION_BACK);
        log("Retour : touche précédent");
        markAct(2500);
        return 800;
    }

    // =====================================================================
    //  Lecture de l'ecran
    // =====================================================================

    private static final class Item {
        String t;                 // texte ou description normalise ("" = icone cliquable)
        String raw = "";          // texte brut (majuscules conservees : les liens /p/xxxx y sont sensibles)
        Rect r = new Rect();
        AccessibilityNodeInfo clk;    // ancetre cliquable (ou le noeud lui-meme)
        AccessibilityNodeInfo node;   // le noeud lui-meme (saisie de texte)
        boolean edit;                 // champ de saisie
        boolean webClk;               // mode WebView : element cliquable (pas de noeud d'accessibilite)
        boolean isClk() { return clk != null || webClk; }
    }

    private interface Pred { boolean ok(String t); }

    private static final Pred NEXT = new Pred() { public boolean ok(String t) { return Rules.isNext(t); } };
    private static final Pred RESTART = new Pred() { public boolean ok(String t) { return Rules.isRestartBtn(t); } };
    private static final Pred LIKES_HIDDEN = new Pred() { public boolean ok(String t) { return Rules.isLikesHidden(t); } };
    private static final Pred VERIFY = new Pred() { public boolean ok(String t) { return Rules.isVerify(t); } };
    private static final Pred WAITBTN = new Pred() { public boolean ok(String t) { return Rules.isWaitBtn(t); } };
    private static final Pred RESTRICTED = new Pred() { public boolean ok(String t) { return Rules.isRestricted(t); } };
    private static final Pred EXAMINE = new Pred() { public boolean ok(String t) { return Rules.isExamine(t); } };
    private static final Pred START = new Pred() { public boolean ok(String t) { return Rules.isStart(t); } };
    private static final Pred COPY = new Pred() { public boolean ok(String t) { return Rules.isCopy(t); } };
    private static final Pred LINK = new Pred() { public boolean ok(String t) { return Rules.isLinkText(t); } };
    private static final Pred BROKEN = new Pred() { public boolean ok(String t) { return Rules.isBrokenLink(t); } };
    private static final Pred CANCEL = new Pred() { public boolean ok(String t) { return Rules.isCancelTask(t); } };
    private static final Pred TOOFAST = new Pred() { public boolean ok(String t) { return Rules.isTooFast(t); } };
    private static final Pred RETRY = new Pred() { public boolean ok(String t) { return Rules.isRetryBtn(t); } };
    private static final Pred T_STRICT = new Pred() { public boolean ok(String t) {
        return Rules.isTurboOnly(t) && !(t.startsWith("confirme ton") || t.contains("abonne-toi") || t.contains("like-la") || t.startsWith("commenter sur instagram"));
    } };
    private static final Pred T_ONLY = new Pred() { public boolean ok(String t) { return Rules.isTurboOnly(t); } };
    private static final Pred P_ONLY = new Pred() { public boolean ok(String t) { return Rules.isPrOnly(t); } };
    private static final Pred SHARED = new Pred() { public boolean ok(String t) { return Rules.isSharedMarker(t); } };
    private static final Pred TAB_SW = new Pred() { public boolean ok(String t) { return Rules.isTabSwitcher(t); } };
    private static final Pred OPEN_IG = new Pred() { public boolean ok(String t) { return Rules.isOpenIgBtn(t); } };
    private static final Pred IG_URL = new Pred() { public boolean ok(String t) { return t.contains("instagram.com"); } };
    private static final Pred LOGOUT = new Pred() { public boolean ok(String t) { return Rules.isLogout(t); } };
    private static final Pred T_HEAD = new Pred() { public boolean ok(String t) { return Rules.isTurboListHead(t); } };
    private static final Pred T_LISTX = new Pred() { public boolean ok(String t) { return Rules.isTurboListExtra(t); } };
    private static final Pred WALLET = new Pred() { public boolean ok(String t) { return Rules.isWalletText(t); } };
    private static final Pred T_OPEN = new Pred() { public boolean ok(String t) { return t.length() <= 24 && t.endsWith("ouvertes"); } };
    private static final Pred T_TODAY = new Pred() { public boolean ok(String t) { return t.length() <= 32 && t.endsWith("aujourd'hui"); } };
    private static final Pred PR_SHEET = new Pred() { public boolean ok(String t) { return Rules.isPrSheetText(t); } };
    private static final Pred MARK = new Pred() { public boolean ok(String t) { return Rules.isTurboMarker(t); } };
    private static final Pred PR_MARK = new Pred() { public boolean ok(String t) { return Rules.isPrMarker(t); } };
    private static final Pred PR_HEAD = new Pred() { public boolean ok(String t) { return Rules.isPrListHead(t); } };
    private static final Pred PR_PAGEINFO = new Pred() { public boolean ok(String t) { return Rules.isPageInfo(t); } };
    private static final Pred PR_NOCAP = new Pred() { public boolean ok(String t) { return Rules.isNoCaptureNeeded(t); } };
    private static final Pred PR_BANNER = new Pred() { public boolean ok(String t) { return Rules.isPrRunningBanner(t); } };
    private static final Pred CONTINUE = new Pred() { public boolean ok(String t) { return Rules.isContinue(t); } };
    private static final Pred BLOCKED = new Pred() { public boolean ok(String t) { return Rules.isActionBlocked(t); } };
    private static final Pred UNAVAIL = new Pred() { public boolean ok(String t) { return Rules.isUnavailable(t); } };
    private static final Pred CONFIRM_CANCEL = new Pred() { public boolean ok(String t) { return Rules.isConfirmCancel(t); } };
    private static final Pred CONFIRM_REPORT = new Pred() { public boolean ok(String t) { return Rules.isConfirmReport(t); } };
    private static final Pred KEEP = new Pred() { public boolean ok(String t) { return Rules.isKeep(t); } };
    private static final Pred UNKSHEET = new Pred() { public boolean ok(String t) { return Rules.isUnknownSheetText(t); } };
    private static final Pred HISTORY = new Pred() { public boolean ok(String t) { return Rules.isHistoryMarker(t); } };
    private static final Pred SHEET = new Pred() { public boolean ok(String t) { return Rules.isSheetText(t); } };
    private static final Pred PROOF_ADD = new Pred() { public boolean ok(String t) { return Rules.isProofAdd(t); } };
    private static final Pred PROOF_ATT = new Pred() { public boolean ok(String t) { return Rules.isProofAttached(t); } };
    private static final Pred PROOF_SEND = new Pred() { public boolean ok(String t) { return Rules.isProofSend(t); } };
    private static final Pred NOTASKS = new Pred() { public boolean ok(String t) { return Rules.isNoTasks(t); } };
    private static final Pred HAVE_TAKEN = new Pred() { public boolean ok(String t) { return Rules.isHaveTaken(t); } };
    private static final Pred OPEN_MY = new Pred() { public boolean ok(String t) { return Rules.isOpenMyTasks(t); } };
    private static final Pred OPEN_OTHER = new Pred() { public boolean ok(String t) { return Rules.isOpenOther(t); } };
    private static final Pred PR_COMMENT = new Pred() { public boolean ok(String t) { return Rules.isPrComment(t); } };
    private static final Pred OTHER_LINK = new Pred() { public boolean ok(String t) { return Rules.isOtherNetLink(t); } };
    private static final Pred LIKED = new Pred() { public boolean ok(String t) { return Rules.isLikedIg(t); } };
    private static final Pred FOLLOWED = new Pred() { public boolean ok(String t) { return Rules.isFollowedText(t); } };

    private static final class Screen {
        final List<Item> items = new ArrayList<>();
        final List<AccessibilityNodeInfo> nodes = new ArrayList<>();

        boolean has(Pred p) { return first(p) != null; }

        /** Type de tache d'apres les textes de la fenetre (1 abonnement, 2 like, 0 inconnu). */
        int kind() {
            for (Item i : items) {
                if (i.t.isEmpty()) continue;
                int k = Rules.kindOf(i.t);
                if (k != 0) return k;
            }
            return 0;
        }

        Item first(Pred p) {
            for (Item i : items) if (!i.t.isEmpty() && p.ok(i.t)) return i;
            return null;
        }

        String sample(int max) {
            StringBuilder b = new StringBuilder();
            int n = 0;
            for (Item i : items) {
                if (i.t.isEmpty()) continue;
                if (n >= max) break;
                if (b.length() > 0) b.append(" | ");
                b.append(i.t.length() > 26 ? i.t.substring(0, 26) : i.t);
                n++;
            }
            return b.toString();
        }

        void release() {
            for (AccessibilityNodeInfo n : nodes) safeRecycle(n);
            nodes.clear();
            items.clear();
        }
    }

    private Screen scan(AccessibilityNodeInfo root) {
        Screen s = new Screen();
        int[] counter = {0};
        scanNode(root, null, 0, s, counter);
        return s;
    }

    private void scanNode(AccessibilityNodeInfo n, AccessibilityNodeInfo clkAnc, int depth, Screen s, int[] counter) {
        if (n == null || depth > MAX_DEPTH || counter[0] >= MAX_NODES) return;
        counter[0]++;
        AccessibilityNodeInfo clk = n.isClickable() ? n : clkAnc;
        if (n.isVisibleToUser()) {
            Rect b = new Rect();
            n.getBoundsInScreen(b);
            String t = Rules.norm(n.getText());
            if (t.isEmpty()) t = Rules.norm(n.getContentDescription());
            boolean icon = t.isEmpty() && n.isClickable() && n.getChildCount() == 0;
            boolean ed = n.isEditable();
            if ((!t.isEmpty() || icon || ed) && b.width() > 0 && b.height() > 0) {
                Item i = new Item();
                i.node = n;
                i.edit = ed;
                i.t = t;
                CharSequence rc = n.getText();
                if (rc == null || rc.length() == 0) rc = n.getContentDescription();
                i.raw = rc == null ? "" : rc.toString();
                i.r.set(b);
                i.clk = clk;
                s.items.add(i);
            }
        }
        int cc = n.getChildCount();
        for (int k = 0; k < cc; k++) {
            AccessibilityNodeInfo c = n.getChild(k);
            if (c == null) continue;
            s.nodes.add(c);
            scanNode(c, clk, depth + 1, s, counter);
        }
    }

    private static void safeRecycle(AccessibilityNodeInfo n) {
        if (n == null) return;
        try { n.recycle(); } catch (Throwable ignored) { }
    }

    // =====================================================================
    //  Actions : clic, tap
    // =====================================================================

    private String lastClickKey = "";
    private int clickRepeat;

    /**
     * Clic sur un element. Sur une page web, ACTION_CLICK est souvent accepte sans effet :
     * on commence donc par un vrai tap a l'ecran, puis on alterne tap / ACTION_CLICK si la
     * meme action se repete sans progres.
     */
    private boolean click(Item it) {
        // INTERDIT ABSOLU : « Le lien ne marche pas » (et ses confirmations) ne sont jamais touches, quel que soit le cas.
        if (!it.t.isEmpty() && (Rules.isBrokenLink(it.t) || Rules.isLogout(it.t) || (Rules.isConfirmReport(it.t) && !allowReport))) {
            log("Clic refusé : « " + Rules.clip(it.t, 30) + " » est interdit");
            return false;
        }
        if (!it.t.isEmpty() && Rules.isUnfollowText(it.t)) {
            log("Clic refusé : « " + Rules.clip(it.t, 30) + " » (désabonnement) est interdit");
            return false;
        }
        if (sitePageNow && topIconZone(it)) {
            log("Clic refusé : « " + Rules.clip(it.t.isEmpty() ? "(icône)" : it.t, 20) + " » est une icône du haut de la page (jamais touchée)");
            return false;
        }
        log("Clic « " + Rules.clip(it.t.isEmpty() ? "(icône)" : it.t, 30) + " » " + it.r.centerX() + "," + it.r.centerY());
        String key = it.t + "@" + it.r.centerX() + "," + it.r.centerY();
        if (key.equals(lastClickKey)) clickRepeat++; else { lastClickKey = key; clickRepeat = 0; }
        pushEvent((clickRepeat == 0 ? "Appui : " : "Nouvel appui (" + (clickRepeat + 1) + ") : ")
                + Rules.clip(it.t.isEmpty() ? "(icône)" : it.raw.isEmpty() ? it.t : it.raw, 26));
        boolean tapFirst = clickRepeat % 2 == 0;
        boolean ok = false;
        if (!tapFirst && it.clk != null) {
            showCursor(it.r.centerX(), it.r.centerY(), it.r.centerX(), it.r.centerY(), Math.max(110L, Math.round(240 / Math.max(1f, speedF))), 0L, true);
            try { ok = it.clk.performAction(AccessibilityNodeInfo.ACTION_CLICK); } catch (Throwable ignored) { }
            if (ok) markAct(2200);
        }
        if (!ok) {
            float px = it.r.centerX(), py = it.r.centerY();
            if (!it.t.isEmpty() && (Rules.isStart(it.t) || Rules.isVerify(it.t) || Rules.isNext(it.t)) && it.r.width() > screen()[0] * 0.6f) {
                // Apres « Commencer » / « Verifier » la fenetre change : « Le lien ne marche pas » / « Annuler » apparaissent a cet endroit.
                // On touche donc le BORD GAUCHE du bouton, qui devient un espace vide si un 2e appui arrive trop tard.
                px = it.r.left + it.r.width() * 0.07f;
            }
            ok = it.t.isEmpty() ? tap(px, py) : tapForce(px, py);
        }
        return ok;
    }

    /** Clic d'accessibilite sur le noeud cliquable de l'element (aucune coordonnee). Faux si impossible. */
    private boolean clickNode(Item it) {
        if (it == null || it.clk == null) return false;
        boolean ok = false;
        showCursor(it.r.centerX(), it.r.centerY(), it.r.centerX(), it.r.centerY(), Math.max(110L, Math.round(240 / Math.max(1f, speedF))), 0L, true);
        try { ok = it.clk.performAction(AccessibilityNodeInfo.ACTION_CLICK); } catch (Throwable ignored) { }
        if (ok) markAct(3000);
        log("Clic accessibilité « " + Rules.clip(it.t, 30) + " » : " + (ok ? "accepté" : "refusé"));
        return ok;
    }

    private String webKey = "";
    private int webRepeat;
    private long webAt;

    /**
     * Clic sur la page TurboAbonnes. On alterne simple clic / action d'accessibilité,
     * et on attend que l'ecran reagisse entre deux essais (discipline regarder -> agir).
     * Jamais de geste a deux doigts (le pincement faisait un zoom dans Chrome) et
     * jamais d'arret automatique : on reessaie tant que la tache est activee.
     */
    /** v1.10.27 : icones du haut de la page du site (solde « $0,13 », classement, aide, messages...) : jamais touchees ; seul le bas de la page l'est. */
    private boolean topIconZone(Item it) {
        if (it == null || it.r == null) return false;
        int[] sc = screen();
        if (it.r.centerY() >= sc[1] * 0.24f) return false;
        String t = it.t == null ? "" : it.t;
        if (t.isEmpty()) return true;
        return t.matches("[\\$€£]\\s*[0-9][0-9 .,\u00a0]*") || t.matches("[0-9][0-9 .,\u00a0]*\\s*[\\$€£]");
    }

    private boolean clickWeb(Item it) {
        long now = SystemClock.uptimeMillis();
        guardBlocked = false;
        if (sitePageNow && topIconZone(it)) {
            log("Clic refusé : « " + Rules.clip(it.t.isEmpty() ? "(icône)" : it.t, 20) + " » est une icône du haut de la page (jamais touchée)");
            return false;
        }
        // Boutons sensibles (Commencer / Verifier / Tache suivante / Annuler / confirmations) : on relit l'ecran juste avant de toucher.
        // Si la page a bouge ou est zoomee, on ne touche RIEN (le tap tomberait a cote, ex. sur « Annuler la tache »).
        if (!it.t.isEmpty() && (Rules.isStart(it.t) || Rules.isVerify(it.t) || Rules.isNext(it.t) || Rules.isCancelTask(it.t)
                || Rules.isConfirmCancel(it.t) || Rules.isConfirmReport(it.t) || Rules.isKeep(it.t)) && !stillThere(it)) {
            log("Bouton « " + Rules.clip(it.t, 24) + " » déplacé ou page zoomée : on relit avant de toucher");
            guardBlocked = true;
            return false;
        }
        if (!it.t.isEmpty() && (Rules.isProofAdd(it.t) || Rules.isProofSend(it.t))) {
            // v1.10.41 : « Ajouter une capture » / « Envoyer pour vérification » sont juste au-dessus de « Annuler la tâche » : on relit l'écran avant d'appuyer
            // (une page qui a encore bougé ferait tomber l'appui sur « Annuler ») et on refuse tout point qui tombe dans la zone d'« Annuler la tâche » / « Le lien ne marche pas ».
            if (inDanger(it.r.centerX(), it.r.centerY())) {
                log("Appui refusé : « " + Rules.clip(it.t, 24) + " » " + it.r.centerX() + "," + it.r.centerY() + " est dans la zone d'« Annuler la tâche » : je relis");
                guardBlocked = true;
                return false;
            }
            if (!stillThere(it)) {
                log("Bouton « " + Rules.clip(it.t, 24) + " » déplacé : on relit avant de toucher");
                guardBlocked = true;
                return false;
            }
        }
        String key = it.t + "@" + it.r.centerX() + "," + it.r.centerY();
        if (key.equals(webKey) && now - webAt < 30000) webRepeat++; else { webKey = key; webRepeat = 0; }
        webAt = now;
        boolean ok = false;
        if (webRepeat % 2 == 1 && webReady() && it.webClk && !inDanger(it.r.centerX(), it.r.centerY())) {
            // v1.10.0 : essais impairs en WebView = clic JavaScript au meme endroit (sans geste)
            showCursor(it.r.centerX(), it.r.centerY(), it.r.centerX(), it.r.centerY(), Math.max(110L, Math.round(240 / Math.max(1f, speedF))), 0L, true);
            ok = TurboWebActivity.jsClickAt(it.r.centerX(), it.r.centerY());
            log("Clic WebView « " + Rules.clip(it.t, 30) + " » : " + (ok ? "envoyé" : "refusé"));
        } else if (webRepeat % 2 == 1 && it.clk != null) {
            // Essais impairs : action d'accessibilité (precise, sans coordonnees)
            showCursor(it.r.centerX(), it.r.centerY(), it.r.centerX(), it.r.centerY(), Math.max(110L, Math.round(240 / Math.max(1f, speedF))), 0L, true);
            try { ok = it.clk.performAction(AccessibilityNodeInfo.ACTION_CLICK); } catch (Throwable ignored) { }
            log("Clic accessibilité « " + Rules.clip(it.t, 30) + " » : " + (ok ? "accepté" : "refusé"));
        } else {
            ok = click(it);
        }
        markAct(webRepeat == 0 ? 4500 : 6000);
        return ok;
    }

    /** Relit l'ecran : le bouton est-il toujours au meme endroit, et la page n'est-elle pas zoomee ? */
    private boolean stillThere(Item it) {
        if (webReady()) {
            Screen wf = scanWeb();
            int tolw = Math.max(8, it.r.height() / 4);
            for (Item x : wf.items) {
                if (!x.t.equals(it.t)) continue;
                if (Math.abs(x.r.centerX() - it.r.centerX()) <= tolw && Math.abs(x.r.centerY() - it.r.centerY()) <= tolw) return true;
            }
            return false;
        }
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return false;
        Screen f = null;
        try {
            f = scan(root);
            if (SystemClock.uptimeMillis() >= zoomWaitUntil && zoomState(f) != 0) return false;
            int tol = Math.max(8, it.r.height() / 4);
            for (Item x : f.items) {
                if (!x.t.equals(it.t)) continue;
                if (Math.abs(x.r.centerX() - it.r.centerX()) <= tol && Math.abs(x.r.centerY() - it.r.centerY()) <= tol) return true;
            }
            return false;
        } finally {
            if (f != null) f.release();
            safeRecycle(root);
        }
    }

    private long lastMagCheck;

    /** Loupe d'accessibilite d'Android (agrandissement de l'ecran) : si elle est active, on la remet a 100 %. */
    private void resetMagnification(long now) {
        if (now - lastMagCheck < 1000 || Build.VERSION.SDK_INT < 24) return;
        lastMagCheck = now;
        try {
            AccessibilityService.MagnificationController mc = getMagnificationController();
            if (mc != null && mc.getScale() > 1.02f) {
                mc.reset(false);
                log("Loupe d'accessibilité active : remise à 100 %");
            }
        } catch (Throwable ignored) { }
    }

    private boolean swipe(float x0, float y0, float x1, float y1) {
        Path p = new Path();
        p.moveTo(x0, y0);
        p.lineTo(x1, y1);
        markAct(1600);
        return gesture(p, Math.max(140L, Math.round(260 / Math.max(1f, speedF))));
    }

    /** Zones a ne jamais toucher par un tap de coordonnees : signaler, annuler, copier, confirmations. */
    private void computeDanger(Screen s) {
        danger.clear();
        for (Item i : s.items) {
            if (i.t.isEmpty()) continue;
            if (Rules.isBrokenLink(i.t) || Rules.isCancelTask(i.t) || Rules.isCopy(i.t)
                    || Rules.isConfirmReport(i.t) || Rules.isConfirmCancel(i.t)) {
                Rect r = new Rect(i.r.left, i.r.top, i.r.right, i.r.bottom);
                int m = Math.max(10, i.r.height() / 4);
                r.left -= m; r.right += m; r.top -= m; r.bottom += m;
                danger.add(r);
            }
        }
    }

    private boolean inDanger(float x, float y) {
        for (Rect r : danger) if (r.contains(Math.round(x), Math.round(y))) return true;
        return false;
    }

    /** Tap de coordonnees prudent : refuse si le point tombe sur une zone dangereuse. */
    private boolean tap(float x, float y) {
        if (sitePageNow && y < screen()[1] * 0.165f) {
            tapRefused = true;
            log("Tap refusé (haut de la page, sous le bloc flottant) " + Math.round(x) + "," + Math.round(y));
            return false;
        }
        if (inDanger(x, y)) {
            tapRefused = true;
            log("Tap refusé (zone dangereuse) " + Math.round(x) + "," + Math.round(y));
            return false;
        }
        return tapForce(x, y);
    }

    /** Tap « appuye » (110 ms, avec un leger glissement) : plus fiable sur une icone de page web ; refuse les zones dangereuses. */
    private boolean tapLong(float x, float y) {
        if (inDanger(x, y)) {
            tapRefused = true;
            log("Tap refusé (zone dangereuse) " + Math.round(x) + "," + Math.round(y));
            return false;
        }
        Path p = new Path();
        p.moveTo(x, y);
        p.lineTo(x + 1f, y + 1f);
        markAct(3000);
        pushEvent("Appui sur le lien (essai " + linkTries + ")");
        log("Tap appuyé " + Math.round(x) + "," + Math.round(y));
        return gesture(p, 110);
    }

    private boolean tapForce(float x, float y) {
        Path p = new Path();
        p.moveTo(x, y);
        markAct(2200);
        return gesture(p, 60);
    }

    private boolean gesture(final Path p, final long durationMs) {
        if (stopBtn != null && !deferredGesture) {
            // Le bouton d'arret ne doit jamais recevoir un tap destine a la page : on le pousse ailleurs, puis on touche.
            float[] pos = new float[2];
            try {
                if (new PathMeasure(p, false).getPosTan(0f, pos, null) && overlayCovers(pos[0], pos[1])) {
                    parkStop(pos[0], pos[1]);
                    gestureBusy = true;
                    gestureStartedAt = SystemClock.uptimeMillis();
                    lastGestureAt = gestureStartedAt;
                    handler.postDelayed(new Runnable() {
                        @Override public void run() {
                            gestureBusy = false;
                            if (!running) return;
                            deferredGesture = true;
                            try { gesture(p, durationMs); } finally { deferredGesture = false; }
                        }
                    }, 180);
                    return true;
                }
            } catch (Throwable ignored) { }
        }
        if (prefs.cursor() && !cursorReady && running) {
            // Le curseur glisse d'abord jusqu'au point, puis le geste est envoye (comme une souris qui va cliquer)
            try {
                PathMeasure pm = new PathMeasure(p, false);
                float[] a0 = new float[2], a1 = new float[2];
                boolean okPos = pm.getPosTan(0f, a0, null) && pm.getPosTan(pm.getLength(), a1, null);
                if (!okPos) {   // simple appui (moveTo seul) : longueur nulle -> on prend le point du chemin
                    android.graphics.RectF bb = new android.graphics.RectF();
                    p.computeBounds(bb, true);
                    a0[0] = a1[0] = bb.centerX();
                    a0[1] = a1[1] = bb.centerY();
                    okPos = true;
                }
                if (okPos) {
                    final long glide = Math.max(110L, Math.round(240 / Math.max(1f, speedF)));
                    showCursor(a0[0], a0[1], a1[0], a1[1], glide, durationMs, true);
                    gestureBusy = true;
                    gestureStartedAt = SystemClock.uptimeMillis();
                    lastGestureAt = gestureStartedAt;
                    handler.postDelayed(new Runnable() {
                        @Override public void run() {
                            gestureBusy = false;
                            if (!running) return;
                            cursorReady = true;
                            try { gesture(p, durationMs); } finally { cursorReady = false; }
                        }
                    }, glide + 40L);
                    return true;
                }
            } catch (Throwable ignored) { }
        }
        GestureDescription.Builder b = new GestureDescription.Builder();
        b.addStroke(new GestureDescription.StrokeDescription(p, 0, Math.max(1L, durationMs)));
        gestureBusy = true;
        gestureStartedAt = SystemClock.uptimeMillis();
        lastGestureAt = gestureStartedAt;
        boolean accepted;
        try {
            accepted = dispatchGesture(b.build(), new GestureResultCallback() {
                @Override public void onCompleted(GestureDescription d) {
                    gestureBusy = false;
                    gestureFails = 0; gestureCycles = 0;
                }
                @Override public void onCancelled(GestureDescription d) {
                    gestureBusy = false;
                    gestureFails++;
                    log("Geste annulé par le système");
                }
            }, handler);
        } catch (Throwable t) {
            accepted = false;
            log("dispatchGesture a échoué : " + t.getMessage());
        }
        if (!accepted) {
            gestureBusy = false;
            gestureFails++;
        }
        return accepted;
    }

    @SuppressWarnings("deprecation")
    private int[] screen() {
        DisplayMetrics dm = new DisplayMetrics();
        WindowManager wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        wm.getDefaultDisplay().getRealMetrics(dm);
        return new int[]{dm.widthPixels, dm.heightPixels};
    }

    // =====================================================================
    //  Panneau flottant : bouton d'arret + panneau de mouvement du robot
    //  (garde aussi l'ecran allume pendant la tache)
    // =====================================================================

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private int statusBarH() {
        int id = getResources().getIdentifier("status_bar_height", "dimen", "android");
        return id > 0 ? getResources().getDimensionPixelSize(id) : dp(24);
    }

    private GradientDrawable rounded(int fill, int radiusDp, int stroke, int strokeDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(radiusDp));
        if (strokeDp > 0) g.setStroke(dp(strokeDp), stroke);
        return g;
    }

    // ---- Style « argile 3D » dore du panneau flottant (v1.9.1) ----
    private static final int GOLD_HI = 0xFFFFF3C0, GOLD = 0xFFFFC83D, GOLD_LO = 0xFFC98A12;
    private final int[] hudStepState = {-1, -1, -1, -1, -1};

    private GradientDrawable clay(int top, int bottom, int radiusDp, int stroke, int strokeDp) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{top, bottom});
        g.setCornerRadius(dp(radiusDp));
        if (strokeDp > 0) g.setStroke(dp(strokeDp), stroke);
        return g;
    }

    /** Panneau en argile : ombre portee en bas, corps degrade dore/brun, liseré dore, reflet clair. */
    private Drawable clayPanel() {
        GradientDrawable shadow = clay(0xFF000000, 0xFF000000, 16, 0, 0);
        GradientDrawable body = clay(0xF52A2A2A, 0xF5000000, 16, 0xFFE8B23A, 2);
        GradientDrawable shine = new GradientDrawable();
        shine.setColor(0);
        shine.setCornerRadius(dp(14));
        shine.setStroke(dp(1), 0x40FFF3C0);
        LayerDrawable ld = new LayerDrawable(new Drawable[]{shadow, body, shine});
        ld.setLayerInset(0, 0, dp(3), 0, 0);
        ld.setLayerInset(1, 0, 0, 0, dp(3));
        ld.setLayerInset(2, dp(3), dp(3), dp(3), dp(6));
        return ld;
    }

    /** Texte dore brillant (degrade vertical + leger relief). */
    private void gold(TextView v) {
        float h = v.getTextSize();
        v.getPaint().setShader(new LinearGradient(0, 0, 0, h * 1.25f, new int[]{GOLD_HI, GOLD, GOLD_LO}, new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        v.setShadowLayer(dp(2), 0, dp(1), 0xB0000000);
    }

    private Drawable hudIcon(int res, int color, int sizeDp) {
        Drawable d = getResources().getDrawable(res, null).mutate();
        d.setColorFilter(color, PorterDuff.Mode.SRC_IN);
        d.setBounds(0, 0, dp(sizeDp), dp(sizeDp));
        return d;
    }

    private TextView hudText(String t, float sp, int color, boolean bold) {
        TextView v = new TextView(this);
        v.setText(t);
        v.setTextSize(sp);
        v.setTextColor(color);
        v.setSingleLine(true);
        v.setEllipsize(TextUtils.TruncateAt.END);
        if (bold) v.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        return v;
    }

    /**
     * Bloc flottant UNIQUE et deplacable : panneau de mouvement + bouton rond ■ (arret) toujours ensemble.
     * On le glisse avec un doigt n'importe ou sur le panneau ; un simple appui sur ■ arrete le robot.
     */
    private final ArrayList<View> ctlViews = new ArrayList<>();
    private final ArrayList<Runnable> ctlActs = new ArrayList<>();
    private ImageView hudPauseIv;
    private TextView hudSpeedTv;
    private LinearLayout hudSpeedRow, hudFilterRow;
    private ImageView hudMenuIv;
    private final TextView[] hudFilterChips = new TextView[8];
    private final String[] hudFilterNet = new String[8];
    private final int[] hudFilterKind = new int[8];

    /** v1.10.16 : coche / decoche un reseau (0 Instagram, 1 TikTok, 2 X ou Facebook) ou un type (3 Abonnement, 4 J'aime) ; au moins un de chaque reste coche. */
    /** v1.10.17 : puce « type » d'un reseau : coche -> decoche (et inversement) ; si le reseau etait decoche, on le recoche avec ce seul type. */
    private void hudToggleKind(String net, int k) {
        boolean netOn = netAllows(net);
        boolean kOn = prefs.kindOn(net, k);
        boolean nowOn;
        if (netOn && kOn) { prefs.setKind(net, k, false); nowOn = false; }
        else { if (!netOn) setNetPref(net, true); prefs.setKind(net, k, true); nowOn = true; }
        log("Menu : " + net + " type " + k + (nowOn ? " coché" : " décoché"));
        hudRefresh(true);
    }

    private final TextView[] hudSpeedChips = new TextView[5];

    private TextView hudButton(String label, int color, int borderColor, Runnable act) {
        TextView b = hudText(label, 12f, color, true);
        b.setGravity(Gravity.CENTER);
        b.setSingleLine(true);
        b.setBackground(clay(0xFF343434, 0xFF121212, 8, borderColor, 1));
        b.setPadding(dp(8), 0, dp(8), 0);
        ctlViews.add(b);
        ctlActs.add(act);
        return b;
    }

    private ImageView hudIconButton(int res, int color, int borderColor, Runnable act) {
        ImageView b = new ImageView(this);
        b.setImageResource(res);
        b.setColorFilter(color, PorterDuff.Mode.SRC_IN);
        b.setScaleType(ImageView.ScaleType.FIT_CENTER);
        b.setPadding(dp(7), dp(5), dp(7), dp(5));
        b.setBackground(clay(0xFF343434, 0xFF121212, 8, borderColor, 1));
        ctlViews.add(b);
        ctlActs.add(act);
        return b;
    }

    private void showOverlay() {
        if (stopBtn != null) return;
        final WindowManager wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        hudAccent = GOLD;     // v1.9.1 : panneau dore pour les deux sites
        ctlViews.clear();
        ctlActs.clear();
        try {
            final LinearLayout dock = new LinearLayout(this);
            dock.setOrientation(LinearLayout.HORIZONTAL);
            dock.setGravity(Gravity.CENTER_VERTICAL);
            boolean withHud = false;
            if (prefs.hud()) {
                try {
                    View box = buildHudBox();
                    dock.addView(box, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
                    hudPanel = box;
                    View cbox = buildHudCompact();
                    dock.addView(cbox, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
                    hudCompact = cbox;
                    boolean bigNow = prefs.hudBig();
                    box.setVisibility(bigNow ? View.VISIBLE : View.GONE);
                    cbox.setVisibility(bigNow ? View.GONE : View.VISIBLE);
                    withHud = true;
                } catch (Throwable t) {
                    hudPanel = null;
                    hudCompact = null;
                    ctlViews.clear();
                    ctlActs.clear();
                    log("Panneau de mouvement indisponible : " + t.getMessage());
                }
            }
            if (!withHud) {
                // Panneau desactive dans les parametres : seul le bouton rond ■ reste
                ImageView stop = new ImageView(this);
                stop.setImageResource(R.drawable.ic_hud_stop);
                stop.setColorFilter(0xFFFFFFFF, PorterDuff.Mode.SRC_IN);
                stop.setPadding(dp(13), dp(13), dp(13), dp(13));
                GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFFE8505F, 0xFF8A1626});
                bg.setShape(GradientDrawable.OVAL);
                bg.setStroke(dp(2), 0xFFFFC83D);
                stop.setBackground(bg);
                stop.setContentDescription("Arrêter TurboPR");
                ctlViews.add(stop);
                ctlActs.add(new Runnable() { @Override public void run() { stopInternal("arrêt manuel (bouton flottant)"); } });
                dock.addView(stop, new LinearLayout.LayoutParams(dp(48), dp(48)));
            }

            int sw = screen()[0];
            final boolean hudBigNow = withHud && prefs.hudBig();
            final WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    withHud ? (hudBigNow ? Math.min(sw - dp(12), dp(470)) : dp(HUD_SQ)) : WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                            | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
                    PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.TOP | Gravity.START;
            int dw = withHud ? lp.width : dp(48);
            lp.x = (withHud && !hudBigNow) ? sw - dw - dp(6) : (sw - dw) / 2;     // carre : coin haut droit ; grand panneau : centre
            lp.y = dp(4);
            if (prefs.dockX() >= 0 && prefs.dockY() >= 0) {
                lp.x = Math.max(0, Math.min(prefs.dockX(), sw - dw));
                lp.y = Math.max(0, Math.min(prefs.dockY(), screen()[1] - dp(80)));
            } else if (!withHud) {
                lp.x = sw - dp(48) - dp(6);
                lp.y = Math.round(screen()[1] * 0.50f);
            }
            stopLp = lp;

            final int slop = ViewConfiguration.get(this).getScaledTouchSlop();
            dock.setOnTouchListener(new View.OnTouchListener() {
                private float downX, downY;
                private int startX, startY;
                private boolean moved;
                private int hit = -1;

                private int controlAt(float rx, float ry) {
                    int[] l = new int[2];
                    int pad = dp(5);
                    for (int i = 0; i < ctlViews.size(); i++) {
                        View c = ctlViews.get(i);
                        if (c.getVisibility() != View.VISIBLE || !c.isShown() || c.getWidth() <= 0) continue;     // v1.10.34 : un bouton du panneau replie ne doit jamais repondre
                        c.getLocationOnScreen(l);
                        if (rx >= l[0] - pad && rx <= l[0] + c.getWidth() + pad && ry >= l[1] - pad && ry <= l[1] + c.getHeight() + pad) return i;
                    }
                    return -1;
                }

                @Override public boolean onTouch(View v, MotionEvent e) {
                    switch (e.getActionMasked()) {
                        case MotionEvent.ACTION_DOWN:
                            downX = e.getRawX();
                            downY = e.getRawY();
                            startX = lp.x;
                            startY = lp.y;
                            moved = false;
                            hit = controlAt(downX, downY);
                            return true;
                        case MotionEvent.ACTION_MOVE: {
                            float dx = e.getRawX() - downX;
                            float dy = e.getRawY() - downY;
                            if (Math.abs(dx) > slop || Math.abs(dy) > slop) moved = true;
                            if (moved) {
                                int[] sc = screen();
                                lp.x = Math.max(0, Math.min(startX + Math.round(dx), sc[0] - v.getWidth()));
                                lp.y = Math.max(0, Math.min(startY + Math.round(dy), sc[1] - v.getHeight()));
                                try { wm.updateViewLayout(v, lp); } catch (Throwable ignored) { }
                            }
                            return true;
                        }
                        case MotionEvent.ACTION_UP:
                            if (moved) {
                                prefs.setDock(lp.x, lp.y);
                            } else if (hit >= 0 && hit < ctlActs.size()) {
                                final Runnable act = ctlActs.get(hit);
                                handler.post(act);
                            }
                            return true;
                        default:
                            return false;
                    }
                }
            });
            wm.addView(dock, lp);
            stopBtn = dock;
        } catch (Throwable t) {
            stopBtn = null;
            hudPanel = null;
            hudCompact = null;
            log("Bloc flottant indisponible : " + t.getMessage());
        }
        hudRefresh(true);
    }

    /** Panneau d'information + commandes (pause, vitesse, arret) : tout est DANS le panneau. */
    private View buildHudBox() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        java.util.Arrays.fill(hudStepState, -1);
        box.setBackground(clayPanel());
        box.setPadding(dp(9), dp(5), dp(9), dp(7));

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        hudMode = hudText(pr ? "PR.SOCIAL" : "TURBO", 11.5f, GOLD, true);
        hudMode.setLetterSpacing(0.12f);
        gold(hudMode);
        View sp = new View(this);
        hudCount = hudText("", 11f, GOLD, true);
        hudCount.setCompoundDrawables(hudIcon(R.drawable.ic_hud_check, 0xFF7DFFB8, 12), null, null, null);
        hudCount.setCompoundDrawablePadding(dp(4));
        gold(hudCount);
        ImageView hudBackIv = hudIconButton(R.drawable.ic_hud_back, GOLD, 0xAAFFC83D, new Runnable() {
            @Override public void run() {
                // v1.10.1 : retour sur TurboPR (le robot se met en pause pour ne pas rouvrir le site)
                if (!paused) togglePause();
                try {
                    Intent bi = new Intent(TurboBotService.this, MainActivity.class);
                    bi.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                    startActivity(bi);
                } catch (Throwable t) { log("Retour TurboPR impossible : " + t.getClass().getSimpleName()); }
            }
        });
        hudBackIv.setContentDescription("Retour sur TurboPR");
        LinearLayout.LayoutParams backLp = new LinearLayout.LayoutParams(dp(30), dp(26));
        backLp.rightMargin = dp(8);
        top.addView(hudBackIv, backLp);
        top.addView(hudMode, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        top.addView(sp, new LinearLayout.LayoutParams(0, 1, 1f));
        top.addView(hudCount, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        hudPauseIv = hudIconButton(R.drawable.ic_hud_pause, GOLD, 0xAAFFC83D, new Runnable() { @Override public void run() { togglePause(); } });
        hudSpeedTv = hudButton("×1", GOLD, 0xAAFFC83D, new Runnable() {
            @Override public void run() {
                if (hudSpeedRow != null) hudSpeedRow.setVisibility(hudSpeedRow.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE);
                if (hudFilterRow != null) hudFilterRow.setVisibility(View.GONE);
                hudRefresh(true);
            }
        });
        TextView stopTv = hudButton("ARRÊT", 0xFFFFFFFF, 0xFFFF6B7A, new Runnable() {
            @Override public void run() { stopInternal("arrêt manuel (bouton flottant)"); }
        });
        stopTv.setBackground(clay(0xFFE04A5A, 0xFF8A1626, 8, 0xFFFFC83D, 2));
        stopTv.setCompoundDrawables(hudIcon(R.drawable.ic_hud_stop, 0xFFFFFFFF, 11), null, null, null);
        stopTv.setCompoundDrawablePadding(dp(4));
        stopTv.setContentDescription("Arrêter TurboPR");
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(26));
        bl.leftMargin = dp(6);
        LinearLayout.LayoutParams pbl = new LinearLayout.LayoutParams(dp(30), dp(26));
        pbl.leftMargin = dp(6);
        hudMenuIv = hudIconButton(R.drawable.ic_hud_menu, GOLD, 0xAAFFC83D, new Runnable() {
            @Override public void run() {
                if (hudFilterRow != null) hudFilterRow.setVisibility(hudFilterRow.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE);
                if (hudSpeedRow != null) hudSpeedRow.setVisibility(View.GONE);
                hudRefresh(true);
            }
        });
        hudMenuIv.setContentDescription("Réseaux et types de tâches");
        top.addView(hudMenuIv, pbl);
        top.addView(hudPauseIv, pbl);
        gold(hudSpeedTv);
        top.addView(hudSpeedTv, bl);
        top.addView(stopTv, bl);
        box.addView(top);

        LinearLayout steps = new LinearLayout(this);
        steps.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams slp0 = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        slp0.topMargin = dp(4);
        for (int i = 0; i < 5; i++) {
            TextView t = hudText(PHASES[i], 8.5f, 0xFFFF9A3D, true);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, dp(2), 0, dp(2));
            t.setBackground(clay(0xFF2E2E2E, 0xFF111111, 8, 0, 0));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            lp.leftMargin = i == 0 ? 0 : dp(3);
            steps.addView(t, lp);
            hudSteps[i] = t;
        }
        box.addView(steps, slp0);

        // Reglage de la vitesse (cache ; s'ouvre avec le bouton ×N)
        hudSpeedRow = new LinearLayout(this);
        hudSpeedRow.setOrientation(LinearLayout.HORIZONTAL);
        hudSpeedRow.setVisibility(View.GONE);
        LinearLayout.LayoutParams srl = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        srl.topMargin = dp(5);
        for (int i = 0; i < 5; i++) {
            final int lv = i + 1;
            TextView c = hudButton(Prefs.speedName(lv), 0xFFC9B98F, 0x55E8B23A, new Runnable() {
                @Override public void run() { setSpeedLevel(lv); }
            });
            c.setTextSize(10f);
            c.setPadding(0, 0, 0, 0);
            LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(0, dp(26), 1f);
            cl.leftMargin = i == 0 ? 0 : dp(3);
            hudSpeedRow.addView(c, cl);
            hudSpeedChips[i] = c;
        }
        box.addView(hudSpeedRow, srl);

        // v1.10.17 : menu (bouton ≡) : un bloc par reseau avec SES types de tache (seulement ceux que le robot sait faire), tout coche par defaut ; toucher une puce la decoche / la recoche
        hudFilterRow = new LinearLayout(this);
        hudFilterRow.setOrientation(LinearLayout.VERTICAL);
        hudFilterRow.setVisibility(View.GONE);
        final String[] fNet = pr ? new String[]{"ig", "tt", "x"} : new String[]{"ig", "tt", "fb"};
        final String[] fNetLabel = { "Instagram", "TikTok", pr ? "X" : "Facebook" };
        final int[][] fKinds = { {1, 2}, {1, 2}, pr ? new int[]{1, 2, 3} : new int[]{1} };
        int chipIdx = 0;
        for (int ni = 0; ni < 3; ni++) {
            LinearLayout line = new LinearLayout(this);
            line.setOrientation(LinearLayout.HORIZONTAL);
            TextView nl = hudText(fNetLabel[ni], 10f, 0xFFD9C79A, true);
            nl.setGravity(Gravity.CENTER_VERTICAL);
            line.addView(nl, new LinearLayout.LayoutParams(0, dp(24), 1.15f));
            for (int j = 0; j < fKinds[ni].length; j++) {
                final String fnet = fNet[ni];
                final int fk = fKinds[ni][j];
                TextView c = hudButton(fk == 1 ? "Abonnement" : fk == 2 ? "J'aime" : "Commentaire", 0xFFC9B98F, 0x55E8B23A, new Runnable() {
                    @Override public void run() { hudToggleKind(fnet, fk); }
                });
                c.setTextSize(9f);
                c.setPadding(0, 0, 0, 0);
                LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(0, dp(24), 1f);
                cl.leftMargin = dp(3);
                line.addView(c, cl);
                hudFilterNet[chipIdx] = fnet;
                hudFilterKind[chipIdx] = fk;
                hudFilterChips[chipIdx] = c;
                chipIdx++;
            }
            LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            ll.topMargin = ni == 0 ? 0 : dp(3);
            hudFilterRow.addView(line, ll);
        }
        LinearLayout.LayoutParams frl = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        frl.topMargin = dp(4);
        box.addView(hudFilterRow, frl);

        hudMsg = hudText("", 11.5f, 0xFFFFFFFF, true);
        gold(hudMsg);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        mlp.topMargin = dp(3);
        // v1.10.34 : « RÉDUIRE » rend le panneau au petit carre
        LinearLayout msgRow = new LinearLayout(this);
        msgRow.setOrientation(LinearLayout.HORIZONTAL);
        msgRow.setGravity(Gravity.CENTER_VERTICAL);
        msgRow.addView(hudMsg, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView shrinkTv = hudButton("RÉDUIRE", GOLD, 0xAAFFC83D, new Runnable() { @Override public void run() { hudSetBig(false); } });
        shrinkTv.setTextSize(9f);
        shrinkTv.setPadding(dp(6), 0, dp(6), 0);
        shrinkTv.setContentDescription("Réduire le panneau en petit carré");
        LinearLayout.LayoutParams shl = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(22));
        shl.leftMargin = dp(6);
        msgRow.addView(shrinkTv, shl);
        box.addView(msgRow, mlp);
        hudMsg2 = hudText("", 9.5f, 0xFFD9C79A, false);
        box.addView(hudMsg2);
        return box;
    }

    /**
     * v1.10.34 : petit carre (par defaut) : l'action en cours (UNE seule : TACHE, COMMENCER, LIEN, VERIFIER, SUIVANTE),
     * le bouton pause, et « AFFICHER » qui ouvre le grand panneau (avec ARRET). Se deplace au doigt comme le grand panneau.
     */
    private View buildHudCompact() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setGravity(Gravity.CENTER);
        c.setBackground(clayPanel());
        c.setPadding(dp(6), dp(5), dp(6), dp(8));
        c.setMinimumHeight(dp(HUD_SQ));
        hudCState = -2;

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView mode = hudText(pr ? "PR.SOCIAL" : "TURBO", 9f, GOLD, true);
        mode.setLetterSpacing(0.06f);
        gold(mode);
        hudCCount = hudText("", 9.5f, GOLD, true);
        hudCCount.setCompoundDrawables(hudIcon(R.drawable.ic_hud_check, 0xFF7DFFB8, 10), null, null, null);
        hudCCount.setCompoundDrawablePadding(dp(2));
        gold(hudCCount);
        head.addView(mode, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(hudCCount, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        c.addView(head, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        hudCPhase = hudText("…", 11f, 0xFFFF9A3D, true);
        hudCPhase.setGravity(Gravity.CENTER);
        hudCPhase.setPadding(dp(2), dp(5), dp(2), dp(5));
        hudCPhase.setBackground(clay(0xFF2E2E2E, 0xFF111111, 8, 0xFFFF8A2A, 1));
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        plp.topMargin = dp(5);
        c.addView(hudCPhase, plp);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        hudCPauseIv = hudIconButton(R.drawable.ic_hud_pause, GOLD, 0xAAFFC83D, new Runnable() { @Override public void run() { togglePause(); } });
        hudCPauseIv.setContentDescription("Pause / reprise");
        row.addView(hudCPauseIv, new LinearLayout.LayoutParams(dp(34), dp(28)));
        TextView show = hudButton("AFFICHER", GOLD, 0xAAFFC83D, new Runnable() { @Override public void run() { hudSetBig(true); } });
        show.setTextSize(8.5f);
        show.setPadding(dp(2), 0, dp(2), 0);
        show.setContentDescription("Afficher le grand panneau");
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(0, dp(28), 1f);
        sl.leftMargin = dp(4);
        row.addView(show, sl);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rlp.topMargin = dp(5);
        c.addView(row, rlp);
        return c;
    }

    /** v1.10.34 : bascule petit carre <-> grand panneau (le choix est memorise). */
    private void hudSetBig(boolean big) {
        prefs.setHudBig(big);
        hudApplySize();
        hudRefresh(true);
    }

    private void hudApplySize() {
        if (stopBtn == null || stopLp == null || hudPanel == null || hudCompact == null) return;
        try {
            boolean big = prefs.hudBig();
            hudPanel.setVisibility(big ? View.VISIBLE : View.GONE);
            hudCompact.setVisibility(big ? View.GONE : View.VISIBLE);
            int[] sc = screen();
            int w = big ? Math.min(sc[0] - dp(12), dp(470)) : dp(HUD_SQ);
            stopLp.width = w;
            stopLp.x = Math.max(0, Math.min(stopLp.x, sc[0] - w));
            stopLp.y = Math.max(0, Math.min(stopLp.y, sc[1] - dp(HUD_SQ)));
            ((WindowManager) getSystemService(Context.WINDOW_SERVICE)).updateViewLayout(stopBtn, stopLp);
        } catch (Throwable t) { log("Panneau : changement de taille impossible : " + t.getClass().getSimpleName()); }
    }

    /** Met a jour le panneau (au plus 3 fois par seconde, sauf changement d'etape ou nouvelle action). */
    private void hudRefresh(boolean force) {
        if (hudPanel == null) return;
        long now = SystemClock.uptimeMillis();
        if (!force && now - lastHudAt < 120) return;
        lastHudAt = now;
        try {
            long sec = Math.max(0L, (SystemClock.elapsedRealtime() - sessionStartMs) / 1000);
            hudCount.setText(sessionDone + "   " + String.format(Locale.US, "%02d:%02d", sec / 60, sec % 60));
            int p = phase;
            for (int i = 0; i < 5; i++) {
                TextView t = hudSteps[i];
                int st = i == p ? 2 : i < p ? 1 : 0;
                if (hudStepState[i] == st) continue;
                hudStepState[i] = st;
                if (st == 2) { t.setBackground(clay(0xFF5BE38F, 0xFF1E9E52, 8, 0xFFB6FFD3, 1)); t.setTextColor(0xFF04260F); }      // etape en cours : remplie VERTE
                else if (st == 1) { t.setBackground(clay(0xFFFFA24A, 0xFFD9560C, 8, 0, 0)); t.setTextColor(0xFF2A1200); }          // faite : orange
                else { t.setBackground(clay(0xFF2E2E2E, 0xFF111111, 8, 0xFFFF8A2A, 1)); t.setTextColor(0xFFFF9A3D); }             // a venir : texte orange
            }
            if (hudPauseIv != null) {
                hudPauseIv.setImageResource(paused ? R.drawable.ic_hud_play : R.drawable.ic_hud_pause);
                hudPauseIv.setColorFilter(paused ? 0xFF7DFFB8 : GOLD, PorterDuff.Mode.SRC_IN);
            }
            if (hudSpeedTv != null) hudSpeedTv.setText("×" + Prefs.speedFactor(prefs.speed()));
            int curSp = prefs.speed();
            for (int i = 0; i < 5; i++) {
                TextView c = hudSpeedChips[i];
                if (c == null) continue;
                boolean on = i + 1 == curSp;
                c.setTextColor(on ? 0xFF2A1A00 : 0xFFC9B98F);
                ((GradientDrawable) c.getBackground()).setColors(on ? new int[]{0xFFFFE28A, 0xFFD99A1E} : new int[]{0xFF343434, 0xFF121212});
            }
            for (int i = 0; i < hudFilterChips.length; i++) {
                TextView c = hudFilterChips[i];
                if (c == null || hudFilterNet[i] == null) continue;
                boolean on = netAllows(hudFilterNet[i]) && prefs.kindOn(hudFilterNet[i], hudFilterKind[i]);
                c.setTextColor(on ? 0xFF04260F : 0xFF8F8670);
                ((GradientDrawable) c.getBackground()).setColors(on ? new int[]{0xFF7DFFB8, 0xFF1E9E52} : new int[]{0xFF343434, 0xFF121212});
            }
            String[] ev = recentEvents();
            hudMsg.setText(paused ? "En pause" : ev.length > 0 ? ev[0] : status);
            hudMsg2.setText(ev.length > 1 ? ev[1] : "");
            hudRefreshCompact();
        } catch (Throwable ignored) { }
    }

    /** v1.10.34 : met a jour le petit carre : une seule action affichee (ou « PAUSE »), le compteur et le bouton pause. */
    private void hudRefreshCompact() {
        if (hudCompact == null || hudCPhase == null) return;
        if (hudCCount != null) hudCCount.setText(String.valueOf(sessionDone));
        if (hudCPauseIv != null) {
            hudCPauseIv.setImageResource(paused ? R.drawable.ic_hud_play : R.drawable.ic_hud_pause);
            hudCPauseIv.setColorFilter(paused ? 0xFF7DFFB8 : GOLD, PorterDuff.Mode.SRC_IN);
        }
        int p = phase;
        int cs = paused ? 9 : (p >= 0 && p < PHASES.length ? p : -1);
        if (cs == hudCState) return;
        hudCState = cs;
        if (cs == 9) {
            hudCPhase.setText("PAUSE");
            hudCPhase.setTextColor(0xFF2A1A00);
            hudCPhase.setBackground(clay(0xFFFFE28A, 0xFFD99A1E, 8, 0, 0));
        } else if (cs >= 0) {
            hudCPhase.setText(PHASES[cs]);
            hudCPhase.setTextColor(0xFF04260F);
            hudCPhase.setBackground(clay(0xFF5BE38F, 0xFF1E9E52, 8, 0xFFB6FFD3, 1));
        } else {
            hudCPhase.setText("…");
            hudCPhase.setTextColor(0xFFFF9A3D);
            hudCPhase.setBackground(clay(0xFF2E2E2E, 0xFF111111, 8, 0xFFFF8A2A, 1));
        }
    }

    /** Rectangle du bloc flottant a l'ecran (coordonnees ecran reelles, comme les gestes). */
    private Rect dockRect() {
        if (stopBtn == null) return null;
        int[] loc = new int[2];
        try { stopBtn.getLocationOnScreen(loc); } catch (Throwable t) { return null; }
        int w = stopBtn.getWidth() > 0 ? stopBtn.getWidth() : dp(300);
        int h = stopBtn.getHeight() > 0 ? stopBtn.getHeight() : dp(60);
        return new Rect(loc[0], loc[1], loc[0] + w, loc[1] + h);
    }

    /** Le point (x, y) est-il sous le bloc flottant (marge 8 dp) ? */
    private boolean overlayCovers(float x, float y) {
        Rect r = dockRect();
        if (r == null) return false;
        int m = dp(8);
        return x >= r.left - m && x <= r.right + m && y >= r.top - m && y <= r.bottom + m;
    }

    /** Deplace le bloc flottant loin du point (x, y) qu'on va toucher (temporaire : la position choisie par l'utilisateur reste memorisee). */
    private void parkStop(float x, float y) {
        Rect r = dockRect();
        if (r == null || stopLp == null) return;
        int[] sc = screen();
        int w = r.width(), h = r.height();
        int offY = r.top - stopLp.y;      // decalage entre repere de la fenetre et repere ecran (barre d'etat)
        int offX = r.left - stopLp.x;
        int[][] spots = {                  // positions ecran (x, y du coin haut-gauche)
                {(sc[0] - w) / 2, statusBarH() + dp(4)},
                {(sc[0] - w) / 2, sc[1] - h - dp(110)},
                {(sc[0] - w) / 2, Math.round(sc[1] * 0.40f)},
                {(sc[0] - w) / 2, Math.round(sc[1] * 0.62f)}
        };
        int m = dp(8);
        for (int[] sp : spots) {
            boolean hit = x >= sp[0] - m && x <= sp[0] + w + m && y >= sp[1] - m && y <= sp[1] + h + m;
            if (hit) continue;
            stopLp.x = Math.max(0, sp[0] - offX);
            stopLp.y = Math.max(0, sp[1] - offY);
            try {
                ((WindowManager) getSystemService(Context.WINDOW_SERVICE)).updateViewLayout(stopBtn, stopLp);
                log("Bloc flottant déplacé (il couvrait le point à toucher)");
            } catch (Throwable ignored) { }
            return;
        }
    }

    private void hideOverlay() {
        View o = stopBtn;
        stopBtn = null;
        hudPanel = null;
        hudCompact = null;
        hudCPhase = null;
        hudCPauseIv = null;
        hudCCount = null;
        stopLp = null;
        WindowManager wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        if (o != null) { try { wm.removeViewImmediate(o); } catch (Throwable ignored) { } }
        hideCursor();
    }

    // =====================================================================
    //  Curseur « souris » : une fleche visible qui glisse vers le point touche puis « clique »
    // =====================================================================

    private static final class CursorView extends View {
        private final android.graphics.Paint fill = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Paint edge = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Paint wave = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final Path arrow = new Path();
        private final float d;
        float ripple = 0f;       // 0 = pas d'onde ; 0..1 = onde du clic

        CursorView(Context c) {
            super(c);
            d = c.getResources().getDisplayMetrics().density;
            fill.setStyle(android.graphics.Paint.Style.FILL);
            fill.setColor(0xFFFFFFFF);
            edge.setStyle(android.graphics.Paint.Style.STROKE);
            edge.setStrokeWidth(1.4f * d);
            edge.setStrokeJoin(android.graphics.Paint.Join.ROUND);
            edge.setColor(0xFF05070D);
            wave.setStyle(android.graphics.Paint.Style.STROKE);
            wave.setStrokeWidth(3f * d);
            float k = 1.35f * d;
            arrow.moveTo(0, 0);
            arrow.lineTo(0, 17 * k);
            arrow.lineTo(4.3f * k, 13.2f * k);
            arrow.lineTo(7.4f * k, 20.2f * k);
            arrow.lineTo(10f * k, 19f * k);
            arrow.lineTo(6.9f * k, 12.3f * k);
            arrow.lineTo(12.2f * k, 12.3f * k);
            arrow.close();
        }

        @Override protected void onDraw(Canvas cv) {
            float cx = 32f * d, cy = 32f * d;      // pointe de la fleche = centre de la vue
            if (ripple > 0f) {
                wave.setColor(((int) (200 * (1f - ripple)) << 24) | 0x00FF2BD6);
                cv.drawCircle(cx, cy, (6f + 24f * ripple) * d, wave);
                fill.setColor(((int) (90 * (1f - ripple)) << 24) | 0x0022E4FF);
                cv.drawCircle(cx, cy, (4f + 14f * ripple) * d, fill);
                fill.setColor(0xFFFFFFFF);
            }
            cv.save();
            cv.translate(cx, cy);
            cv.drawPath(arrow, fill);
            cv.drawPath(arrow, edge);
            cv.restore();
        }
    }

    private boolean cursorReady;
    private CursorView cursorView;
    private WindowManager.LayoutParams cursorLp;
    private float curX = -1f, curY = -1f;
    private android.animation.ValueAnimator cursorAnim;
    private int cursorSeq;

    /** Fait glisser le curseur jusqu'a (x0, y0), puis (balayage) jusqu'a (x1, y1), avec une onde au moment du clic. */
    private void showCursor(final float x0, final float y0, final float x1, final float y1, final long glide, final long dur, final boolean click) {
        if (!prefs.cursor()) return;
        handler.post(new Runnable() {
            @Override public void run() {
                if (!running) return;
                try {
                    WindowManager wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
                    if (cursorView == null) {
                        cursorView = new CursorView(TurboBotService.this);
                        cursorLp = new WindowManager.LayoutParams(dp(64), dp(64),
                                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                                PixelFormat.TRANSLUCENT);
                        cursorLp.gravity = Gravity.TOP | Gravity.START;
                        cursorLp.x = Math.round(x0) - dp(32);
                        cursorLp.y = Math.round(y0) - dp(32);
                        wm.addView(cursorView, cursorLp);
                        curX = x0;
                        curY = y0;
                    }
                    if (cursorAnim != null) cursorAnim.cancel();
                    cursorSeq++;
                    final int mySeq = cursorSeq;
                    final float sx = curX < 0 ? x0 : curX, sy = curY < 0 ? y0 : curY;
                    final boolean swipe = Math.abs(x1 - x0) + Math.abs(y1 - y0) > dp(24);
                    final float tx = swipe ? x1 : x0, ty = swipe ? y1 : y0;
                    // 1) glisse jusqu'au point de depart ; 2) si balayage : suit le doigt ; 3) onde de clic
                    final android.animation.ValueAnimator va = android.animation.ValueAnimator.ofFloat(0f, 1f);
                    va.setDuration(glide + (swipe ? Math.max(120L, dur) : 0L));
                    va.setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator());
                    final float split = swipe ? (float) glide / (glide + Math.max(120L, dur)) : 1f;
                    va.addUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() {
                        @Override public void onAnimationUpdate(android.animation.ValueAnimator a) {
                            float f = (Float) a.getAnimatedValue();
                            float px, py;
                            if (f <= split) { float g = f / split; px = sx + (x0 - sx) * g; py = sy + (y0 - sy) * g; }
                            else { float g = (f - split) / (1f - split); px = x0 + (tx - x0) * g; py = y0 + (ty - y0) * g; }
                            if (cursorView == null) return;
                            cursorLp.x = Math.round(px) - dp(32);
                            cursorLp.y = Math.round(py) - dp(32);
                            curX = px;
                            curY = py;
                            
                            try { ((WindowManager) getSystemService(Context.WINDOW_SERVICE)).updateViewLayout(cursorView, cursorLp); } catch (Throwable ignored) { }
                            cursorView.invalidate();
                        }
                    });
                    final boolean[] cancelled = {false};
                    va.addListener(new android.animation.AnimatorListenerAdapter() {
                        @Override public void onAnimationCancel(android.animation.Animator an) { cancelled[0] = true; }
                        @Override public void onAnimationEnd(android.animation.Animator an) {
                            if (!click || cancelled[0] || cursorView == null) return;
                            final android.animation.ValueAnimator rv = android.animation.ValueAnimator.ofFloat(0.5f, 1f);
                            rv.setDuration(260L);
                            rv.addUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() {
                                @Override public void onAnimationUpdate(android.animation.ValueAnimator a) {
                                    if (cursorView == null) return;
                                    float v = (Float) a.getAnimatedValue();
                                    cursorView.ripple = v >= 1f ? 0f : v;
                                    cursorView.invalidate();
                                }
                            });
                            rv.start();
                            // Au repos le curseur se gare au BORD DROIT de l'ecran, a la hauteur du dernier appui (jamais au centre)
                            handler.postDelayed(new Runnable() {
                                @Override public void run() {
                                    if (mySeq != cursorSeq || cursorView == null || !running) return;
                                    final float fx = curX, fy = curY;
                                    final float ex = screen()[0] - dp(10);
                                    final android.animation.ValueAnimator pv = android.animation.ValueAnimator.ofFloat(0f, 1f);
                                    pv.setDuration(380L);
                                    pv.addUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() {
                                        @Override public void onAnimationUpdate(android.animation.ValueAnimator a) {
                                            if (cursorView == null || mySeq != cursorSeq) return;
                                            float g = (Float) a.getAnimatedValue();
                                            curX = fx + (ex - fx) * g;
                                            curY = fy;
                                            cursorLp.x = Math.round(curX) - dp(32);
                                            cursorLp.y = Math.round(curY) - dp(32);
                                            try { ((WindowManager) getSystemService(Context.WINDOW_SERVICE)).updateViewLayout(cursorView, cursorLp); } catch (Throwable ignored) { }
                                        }
                                    });
                                    cursorAnim = pv;
                                    pv.start();
                                }
                            }, 650L);
                        }
                    });
                    cursorAnim = va;
                    va.start();
                } catch (Throwable t) {
                    log("Curseur indisponible : " + t.getMessage());
                }
            }
        });
    }

    private void hideCursor() {
        final CursorView v = cursorView;
        cursorView = null;
        curX = -1f;
        curY = -1f;
        if (v == null) return;
        try { if (cursorAnim != null) cursorAnim.cancel(); } catch (Throwable ignored) { }
        try { ((WindowManager) getSystemService(Context.WINDOW_SERVICE)).removeViewImmediate(v); } catch (Throwable ignored) { }
    }

    // =====================================================================
    //  v1.6.3 : dump automatique, notifications, gains
    // =====================================================================

    /** La ligne est-elle une tache Instagram ? Texte avec « instagram », sinon on regarde la meme carte : un autre reseau = refus. */
    private boolean rowIsInstagram(Screen s, Item x) {
        if (netName(x.t)) return true;
        if (x.t.contains("instagram") || x.t.contains("tiktok") || x.t.contains("facebook")) return false;   // reseau decoche
        int band = Math.max(150, x.r.height() * 3);
        for (Item y : s.items) {
            if (y == x || y.t.isEmpty() || Math.abs(y.r.centerY() - x.r.centerY()) > band) continue;
            if (netName(y.t)) return true;
        }
        for (Item y : s.items) {
            if (y == x || y.t.isEmpty() || Math.abs(y.r.centerY() - x.r.centerY()) > band) continue;
            if (Rules.isOtherNetwork(y.t)) return false;
        }
        return true;
    }

    /** Le texte nomme-t-il un reseau coche (Instagram, TikTok, Facebook pour TurboAbonnes) ? */
    private boolean netName(String t) {
        return (prefs.netIg() && t.contains("instagram")) || (prefs.netTt() && t.contains("tiktok")) || (!prefs.isPr() && prefs.netFb() && t.contains("facebook"));
    }

    /** Montant de la « Récompense » lu dans la fenetre de tache (le plus proche sous le mot « Récompense »). */
    private void grabReward(Screen s) {
        Item rec = null;
        for (Item x : s.items) if (x.t.equals("récompense") || x.t.equals("recompense")) { rec = x; break; }
        if (rec == null) return;
        Item best = null;
        for (Item x : s.items) {
            if (x.t.isEmpty() || Rules.rewardOf(x.t) < 0 || x.r.centerY() < rec.r.centerY() || x.r.centerY() > rec.r.centerY() + 260) continue;
            if (Math.abs(x.r.centerX() - rec.r.centerX()) > 320) continue;
            if (best == null || x.r.centerY() < best.r.centerY()) best = x;
        }
        if (best != null) rewardPending = Rules.rewardOf(best.t);
    }

    /** Enregistre l'ecran + le journal recent (a envoyer pour corriger sans deviner). Au plus 1 fois / 15 s. */
    private void autoDump(String why) {
        long now = SystemClock.uptimeMillis();
        if (now - lastAutoDumpAt < 15000L) return;
        lastAutoDumpAt = now;
        AccessibilityNodeInfo r = null;
        try {
            r = getRootInActiveWindow();
            StringBuilder sb = new StringBuilder(16384);
            sb.append("DUMP AUTOMATIQUE : ").append(why).append('\n');
            sb.append("site=").append(prefs.siteName()).append(" type=").append(curKind).append(" preuve=").append(needProof)
                    .append(" lienOuvert=").append(igVisited).append(" actionFaite=").append(followDone).append(" capture=").append(shotTaken).append('\n');
            sb.append("--- journal récent ---\n");
            String lt = logText();
            if (lt.length() > 6000) lt = lt.substring(lt.length() - 6000);
            sb.append(lt).append("--- écran ---\n");
            if (r == null) sb.append("(aucune fenêtre lisible)\n"); else sb.append(buildDump(r));
            try (FileOutputStream out = new FileOutputStream(dumpFile(this))) {
                out.write(sb.toString().getBytes(StandardCharsets.UTF_8));
            }
            log("Dump automatique enregistré : " + Rules.clip(why, 50));
        } catch (Throwable t) {
            log("Dump automatique impossible : " + t.getClass().getSimpleName());
        } finally {
            safeRecycle(r);
        }
    }

    /** Notification (si autorisee dans Android et activee dans les reglages). */
    private void notifyAlert(String title, String text) {
        if (prefs == null || !prefs.notif()) return;
        try {
            android.app.NotificationManager nm = (android.app.NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            if (Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(new android.app.NotificationChannel("turbobot_alerts", "Alertes TurboPR", android.app.NotificationManager.IMPORTANCE_HIGH));
            }
            Intent i = new Intent(this, MainActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            android.app.PendingIntent pi = android.app.PendingIntent.getActivity(this, 0, i,
                    Build.VERSION.SDK_INT >= 23 ? (android.app.PendingIntent.FLAG_IMMUTABLE | android.app.PendingIntent.FLAG_UPDATE_CURRENT) : android.app.PendingIntent.FLAG_UPDATE_CURRENT);
            android.app.Notification.Builder b = Build.VERSION.SDK_INT >= 26
                    ? new android.app.Notification.Builder(this, "turbobot_alerts") : new android.app.Notification.Builder(this);
            b.setSmallIcon(android.R.drawable.stat_sys_warning).setContentTitle(title).setContentText(text)
                    .setStyle(new android.app.Notification.BigTextStyle().bigText(text)).setAutoCancel(true).setContentIntent(pi);
            nm.notify(1001, b.build());
        } catch (Throwable t) {
            log("Notification impossible : " + t.getClass().getSimpleName());
        }
    }

    // =====================================================================
    //  Dump de l'ecran (pour trouver l'identifiant du bouton j'aime)
    // =====================================================================

    private void doDump() {
        String text;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) {
            text = "Aucune fenêtre active lisible au moment du dump.\n";
        } else {
            try {
                text = buildDump(root);
            } catch (Throwable t) {
                text = "Erreur pendant le dump : " + t + "\n";
            } finally {
                safeRecycle(root);
            }
        }
        try (FileOutputStream out = new FileOutputStream(dumpFile(this))) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
        } catch (Throwable t) {
            log("Écriture du dump impossible : " + t.getMessage());
        }
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("turbobot-dump", text));
        } catch (Throwable ignored) { }
        log("Dump enregistré (" + text.length() + " caractères)");
        Toast.makeText(getApplicationContext(),
                "Dump copié (" + text.length() + " car.). Collez-le ou partagez-le.",
                Toast.LENGTH_LONG).show();
    }

    private String buildDump(AccessibilityNodeInfo root) {
        int[] sc = screen();
        StringBuilder sb = new StringBuilder(8192);
        sb.append("TurboPR dump\n");
        sb.append("date=").append(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date())).append('\n');
        sb.append("package=").append(root.getPackageName()).append('\n');
        sb.append("navigateur=").append(prefs.browserPkg()).append('\n');
        sb.append("ecran=").append(sc[0]).append('x').append(sc[1])
                .append(" sdk=").append(Build.VERSION.SDK_INT)
                .append(" appareil=").append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append('\n');
        sb.append("legende: C=cliquable L=clic long S=defilable V=visible\n---\n");
        int[] counter = {0};
        dumpNode(root, 0, sb, counter);
        sb.append("---\nnoeuds=").append(counter[0]).append('\n');
        return sb.toString();
    }

    private void dumpNode(AccessibilityNodeInfo n, int depth, StringBuilder sb, int[] counter) {
        if (n == null || depth > MAX_DEPTH || counter[0] >= MAX_NODES || sb.length() > 140000) return;
        counter[0]++;
        Rect b = new Rect();
        n.getBoundsInScreen(b);
        for (int i = 0; i < depth && i < 30; i++) sb.append(' ');
        sb.append(Rules.simpleName(n.getClassName() == null ? null : n.getClassName().toString()));
        String id = n.getViewIdResourceName();
        if (id != null) sb.append(" id=").append(id);
        CharSequence t = n.getText();
        if (t != null && t.length() > 0) sb.append(" text=\"").append(Rules.clip(t, 60)).append('"');
        CharSequence d = n.getContentDescription();
        if (d != null && d.length() > 0) sb.append(" desc=\"").append(Rules.clip(d, 60)).append('"');
        sb.append(" [").append(b.left).append(',').append(b.top).append(',')
                .append(b.right).append(',').append(b.bottom).append("] ");
        if (n.isClickable()) sb.append('C');
        if (n.isLongClickable()) sb.append('L');
        if (n.isScrollable()) sb.append('S');
        if (n.isVisibleToUser()) sb.append('V');
        sb.append('\n');
        int cc = n.getChildCount();
        for (int i = 0; i < cc; i++) {
            AccessibilityNodeInfo c = n.getChild(i);
            if (c == null) continue;
            try {
                dumpNode(c, depth + 1, sb, counter);
            } finally {
                safeRecycle(c);
            }
        }
    }
}
