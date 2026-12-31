package mg.turbobot;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.MutableContextWrapper;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * v1.10.47 — Navigateur intégré (comme TurboPR PC) : UN processus Android par navigateur (WebBot1..4, android:process=":wbN"), donc des cookies / sessions
 * totalement séparés (WebView.setDataDirectorySuffix). Chaque processus contient trois WebView :
 *   pr    : PR.SOCIAL ou TurboAbonnés          ig : Instagram          brain : « cerveau » invisible qui fait tourner le VRAI core/bot.js de TurboPR PC
 * Le cerveau pilote pr / ig par les opérations natives ci-dessous (eval, tap, key, nav, canBack, url, show, wins, capture) — voir assets/webbrain/android-io.js.
 * Pour continuer à être « visibles » (donc rendus normalement) en arrière-plan, les WebView vivent dans une toute petite fenêtre flottante (1 px, non tactile),
 * ou dans WebBrowserActivity quand l'utilisateur se connecte à la main.
 */
final class WebHost {
    static final int W_DP = 412, H_DP = 860;
    static final String BRAIN_URL = "https://webbrain.local/brain.html";
    static final String BRAIN_HOST = "webbrain.local";

    interface Listener {
        void onBrainEvent(String json);
        void onHostError(String msg);
        /** Le moteur WebView a planté (mémoire) : les trois vues ont été refaites, le cerveau doit être relancé. */
        void onEngineReset();
    }

    private static WebHost inst;

    static synchronized WebHost get(Context c, int idx) {
        if (inst == null) inst = new WebHost(c.getApplicationContext(), idx);
        return inst;
    }

    static synchronized WebHost peek() { return inst; }

    private final Context app;
    final int idx;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final MutableContextWrapper prCtx, igCtx, brCtx;
    private WebView pr, ig, brain;
    private FrameLayout holder;                  // contient brain (+ pr, ig quand ils ne sont pas dans l'activité)
    private FrameLayout overlayRoot;             // racine de la fenêtre flottante (hidden : 1 px ; aperçu : miniature)
    private boolean overlayShown, previewMode;
    private volatile Activity activity;          // non null : pr / ig sont affichés dans WebBrowserActivity
    private ViewGroup activityBox;
    private boolean capture, brainReady;
    private final List<String> newWins = new ArrayList<String>();
    private Listener listener;
    private String prHome = "", igHome = "";
    private final Map<String, Boolean> dead = new HashMap<String, Boolean>();
    static final int REQ_FILE = 7771;
    private ValueCallback<Uri[]> fileCb;                                   // sélecteur de fichier ouvert (photo de vérification…)
    private final List<Dialog> popups = new ArrayList<Dialog>();           // fenêtres ouvertes par la page en mode connexion manuelle

    private WebHost(Context a, int idx) {
        this.app = a; this.idx = idx;
        if (Build.VERSION.SDK_INT >= 28) {
            try { WebView.setDataDirectorySuffix("wb" + idx); } catch (IllegalStateException ignored) { }
        }
        prCtx = new MutableContextWrapper(a); igCtx = new MutableContextWrapper(a); brCtx = new MutableContextWrapper(a);
    }

    int dp(int v) { return Math.round(v * app.getResources().getDisplayMetrics().density); }

    void setListener(Listener l) { listener = l; }

    // ------------------------------------------------------------------ création
    /** À appeler sur le thread principal. */
    void ensureViews() {
        if (holder != null) return;
        holder = new FrameLayout(app);
        brain = makeWeb(brCtx, true);
        pr = makeWeb(prCtx, false);
        ig = makeWeb(igCtx, false);
        holder.addView(brain, new FrameLayout.LayoutParams(1, 1));
        holder.addView(pr, new FrameLayout.LayoutParams(dp(W_DP), dp(H_DP)));
        holder.addView(ig, new FrameLayout.LayoutParams(dp(W_DP), dp(H_DP)));
        pr.bringToFront();
        brain.loadUrl(BRAIN_URL);
    }

