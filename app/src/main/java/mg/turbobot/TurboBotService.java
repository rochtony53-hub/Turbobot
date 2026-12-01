package mg.turbobot;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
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
    private static final ArrayDeque<String> LOG = new ArrayDeque<>();

    // ---------- Etat interne ----------
    private Handler handler;
    private Prefs prefs;
    private final Random rnd = new Random();
    private volatile boolean running;
    private int errors, gestureFails, nullRoots;
    private boolean gestureBusy;
    private long gestureStartedAt;
    private View overlay;

    // Etat de la tache en cours
    private boolean followDone;      // Suivre effectue (ou deja suivi) : il faut verifier
    private boolean followClicked;
    private boolean failedLink;      // lien/profil inutilisable : declarer "le lien ne marche pas"
    private boolean waitingIg;
    private long linkAt;
    private int linkTries, linkWait, verifyTries, followRetries, igTicks, returnTries, idleTicks;
    private long lastCountAt;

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

    private static void setStatus(String s) {
        if (!s.equals(status)) {
            status = s;
            log(s);
        }
    }

    // =====================================================================
    //  Cycle de vie
    // =====================================================================

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        handler = new Handler(Looper.getMainLooper());
        prefs = new Prefs(this);
        instance = this;
        status = "Service prêt";
        log("Service d'accessibilité connecté");
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) { }
    @Override public void onInterrupt() { }

    @Override
    public boolean onUnbind(Intent intent) {
        stopInternal("service désactivé");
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
        running = true;
        resetTask();
        errors = 0;
        gestureFails = 0;
        nullRoots = 0;
        gestureBusy = false;
        lastCountAt = -100000L;
        sessionDone = 0;
        sessionStartMs = SystemClock.elapsedRealtime();
        showOverlay();
        status = "Démarrage…";
        log("Tâche activée");
        handler.removeCallbacks(tick);
        handler.postDelayed(tick, 800);
        return true;
    }

    private void stopInternal(String why) {
        boolean was = running;
        running = false;
        if (handler != null) handler.removeCallbacks(tick);
        hideOverlay();
        if (was) {
            status = "Arrêté : " + why;
            log("Tâche arrêtée : " + why);
        }
    }

    private void resetTask() {
        followDone = false;
        followClicked = false;
        failedLink = false;
        waitingIg = false;
        linkAt = 0L;
        linkTries = 0;
        linkWait = 0;
        verifyTries = 0;
        followRetries = 0;
        igTicks = 0;
        returnTries = 0;
        idleTicks = 0;
    }

    // =====================================================================
    //  Boucle principale
    // =====================================================================

    private void onTick() {
        if (!running) return;
        long next;
        try {
            next = step();
            errors = 0;
        } catch (Throwable t) {
            errors++;
            log("Erreur interne : " + t.getClass().getSimpleName() + " " + t.getMessage());
            if (errors >= 8) {
                stopInternal("trop d'erreurs internes");
                return;
            }
            next = 2000;
        }
        if (running) handler.postDelayed(tick, Math.max(120L, next));
    }

    private long step() {
        long now = SystemClock.uptimeMillis();
        if (gestureBusy) {
            if (now - gestureStartedAt > 4000) {
                gestureBusy = false;
                gestureFails++;
                log("Geste sans réponse");
            } else {
                return 250;
            }
        }
        if (gestureFails >= 5) {
            stopInternal("gestes refusés (vérifiez les réglages d'accessibilité)");
            return 1000;
        }
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) {
            nullRoots++;
            setStatus("Écran illisible, nouvel essai…");
            if (nullRoots > 6 && (followDone || failedLink)) return goBack();
            return 1500;
        }
        Screen s = null;
        try {
            nullRoots = 0;
            CharSequence pc = root.getPackageName();
            String pkg = pc == null ? "" : pc.toString();
            s = scan(root);
            if (Rules.IG_PKG.equals(pkg)) return stepInstagram(s);
            if (s.has(MARK)) {
                if (!pkg.equals(prefs.browserPkg())) prefs.setBrowserPkg(pkg);
                return stepTurbo(s);
            }
            return stepElsewhere(pkg, s);
        } finally {
            if (s != null) s.release();
            safeRecycle(root);
        }
    }

    // =====================================================================
    //  Ecran TurboAbonnes
    // =====================================================================

    private long stepTurbo(Screen s) {
        returnTries = 0;
        waitingIgCheck();
        long now = SystemClock.uptimeMillis();

        // 1. Ecran "C'est note" : compter puis tache suivante
        Item it = s.first(NEXT);
        if (it != null) {
            if (now - lastCountAt > 4000) {
                prefs.addDone();
                sessionDone++;
                lastCountAt = now;
                log("Tâche validée (" + prefs.doneToday() + " aujourd'hui)");
            }
            int cap = prefs.maxPerDay();
            if (cap > 0 && prefs.doneToday() >= cap) {
                stopInternal("limite quotidienne atteinte (" + cap + ")");
                return 1000;
            }
            resetTask();
            click(it);
            return gapAfterTask();
        }

        // 2. Fenetre "En cours" (bouton Verifier present)
        it = s.first(VERIFY);
        if (it != null) {
            idleTicks = 0;
            if (failedLink) return reportBrokenLink(s);
            if (followDone) {
                verifyTries++;
                if (verifyTries > 3) {
                    log("Vérification sans résultat : tâche annulée");
                    Item c = s.first(CANCEL);
                    resetTask();
                    if (c != null) click(c);
                    return 2500;
                }
                setStatus("Vérification de l'abonnement…");
                click(it);
                return 3000;
            }
            return openLink(s);
        }

        // 3. Fenetre "Commencer"
        it = s.first(START);
        if (it != null) {
            idleTicks = 0;
            int cap = prefs.maxPerDay();
            if (cap > 0 && prefs.doneToday() >= cap) {
                stopInternal("limite quotidienne atteinte (" + cap + ")");
                return 1000;
            }
            resetTask();
            setStatus("Début d'une tâche…");
            click(it);
            return 1800;
        }

        // 4. Liste : premiere tache visible
        Item best = null;
        for (Item x : s.items) {
            if (!Rules.isTaskRow(x.t) || x.r.top <= 0) continue;
            if (best == null || x.r.top < best.r.top) best = x;
        }
        if (best != null) {
            idleTicks = 0;
            resetTask();
            setStatus("Ouverture d'une tâche…");
            click(best);
            return 1500;
        }

        idleTicks++;
        setStatus("Aucune tâche visible, en attente…");
        return 4000;
    }

    private void waitingIgCheck() {
        // De retour sur la page : le lien n'a pas ouvert Instagram -> on laisse openLink reessayer.
        if (waitingIg && SystemClock.uptimeMillis() - linkAt > 3500) waitingIg = false;
    }

    private long openLink(Screen s) {
        Item link = s.first(LINK);
        if (link == null) {
            linkWait++;
            if (linkWait > 6) {
                Item c = s.first(CANCEL);
                log("Lien introuvable : tâche annulée");
                resetTask();
                if (c != null) click(c);
            }
            return 1200;
        }
        long now = SystemClock.uptimeMillis();
        if (waitingIg && now - linkAt < 3500) return 700;
        linkTries++;
        if (linkTries > 6) {
            failedLink = true;
            log("Impossible d'ouvrir le lien Instagram");
            return 600;
        }
        int[] sc = screen();
        int method = (linkTries - 1) % 3;
        boolean done = false;
        if (method == 0) {
            Item icon = null;
            for (Item x : s.items) {
                if (!x.t.isEmpty() || x.clk == null) continue;
                if (x.r.left < link.r.left || Math.abs(x.r.centerY() - link.r.centerY()) > link.r.height()) continue;
                if (icon == null || x.r.left < icon.r.left) icon = x;
            }
            if (icon != null) { click(icon); done = true; }
        }
        if (!done && method <= 1) {
            tap(link.r.right + sc[0] * 0.035f, link.r.centerY());
            done = true;
        }
        if (!done) click(link);
        setStatus("Ouverture du profil Instagram…");
        waitingIg = true;
        linkAt = now;
        return 2500;
    }

    private long reportBrokenLink(Screen s) {
        Item b = s.first(BROKEN);
        if (b == null) b = s.first(CANCEL);
        log("Lien/compte inutilisable : tâche signalée");
        resetTask();
        if (b != null) click(b);
        return 2500;
    }

    /** Pause apres une tache : delai aleatoire, ou longue pause toutes les N taches. */
    private long gapAfterTask() {
        int pe = prefs.pauseEvery();
        if (pe > 0 && sessionDone > 0 && sessionDone % pe == 0) {
            long ms = (prefs.pauseMinS() + rnd.nextInt(prefs.pauseMaxS() - prefs.pauseMinS() + 1)) * 1000L;
            setStatus("Pause de " + (ms / 1000) + " s (protection du compte)");
            return ms;
        }
        int a = prefs.minGapS(), b = prefs.maxGapS();
        long ms = (a + rnd.nextInt(b - a + 1)) * 1000L + rnd.nextInt(700);
        setStatus("En cours · prochaine tâche dans " + (ms / 1000) + " s");
        return ms;
    }

    // =====================================================================
    //  Ecran Instagram
    // =====================================================================

    private long stepInstagram(Screen s) {
        igTicks++;
        waitingIg = false;
        if (s.has(BLOCKED)) {
            stopInternal("Instagram a limité l'action (réessayez plus tard, baissez la limite/jour)");
            return 1000;
        }
        if (followDone || failedLink) return goBack();
        if (s.has(UNAVAIL)) {
            failedLink = true;
            log("Profil indisponible");
            return goBack();
        }
        Item f = null;
        for (Item x : s.items) {
            if (!Rules.isFollowBtn(x.t) || x.r.top <= 0) continue;
            if (f == null || x.r.top < f.r.top) f = x;
        }
        boolean followed = s.has(FOLLOWED);
        if (followed && (followClicked || f == null)) {
            followDone = true;
            setStatus("Abonnement effectué, retour à TurboAbonnes…");
            return 700 + rnd.nextInt(600);
        }
        if (f != null && !followClicked) {
            click(f);
            followClicked = true;
            setStatus("Instagram : Suivre");
            return 1500 + rnd.nextInt(900);
        }
        if (f != null && followClicked) {
            followRetries++;
            if (followRetries < 3) followClicked = false;
            else { failedLink = true; log("Le bouton Suivre n'a pas réagi"); }
            return 900;
        }
        if (igTicks >= 5) logSample("instagram", s);
        if (igTicks > 12) {
            failedLink = true;
            log("Profil Instagram illisible");
        }
        return 900;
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

    private long stepElsewhere(String pkg, Screen s) {
        if (followDone || failedLink) return goBack();
        String bp = prefs.browserPkg();
        long now = SystemClock.uptimeMillis();
        if (pkg.equals(getPackageName()) && !bp.isEmpty()) {
            // Ecran de TurboBot lui-meme : on ouvre le navigateur tout seul
            if (now - lastLaunchAt > 6000) {
                lastLaunchAt = now;
                try {
                    Intent i = getPackageManager().getLaunchIntentForPackage(bp);
                    if (i != null) {
                        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        startActivity(i);
                        log("Ouverture du navigateur");
                    }
                } catch (Throwable t) {
                    log("Ouverture du navigateur impossible : " + t.getClass().getSimpleName());
                }
            }
            setStatus("Ouverture du navigateur…");
            return 1500;
        }
        if (pkg.equals(bp)) {
            setStatus("Page TurboAbonnes non reconnue (" + s.items.size() + " éléments lus) : ouvrez la page Tâches");
            logSample("navigateur", s);
        } else {
            setStatus("En pause : ouvrez TurboAbonnes (page Tâches). Écran lu : " + pkg);
        }
        return 1500;
    }

    private long goBack() {
        returnTries++;
        if (returnTries > 12) {
            stopInternal("impossible de revenir à TurboAbonnes");
            return 1000;
        }
        String bp = prefs.browserPkg();
        int m = (returnTries - 1) % 3;
        if (m == 0 && !bp.isEmpty()) {
            try {
                Intent i = getPackageManager().getLaunchIntentForPackage(bp);
                if (i != null) {
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
                    startActivity(i);
                    log("Retour : ouverture du navigateur");
                    return 1800;
                }
            } catch (Throwable t) {
                log("Retour direct impossible : " + t.getClass().getSimpleName());
            }
            m = 1;
        }
        if (m == 1) {
            performGlobalAction(GLOBAL_ACTION_RECENTS);
            final int[] sc = screen();
            handler.postDelayed(new Runnable() {
                @Override public void run() {
                    if (running) tap(sc[0] * 0.035f, sc[1] * 0.45f);
                }
            }, 1100);
            log("Retour : applications récentes");
            return 2600;
        }
        performGlobalAction(GLOBAL_ACTION_BACK);
        log("Retour : touche précédent");
        return 1500;
    }

    // =====================================================================
    //  Lecture de l'ecran
    // =====================================================================

    private static final class Item {
        String t;                 // texte ou description normalise ("" = icone cliquable)
        Rect r = new Rect();
        AccessibilityNodeInfo clk;    // ancetre cliquable (ou le noeud lui-meme)
    }

    private interface Pred { boolean ok(String t); }

    private static final Pred NEXT = new Pred() { public boolean ok(String t) { return Rules.isNext(t); } };
    private static final Pred VERIFY = new Pred() { public boolean ok(String t) { return Rules.isVerify(t); } };
    private static final Pred START = new Pred() { public boolean ok(String t) { return Rules.isStart(t); } };
    private static final Pred LINK = new Pred() { public boolean ok(String t) { return Rules.isLinkText(t); } };
    private static final Pred BROKEN = new Pred() { public boolean ok(String t) { return Rules.isBrokenLink(t); } };
    private static final Pred CANCEL = new Pred() { public boolean ok(String t) { return Rules.isCancelTask(t); } };
    private static final Pred MARK = new Pred() { public boolean ok(String t) { return Rules.isTurboMarker(t); } };
    private static final Pred BLOCKED = new Pred() { public boolean ok(String t) { return Rules.isActionBlocked(t); } };
    private static final Pred UNAVAIL = new Pred() { public boolean ok(String t) { return Rules.isUnavailable(t); } };
    private static final Pred FOLLOWED = new Pred() { public boolean ok(String t) { return Rules.isFollowedText(t); } };

    private static final class Screen {
        final List<Item> items = new ArrayList<>();
        final List<AccessibilityNodeInfo> nodes = new ArrayList<>();

        boolean has(Pred p) { return first(p) != null; }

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
            if ((!t.isEmpty() || icon) && b.width() > 0 && b.height() > 0) {
                Item i = new Item();
                i.t = t;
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
        String key = it.t + "@" + it.r.centerX() + "," + it.r.centerY();
        if (key.equals(lastClickKey)) clickRepeat++; else { lastClickKey = key; clickRepeat = 0; }
        boolean tapFirst = clickRepeat % 2 == 0;
        boolean ok = false;
        if (!tapFirst && it.clk != null) {
            try { ok = it.clk.performAction(AccessibilityNodeInfo.ACTION_CLICK); } catch (Throwable ignored) { }
        }
        if (!ok) ok = tap(it.r.centerX(), it.r.centerY());
        return ok;
    }

    private boolean tap(float x, float y) {
        Path p = new Path();
        p.moveTo(x, y);
        return gesture(p, 60);
    }

    private boolean gesture(Path p, long durationMs) {
        GestureDescription.Builder b = new GestureDescription.Builder();
        b.addStroke(new GestureDescription.StrokeDescription(p, 0, Math.max(1L, durationMs)));
        gestureBusy = true;
        gestureStartedAt = SystemClock.uptimeMillis();
        boolean accepted;
        try {
            accepted = dispatchGesture(b.build(), new GestureResultCallback() {
                @Override public void onCompleted(GestureDescription d) {
                    gestureBusy = false;
                    gestureFails = 0;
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
    //  Bouton flottant "stop" (garde aussi l'ecran allume pendant la tache)
    // =====================================================================

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private void showOverlay() {
        if (overlay != null) return;
        try {
            final WindowManager wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
            TextView tv = new TextView(this);
            tv.setText("\u25A0");
            tv.setTextColor(0xFFFF4D8D);
            tv.setShadowLayer(dp(6), 0, 0, 0xFFFF2BD6);
            tv.setTextSize(18);
            tv.setGravity(Gravity.CENTER);
            tv.setContentDescription("Arrêter TurboBot");
            GradientDrawable bg = new GradientDrawable();
            bg.setShape(GradientDrawable.OVAL);
            bg.setColor(0xE60B1220);
            bg.setStroke(dp(2), 0xFFFF2BD6);
            tv.setBackground(bg);

            final WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    dp(48), dp(48),
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                            | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
                    PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.TOP | Gravity.START;
            lp.x = dp(6);
            lp.y = Math.round(screen()[1] * 0.62f);

            final int slop = ViewConfiguration.get(this).getScaledTouchSlop();
            tv.setOnTouchListener(new View.OnTouchListener() {
                private float downX, downY;
                private int startX, startY;
                private boolean moved;

                @Override public boolean onTouch(View v, MotionEvent e) {
                    switch (e.getActionMasked()) {
                        case MotionEvent.ACTION_DOWN:
                            downX = e.getRawX();
                            downY = e.getRawY();
                            startX = lp.x;
                            startY = lp.y;
                            moved = false;
                            return true;
                        case MotionEvent.ACTION_MOVE: {
                            float dx = e.getRawX() - downX;
                            float dy = e.getRawY() - downY;
                            if (Math.abs(dx) > slop || Math.abs(dy) > slop) moved = true;
                            if (moved) {
                                lp.x = startX + Math.round(dx);
                                lp.y = startY + Math.round(dy);
                                try { wm.updateViewLayout(v, lp); } catch (Throwable ignored) { }
                            }
                            return true;
                        }
                        case MotionEvent.ACTION_UP:
                            if (!moved) {
                                handler.post(new Runnable() {
                                    @Override public void run() { stopInternal("arrêt manuel (bouton flottant)"); }
                                });
                            }
                            return true;
                        default:
                            return false;
                    }
                }
            });
            wm.addView(tv, lp);
            overlay = tv;
        } catch (Throwable t) {
            overlay = null;
            log("Bouton flottant indisponible : " + t.getMessage());
        }
    }

    private void hideOverlay() {
        View o = overlay;
        overlay = null;
        if (o == null) return;
        try {
            WindowManager wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
            wm.removeViewImmediate(o);
        } catch (Throwable ignored) { }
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
        sb.append("TurboBot dump\n");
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
