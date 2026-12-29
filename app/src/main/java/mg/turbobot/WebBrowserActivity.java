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
        root.setPadding(dp(5), dp(4), dp(5), dp(3));
        frame.addView(root, new FrameLayout.LayoutParams(Wx.MATCH, Wx.MATCH));

        // v1.10.51 : barre du haut COMPACTE (2 lignes d'environ 30 dp) pour laisser la place à la page
        LinearLayout tabs = row();
        TextView title = wx.text("N" + idx(), 12, R.color.text, true);
        wx.gold(title);
        title.setPadding(dp(4), 0, dp(6), 0);
        tabs.addView(title, new LinearLayout.LayoutParams(Wx.WRAP, Wx.WRAP));
        tabPr = wx.small(wx.ghost("PR.SOCIAL", new View.OnClickListener() { @Override public void onClick(View v) { site = "pr"; select("pr"); } }));
        tabTa = wx.small(wx.ghost("TurboAbonnés", new View.OnClickListener() { @Override public void onClick(View v) { site = "turbo"; select("pr"); } }));
        tabIg = wx.small(wx.ghost("Instagram", new View.OnClickListener() { @Override public void onClick(View v) { select("ig"); } }));
        tabs.addView(tabPr, lp(0, 3)); tabs.addView(tabTa, lp(0, 3)); tabs.addView(tabIg, lp(0, 3));
        tabs.addView(wx.small(wx.outline("✕", R.color.red, new View.OnClickListener() { @Override public void onClick(View v) { finish(); } })), new LinearLayout.LayoutParams(dp(34), Wx.WRAP));
        root.addView(tabs);

        // ligne 2 : ◀ ⟳ ⌂ 🗑 + barre d'adresse modifiable (adresse, domaine ou mots à chercher) + OK
        LinearLayout ub = row();
        ub.setPadding(0, dp(3), 0, dp(3));
        ub.addView(wx.small(wx.ghost("◀", new View.OnClickListener() { @Override public void onClick(View v) { goBack(); } })), new LinearLayout.LayoutParams(dp(30), Wx.WRAP));
        ub.addView(wx.small(wx.ghost("⟳", new View.OnClickListener() { @Override public void onClick(View v) { WebView w = cur(); if (w != null) w.reload(); } })), sq());
        ub.addView(wx.small(wx.ghost("⌂", new View.OnClickListener() { @Override public void onClick(View v) { WebView w = cur(); if (w != null) w.loadUrl("ig".equals(tab) ? "https://www.instagram.com/" : prHome()); } })), sq());
        ub.addView(wx.small(wx.ghost("🗑", new View.OnClickListener() { @Override public void onClick(View v) { confirmClear(); } })), sq());
        urlEt = new android.widget.EditText(this);
        urlEt.setSingleLine(true);
        urlEt.setTextSize(12);
        urlEt.setTextColor(wx.c(R.color.text));
        urlEt.setHintTextColor(wx.c(R.color.muted));
        urlEt.setHint("Adresse ou recherche");
        urlEt.setSelectAllOnFocus(true);
        urlEt.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        urlEt.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_GO);
        urlEt.setBackground(wx.clay(0xFF1A1A1A, 0xFF0C0C0C, 8, 0xAAFFC83D, 1));
        urlEt.setPadding(dp(8), dp(5), dp(8), dp(5));
        urlEt.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        urlEt.setOnEditorActionListener(new android.widget.TextView.OnEditorActionListener() {
            @Override public boolean onEditorAction(TextView v, int actionId, KeyEvent e) {
                if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_GO || actionId == android.view.inputmethod.EditorInfo.IME_ACTION_DONE
                        || (e != null && e.getKeyCode() == KeyEvent.KEYCODE_ENTER && e.getAction() == KeyEvent.ACTION_DOWN)) { goUrl(); return true; }
                return false;
            }
        });
        LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams(0, Wx.WRAP, 1f);
        ulp.leftMargin = dp(2);
        ub.addView(urlEt, ulp);
        Button go = wx.small(wx.primary("OK", R.color.cyan, new View.OnClickListener() { @Override public void onClick(View v) { goUrl(); } }));
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(dp(40), Wx.WRAP);
        glp.leftMargin = dp(4);
        ub.addView(go, glp);
        root.addView(ub);

        box = new FrameLayout(this);
        box.setBackgroundColor(0xFFFFFFFF);
        root.addView(box, new LinearLayout.LayoutParams(Wx.MATCH, 0, 1f));

        if (b == null) Toast.makeText(this, "Connexion : e-mail + mot de passe (Google refuse les navigateurs intégrés). Cloudflare / codes : à la main ici. Le robot de ce navigateur est en pause tant que cette fenêtre est ouverte. Appui long sur un lien = ouvrir / copier.", Toast.LENGTH_LONG).show();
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
        if (attached) { h.post(poll); return; }               // retour du sélecteur de fichier : les vues sont restées ici
        host.setHomes(prHome(), "https://www.instagram.com/");
        host.attachToActivity(this, box);
        attached = true;
        select(tab);
        h.post(poll);
    }

    @Override protected void onStop() {
        h.removeCallbacks(poll);
        // le sélecteur de fichier (photo de vérification) cache cette fenêtre : on garde les pages ici et le robot en pause
        if (host != null && attached && !host.filePending()) host.detachFromActivity();
        if (host == null || !host.filePending()) attached = false;
        super.onStop();
    }

    @Override protected void onActivityResult(int req, int res, android.content.Intent data) {
        super.onActivityResult(req, res, data);
        if (host != null) host.onFileResult(req, res, data);
    }

    @Override protected void onDestroy() {
        if (host != null) host.cancelFile();
        if (host != null && attached) { host.detachFromActivity(); attached = false; }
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
    private LinearLayout.LayoutParams sq() { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(30), Wx.WRAP); p.leftMargin = dp(3); return p; }
    private LinearLayout.LayoutParams lp(int l, int r) { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f); p.leftMargin = dp(l); p.rightMargin = dp(r); return p; }
    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
