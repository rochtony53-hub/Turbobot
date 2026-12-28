package mg.turbobot;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * v1.10.47 — « Navigateurs intégrés » : jusqu'à 4 navigateurs (PR.SOCIAL ou TurboAbonnés) qui tournent en arrière-plan, comme TurboPR PC.
 * Un navigateur = un processus Android + un service au premier plan (WebBot1..4) → sessions / cookies séparés, chacun avec son compte.
 * Cet écran (processus principal) ne fait que commander les services et afficher leur état. La licence n'est que LUE (jeton actif + date limite).
 */
public class WebBotsActivity extends Activity {
    private static final int OVERLAY_REQ = 4301;

    private WebBotStore store;
    private LicenseManager lic;
    private final Handler h = new Handler(Looper.getMainLooper());
    private LinearLayout list, head;
    private TextView info;
    private final Card[] cards = new Card[WebBotStore.MAX + 1];
    private boolean rxOn;

    private static final class Card {
        int idx; LinearLayout root; TextView title, status, counts, log;
        Button start, pause, settings, login, logBtn, copy, sitePr, siteTa;
        JSONObject last; long lastAt, licSent; boolean ended, logOpen; String endText = ""; long mb;
        boolean alive() { return last != null && !ended && System.currentTimeMillis() - lastAt < 9000; }
    }

