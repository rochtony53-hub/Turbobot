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
import android.widget.Toast;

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
        private Button tabPr, tabTa, tabIg;
    private String tab = "pr", site = "pr";
    private boolean attached;

    private final Runnable poll = new Runnable() {
        @Override public void run() {
            if (host != null && attached && urlEt != null && !urlEt.hasFocus()) {
                String u = host.currentUrl(tab);
                if (!u.equals(urlEt.getText().toString())) urlEt.setText(u);
            }
            h.postDelayed(this, 700);
        }
    };

    private Wx wx;
    private android.widget.EditText urlEt;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        site = "turbo".equals(getIntent().getStringExtra("site")) ? "turbo" : "pr";
        wx = new Wx(this);
        FrameLayout frame = new FrameLayout(this);
        wx.background(frame);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(8), dp(8), dp(8), dp(6));
        frame.addView(root, new FrameLayout.LayoutParams(Wx.MATCH, Wx.MATCH));

        TextView title = wx.text("NAVIGATEUR " + idx() + " · CONNEXION", 15, R.color.text, true);
        title.setLetterSpacing(0.1f);
        wx.glowText(title, dp(8), wx.c(R.color.cyan));
        title.setPadding(dp(4), 0, 0, dp(4));
        root.addView(title);

        LinearLayout tabs = row();
        tabPr = wx.ghost("PR.SOCIAL", new View.OnClickListener() { @Override public void onClick(View v) { site = "pr"; select("pr"); } });
        tabTa = wx.ghost("TurboAbonnés", new View.OnClickListener() { @Override public void onClick(View v) { site = "turbo"; select("pr"); } });
        tabIg = wx.ghost("Instagram", new View.OnClickListener() { @Override public void onClick(View v) { select("ig"); } });
        tabs.addView(tabPr, lp(0, 3)); tabs.addView(tabTa, lp(3, 3)); tabs.addView(tabIg, lp(3, 0));
        root.addView(tabs);

        LinearLayout nav = row();
        nav.setPadding(0, dp(5), 0, 0);
        nav.addView(wx.ghost("◀", new View.OnClickListener() { @Override public void onClick(View v) { goBack(); } }), lp(0, 3));
        nav.addView(wx.ghost("⟳", new View.OnClickListener() { @Override public void onClick(View v) { WebView w = cur(); if (w != null) w.reload(); } }), lp(3, 3));
        nav.addView(wx.ghost("Accueil", new View.OnClickListener() { @Override public void onClick(View v) { WebView w = cur(); if (w != null) w.loadUrl("ig".equals(tab) ? "https://www.instagram.com/" : prHome()); } }), lp(3, 3));
        nav.addView(wx.ghost("Effacer", new View.OnClickListener() { @Override public void onClick(View v) { confirmClear(); } }), lp(3, 3));
        nav.addView(wx.outline("Fermer", R.color.red, new View.OnClickListener() { @Override public void onClick(View v) { finish(); } }), lp(3, 0));
        root.addView(nav);

        // barre d'adresse modifiable, comme un navigateur : on tape / colle une adresse (ou des mots a chercher) puis « OK » ou la touche Entrée du clavier
        LinearLayout ub = row();
        ub.setPadding(0, dp(5), 0, dp(5));
        urlEt = new android.widget.EditText(this);
        urlEt.setSingleLine(true);
        urlEt.setTextSize(13);
        urlEt.setTextColor(wx.c(R.color.text));
        urlEt.setHintTextColor(wx.c(R.color.muted));
        urlEt.setHint("Adresse ou recherche");
        urlEt.setSelectAllOnFocus(true);
        urlEt.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        urlEt.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_GO);
        urlEt.setBackground(wx.clayCut(wx.c(R.color.field), 9, 3));
        urlEt.setPadding(dp(12), dp(8), dp(12), dp(8) + dp(3));
        urlEt.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        urlEt.setOnEditorActionListener(new android.widget.TextView.OnEditorActionListener() {
            @Override public boolean onEditorAction(TextView v, int actionId, KeyEvent e) {
                if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_GO || actionId == android.view.inputmethod.EditorInfo.IME_ACTION_DONE
                        || (e != null && e.getKeyCode() == KeyEvent.KEYCODE_ENTER && e.getAction() == KeyEvent.ACTION_DOWN)) { goUrl(); return true; }
                return false;
            }
        });
        ub.addView(urlEt, new LinearLayout.LayoutParams(0, Wx.WRAP, 1f));
        Button go = wx.primary("OK", R.color.cyan, new View.OnClickListener() { @Override public void onClick(View v) { goUrl(); } });
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(dp(64), Wx.WRAP);
        glp.leftMargin = dp(6);
        ub.addView(go, glp);
        root.addView(ub);

        box = new FrameLayout(this);
        box.setBackgroundColor(0xFFFFFFFF);
        root.addView(box, new LinearLayout.LayoutParams(Wx.MATCH, 0, 1f));

        TextView hint = wx.text("Connexion Google refusée par Android dans un navigateur intégré : utilisez e-mail + mot de passe. Cloudflare / codes de sécurité : à faire à la main ici. Le robot de ce navigateur est en pause tant que cette fenêtre est ouverte.", 10, R.color.muted, false);
        hint.setPadding(dp(4), dp(4), dp(4), 0);
        root.addView(hint);
        setContentView(frame);
    }

    /** Adresse tapée : « https://… » tel quel ; « exemple.com/page » → https:// ajouté ; des mots → recherche web ; null = refusée (file:, javascript:, intent:…). */
    static String resolveUrl(String raw) {
        if (raw == null) return null;
        raw = raw.trim();
        if (raw.isEmpty()) return null;
        String low = raw.toLowerCase(java.util.Locale.ROOT);
        if (low.startsWith("http://") || low.startsWith("https://")) return raw;
        if (low.matches("^[a-z][a-z0-9+.-]*:.*") && !low.matches("^[a-z0-9.-]+:[0-9]+(/.*)?$")) return null;
        if (raw.indexOf(' ') < 0 && (raw.indexOf('.') > 0 || low.startsWith("localhost"))) return "https://" + raw;
        try { return "https://www.google.com/search?q=" + java.net.URLEncoder.encode(raw, "UTF-8").replace("+", "%20"); } catch (Exception e) { return null; }
    }

    private void goUrl() {
        WebView w = cur();
        if (w == null) return;
        String raw = urlEt.getText().toString().trim();
        if (raw.isEmpty()) return;
        String url = resolveUrl(raw);
        if (url == null) { Toast.makeText(this, "Adresse non autorisée (seulement http / https)", Toast.LENGTH_SHORT).show(); return; }
        w.loadUrl(url);
        urlEt.clearFocus();
        try { ((android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(urlEt.getWindowToken(), 0); } catch (Throwable ignored) { }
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
        wx.styleChip(tabPr, pr && !"turbo".equals(site), R.color.orange);
        wx.styleChip(tabTa, pr && "turbo".equals(site), R.color.cyan);
        wx.styleChip(tabIg, "ig".equals(t), R.color.pink);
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
    private LinearLayout.LayoutParams lp(int l, int r) { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f); p.leftMargin = dp(l); p.rightMargin = dp(r); return p; }
    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
