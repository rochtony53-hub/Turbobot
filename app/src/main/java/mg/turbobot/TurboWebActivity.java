package mg.turbobot;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Message;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

/**
 * Mode WebView (v1.10.0) : TurboAbonnes s'ouvre DANS TurboPR.
 * Le robot ne depend plus de l'arbre d'accessibilite de Chrome (qui reste fige sur une ancienne page) :
 * un petit script lit la page (textes + positions a l'ecran) et publie un instantane que le robot utilise
 * comme « ecran ». Les appuis restent de vrais gestes sur l'ecran.
 */
public class TurboWebActivity extends Activity {

    static final String HOME_URL = "https://app.turboabonnes.com/tasks";
    private static final String HOST = "turboabonnes.com";

    private static volatile TurboWebActivity cur;
    private static volatile boolean resumed;

    private WebView web;
    private volatile String snapJson = "";
    private volatile long snapAt;
    private volatile int originX, originY;

    static TurboWebActivity current() { return cur; }
    static boolean isResumed() { return resumed && cur != null; }

    /** Instantane de la page (JSON) ou null s'il est trop ancien / absent. */
    String snapshotJson() {
        String j = snapJson;
        if (j == null || j.isEmpty()) return null;
        if (SystemClock.uptimeMillis() - snapAt > 4000L) return null;
        return j;
    }

    int originX() { return originX; }
    int originY() { return originY; }

    /** Demande un instantane tout de suite (la reponse arrive en quelques ms). */
    static void requestSnap() {
        final TurboWebActivity a = cur;
        if (a == null || a.web == null) return;
        a.web.post(new Runnable() {
            @Override public void run() {
                try { a.web.evaluateJavascript("window.__tbSnap&&window.__tbSnap()", null); } catch (Throwable ignored) { }
            }
        });
    }

    /** Clic JavaScript sur l'element qui se trouve au point d'ecran (px). */
    static boolean jsClickAt(final float px, final float py) {
        final TurboWebActivity a = cur;
        if (a == null || a.web == null) return false;
        final float d = a.getResources().getDisplayMetrics().density;
        final float x = (px - a.originX) / d, y = (py - a.originY) / d;
        a.web.post(new Runnable() {
            @Override public void run() {
                try {
                    a.web.evaluateJavascript("(function(){var e=document.elementFromPoint(" + x + "," + y + ");if(e){var c=e.closest&&e.closest('button,a,[role=button],[onclick]');(c||e).click();}})()", null);
                } catch (Throwable ignored) { }
            }
        });
        return true;
    }

    /** Recharge la page Tâches (tache en cours conservee cote serveur). */
    static void openTasks() {
        final TurboWebActivity a = cur;
        if (a == null || a.web == null) return;
        a.web.post(new Runnable() {
            @Override public void run() {
                try { a.web.loadUrl(HOME_URL); } catch (Throwable ignored) { }
            }
        });
    }

    static void reload() {
        final TurboWebActivity a = cur;
        if (a == null || a.web == null) return;
        a.web.post(new Runnable() {
            @Override public void run() {
                try { a.web.reload(); } catch (Throwable ignored) { }
            }
        });
    }

    static String currentUrl() {
        TurboWebActivity a = cur;
        try { return a == null || a.web == null ? "" : String.valueOf(a.web.getUrl()); } catch (Throwable t) { return ""; }
    }