    private final BroadcastReceiver rx = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            int idx = i.getIntExtra("idx", 0);
            if (idx < 1 || idx > WebBotStore.MAX || cards[idx] == null) return;
            try {
                JSONObject o = new JSONObject(i.getStringExtra("json"));
                Card k = cards[idx];
                String t = o.optString("t");
                if ("state".equals(t)) { k.last = o; k.lastAt = System.currentTimeMillis(); k.ended = false; }
                else if ("hb".equals(t)) { k.mb = o.optLong("mb"); if (k.last == null) { k.last = new JSONObject().put("status", o.optBoolean("brain") ? "Prêt" : "Chargement du navigateur…").put("running", false); } k.lastAt = System.currentTimeMillis(); k.ended = false; }
                else if ("ended".equals(t)) { k.ended = true; k.endText = o.optString("status", "Terminé"); if (k.last != null) k.last.put("running", false); }
                else if ("error".equals(t)) { k.endText = o.optString("msg"); toast(o.optString("msg")); }
                else if ("ready".equals(t)) { k.lastAt = System.currentTimeMillis(); }
                paint(k);
            } catch (Throwable ignored) { }
        }
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        store = new WebBotStore(this);
        lic = new LicenseManager(this);
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(col(R.color.bg));
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(14), dp(14), dp(14), dp(24));
        sv.addView(root);
        TextView title = tv("Navigateurs intégrés", 20, R.color.text); title.setTypeface(Typeface.DEFAULT_BOLD);
        root.addView(title);
        TextView sub = tv("Jusqu'à 4 comptes en même temps, en arrière-plan (comme TurboPR PC). Chaque navigateur a ses propres cookies : connectez-le une fois (e-mail + mot de passe), puis démarrez.", 12, R.color.muted);
        sub.setPadding(0, dp(4), 0, dp(8));
        root.addView(sub);
        info = tv("", 12, R.color.muted);
        root.addView(info);
        head = new LinearLayout(this); head.setOrientation(LinearLayout.VERTICAL);
        root.addView(head);
        list = new LinearLayout(this); list.setOrientation(LinearLayout.VERTICAL);
        root.addView(list);
        setContentView(sv);
        rebuild();
    }

    // ------------------------------------------------------------------ construction de l'écran
    private void rebuild() {
        head.removeAllViews(); list.removeAllViews();
        // nombre de navigateurs
        LinearLayout nr = new LinearLayout(this); nr.setOrientation(LinearLayout.HORIZONTAL); nr.setPadding(0, dp(8), 0, dp(4));
        TextView nl = tv("Nombre de navigateurs : " + store.count(), 14, R.color.text);
        nr.addView(nl, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        nr.addView(small("−", new View.OnClickListener() { @Override public void onClick(View v) { changeCount(-1); } }));
        nr.addView(small("+", new View.OnClickListener() { @Override public void onClick(View v) { changeCount(1); } }));
        head.addView(nr);
        if (!WebHost.canOverlay(this)) {
            head.addView(wide("Autoriser « Afficher par-dessus les autres applis » (obligatoire)", new View.OnClickListener() {
                @Override public void onClick(View v) { askOverlay(); }
            }));
        }
        head.addView(wide("Batterie : mettre TurboPR « Sans restriction » (recommandé)", new View.OnClickListener() {
            @Override public void onClick(View v) { try { startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)); } catch (Throwable t) { toast("Ouverture impossible"); } }
        }));
        for (int i = 1; i <= WebBotStore.MAX; i++) cards[i] = null;
        for (int i = 1; i <= store.count(); i++) { Card k = new Card(); k.idx = i; cards[i] = k; build(k); list.addView(k.root); paint(k); }
        refreshInfo();
    }

    private void changeCount(int d) {
        int n = store.count() + d;
        if (n < 1 || n > WebBotStore.MAX) return;
        if (d < 0 && cards[store.count()] != null && cards[store.count()].alive()) { toast("Arrêtez d'abord le navigateur " + store.count()); return; }
        if (d > 0 && Build.VERSION.SDK_INT < 28 && n > 1) { toast("Plusieurs navigateurs : Android 9 ou plus requis"); return; }
        store.setCount(n);
        rebuild();
    }

    private void build(final Card k) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackgroundColor(col(R.color.card));
        c.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(10);
        c.setLayoutParams(lp);
        k.title = tv("", 15, R.color.text); k.title.setTypeface(Typeface.DEFAULT_BOLD);
        k.status = tv("", 13, R.color.muted);
        k.counts = tv("", 12, R.color.muted);
        c.addView(k.title);
        LinearLayout rs = new LinearLayout(this); rs.setOrientation(LinearLayout.HORIZONTAL);
        k.sitePr = small("PR.SOCIAL", new View.OnClickListener() { @Override public void onClick(View v) { pickSite(k, "pr"); } });
        k.siteTa = small("TurboAbonnés", new View.OnClickListener() { @Override public void onClick(View v) { pickSite(k, "turbo"); } });
        rs.addView(k.sitePr, w1()); rs.addView(k.siteTa, w1());
        c.addView(rs);
        c.addView(k.status); c.addView(k.counts);
        LinearLayout r1 = new LinearLayout(this); r1.setOrientation(LinearLayout.HORIZONTAL);
        k.start = small("Démarrer", new View.OnClickListener() { @Override public void onClick(View v) { if (k.alive()) stop(k); else start(k); } });
        k.pause = small("Pause", new View.OnClickListener() { @Override public void onClick(View v) { togglePause(k); } });
        r1.addView(k.start, w1()); r1.addView(k.pause, w1());
        c.addView(r1);
        LinearLayout r2 = new LinearLayout(this); r2.setOrientation(LinearLayout.HORIZONTAL);
        k.login = small("Connexion", new View.OnClickListener() { @Override public void onClick(View v) { openLogin(k); } });
        k.settings = small("Réglages", new View.OnClickListener() { @Override public void onClick(View v) { settingsDialog(k); } });
        k.logBtn = small("Journal", new View.OnClickListener() { @Override public void onClick(View v) { k.logOpen = !k.logOpen; paint(k); } });
        r2.addView(k.login, w1()); r2.addView(k.settings, w1()); r2.addView(k.logBtn, w1());
        c.addView(r2);
        k.log = tv("", 10, R.color.muted); k.log.setTypeface(Typeface.MONOSPACE); k.log.setVisibility(View.GONE);
        c.addView(k.log);
        k.copy = small("Copier le journal", new View.OnClickListener() { @Override public void onClick(View v) { copyLog(k); } });
        k.copy.setVisibility(View.GONE);
        c.addView(k.copy);
        k.root = c;
    }

    private LinearLayout.LayoutParams w1() { return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f); }

    private void paint(Card k) {
        if (k == null || k.title == null) return;
        JSONObject s = store.settings(k.idx);
        boolean turbo = "turbo".equals(s.optString("site"));
        boolean alive = k.alive();
        k.title.setText("Navigateur " + k.idx + " · " + (turbo ? "TurboAbonnés" : "PR.SOCIAL") + (alive ? "  ●  en marche" : "  ○  arrêté"));
        String st;
        if (alive) { st = k.last.optString("status", ""); if (k.last.optBoolean("paused")) st = "⏸ " + st; if (k.last.optBoolean("manual")) st = "(connexion manuelle) " + st; }
        else st = k.endText.isEmpty() ? "Arrêté" : k.endText;
        k.status.setText(st);
        if (alive && k.last.has("today")) {
            JSONObject o = k.last;
            int mh = o.optInt("maxHour"), md = o.optInt("maxDay");
            k.counts.setText("Session " + o.optInt("session") + " · aujourd'hui " + o.optInt("today") + (md > 0 ? "/" + md : "") + " · dernière heure " + o.optInt("hour") + (mh > 0 ? "/" + mh : "")
                    + " · annulées " + o.optInt("cancelled") + " · erreurs " + o.optInt("errors") + (k.mb > 0 ? " · RAM " + k.mb + " Mo" : "") + (o.optString("mode").isEmpty() ? "" : " · appui " + o.optString("mode")));
        } else k.counts.setText(alive && k.mb > 0 ? "RAM " + k.mb + " Mo" : "");
        k.sitePr.setAlpha(turbo ? 0.45f : 1f); k.siteTa.setAlpha(turbo ? 1f : 0.45f);
        k.sitePr.setEnabled(!alive); k.siteTa.setEnabled(!alive);
        k.start.setText(alive ? "Arrêter" : "Démarrer");
        k.pause.setEnabled(alive);
        k.pause.setText(alive && k.last.optBoolean("paused") ? "Reprendre" : "Pause");
        k.log.setVisibility(k.logOpen ? View.VISIBLE : View.GONE);
        k.copy.setVisibility(k.logOpen ? View.VISIBLE : View.GONE);
        if (k.logOpen) k.log.setText(logText(k));
    }

    private String logText(Card k) {
        if (k.last == null) return "(aucun message)";
        JSONArray a = k.last.optJSONArray("log");
        if (a == null || a.length() == 0) return "(aucun message)";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < a.length(); i++) sb.append(a.optString(i)).append('\n');
        return sb.toString();
    }

    private void copyLog(Card k) {
        try {
            String t = "Navigateur " + k.idx + " — " + (k.last == null ? "" : k.last.optString("status")) + "\n" + logText(k);
            ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("journal", t));
            toast("Journal copié");
        } catch (Throwable t) { toast("Copie impossible"); }
    }

    private void refreshInfo() {
        StringBuilder sb = new StringBuilder();
        long exp = lic.expiresAt();
        sb.append(lic.isActive() ? "Jeton actif" : "Aucun jeton actif : activez-le sur l'écran principal").append("\n");
        try {
            ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
            ((ActivityManager) getSystemService(ACTIVITY_SERVICE)).getMemoryInfo(mi);
            long gb10 = Math.round(mi.totalMem / 1e8);
            sb.append("Mémoire du téléphone : ").append(gb10 / 10).append('.').append(gb10 % 10).append(" Go · chaque navigateur utilise environ 250 à 400 Mo");
            if (mi.totalMem < 3_500_000_000L && store.count() >= 3) sb.append("\n⚠ Avec ").append(store.count()).append(" navigateurs, ce téléphone peut manquer de mémoire : essayez 2 d'abord.");
        } catch (Throwable ignored) { }
        info.setText(sb.toString());
    }

    // ------------------------------------------------------------------ actions
    private Class<?> serviceClass(int i) { return i == 1 ? WebBot1.class : i == 2 ? WebBot2.class : i == 3 ? WebBot3.class : WebBot4.class; }
    private Class<?> browserClass(int i) { return i == 1 ? WebBrowser1.class : i == 2 ? WebBrowser2.class : i == 3 ? WebBrowser3.class : WebBrowser4.class; }

    private void start(Card k) {
        if (!lic.isActive()) { toast("Activez d'abord un jeton (écran principal)"); return; }
        if (!WebHost.canOverlay(this)) { askOverlay(); return; }
        if (Build.VERSION.SDK_INT < 28 && k.idx > 1) { toast("Plusieurs navigateurs : Android 9 ou plus requis"); return; }
        JSONObject s = store.settings(k.idx);
        if (!s.optBoolean("kindFollow") && !s.optBoolean("kindLike")) { toast("Cochez « Abonnement » ou « J'aime » dans les réglages"); return; }
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 78);
        Intent i = new Intent(this, serviceClass(k.idx)).setAction(WebBotService.ACTION_START)
                .putExtra("settings", s.toString()).putExtra("click", store.clickMode(k.idx)).putExtra("display", store.display(k.idx))
                .putExtra("keepOn", store.keepOn(k.idx)).putExtra("licUntil", lic.expiresAt());
        try {
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(i); else startService(i);
        } catch (Throwable t) { toast("Démarrage impossible : " + t.getMessage()); return; }
        k.ended = false; k.endText = ""; k.last = new JSONObject();
        try { k.last.put("status", "Démarrage…").put("running", false); } catch (Throwable ignored) { }
        k.lastAt = System.currentTimeMillis(); k.licSent = lic.expiresAt();
        paint(k);
    }

    private void pickSite(Card k, String site) {
        if (k.alive()) { toast("Arrêtez le navigateur " + k.idx + " avant de changer de site"); return; }
        store.setSite(k.idx, site);
        paint(k);
    }

    private void stop(Card k) {
        try { startService(new Intent(this, serviceClass(k.idx)).setAction(WebBotService.ACTION_STOP)); } catch (Throwable ignored) { }
        try { if (k.last != null) k.last.put("status", "Arrêt en cours…"); } catch (Throwable ignored) { }
        paint(k);
    }

    private void togglePause(Card k) {
        if (!k.alive()) return;
        boolean p = k.last.optBoolean("paused");
        try { startService(new Intent(this, serviceClass(k.idx)).setAction(p ? WebBotService.ACTION_RESUME : WebBotService.ACTION_PAUSE)); } catch (Throwable ignored) { }
    }

    private void openLogin(Card k) {
        try {
            startActivity(new Intent(this, browserClass(k.idx)).putExtra("site", store.settings(k.idx).optString("site", "pr")));
        } catch (Throwable t) { toast("Ouverture impossible : " + t.getMessage()); }
    }

    private void askOverlay() {
        try { startActivityForResult(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())), OVERLAY_REQ); }
        catch (Throwable t) { toast("Ouvrez Réglages › Applis › TurboPR › Afficher par-dessus les autres applis"); }
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == OVERLAY_REQ) rebuild();
    }

    // ------------------------------------------------------------------ réglages
    private void settingsDialog(final Card k) {
        final JSONObject s = store.settings(k.idx);
        final boolean alive = k.alive();
        LinearLayout f = new LinearLayout(this); f.setOrientation(LinearLayout.VERTICAL); f.setPadding(dp(18), dp(8), dp(18), dp(4));
        final Spinner speed = spinner(new String[]{"1 · Prudent", "2 · Normal", "3 · Rapide", "4 · Pro", "5 · Ultra Pro"}, s.optInt("speed", 3) - 1);
        f.addView(tv("Vitesse", 12, R.color.muted)); f.addView(speed);
        final CheckBox fol = check("Abonnement (Instagram)", s.optBoolean("kindFollow")), lik = check("J'aime (Instagram)", s.optBoolean("kindLike"));
        f.addView(fol); f.addView(lik);
        final EditText hour = num(f, "Limite de tâches par heure (0 = illimité)", s.optInt("maxPerHour")), day = num(f, "Limite par jour (0 = illimité)", s.optInt("maxPerDay"));
        final EditText g1 = num(f, "Écart min. entre deux tâches (s)", s.optInt("minGap")), g2 = num(f, "Écart max. (s)", s.optInt("maxGap"));
        final EditText pe = num(f, "Pause de protection toutes les N tâches (0 = jamais)", s.optInt("pauseEvery")), p1 = num(f, "Pause min. (s)", s.optInt("pauseMin")), p2 = num(f, "Pause max. (s)", s.optInt("pauseMax"));
        final CheckBox test = check("Mode test (ne valide rien)", s.optBoolean("testMode"));
        f.addView(test);
        f.addView(tv("— Appareil —", 12, R.color.cyan));
        String dm = store.display(k.idx);
        f.addView(tv("Affichage en arrière-plan", 12, R.color.muted));
        final Spinner disp = spinner(new String[]{"Invisible, taille réelle (recommandé)", "Mini 1 px (économe, à tester)", "Aperçu miniature visible"}, "pixel".equals(dm) ? 1 : "preview".equals(dm) ? 2 : 0);
        f.addView(disp);
        final CheckBox keep = check("Garder l'écran allumé pendant que ce navigateur tourne", store.keepOn(k.idx));
        f.addView(keep);
        String cm = store.clickMode(k.idx);
        final Spinner click = spinner(new String[]{"Appui : automatique (recommandé)", "Appui : toucher réel seulement", "Appui : JavaScript seulement"}, "touch".equals(cm) ? 1 : "js".equals(cm) ? 2 : 0);
        f.addView(click);
        f.addView(tv("L'affichage, l'écran allumé et le mode d'appui s'appliquent au prochain démarrage.", 11, R.color.muted));
        ScrollView sv = new ScrollView(this); sv.addView(f);
        new AlertDialog.Builder(this).setTitle("Navigateur " + k.idx + " : réglages").setView(sv)
                .setNegativeButton("Annuler", null)
                .setPositiveButton("Enregistrer", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        try {
                            JSONObject o = new JSONObject();
                            o.put("site", store.settings(k.idx).optString("site", "pr"));
                            o.put("speed", speed.getSelectedItemPosition() + 1);
                            o.put("kindFollow", fol.isChecked()); o.put("kindLike", lik.isChecked());
                            o.put("maxPerHour", val(hour)); o.put("maxPerDay", val(day));
                            o.put("minGap", Math.max(1, val(g1))); o.put("maxGap", Math.max(Math.max(1, val(g1)), val(g2)));
                            o.put("pauseEvery", val(pe)); o.put("pauseMin", Math.max(1, val(p1))); o.put("pauseMax", Math.max(Math.max(1, val(p1)), val(p2)));
                            o.put("testMode", test.isChecked());
                            store.save(k.idx, o);
                            store.setDisplay(k.idx, disp.getSelectedItemPosition() == 1 ? "pixel" : disp.getSelectedItemPosition() == 2 ? "preview" : "ghost"); store.setKeepOn(k.idx, keep.isChecked());
                            store.setClickMode(k.idx, click.getSelectedItemPosition() == 1 ? "touch" : click.getSelectedItemPosition() == 2 ? "js" : "auto");
                            if (k.alive()) {
                                startService(new Intent(WebBotsActivity.this, serviceClass(k.idx)).setAction(WebBotService.ACTION_UPDATE).putExtra("settings", store.settings(k.idx).toString()));
                                toast("Réglages appliqués en direct (sauf affichage / écran / appui)");
                            } else toast("Réglages enregistrés");
                            paint(k);
                        } catch (Throwable t) { toast("Erreur : " + t.getMessage()); }
                    }
                }).show();
    }

    private int val(EditText e) { try { return Integer.parseInt(e.getText().toString().trim()); } catch (Throwable t) { return 0; } }

    private EditText num(LinearLayout parent, String label, int v) {
        parent.addView(tv(label, 12, R.color.muted));
        EditText e = new EditText(this); e.setInputType(InputType.TYPE_CLASS_NUMBER); e.setText(String.valueOf(v)); e.setSingleLine(true);
        parent.addView(e);
        return e;
    }

    private CheckBox check(String t, boolean on) { CheckBox c = new CheckBox(this); c.setText(t); c.setChecked(on); return c; }

    private Spinner spinner(String[] items, int sel) {
        Spinner s = new Spinner(this);
        s.setAdapter(new ArrayAdapter<String>(this, android.R.layout.simple_spinner_dropdown_item, items));
        s.setSelection(Math.max(0, Math.min(items.length - 1, sel)));
        return s;
    }

    // ------------------------------------------------------------------ cycle de vie
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            long exp = 0;
            try { exp = lic.expiresAt(); } catch (Throwable ignored) { }
            for (int i = 1; i <= store.count(); i++) {
                Card k = cards[i];
                if (k == null) continue;
                paint(k);
                if (k.alive() && exp != k.licSent) {            // jeton renouvelé pendant que le navigateur tourne : on prévient le service
                    k.licSent = exp;
                    try { startService(new Intent(WebBotsActivity.this, serviceClass(i)).setAction(WebBotService.ACTION_UPDATE).putExtra("licUntil", exp)); } catch (Throwable ignored) { }
                }
            }
            h.postDelayed(this, 1500);
        }
    };

    @Override protected void onResume() {
        super.onResume();
        if (!rxOn) {
            IntentFilter f = new IntentFilter(WebBotService.STATE_ACTION);
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(rx, f, Context.RECEIVER_NOT_EXPORTED); else registerReceiver(rx, f);
            rxOn = true;
        }
        sendBroadcast(new Intent(WebBotService.PING_ACTION).setPackage(getPackageName()));         // les navigateurs déjà en marche répondent
        refreshInfo();
        h.post(tick);
    }

    @Override protected void onPause() {
        h.removeCallbacks(tick);
        if (rxOn) { try { unregisterReceiver(rx); } catch (Throwable ignored) { } rxOn = false; }
        super.onPause();
    }

    // ------------------------------------------------------------------ petits outils
    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
    private int col(int res) { return getResources().getColor(res, getTheme()); }
    private void toast(String m) { Toast.makeText(this, m, Toast.LENGTH_LONG).show(); }

    private TextView tv(String t, int sp, int colorRes) { TextView v = new TextView(this); v.setText(t); v.setTextSize(sp); v.setTextColor(col(colorRes)); return v; }

    private Button small(String t, View.OnClickListener l) { Button b = new Button(this); b.setText(t); b.setAllCaps(false); b.setTextSize(12); b.setOnClickListener(l); return b; }

    private Button wide(String t, View.OnClickListener l) { Button b = small(t, l); b.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)); return b; }
}
