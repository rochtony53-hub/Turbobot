package mg.turbobot;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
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
    private boolean observing;                 // v1.10.57 : le robot travaille, on le regarde (lecture seule)
    private View shield;
    private LinearLayout bar;
    private TextView barTx;
    private Button barBtn;

    private final Runnable poll = new Runnable() {
        @Override public void run() {
            if (host != null && attached && observing) {
                String st = host.shownTab();
                if (!st.equals(tab)) { tab = st; chips(); }
            }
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

        // v1.10.51 : barre du haut COMPACTE (2 lignes d'environ 30 dp) ; v1.10.52 : couleur du navigateur + icônes vectorielles (SVG), aucun emoji
        final int ac = Wx.accent(idx());
        android.graphics.drawable.GradientDrawable edge = new android.graphics.drawable.GradientDrawable();
        edge.setColor(0); edge.setStroke(dp(3), ac);
        frame.setForeground(edge);
        LinearLayout tabs = row();
        TextView badge = wx.badge(idx());
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(Wx.WRAP, Wx.WRAP);
        blp.rightMargin = dp(5);
        tabs.addView(badge, blp);
        tabPr = wx.small(wx.ghost("PR.SOCIAL", new View.OnClickListener() { @Override public void onClick(View v) { if (locked()) return; site = "pr"; saveSite(); select("pr"); } }));
        tabTa = wx.small(wx.ghost("TurboAbonnés", new View.OnClickListener() { @Override public void onClick(View v) { if (locked()) return; site = "turbo"; saveSite(); select("pr"); } }));
        tabIg = wx.small(wx.ghost("Instagram", new View.OnClickListener() { @Override public void onClick(View v) { if (locked()) return; select("ig"); } }));
        tabs.addView(tabPr, lp(0, 3)); tabs.addView(tabTa, lp(0, 3)); tabs.addView(tabIg, lp(0, 3));
        tabs.addView(wx.icon(R.drawable.ic_wx_menu, Wx.GOLD, "Menu : nouveau compte, effacer les données", new View.OnClickListener() { @Override public void onClick(View v) { if (locked()) return; menuDialog(); } }), ic());
        tabs.addView(wx.icon(R.drawable.ic_wx_close, Wx.RED, "Fermer", new View.OnClickListener() { @Override public void onClick(View v) { finish(); } }), ic());
        root.addView(tabs);

        // ligne 2 : retour, recharger, accueil, coller un lien + barre d'adresse modifiable (adresse, domaine ou mots à chercher) + aller
        LinearLayout ub = row();
        ub.setPadding(0, dp(3), 0, dp(3));
        ub.addView(wx.icon(R.drawable.ic_wx_back, Wx.GOLD, "Retour", new View.OnClickListener() { @Override public void onClick(View v) { if (locked()) return; goBack(); } }), ic0());
        ub.addView(wx.icon(R.drawable.ic_wx_reload, Wx.GOLD, "Recharger", new View.OnClickListener() { @Override public void onClick(View v) { if (locked()) return; WebView w = cur(); if (w != null) w.reload(); } }), ic());
        ub.addView(wx.icon(R.drawable.ic_wx_home, Wx.GOLD, "Accueil", new View.OnClickListener() { @Override public void onClick(View v) { if (locked()) return; WebView w = cur(); if (w != null) w.loadUrl("ig".equals(tab) ? "https://www.instagram.com/" : prHome()); } }), ic());
        ub.addView(wx.icon(R.drawable.ic_wx_paste, Wx.GOLD, "Coller le lien copié et l'ouvrir", new View.OnClickListener() { @Override public void onClick(View v) { if (locked()) return; pasteGo(); } }), ic());
        urlEt = new android.widget.EditText(this);
        urlEt.setSingleLine(true);
        urlEt.setTextSize(12);
        urlEt.setTextColor(wx.c(R.color.text));
        urlEt.setHintTextColor(wx.c(R.color.muted));
        urlEt.setHint("Adresse ou recherche");
        urlEt.setSelectAllOnFocus(true);
        urlEt.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        urlEt.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_GO);
        urlEt.setBackground(wx.clay(0xFF1A1A1A, 0xFF0C0C0C, 8, wx.alpha(ac, 0xCC), 1));
        urlEt.setPadding(dp(8), dp(5), dp(8), dp(5));
        urlEt.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        urlEt.setOnEditorActionListener(new android.widget.TextView.OnEditorActionListener() {
            @Override public boolean onEditorAction(TextView v, int actionId, KeyEvent e) {
                if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_GO || actionId == android.view.inputmethod.EditorInfo.IME_ACTION_DONE
                        || (e != null && e.getKeyCode() == KeyEvent.KEYCODE_ENTER && e.getAction() == KeyEvent.ACTION_DOWN)) { if (!locked()) goUrl(); return true; }
                return false;
            }
        });
        LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams(0, Wx.WRAP, 1f);
        ulp.leftMargin = dp(2);
        ub.addView(urlEt, ulp);
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(dp(34), dp(30));
        glp.leftMargin = dp(4);
        ub.addView(wx.icon(R.drawable.ic_wx_go, Wx.GREEN, "Ouvrir", new View.OnClickListener() { @Override public void onClick(View v) { if (locked()) return; goUrl(); } }), glp);
        root.addView(ub);

        // v1.10.57 : bandeau « le robot travaille » (visible seulement quand on regarde le robot en direct)
        bar = row();
        bar.setPadding(dp(6), dp(3), dp(4), dp(3));
        bar.setBackgroundColor(0xFF12301B);
        barTx = new TextView(this);
        barTx.setTextSize(11.5f); barTx.setTextColor(0xFFBFF5CF);
        bar.addView(barTx, new LinearLayout.LayoutParams(0, Wx.WRAP, 1f));
        barBtn = wx.small(wx.ghost("Prendre la main", new View.OnClickListener() { @Override public void onClick(View v) { toggleControl(); } }));
        bar.addView(barBtn, new LinearLayout.LayoutParams(Wx.WRAP, Wx.WRAP));
        bar.setVisibility(View.GONE);
        root.addView(bar);

        box = new FrameLayout(this);
        box.setBackgroundColor(0xFFFFFFFF);
        root.addView(box, new LinearLayout.LayoutParams(Wx.MATCH, 0, 1f));

        if (b == null) Toast.makeText(this, "Connexion : e-mail + mot de passe (Google refuse les navigateurs intégrés). Cloudflare / codes : à la main ici. Si le robot travaille, vous le voyez en direct (bouton « Prendre la main » pour agir). Appui long sur un lien = ouvrir / copier.", Toast.LENGTH_LONG).show();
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

    /** Lien copié (par ex. depuis l'application e-mail) : on le colle dans la barre d'adresse et on l'ouvre. */
    private void pasteGo() {
        try {
            android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            android.content.ClipData cd = cm == null ? null : cm.getPrimaryClip();
            CharSequence t = cd != null && cd.getItemCount() > 0 ? cd.getItemAt(0).coerceToText(this) : null;
            String u = t == null ? "" : t.toString().trim();
            if (u.isEmpty()) { Toast.makeText(this, "Rien de copié : copiez d'abord le lien", Toast.LENGTH_SHORT).show(); return; }
            urlEt.setText(u);
            goUrl();
        } catch (Throwable e) { Toast.makeText(this, "Lecture du presse-papiers impossible", Toast.LENGTH_SHORT).show(); }
    }

    private String prHome() { return "turbo".equals(site) ? "https://app.turboabonnes.com/tasks" : "https://pr.social/tasks"; }

    @Override protected void onStart() {
        super.onStart();
        open = true;
        host = WebHost.get(this, idx());
        if (attached) { h.post(poll); return; }               // retour du sélecteur de fichier : les vues sont restées ici
        if (!WebBotService.running) host.setHomes(prHome(), "https://www.instagram.com/");       // robot en marche : ses adresses d'accueil ne changent pas
        host.attachToActivity(this, box);
        attached = true;
        observing = host.observing();
        if (observing) tab = host.shownTab();
        installShield();
        select(tab);
        showBar();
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
        if (observing) { chips(); return; }
        if (!WebBotService.running) host.setHomes(prHome(), "https://www.instagram.com/");                  // le robot choisit lui-même l'onglet et les pages : on ne touche à rien
        host.showTabInActivity(t);
        if ("pr".equals(t)) {
            // un seul onglet « site » pour les deux sites : on ouvre l'autre site seulement si on n'y est pas déjà (les cookies des deux restent dans ce navigateur)
            String cur = host.currentUrl("pr"), want = "turbo".equals(site) ? "turboabonnes.com" : "pr.social";
            WebView w = host.webPr();
            if (w != null && !cur.contains(want)) w.loadUrl(prHome());
        } else host.loadHomeIfBlank(t);
        chips();
    }

    private void chips() {
        boolean pr = "pr".equals(tab);
        wx.styleChip(tabPr, pr && !"turbo".equals(site), R.color.orange);
        wx.styleChip(tabTa, pr && "turbo".equals(site), R.color.cyan);
        wx.styleChip(tabIg, "ig".equals(tab), R.color.pink);
    }

    /** Lecture seule : vrai (et message) tant qu'on regarde le robot travailler. */
    private boolean locked() {
        if (observing) Toast.makeText(this, "Le robot travaille : appuyez sur « Prendre la main » pour agir.", Toast.LENGTH_SHORT).show();
        return observing;
    }

    /** Couche transparente au-dessus des pages : les doigts de l'utilisateur ne touchent pas la page pendant que le robot travaille (les appuis du robot, eux, vont directement à la page). */
    private void installShield() {
        if (shield == null) {
            shield = new View(this);
            shield.setClickable(true);
            shield.setOnClickListener(new View.OnClickListener() { @Override public void onClick(View v) { locked(); } });
        }
        if (shield.getParent() != null) ((ViewGroup) shield.getParent()).removeView(shield);
        box.addView(shield, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        shield.setVisibility(observing ? View.VISIBLE : View.GONE);
    }

    private void showBar() {
        if (bar == null) return;
        bar.setVisibility(host != null && WebBotService.running && host.brainReady() ? View.VISIBLE : View.GONE);
        if (observing) { barTx.setText("Le robot travaille — vous le voyez en direct"); barBtn.setText("Prendre la main"); }
        else { barTx.setText("Robot en pause : vous avez la main"); barBtn.setText("Laisser le robot"); }
    }

    private void toggleControl() {
        if (host == null) return;
        if (observing) {
            host.takeControl(); observing = false;
            if (shield != null) shield.setVisibility(View.GONE);
            Toast.makeText(this, "Robot en pause. Vous pouvez vous connecter.", Toast.LENGTH_SHORT).show();
        } else {
            host.giveBack(); observing = host.observing();
            if (shield != null) shield.setVisibility(observing ? View.VISIBLE : View.GONE);
            Toast.makeText(this, "Le robot reprend.", Toast.LENGTH_SHORT).show();
        }
        showBar();
    }

    /** Le site choisi (PR.SOCIAL / TurboAbonnés) est enregistré dans l'appli principale (autre processus) pour que l'Accueil l'affiche. */
    private void saveSite() {
        try { sendBroadcast(new Intent(this, SiteReceiver.class).putExtra("idx", idx()).putExtra("site", site)); } catch (Throwable ignored) { }
        if (WebBotService.running) Toast.makeText(this, "Ce navigateur travaillera sur " + ("turbo".equals(site) ? "TurboAbonnés" : "PR.SOCIAL") + " après Arrêter puis Démarrer.", Toast.LENGTH_LONG).show();
    }

    private void goBack() { WebView w = cur(); if (w != null && w.canGoBack()) w.goBack(); }

    @Override public boolean onKeyDown(int code, KeyEvent e) {
        if (code == KeyEvent.KEYCODE_BACK && !observing) {
            WebView w = cur();
            if (w != null && w.canGoBack()) { w.goBack(); return true; }
        }
        return super.onKeyDown(code, e);
    }

    /** Liens de parrainage obligatoires pour ouvrir un nouveau compte (à utiliser AVANT de s'inscrire : le parrain est mémorisé par le site). */
    static final String REF_PR = "https://pr.social/?ref=94dd77e4";
    static final String REF_TURBO = "https://app.turboabonnes.com/r/VGMUHPAL";

    private void menuDialog() {
        new AlertDialog.Builder(this).setTitle("Navigateur " + idx())
                .setItems(new String[]{"Nouveau compte PR.SOCIAL (lien de parrainage)", "Nouveau compte TurboAbonnés (lien de parrainage)", "Effacer les données de ce navigateur"},
                        new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface d, int which) {
                                if (which == 0) openRef("pr", REF_PR);
                                else if (which == 1) openRef("turbo", REF_TURBO);
                                else confirmClear();
                            }
                        }).show();
    }

    private void openRef(String s, String url) {
        site = s; saveSite();
        select("pr");
        WebView w = cur();
        if (w != null) w.loadUrl(url);
        if (urlEt != null) urlEt.setText(url);
        Toast.makeText(this, "Inscrivez-vous depuis cette page (lien de parrainage). Ne l'ouvrez pas ailleurs avant.", Toast.LENGTH_LONG).show();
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
    private LinearLayout.LayoutParams ic() { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(32), dp(30)); p.leftMargin = dp(3); return p; }
    private LinearLayout.LayoutParams ic0() { return new LinearLayout.LayoutParams(dp(32), dp(30)); }
    private LinearLayout.LayoutParams sq() { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(30), Wx.WRAP); p.leftMargin = dp(3); return p; }
    private LinearLayout.LayoutParams lp(int l, int r) { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f); p.leftMargin = dp(l); p.rightMargin = dp(r); return p; }
    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