    private final class Bridge {
        @JavascriptInterface
        public void snap(String json) {
            snapJson = json;
            snapAt = SystemClock.uptimeMillis();
        }
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        FrameLayout root = new FrameLayout(this);
        web = new WebView(this);
        root.addView(web, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(root);

        WebSettings ws = web.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setDatabaseEnabled(true);
        ws.setSupportZoom(false);
        ws.setBuiltInZoomControls(false);
        ws.setDisplayZoomControls(false);
        ws.setLoadWithOverviewMode(false);
        ws.setUseWideViewPort(false);
        ws.setTextZoom(100);
        ws.setMediaPlaybackRequiresUserGesture(true);
        ws.setSupportMultipleWindows(true);
        ws.setJavaScriptCanOpenWindowsAutomatically(true);
        ws.setCacheMode(WebSettings.LOAD_DEFAULT);
        try {
            // Agent utilisateur « Chrome mobile » (sans la marque « wv ») : certains sites refusent les WebView
            String ua = ws.getUserAgentString();
            if (ua != null) ws.setUserAgentString(ua.replace("; wv)", ")").replace("Version/4.0 ", ""));
        } catch (Throwable ignored) { }
        try {
            CookieManager cm = CookieManager.getInstance();
            cm.setAcceptCookie(true);
            cm.setAcceptThirdPartyCookies(web, true);
        } catch (Throwable ignored) { }
        web.addJavascriptInterface(new Bridge(), "TB");
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                return route(r.getUrl() == null ? "" : r.getUrl().toString());
            }
            @Override public void onPageFinished(WebView v, String url) {
                try { v.evaluateJavascript(SNAP_JS, null); } catch (Throwable ignored) { }
                try { CookieManager.getInstance().flush(); } catch (Throwable ignored) { }
            }
            @Override public void onPageStarted(WebView v, String url, Bitmap f) {
                snapAt = 0L;      // page en chargement : l'ancien instantane n'est plus valable
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            // v1.10.3 : « Ajouter une capture » -> selecteur de photos du telephone (sans cela la WebView n'ouvre rien)
            @Override public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, WebChromeClient.FileChooserParams p) {
                if (fileCb != null) { try { fileCb.onReceiveValue(null); } catch (Throwable ignored) { } }
                fileCb = cb;
                try {
                    Intent in;
                    try { in = p.createIntent(); }
                    catch (Throwable t) {
                        in = new Intent(Intent.ACTION_GET_CONTENT);
                        in.addCategory(Intent.CATEGORY_OPENABLE);
                        in.setType("image/*");
                    }
                    startActivityForResult(in, 4711);
                    return true;
                } catch (Throwable t) {
                    try { fileCb.onReceiveValue(null); } catch (Throwable ignored) { }
                    fileCb = null;
                    return false;
                }
            }
            @Override public boolean onCreateWindow(WebView v, boolean dialog, boolean gesture, Message msg) {
                // Lien « nouvel onglet » (target=_blank / window.open) : on l'envoie a Instagram / TikTok / au navigateur
                WebView tmp = new WebView(TurboWebActivity.this);
                tmp.setWebViewClient(new WebViewClient() {
                    @Override public boolean shouldOverrideUrlLoading(WebView w, WebResourceRequest r) {
                        route(r.getUrl() == null ? "" : r.getUrl().toString());
                        try { w.destroy(); } catch (Throwable ignored) { }
                        return true;
                    }
                    @Override public void onPageStarted(WebView w, String url, Bitmap f) {
                        if (url != null && !url.equals("about:blank")) {
                            route(url);
                            try { w.stopLoading(); w.destroy(); } catch (Throwable ignored) { }
                        }
                    }
                });
                try {
                    WebView.WebViewTransport t = (WebView.WebViewTransport) msg.obj;
                    t.setWebView(tmp);
                    msg.sendToTarget();
                    return true;
                } catch (Throwable t) {
                    return false;
                }
            }
        });
        View decor = getWindow().getDecorView();
        decor.getViewTreeObserver().addOnGlobalLayoutListener(new android.view.ViewTreeObserver.OnGlobalLayoutListener() {
            @Override public void onGlobalLayout() { updateOrigin(); }
        });
        Intent in = getIntent();
        String start = in != null && in.getData() != null ? in.getData().toString() : HOME_URL;
        web.loadUrl(start);
    }

    private ValueCallback<Uri[]> fileCb;

    @Override protected void onActivityResult(int req, int res, Intent data) {
        if (req == 4711) {
            ValueCallback<Uri[]> cb = fileCb;
            fileCb = null;
            if (cb != null) {
                Uri[] r = null;
                try { r = WebChromeClient.FileChooserParams.parseResult(res, data); } catch (Throwable ignored) { }
                try { cb.onReceiveValue(r); } catch (Throwable ignored) { }
            }
            return;
        }
        super.onActivityResult(req, res, data);
    }

    private void updateOrigin() {
        try {
            int[] loc = new int[2];
            web.getLocationOnScreen(loc);
            originX = loc[0];
            originY = loc[1];
        } catch (Throwable ignored) { }
    }

    /** Vrai si l'adresse reste dans le site ; sinon elle est confiee au systeme (Instagram, TikTok...). */
    private boolean route(String url) {
        if (url == null || url.isEmpty()) return true;
        try {
            Uri u = Uri.parse(url);
            String scheme = u.getScheme() == null ? "" : u.getScheme().toLowerCase(java.util.Locale.ROOT);
            String host = u.getHost() == null ? "" : u.getHost().toLowerCase(java.util.Locale.ROOT);
            if ((scheme.equals("http") || scheme.equals("https")) && (host.equals(HOST) || host.endsWith("." + HOST))) {
                return false;       // reste dans la WebView
            }
            if (scheme.equals("about") || scheme.equals("data") || scheme.equals("blob") || scheme.equals("javascript")) return false;
            Intent i = scheme.equals("intent") ? Intent.parseUri(url, Intent.URI_INTENT_SCHEME) : new Intent(Intent.ACTION_VIEW, u);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            // v1.10.3 : X / Facebook : directement dans leur appli (jamais le navigateur ni une fenetre « Ouvrir avec »)
            String app = "";
            if (host.equals("x.com") || host.endsWith(".x.com") || host.equals("twitter.com") || host.endsWith(".twitter.com")) app = "com.twitter.android";
            else if (host.equals("facebook.com") || host.endsWith(".facebook.com") || host.equals("fb.com") || host.endsWith(".fb.com")) app = "com.facebook.katana";
            if (!app.isEmpty() && !scheme.equals("intent")) {
                try {
                    getPackageManager().getPackageInfo(app, 0);
                    Intent j = new Intent(i);
                    j.setPackage(app);
                    startActivity(j);
                    return true;
                } catch (Throwable ignored) { }
            }
            startActivity(i);
        } catch (ActivityNotFoundException ignored) {
        } catch (Throwable ignored) {
        }
        return true;
    }

    @Override protected void onResume() {
        super.onResume();
        cur = this;
        resumed = true;
        try { web.onResume(); } catch (Throwable ignored) { }
        updateOrigin();
    }

    @Override protected void onPause() {
        resumed = false;
        try { CookieManager.getInstance().flush(); } catch (Throwable ignored) { }
        super.onPause();       // pas de web.onPause() : le script de lecture doit continuer
    }

    @Override protected void onDestroy() {
        if (cur == this) { cur = null; resumed = false; }
        try { web.removeJavascriptInterface("TB"); web.destroy(); } catch (Throwable ignored) { }
        super.onDestroy();
    }

    @Override public void onBackPressed() {
        if (web != null && web.canGoBack()) web.goBack(); else super.onBackPressed();
    }

    /**
     * Lecture de la page : pour chaque « bloc de texte » visible et non recouvert -> [texte, gauche, haut, droite, bas, drapeaux]
     * (pixels CSS, relatifs a la fenetre). Drapeaux : 1 = cliquable, 2 = champ de saisie.
     * Les boutons-icones sans texte sont aussi listes (texte vide ou aria-label).
     */
    private static final String SNAP_JS = "(function(){"
            + "if(window.__tbSnap){return;}"
            + "var CL='button,a,[role=button],[role=link],[onclick],input,select,textarea,summary,label';"
            + "function inl(d){return d.indexOf('inline')===0||d==='contents';}"
            + "function norm(s){return (s||'').replace(/\\s+/g,' ').trim();}"
            + "function rel(e,top){if(top===e||e.contains(top)||top.contains(e))return true;"
            + "var ca=e.closest?e.closest(CL):null;if(ca&&ca.contains(top))return true;"
            + "var cs=getComputedStyle(top);if(parseFloat(cs.opacity)===0)return true;"
            + "var lb=top.closest?top.closest('label'):null;if(lb&&lb.contains(e))return true;"
            + "var pe=top.parentElement;if(pe&&pe.contains(e)&&top.tagName==='INPUT')return true;return false;}"
            + "function vis(e,r){var vw=innerWidth,vh=innerHeight;"
            + "if(r.right<=0||r.bottom<=0||r.left>=vw||r.top>=vh||r.width<1||r.height<1)return null;"
            + "var l=Math.max(0,r.left),t=Math.max(0,r.top),rr=Math.min(vw,r.right),b=Math.min(vh,r.bottom);"
            + "var cx=Math.min(Math.max((l+rr)/2,1),vw-1),cy=Math.min(Math.max((t+b)/2,1),vh-1);"
            + "var top=document.elementFromPoint(cx,cy);"
            + "if(!top||!rel(e,top))return null;"
            + "return [l,t,rr,b];}"
            + "function hasTxt(e){var t=e.textContent;return !!t&&t.trim().length>0;}"
            + "function block(e){var kids=e.children;for(var i=0;i<kids.length;i++){var k=kids[i];"
            + "var tg=k.tagName;if(tg==='SCRIPT'||tg==='STYLE'||tg==='svg'||tg==='SVG'||tg==='IMG'||tg==='BR')continue;"
            + "if(k.matches&&k.matches('button,[role=button],input,select,textarea')){if(k.tagName==='INPUT'&&(k.type==='file'||(e.tagName==='LABEL'&&(getComputedStyle(k).display==='none'||parseFloat(getComputedStyle(k).opacity)===0))))continue;return false;}"
            + "if(!hasTxt(k))continue;var d=getComputedStyle(k).display;if(!inl(d))return false;"
            + "if(!block(k))return false;}return true;}"
            + "function walk(e,out,n){if(out.length>=400||n.c>6000)return;n.c++;"
            + "var cs=getComputedStyle(e);if(cs.display==='none'||cs.visibility==='hidden'||parseFloat(cs.opacity)===0)return;"
            + "var tg=e.tagName;if(tg==='SCRIPT'||tg==='STYLE'||tg==='NOSCRIPT'||tg==='svg'||tg==='SVG'||tg==='IMG'||tg==='CANVAS'||tg==='VIDEO')return;"
            + "var r=e.getBoundingClientRect();"
            + "var txt=hasTxt(e);"
            + "if(txt&&block(e)){var v=vis(e,r);if(v){var s=norm(e.textContent);if(s.length>300)s=s.slice(0,300);"
            + "var c=(e.closest&&e.closest(CL))?1:(cs.cursor==='pointer'?1:0);"
            + "out.push([s,v[0],v[1],v[2],v[3],c]);}return;}"
            + "if(!txt&&e.matches&&e.matches(CL)&&(tg!=='LABEL')&&r.width<=innerWidth*0.5&&r.height<=innerHeight*0.25){var v2=vis(e,r);if(v2){var al=norm(e.getAttribute('aria-label')||e.getAttribute('title')||'');"
            + "out.push([al,v2[0],v2[1],v2[2],v2[3],1|((tg==='INPUT'||tg==='TEXTAREA')?2:0)]);}return;}"
            + "if(tg==='INPUT'||tg==='TEXTAREA'){var v3=vis(e,r);if(v3){out.push([norm(e.value||e.placeholder||''),v3[0],v3[1],v3[2],v3[3],3]);}return;}"
            + "var kids=e.children;for(var i=0;i<kids.length;i++)walk(kids[i],out,n);}"
            + "function fbAdd(out){try{var re=/ajout[a-z]* une capture/i;var hs=false;for(var i=0;i<out.length;i++){if(re.test(out[i][0]))return;if(/envoyer pour v/i.test(out[i][0]))hs=true;}if(!hs)return;"
            + "var w=document.createTreeWalker(document.body,NodeFilter.SHOW_TEXT,null);var nd;var g=0;"
            + "while((nd=w.nextNode())&&g<4000){g++;var tv=nd.nodeValue||'';if(!re.test(tv))continue;var p=nd.parentElement;if(!p)continue;"
            + "var pc=getComputedStyle(p);if(pc.display==='none'||pc.visibility==='hidden'||parseFloat(pc.opacity)===0)continue;"
            + "var rg=document.createRange();rg.selectNodeContents(nd);var rr2=rg.getBoundingClientRect();var q=vis(p,rr2);"
            + "if(q){out.push([norm(tv),q[0],q[1],q[2],q[3],1]);return;}}}catch(x){}}"
            + "window.__tbSnap=function(){try{if(document.hidden||!document.body)return;var out=[];walk(document.body,out,{c:0});fbAdd(out);"
            + "TB.snap(JSON.stringify({dpr:window.devicePixelRatio||1,w:innerWidth,h:innerHeight,u:location.href,i:out}));}catch(x){}};"
            + "setInterval(window.__tbSnap,300);window.__tbSnap();"
            + "})();";
}