    private WebView makeWeb(Context ctx, final boolean isBrain) {
        final WebView w = new WebView(ctx);
        WebSettings s = w.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setLoadWithOverviewMode(false);
        s.setUseWideViewPort(true);
        s.setBuiltInZoomControls(false);
        s.setSupportZoom(false);
        s.setMediaPlaybackRequiresUserGesture(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        if (Build.VERSION.SDK_INT >= 21) s.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        w.setOverScrollMode(View.OVER_SCROLL_NEVER);
        // v1.10.53 : le moteur de rendu garde la priorité d'une appli au premier plan même quand sa fenêtre est invisible (sinon Android l'affame / le tue en premier)
        if (Build.VERSION.SDK_INT >= 26) { try { w.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false); } catch (Throwable ignored) { } }
        if (isBrain) {
            w.addJavascriptInterface(new Bridge(), "Native");
            w.setWebViewClient(new WebViewClient() {
                @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) { return serveAsset(r.getUrl()); }
                @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return !BRAIN_HOST.equals(r.getUrl().getHost()); }
                @Override public void onPageFinished(WebView v, String url) { brainReady = true; }
                @android.annotation.TargetApi(26)
                @Override public boolean onRenderProcessGone(WebView v, android.webkit.RenderProcessGoneDetail d) { engineGone(); return true; }
            });
        } else {
            s.setSupportMultipleWindows(true);
            s.setJavaScriptCanOpenWindowsAutomatically(true);
            CookieManager cm = CookieManager.getInstance();
            cm.setAcceptCookie(true);
            if (Build.VERSION.SDK_INT >= 21) cm.setAcceptThirdPartyCookies(w, true);
            w.setWebViewClient(new WebViewClient() {
                // v1.10.57 : économiseur de données (vidéos coupées partout, images d'Instagram coupées) ; jamais dans la fenêtre de connexion manuelle
                @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                    try {
                        if (dataSaver && (activity == null || observing) && UrlTools.heavyMedia(r.getUrl().toString(), v == ig)) {
                            saved++;
                            return new WebResourceResponse("text/plain", "utf-8", 204, "No Content", new java.util.HashMap<String, String>(), new java.io.ByteArrayInputStream(new byte[0]));
                        }
                    } catch (Throwable ignored) { }
                    return null;
                }
                @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return blockExternal(v, r.getUrl().toString()); }
                @android.annotation.TargetApi(26)
                @Override public boolean onRenderProcessGone(WebView v, android.webkit.RenderProcessGoneDetail d) { engineGone(); return true; }
                @Override public void onPageFinished(WebView v, String url) { try { CookieManager.getInstance().flush(); } catch (Throwable ignored) { } }
            });
            w.setWebChromeClient(new WebChromeClient() {
                @Override public boolean onCreateWindow(WebView v, boolean isDialog, boolean userGesture, Message resultMsg) {
                    // connexion manuelle (fenêtre « Connexion » ouverte) : la fenêtre demandée par la page (Facebook, lien d'un e-mail…) s'ouvre VRAIMENT
                    if (activity != null && openPopup(resultMsg)) return true;
                    // robot seul : on note son adresse (comme TurboPR PC) puis on la jette
                    final WebView tmp = new WebView(new MutableContextWrapper(app));
                    tmp.setWebViewClient(new WebViewClient() {
                        private boolean done;
                        private void got(String url) {
                            if (done) return; if (url == null || url.equals("about:blank")) return; done = true;
                            if (capture) synchronized (newWins) { newWins.add(url); }
                            ui.post(new Runnable() { @Override public void run() { try { tmp.stopLoading(); tmp.destroy(); } catch (Throwable ignored) { } } });
                        }
                        @Override public boolean shouldOverrideUrlLoading(WebView x, WebResourceRequest r) { got(r.getUrl().toString()); return true; }
                        @Override public void onPageStarted(WebView x, String url, Bitmap b) { got(url); }
                    });
                    ui.postDelayed(new Runnable() { @Override public void run() { try { tmp.destroy(); } catch (Throwable ignored) { } } }, 10000);
                    WebView.WebViewTransport t = (WebView.WebViewTransport) resultMsg.obj;
                    t.setWebView(tmp); resultMsg.sendToTarget();
                    return true;
                }
                @Override public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) { return chooseFile(cb, p); }
            });
            installLinkMenu(w);
        }
        return w;
    }

    // ------------------------------------------------------------------ v1.10.51 : liens, fenêtres, fichiers (connexion manuelle seulement)
    /** Vrai = on bloque ce lien (jamais d'application externe : intent://, instagram://, market://…). Un intent:// avec adresse de repli web est ouvert en web (connexion manuelle). */
    private boolean blockExternal(WebView v, String url) {
        String sc = Uri.parse(url).getScheme();
        if ("http".equals(sc) || "https".equals(sc) || "about".equals(sc)) return false;
        if (activity != null) {
            String fb = UrlTools.intentFallback(url);
            if (fb != null) v.loadUrl(fb);
            else if (sc != null && !"javascript".equals(sc)) try { Toast.makeText(activity, "Lien d'application bloqué (" + sc + ":). Copiez l'adresse web du lien et collez-la avec le bouton « coller ».", Toast.LENGTH_LONG).show(); } catch (Throwable ignored) { }
        }
        return true;
    }

    private void configPopup(final WebView pw, final Dialog[] dlg) {
        WebSettings s = pw.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setSupportMultipleWindows(true);
        s.setJavaScriptCanOpenWindowsAutomatically(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        if (Build.VERSION.SDK_INT >= 21) {
            s.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
            CookieManager.getInstance().setAcceptThirdPartyCookies(pw, true);
        }
        pw.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return blockExternal(v, r.getUrl().toString()); }
            @Override public void onPageFinished(WebView v, String url) { try { CookieManager.getInstance().flush(); } catch (Throwable ignored) { } }
        });
        pw.setWebChromeClient(new WebChromeClient() {
            @Override public void onCloseWindow(WebView v) { if (dlg[0] != null) try { dlg[0].dismiss(); } catch (Throwable ignored) { } }
            @Override public boolean onCreateWindow(WebView v, boolean isDialog, boolean userGesture, Message resultMsg) { return activity != null && openPopup(resultMsg); }
            @Override public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) { return chooseFile(cb, p); }
        });
        installLinkMenu(pw);
    }

    /** Ouvre la fenêtre demandée par la page (window.open / target=_blank) dans une fenêtre plein écran au-dessus de la connexion manuelle. */
    private boolean openPopup(Message resultMsg) {
        final Activity act = activity;
        if (act == null || resultMsg == null) return false;
        try {
            final Dialog[] dlg = new Dialog[1];
            final WebView pw = new WebView(act);
            configPopup(pw, dlg);
            Dialog d = new Dialog(act, android.R.style.Theme_Material_NoActionBar);
            dlg[0] = d;
            LinearLayout col = new LinearLayout(act);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setBackgroundColor(0xFF111111);
            LinearLayout bar = new LinearLayout(act);
            bar.setOrientation(LinearLayout.HORIZONTAL);
            bar.setGravity(Gravity.CENTER_VERTICAL);
            bar.setPadding(dp(8), dp(3), dp(6), dp(3));
            bar.setBackgroundColor(0xFF2A2A2A);
            View stripe = new View(act);
            stripe.setBackgroundColor(Wx.accent(idx));
            col.addView(stripe, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(3)));
            TextView t = new TextView(act);
            t.setText("Navigateur " + idx + " · fenêtre ouverte par la page");
            t.setTextColor(Wx.accent(idx)); t.setTextSize(12); t.setSingleLine(true);
            bar.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            android.widget.ImageView x = new android.widget.ImageView(act);
            x.setImageResource(R.drawable.ic_wx_close);
            x.setColorFilter(0xFFFFFFFF);
            x.setScaleType(android.widget.ImageView.ScaleType.CENTER_INSIDE);
            x.setPadding(dp(8), dp(5), dp(8), dp(5));
            x.setBackgroundColor(0xFF8A1626);
            x.setContentDescription("Fermer");
            x.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { Dialog dd = dlg[0]; if (dd != null) try { dd.dismiss(); } catch (Throwable ignored) { } } });
            bar.addView(x, new LinearLayout.LayoutParams(dp(40), dp(30)));
            col.addView(bar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            col.addView(pw, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
            d.setContentView(col);
            d.setOnKeyListener(new DialogInterface.OnKeyListener() {
                @Override public boolean onKey(DialogInterface di, int code, KeyEvent e) {
                    if (code == KeyEvent.KEYCODE_BACK && e.getAction() == KeyEvent.ACTION_UP) {
                        if (pw.canGoBack()) pw.goBack(); else try { ((Dialog) di).dismiss(); } catch (Throwable ignored) { }
                        return true;
                    }
                    return code == KeyEvent.KEYCODE_BACK;
                }
            });
            final Dialog fd = d;
            d.setOnDismissListener(new DialogInterface.OnDismissListener() {
                @Override public void onDismiss(DialogInterface di) {
                    popups.remove(fd);
                    try { CookieManager.getInstance().flush(); } catch (Throwable ignored) { }
                    ui.post(new Runnable() { @Override public void run() { try { pw.stopLoading(); pw.destroy(); } catch (Throwable ignored) { } } });
                }
            });
            popups.add(d);
            WebView.WebViewTransport tr = (WebView.WebViewTransport) resultMsg.obj;
            tr.setWebView(pw); resultMsg.sendToTarget();
            d.show();
            if (d.getWindow() != null) d.getWindow().setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private void closePopups() {
        for (Dialog d : new ArrayList<Dialog>(popups)) { try { d.dismiss(); } catch (Throwable ignored) { } }
        popups.clear();
    }

    /** Sélecteur de fichier (photo de vérification Instagram, pièce d'identité…) : seulement quand la fenêtre « Connexion » est ouverte ; sinon annulé (le robot ne téléverse rien). */
    private boolean chooseFile(ValueCallback<Uri[]> cb, WebChromeClient.FileChooserParams p) {
        if (fileCb != null) { try { fileCb.onReceiveValue(null); } catch (Throwable ignored) { } fileCb = null; }
        final Activity a = activity;
        if (a == null || p == null) { try { cb.onReceiveValue(null); } catch (Throwable ignored) { } return true; }
        try {
            Intent it = p.createIntent();
            fileCb = cb;
            a.startActivityForResult(it, REQ_FILE);
        } catch (Throwable t) {
            fileCb = null;
            try { cb.onReceiveValue(null); } catch (Throwable ignored) { }
            try { Toast.makeText(a, "Impossible d'ouvrir le choix de fichier", Toast.LENGTH_SHORT).show(); } catch (Throwable ignored) { }
        }
        return true;
    }

    /** À appeler depuis onActivityResult de la fenêtre de connexion. */
    void onFileResult(int req, int res, Intent data) {
        if (req != REQ_FILE) return;
        ValueCallback<Uri[]> cb = fileCb; fileCb = null;
        if (cb == null) return;
        Uri[] r = null;
        try { r = WebChromeClient.FileChooserParams.parseResult(res, data); } catch (Throwable ignored) { }
        try { cb.onReceiveValue(r); } catch (Throwable ignored) { }
    }

    boolean filePending() { return fileCb != null; }

    void cancelFile() {
        ValueCallback<Uri[]> cb = fileCb; fileCb = null;
        if (cb != null) try { cb.onReceiveValue(null); } catch (Throwable ignored) { }
    }

    /** Appui long sur un lien (fenêtre de connexion) : « Ouvrir ici » / « Copier l'adresse » — utile pour les liens des e-mails. */
    private void installLinkMenu(final WebView w) {
        w.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                final Activity a = activity;
                if (a == null) return false;
                WebView.HitTestResult hr = w.getHitTestResult();
                if (hr == null) return false;
                int ty = hr.getType();
                final String url = hr.getExtra();
                if ((ty != WebView.HitTestResult.SRC_ANCHOR_TYPE && ty != WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE) || !UrlTools.isWeb(url)) return false;
                new AlertDialog.Builder(a).setTitle(url.length() > 70 ? url.substring(0, 70) + "…" : url)
                        .setItems(new String[]{"Ouvrir ici", "Copier l'adresse"}, new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface d, int which) {
                                if (which == 0) w.loadUrl(url);
                                else try { ((ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("lien", url)); Toast.makeText(a, "Adresse copiée", Toast.LENGTH_SHORT).show(); } catch (Throwable ignored) { }
                            }
                        }).show();
                return true;
            }
        });
    }

    /** Sert les fichiers de assets/webbrain/ sous https://webbrain.local/ (le cerveau n'a donc besoin d'aucun accès réseau ni fichier). */
    private WebResourceResponse serveAsset(Uri u) {
        try {
            if (!BRAIN_HOST.equals(u.getHost())) return new WebResourceResponse("text/plain", "utf-8", 404, "Not Found", new HashMap<String, String>(), new ByteArrayInputStream(new byte[0]));
            String p = u.getPath() == null ? "" : u.getPath();
            if (p.startsWith("/")) p = p.substring(1);
            if (p.isEmpty() || p.contains("..")) p = "brain.html";
            InputStream in = app.getAssets().open("webbrain/" + p);
            String mime = p.endsWith(".html") ? "text/html" : p.endsWith(".js") ? "application/javascript" : "text/plain";
            return new WebResourceResponse(mime, "utf-8", in);
        } catch (Throwable t) {
            return new WebResourceResponse("text/plain", "utf-8", 404, "Not Found", new HashMap<String, String>(), new ByteArrayInputStream(new byte[0]));
        }
    }

    /** Le moteur de rendu WebView est mort (mémoire insuffisante…). Il est partagé par les trois vues : on les refait toutes, puis le service relance le cerveau. */
    private boolean resetting;

    private void engineGone() {
        if (resetting) return;
        resetting = true;
        dead.put("pr", Boolean.TRUE); dead.put("ig", Boolean.TRUE);
        brainReady = false;
        ui.postDelayed(new Runnable() {
            @Override public void run() {
                try {
                    recreate("pr"); recreate("ig"); recreateBrain();
                } catch (Throwable t) {
                    if (listener != null) listener.onHostError("Relance du navigateur impossible : " + t.getMessage());
                } finally { resetting = false; }
                dead.put("pr", Boolean.FALSE); dead.put("ig", Boolean.FALSE);
                if (listener != null) { listener.onHostError("Le moteur du navigateur s'est arrêté (mémoire ?) : redémarrage"); listener.onEngineReset(); }
            }
        }, 600);
    }

    private void recreate(String tab) {
        boolean isPr = "pr".equals(tab);
        WebView old = isPr ? pr : ig;
        String url = null;
        try { url = old == null ? "" : old.getUrl(); } catch (Throwable ignored) { }
        ViewGroup parent = old == null ? null : (ViewGroup) old.getParent();
        int at = parent == null ? -1 : parent.indexOfChild(old);
        ViewGroup.LayoutParams lp = old == null ? null : old.getLayoutParams();
        int vis = old == null ? View.VISIBLE : old.getVisibility();
        float sx = old == null ? 1f : old.getScaleX();
        if (parent != null) parent.removeView(old);
        try { if (old != null) old.destroy(); } catch (Throwable ignored) { }
        WebView nw = makeWeb(isPr ? prCtx : igCtx, false);
        nw.setVisibility(vis);
        if (sx != 1f) { nw.setPivotX(0f); nw.setPivotY(0f); nw.setScaleX(sx); nw.setScaleY(sx); }
        if (isPr) pr = nw; else ig = nw;
        if (parent != null) parent.addView(nw, Math.max(0, at), lp);
        if (!isPr) applyLite();
        String home = isPr ? prHome : igHome;
        String go = url != null && url.startsWith("http") ? url : home;
        if (go != null && !go.isEmpty()) nw.loadUrl(go);
    }

    private void recreateBrain() {
        ViewGroup parent = brain == null ? null : (ViewGroup) brain.getParent();
        if (parent != null) parent.removeView(brain);
        try { if (brain != null) brain.destroy(); } catch (Throwable ignored) { }
        brain = makeWeb(brCtx, true);
        brainReady = false;
        if (parent != null) parent.addView(brain, 0, new FrameLayout.LayoutParams(1, 1));
        brain.loadUrl(BRAIN_URL);
    }

    private WebView view(String tab) { return "ig".equals(tab) ? ig : pr; }

    void setHomes(String prUrl, String igUrl) { prHome = prUrl == null ? "" : prUrl; igHome = igUrl == null ? "" : igUrl; }

    /** Charge la page de départ du site s'il n'y a encore rien. */
    void loadHomeIfBlank(String tab) {
        WebView w = view(tab);
        String home = "ig".equals(tab) ? igHome : prHome;
        if (w != null && (w.getUrl() == null || "about:blank".equals(w.getUrl())) && !home.isEmpty()) w.loadUrl(home);
    }

    String currentUrl(String tab) {
        WebView w = view(tab);
        String u = null;
        try { u = w == null ? null : w.getUrl(); } catch (Throwable ignored) { }
        return u == null ? "" : u;
    }

    // ------------------------------------------------------------------ fenêtre flottante
    static boolean canOverlay(Context c) { return Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(c); }

    /**
     * Met les WebView dans une fenêtre flottante. display :
     *   "ghost"   : fenêtre pleine taille (412×860 dp) quasi transparente (alpha 1 %) et non tactile — la page est vraiment dessinée, donc rendu et appuis tactiles fiables ;
     *   "pixel"   : fenêtre de 1 px (économe en mémoire ; certains téléphones ne dessinent alors pas la page) ;
     *   "preview" : miniature visible (≈ 1/3) pour voir ce que fait le navigateur.
     * Retourne null si OK, sinon un message d'erreur.
     */
    String showOverlay(String display, boolean keepOn) {
        try {
            ensureViews();
            if (!canOverlay(app)) return "Autorisation « Afficher par-dessus les autres applis » requise";
            hideOverlay();
            boolean preview = "preview".equals(display), pixel = "pixel".equals(display);
            previewMode = preview;
            float sc = preview ? 0.34f : 1f;
            int w = pixel ? 1 : Math.round(dp(W_DP) * sc), h = pixel ? 1 : Math.round(dp(H_DP) * sc);
            overlayRoot = new FrameLayout(app);
            overlayRoot.setClipChildren(true);
            if (holder.getParent() != null) ((ViewGroup) holder.getParent()).removeView(holder);
            applyScale(sc);
            overlayRoot.addView(holder, new FrameLayout.LayoutParams(dp(W_DP), dp(H_DP)));
            int type = Build.VERSION.SDK_INT >= 26 ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY : WindowManager.LayoutParams.TYPE_PHONE;
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(w, h, type,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                    | (keepOn ? WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON : 0), PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.TOP | (preview ? Gravity.END : Gravity.START);
            lp.x = 0; lp.y = preview ? dp(80) : 0;
            if (!preview) lp.alpha = pixel ? 1f : 0.01f;
            ((WindowManager) app.getSystemService(Context.WINDOW_SERVICE)).addView(overlayRoot, lp);
            overlayShown = true;
            return null;
        } catch (Throwable t) {
            overlayShown = false;
            return "Fenêtre flottante impossible : " + t.getClass().getSimpleName() + " " + t.getMessage();
        }
    }

    private void applyScale(float sc) {
        if (holder == null) return;
        for (int i = 0; i < holder.getChildCount(); i++) {
            View v = holder.getChildAt(i);
            if (v == brain) continue;
            v.setPivotX(0f); v.setPivotY(0f); v.setScaleX(sc); v.setScaleY(sc);
        }
    }

    void hideOverlay() {
        if (overlayRoot == null) return;
        try {
            if (holder != null && holder.getParent() == overlayRoot) overlayRoot.removeView(holder);
            if (overlayShown) ((WindowManager) app.getSystemService(Context.WINDOW_SERVICE)).removeView(overlayRoot);
        } catch (Throwable ignored) { }
        overlayShown = false; overlayRoot = null;
    }

    boolean overlayOn() { return overlayShown; }

    // ------------------------------------------------------------------ v1.10.53 : mode économie
    private volatile boolean lite;
    private final Runnable blankIg = new Runnable() {
        @Override public void run() {
            try {
                if (!lite || activity != null || ig == null) return;
                String u = ig.getUrl();
                if (u != null && !u.equals("about:blank") && !Boolean.TRUE.equals(dead.get("ig"))) ig.loadUrl("about:blank");
            } catch (Throwable ignored) { }
        }
    };

    /** Mode économie : Instagram sans images et vidé entre deux tâches (le robot recharge le lien à chaque tâche). Jamais dans la fenêtre de connexion manuelle. */
    void setLite(boolean on) { lite = on; ui.post(new Runnable() { @Override public void run() { applyLite(); } }); }

    private volatile boolean dataSaver = true;
    private volatile int saved;          // requêtes coupées (pour le journal / diagnostic)

    /** Économiseur de données (v1.10.57, activé par défaut) : plus d'images Instagram ni de vidéos. Jamais dans la fenêtre de connexion manuelle. */
    void setDataSaver(boolean on) { dataSaver = on; ui.post(new Runnable() { @Override public void run() { applyLite(); } }); }
    int savedRequests() { return saved; }

    private void applyLite() {
        try {
            if (ig == null) return;
            boolean blockImg = (lite || dataSaver) && (activity == null || observing);
            ig.getSettings().setBlockNetworkImage(blockImg);
            ig.getSettings().setLoadsImagesAutomatically(!blockImg);
        } catch (Throwable ignored) { }
    }

    /** Appelé quand le robot revient sur PR.SOCIAL : il n'utilise plus Instagram avant le prochain lien (voir bot.js : ig = null puis show('pr')). */
    private void blankIgLater() { ui.removeCallbacks(blankIg); ui.postDelayed(blankIg, 1200); }

    // ------------------------------------------------------------------ v1.10.54 : mise en attente pour cause de mémoire
    /** Le navigateur cède sa mémoire : PR.SOCIAL et Instagram sont vidés (le cookie de connexion reste dans le profil). Jamais dans la fenêtre de connexion manuelle. */
    void memBlank() {
        ui.post(new Runnable() {
            @Override public void run() {
                try {
                    if (activity != null) return;
                    ui.removeCallbacks(blankIg);
                    WebView[] ws = { pr, ig };
                    String[] ts = { "pr", "ig" };
                    for (int i = 0; i < 2; i++) {
                        if (ws[i] == null || Boolean.TRUE.equals(dead.get(ts[i]))) continue;
                        String u = ws[i].getUrl();
                        if (u != null && !u.equals("about:blank")) ws[i].loadUrl("about:blank");
                    }
                } catch (Throwable ignored) { }
            }
        });
    }

    /** La mémoire est revenue : on recharge PR.SOCIAL / TurboAbonnés (Instagram est rechargé par le robot au prochain lien). */
    void memRestore() {
        ui.post(new Runnable() { @Override public void run() { try { if (activity == null) loadHomeIfBlank("pr"); } catch (Throwable ignored) { } } });
    }

    /** Réveille les trois WebView (timers, rendu) : appelé au démarrage et par le chien de garde du service quand le robot ne donne plus signe de vie. */
    void nudge() {
        ui.post(new Runnable() {
            @Override public void run() {
                try {
                    WebView[] all = {brain, pr, ig};
                    for (WebView v : all) if (v != null) { try { v.onResume(); } catch (Throwable ignored) { } }
                    WebView any = pr != null ? pr : brain;
                    if (any != null) any.resumeTimers();
                } catch (Throwable ignored) { }
            }
        });
    }

    /** Dernier recours du chien de garde : on refait les trois WebView (comme après un plantage du moteur) ; le service relance alors le cerveau. */
    void forceReset() { ui.post(new Runnable() { @Override public void run() { engineGone(); } }); }

    // ------------------------------------------------------------------ activité de connexion manuelle
    /** pr / ig passent dans la fenêtre normale (taille réelle) pour que l'utilisateur se connecte à la main. */
    void attachToActivity(Activity a, ViewGroup box) {
        ensureViews();
        activity = a; activityBox = box;
        prCtx.setBaseContext(a); igCtx.setBaseContext(a);
        for (WebView v : new WebView[]{pr, ig}) {
            if (v.getParent() != null) ((ViewGroup) v.getParent()).removeView(v);
            v.setScaleX(1f); v.setScaleY(1f);
            box.addView(v, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        ig.setVisibility(View.GONE); pr.setVisibility(View.VISIBLE);
        // v1.10.57 : robot en marche = on le REGARDE travailler en direct (il n'est pas mis en pause) ; « Prendre la main » le met en pause
        observing = WebBotService.running && brainReady;
        applyLite();
        if (!observing) brainCall("setManual", "true", 50);
    }

    private volatile boolean observing;
    /** Vrai : la fenêtre de connexion montre le robot en train de travailler (lecture seule). */
    boolean observing() { return observing; }

    /** « Prendre la main » : le robot se met en pause, la fenêtre devient utilisable (connexion, captcha…). */
    void takeControl() { observing = false; applyLite(); brainCall("setManual", "true", 50); }

    /** « Laisser le robot » : le robot reprend, la fenêtre redevient en lecture seule. */
    void giveBack() { observing = WebBotService.running && brainReady; applyLite(); brainCall("setManual", "false", 50); }

    /** Onglet affiché en ce moment dans la fenêtre : « ig » ou « pr ». */
    String shownTab() { return ig != null && ig.getVisibility() == View.VISIBLE ? "ig" : "pr"; }

    void detachFromActivity() {
        if (activity == null) return;
        closePopups();
        try {
            for (WebView v : new WebView[]{pr, ig}) {
                if (v == null) continue;
                if (v.getParent() != null) ((ViewGroup) v.getParent()).removeView(v);
                v.setVisibility(View.VISIBLE);
                holder.addView(v, new FrameLayout.LayoutParams(dp(W_DP), dp(H_DP)));
            }
            applyScale(overlayShown && previewMode ? 0.34f : 1f);
            prCtx.setBaseContext(app); igCtx.setBaseContext(app);
        } catch (Throwable ignored) { }
        activity = null; activityBox = null; observing = false;
        applyLite();
        brainCall("setManual", "false", 50);
        try { CookieManager.getInstance().flush(); } catch (Throwable ignored) { }
    }

    boolean inActivity() { return activity != null; }

    WebView webPr() { return pr; }
    WebView webIg() { return ig; }

    /** Onglet visible dans l'activité (pr / ig). */
    void showTabInActivity(String tab) {
        if (pr == null || ig == null || activity == null) return;
        pr.setVisibility("pr".equals(tab) ? View.VISIBLE : View.GONE);
        ig.setVisibility("ig".equals(tab) ? View.VISIBLE : View.GONE);
    }

    /** Efface cookies + stockage + cache de ce navigateur (déconnexion complète des deux sites). */
    void clearAll() {
        try {
            CookieManager.getInstance().removeAllCookies(null); CookieManager.getInstance().flush();
            if (pr != null) { pr.clearCache(true); pr.clearHistory(); }
            if (ig != null) { ig.clearCache(true); ig.clearHistory(); }
            android.webkit.WebStorage.getInstance().deleteAllData();
        } catch (Throwable ignored) { }
    }

    // ------------------------------------------------------------------ cerveau
    void callBrain(final String js) {
        ui.post(new Runnable() { @Override public void run() { try { if (brain != null) brain.evaluateJavascript(js, null); } catch (Throwable ignored) { } } });
    }

    /** Appelle Brain.<fn>(arg JSON) quand le cerveau est chargé (attend au plus ~15 s). */
    void brainCall(final String fn, final String jsonArg, final int tries) {
        ui.postDelayed(new Runnable() {
            @Override public void run() {
                if (!brainReady && tries > 0) { brainCall(fn, jsonArg, tries - 1); return; }
                try { brain.evaluateJavascript("Brain." + fn + "(" + (jsonArg == null ? "" : jsonArg) + ")", null); } catch (Throwable ignored) { }
            }
        }, brainReady ? 0 : 300);
    }

    boolean brainReady() { return brainReady; }

    /** Exécute r (thread principal) dès que le cerveau est chargé ; sinon onTimeout après ~20 s. */
    void whenBrainReady(final Runnable r, final Runnable onTimeout, final int tries) {
        ui.postDelayed(new Runnable() {
            @Override public void run() {
                if (brainReady) { r.run(); return; }
                if (tries <= 0) { if (onTimeout != null) onTimeout.run(); return; }
                whenBrainReady(r, onTimeout, tries - 1);
            }
        }, brainReady ? 0 : 250);
    }

    /** Envoie l'état courant du cerveau au listener (sans attendre le prochain tick). */
    void pushState() { callBrain("try{Native.event(Brain.state())}catch(e){}"); }

    /** Détruit tout (fin du robot et activité fermée). */
    void destroy() {
        hideOverlay();
        try {
            if (activity != null) detachFromActivity();
            for (WebView v : new WebView[]{pr, ig, brain}) {
                if (v == null) continue;
                if (v.getParent() != null) ((ViewGroup) v.getParent()).removeView(v);
                v.stopLoading(); v.destroy();
            }
            CookieManager.getInstance().flush();
        } catch (Throwable ignored) { }
        pr = null; ig = null; brain = null; holder = null; brainReady = false;
        synchronized (WebHost.class) { if (inst == this) inst = null; }
    }

    // ------------------------------------------------------------------ pont natif (appelé par assets/webbrain/android-io.js)
    final class Bridge {
        @JavascriptInterface public void call(final int id, final String op, final String json) {
            ui.post(new Runnable() {
                @Override public void run() {
                    try { handle(id, op, new JSONObject(json)); }
                    catch (Throwable t) { reply(id, err(t.getClass().getSimpleName() + " : " + t.getMessage(), false)); }
                }
            });
        }
        @JavascriptInterface public void event(String json) { Listener l = listener; if (l != null) l.onBrainEvent(json); }
    }

    private static String err(String msg, boolean fatal) {
        try { return new JSONObject().put("error", msg).put("fatal", fatal).toString(); } catch (Throwable t) { return "{\"error\":\"erreur\"}"; }
    }

    private static String ok(Object result) {
        try { return new JSONObject().put("result", result == null ? JSONObject.NULL : result).toString(); } catch (Throwable t) { return "{\"result\":null}"; }
    }

    private void reply(int id, String payload) {
        try { if (brain != null) brain.evaluateJavascript("window.__nat(" + id + "," + JSONObject.quote(payload) + ")", null); } catch (Throwable ignored) { }
    }

    /** Même enveloppe que dans tests/android-web/brain-test.js (wrapEval). */
    static String wrapEval(String expr) {
        String e = expr == null ? "undefined" : expr.trim();
        while (e.endsWith(";")) e = e.substring(0, e.length() - 1).trim();
        return "(function(){try{var __r=(\n" + e + "\n);return JSON.stringify({v:(__r===undefined?null:__r)});}catch(e){return JSON.stringify({e:String((e&&e.message)||e)});}})()";
    }

    /** evaluateJavascript renvoie un littéral JSON (chaîne entre guillemets, ou null) : on en tire le texte. */
    static String unquote(String s) {
        if (s == null || s.equals("null")) return null;
        try { return new JSONArray("[" + s + "]").getString(0); } catch (Throwable t) { return null; }
    }

    private void handle(final int id, String op, JSONObject a) throws Exception {
        final String tab = a.optString("tab", "pr");
        final WebView v = view(tab);
        if (v == null) { reply(id, err("navigateur fermé", true)); return; }
        if (Boolean.TRUE.equals(dead.get(tab))) { reply(id, err("page en cours de relance", false)); return; }
        if (op.equals("eval")) {
            v.evaluateJavascript(wrapEval(a.optString("expr", "")), new ValueCallback<String>() {
                @Override public void onReceiveValue(String s) {
                    String in = unquote(s);
                    if (in == null) reply(id, err("page sans réponse", false)); else reply(id, ok(in));
                }
            });
        } else if (op.equals("tap")) {
            final double cx = a.optDouble("x"), cy = a.optDouble("y");
            v.evaluateJavascript("window.innerWidth", new ValueCallback<String>() {
                @Override public void onReceiveValue(String s) {
                    double iw = 0;
                    try { iw = Double.parseDouble(s == null ? "0" : s.replace("\"", "")); } catch (Throwable ignored) { }
                    double k = iw > 0 && v.getWidth() > 0 ? v.getWidth() / iw : app.getResources().getDisplayMetrics().density;   // pixels écran par pixel CSS
                    doTap(id, v, (float) (cx * k), (float) (cy * k));
                }
            });
        } else if (op.equals("key")) {
            int code = keyCode(a.optString("key", ""));
            if (code != 0) { v.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, code)); v.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, code)); }
            reply(id, ok(null));
        } else if (op.equals("nav")) {
            String kind = a.optString("kind", "");
            if (kind.equals("goto")) { String u = a.optString("url", ""); if (u.startsWith("http")) v.loadUrl(u); }
            else if (kind.equals("reload")) v.reload();
            else if (kind.equals("back")) { if (v.canGoBack()) v.goBack(); }
            reply(id, ok(null));
        } else if (op.equals("canBack")) {
            reply(id, ok(v.canGoBack()));
        } else if (op.equals("url")) {
            String u = v.getUrl(); reply(id, ok(u == null ? "" : u));
        } else if (op.equals("show")) {
            if (activity == null) {
                v.bringToFront();
                if (lite && "pr".equals(tab)) blankIgLater();
            } else showTabInActivity(tab);
            reply(id, ok(null));
        } else if (op.equals("wins")) {
            JSONArray out = new JSONArray();
            synchronized (newWins) { for (String u : newWins) out.put(u); newWins.clear(); }
            reply(id, ok(out));
        } else if (op.equals("capture")) {
            capture = a.optBoolean("on", false);
            if (!capture) synchronized (newWins) { newWins.clear(); }
            reply(id, ok(null));
        } else {
            reply(id, err("opération inconnue : " + op, false));
        }
    }

    private static int keyCode(String k) {
        if ("Escape".equals(k)) return KeyEvent.KEYCODE_ESCAPE;
        if ("Enter".equals(k)) return KeyEvent.KEYCODE_ENTER;
        if ("Tab".equals(k)) return KeyEvent.KEYCODE_TAB;
        return 0;
    }

    /** Vrai appui du doigt : ACTION_DOWN puis ACTION_UP au même point, envoyés directement à la WebView. */
    private void doTap(final int id, final WebView v, final float px, final float py) {
        final long t0 = SystemClock.uptimeMillis();
        MotionEvent d = MotionEvent.obtain(t0, t0, MotionEvent.ACTION_DOWN, px, py, 0);
        d.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        v.dispatchTouchEvent(d); d.recycle();
        ui.postDelayed(new Runnable() {
            @Override public void run() {
                long t1 = SystemClock.uptimeMillis();
                MotionEvent u = MotionEvent.obtain(t0, t1, MotionEvent.ACTION_UP, px, py, 0);
                u.setSource(InputDevice.SOURCE_TOUCHSCREEN);
                v.dispatchTouchEvent(u); u.recycle();
                reply(id, ok(null));
            }
        }, 70);
    }
}
