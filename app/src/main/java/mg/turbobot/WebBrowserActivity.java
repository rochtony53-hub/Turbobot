package mg.turbobot;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.WebView;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * v1.10.47 — Fenêtre de connexion manuelle d'un navigateur intégré (WebBrowser1..4, même processus que WebBot1..4).
 * L'utilisateur s'y connecte (e-mail + mot de passe) à PR.SOCIAL / TurboAbonnés et à Instagram ; les cookies restent dans ce navigateur seulement.
 * Tant que cette fenêtre est ouverte, le robot de ce navigateur est mis en pause ; il reprend tout seul à la fermeture.
 * Aucun changement d'identité du navigateur (User-Agent, empreinte…) : c'est la WebView Android normale.
 */
public abstract class WebBrowserActivity extends Activity {
    /** Vrai tant qu'une fenêtre de connexion est ouverte dans ce processus (le service ne détruit alors pas les WebView). */
    static volatile boolean open;

    abstract int idx();

    private final Handler h = new Handler(Looper.getMainLooper());
    private WebHost host;
    private FrameLayout box;
    private TextView urlTv;
    private Button tabPr, tabTa, tabIg;
    private String tab = "pr", site = "pr";
    private boolean attached;

    private final Runnable poll = new Runnable() {
        @Override public void run() {
            if (host != null && attached) urlTv.setText(host.currentUrl(tab));
            h.postDelayed(this, 700);
        }
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        site = "turbo".equals(getIntent().getStringExtra("site")) ? "turbo" : "pr";
        int bg = getResources().getColor(R.color.bg, getTheme()), tx = getResources().getColor(R.color.text, getTheme()), mu = getResources().getColor(R.color.muted, getTheme());
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(bg);
        root.setPadding(dp(6), dp(6), dp(6), dp(4));

        TextView title = new TextView(this);
        title.setText("Navigateur " + idx() + " — connexion (e-mail + mot de passe) : PR.SOCIAL, TurboAbonnés, Instagram");
        title.setTextColor(tx); title.setTextSize(15); title.setTypeface(Typeface.DEFAULT_BOLD);
        root.addView(title);

        LinearLayout tabs = row();
        tabPr = btn("PR.SOCIAL", new View.OnClickListener() { @Override public void onClick(View v) { site = "pr"; select("pr"); } });
        tabTa = btn("TurboAbonnés", new View.OnClickListener() { @Override public void onClick(View v) { site = "turbo"; select("pr"); } });
        tabIg = btn("Instagram", new View.OnClickListener() { @Override public void onClick(View v) { select("ig"); } });
        tabs.addView(tabPr, lp()); tabs.addView(tabTa, lp()); tabs.addView(tabIg, lp());
        root.addView(tabs);

        LinearLayout nav = row();
        nav.addView(btn("◀", new View.OnClickListener() { @Override public void onClick(View v) { goBack(); } }), lp());
        nav.addView(btn("⟳", new View.OnClickListener() { @Override public void onClick(View v) { WebView w = cur(); if (w != null) w.reload(); } }), lp());
        nav.addView(btn("Accueil", new View.OnClickListener() { @Override public void onClick(View v) { WebView w = cur(); if (w != null) w.loadUrl("ig".equals(tab) ? "https://www.instagram.com/" : prHome()); } }), lp());
        nav.addView(btn("Effacer", new View.OnClickListener() { @Override public void onClick(View v) { confirmClear(); } }), lp());
        nav.addView(btn("Fermer", new View.OnClickListener() { @Override public void onClick(View v) { finish(); } }), lp());
        root.addView(nav);

        urlTv = new TextView(this);
        urlTv.setTextColor(mu); urlTv.setTextSize(11); urlTv.setSingleLine(true); urlTv.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        root.addView(urlTv);

        box = new FrameLayout(this);
        root.addView(box, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        TextView hint = new TextView(this);
        hint.setText("Connexion Google refusée par Android dans un navigateur intégré : utilisez e-mail + mot de passe. Cloudflare / codes de sécurité : à faire à la main ici. Le robot de ce navigateur est en pause tant que cette fenêtre est ouverte.");
        hint.setTextColor(mu); hint.setTextSize(10);
        root.addView(hint);
        setContentView(root);
    }

    private String prHome() { return "turbo".equals(site) ? "https://app.turboabonnes.com/tasks" : "https://pr.social/tasks"; }

    @Override protected void onStart() {
        super.onStart();
        open = true;
        host = WebHost.get(this, idx());
        host.setHomes(prHome(), "https://www.instagram.com/");
        host.attachToActivity(this, box);
        attached = true;
        select(tab);
        h.post(poll);
    }

    @Override protected void onStop() {
        h.removeCallbacks(poll);
        if (host != null && attached) host.detachFromActivity();
        attached = false;
        super.onStop();
    }

    @Override protected void onDestroy() {
        if (isFinishing()) {
            open = false;
            if (!WebBotService.running && host != null) host.destroy();
        }
        super.onDestroy();
    }

    private WebView cur() { return host == null ? null : ("ig".equals(tab) ? host.webIg() : host.webPr()); }

    private void select(String t) {
        tab = t;
        if (host == null) return;
        host.setHomes(prHome(), "https://www.instagram.com/");
        host.showTabInActivity(t);
        if ("pr".equals(t)) {
            // un seul onglet « site » pour les deux sites : on ouvre l'autre site seulement si on n'y est pas déjà (les cookies des deux restent dans ce navigateur)
            String cur = host.currentUrl("pr"), want = "turbo".equals(site) ? "turboabonnes.com" : "pr.social";
            WebView w = host.webPr();
            if (w != null && !cur.contains(want)) w.loadUrl(prHome());
        } else host.loadHomeIfBlank(t);
        boolean pr = "pr".equals(t);
        tabPr.setAlpha(pr && !"turbo".equals(site) ? 1f : 0.55f);
        tabTa.setAlpha(pr && "turbo".equals(site) ? 1f : 0.55f);
        tabIg.setAlpha("ig".equals(t) ? 1f : 0.55f);
    }

    private void goBack() { WebView w = cur(); if (w != null && w.canGoBack()) w.goBack(); }

    @Override public boolean onKeyDown(int code, KeyEvent e) {
        if (code == KeyEvent.KEYCODE_BACK) {
            WebView w = cur();
            if (w != null && w.canGoBack()) { w.goBack(); return true; }
        }
        return super.onKeyDown(code, e);
    }

    private void confirmClear() {
        new AlertDialog.Builder(this).setTitle("Effacer les données de ce navigateur ?")
                .setMessage("Déconnecte PR.SOCIAL / TurboAbonnés et Instagram dans le navigateur " + idx() + " uniquement (cookies, cache). Les autres navigateurs ne sont pas touchés.")
                .setNegativeButton("Annuler", null)
                .setPositiveButton("Effacer", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        if (host != null) host.clearAll();
                        WebView a = host == null ? null : host.webPr(), b = host == null ? null : host.webIg();
                        if (a != null) a.loadUrl(prHome());
                        if (b != null) b.loadUrl("https://www.instagram.com/");
                    }
                }).show();
    }

    private LinearLayout row() { LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.HORIZONTAL); l.setGravity(Gravity.CENTER_VERTICAL); return l; }
    private LinearLayout.LayoutParams lp() { return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f); }
    private Button btn(String t, View.OnClickListener l) { Button b = new Button(this); b.setText(t); b.setAllCaps(false); b.setTextSize(12); b.setMinHeight(0); b.setMinimumHeight(dp(36)); b.setOnClickListener(l); return b; }
    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
