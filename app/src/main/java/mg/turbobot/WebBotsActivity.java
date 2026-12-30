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
import android.os.PowerManager;
import android.provider.Settings;
import android.text.InputType;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.view.Gravity;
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
        int idx; LinearLayout root; TextView title, chip, status, counts, log, age;
        final TextView[] tSes = new TextView[2], tDay = new TextView[2], tHour = new TextView[2], tCan = new TextView[2], tPaid = new TextView[2], tVer = new TextView[2], tRej = new TextView[2], tBal = new TextView[2];
        Button start, pause, settings, login, logBtn, copy, sitePr, siteTa;
        JSONObject last; long lastAt, licSent; boolean ended, logOpen; String endText = ""; long mb, free = -1, up, quiet; boolean low; int wd, rs;
        final java.util.ArrayList<String> notes = new java.util.ArrayList<String>();
        void note(String m) { notes.add(new java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.ROOT).format(new java.util.Date()) + "  " + m); while (notes.size() > 40) notes.remove(0); }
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
                else if ("hb".equals(t)) { k.mb = o.optLong("mb"); k.free = o.optLong("free", -1); k.low = o.optBoolean("low"); k.up = o.optLong("up"); k.quiet = o.optLong("quiet"); k.wd = o.optInt("wd"); k.rs = o.optInt("rs"); if (k.last == null) { k.last = new JSONObject().put("status", o.optBoolean("brain") ? "Prêt" : "Chargement du navigateur…").put("running", false); } k.lastAt = System.currentTimeMillis(); k.ended = false; }
                else if ("ended".equals(t)) { k.ended = true; k.endText = o.optString("status", "Terminé"); k.note("FIN : " + k.endText); if (k.last != null) k.last.put("running", false); }
                else if ("note".equals(t)) { k.note(o.optString("msg")); }
                else if ("error".equals(t)) { k.endText = o.optString("msg"); k.note(o.optString("msg")); toast(o.optString("msg")); }
                else if ("ready".equals(t)) { k.lastAt = System.currentTimeMillis(); }
                paint(k);
            } catch (Throwable ignored) { }
        }
    };

    private Wx wx;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        wx = new Wx(this);
        store = new WebBotStore(this);
        lic = new LicenseManager(this);
        FrameLayout frame = new FrameLayout(this);
        wx.background(frame);
        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(10), dp(12), dp(10), dp(24));
        sv.addView(root);
        frame.addView(sv, new FrameLayout.LayoutParams(Wx.MATCH, Wx.MATCH));

        LinearLayout hd = new LinearLayout(this);
        hd.setOrientation(LinearLayout.HORIZONTAL);
        hd.setGravity(Gravity.CENTER_VERTICAL);
        hd.setPadding(0, 0, 0, dp(12));
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.robot_logo);
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        hd.addView(logo, new LinearLayout.LayoutParams(dp(40), dp(40)));
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        TextView title = wx.text("NAVIGATEURS", 26, R.color.text, true);
        title.setLetterSpacing(0.14f);
        wx.gold(title);
        TextView sub = wx.text("MULTI-COMPTE · ARRIÈRE-PLAN · PR.SOCIAL & TURBOABONNÉS", 10, R.color.orange, true);
        sub.setLetterSpacing(0.10f);
        col.addView(title); col.addView(sub);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, Wx.WRAP, 1f);
        clp.leftMargin = dp(12);
        hd.addView(col, clp);
        root.addView(hd);

        LinearLayout top = wx.card();
        info = wx.text("", 12, R.color.muted, false);
        top.addView(info);
        head = new LinearLayout(this); head.setOrientation(LinearLayout.VERTICAL);
        top.addView(head);
        root.addView(top);
        list = new LinearLayout(this); list.setOrientation(LinearLayout.VERTICAL);
        root.addView(list);
        setContentView(frame);
        rebuild();
    }

    // ------------------------------------------------------------------ construction de l'écran
    private void rebuild() {
        head.removeAllViews(); list.removeAllViews();
        LinearLayout nr = new LinearLayout(this); nr.setOrientation(LinearLayout.HORIZONTAL); nr.setGravity(Gravity.CENTER_VERTICAL); nr.setPadding(0, dp(10), 0, dp(4));
        nr.addView(wx.text("NOMBRE DE NAVIGATEURS", 11, R.color.muted, true), new LinearLayout.LayoutParams(0, Wx.WRAP, 1f));
        nr.addView(wx.icon(R.drawable.ic_wx_minus, Wx.GOLD, "Moins", new View.OnClickListener() { @Override public void onClick(View v) { changeCount(-1); } }), new LinearLayout.LayoutParams(dp(44), dp(36)));
        TextView nl = wx.text(String.valueOf(store.count()), 20, R.color.cyan, true);
        nl.setGravity(Gravity.CENTER);
        nr.addView(nl, new LinearLayout.LayoutParams(dp(40), Wx.WRAP));
        nr.addView(wx.icon(R.drawable.ic_wx_plus, Wx.GOLD, "Plus", new View.OnClickListener() { @Override public void onClick(View v) { changeCount(1); } }), new LinearLayout.LayoutParams(dp(44), dp(36)));
        head.addView(nr);
        if (!WebHost.canOverlay(this)) {
            head.addView(wide(wx.primary("Autoriser « Afficher par-dessus les autres applis »", R.color.amber, new View.OnClickListener() {
                @Override public void onClick(View v) { askOverlay(); }
            })));
        }
        head.addView(adviceView());
        batBtn = wx.small(wx.ghost("", new View.OnClickListener() { @Override public void onClick(View v) { askBattery(); } }));
        head.addView(wide(batBtn));
        updateBattery();
        head.addView(wide(wx.small(wx.ghost(miui() ? "Xiaomi : démarrage automatique + verrouiller TurboPR (important)" : "Réglages de l'appli : démarrage automatique et batterie", new View.OnClickListener() { @Override public void onClick(View v) { openAutostart(); } }))));
        for (int i = 1; i <= WebBotStore.MAX; i++) cards[i] = null;
        for (int i = 1; i <= store.count(); i++) { Card k = new Card(); k.idx = i; cards[i] = k; build(k); list.addView(k.root); paint(k); }
        refreshInfo();
    }

    private long totalRamMb() {
        try { android.app.ActivityManager.MemoryInfo mi = new android.app.ActivityManager.MemoryInfo(); ((android.app.ActivityManager) getSystemService(ACTIVITY_SERVICE)).getMemoryInfo(mi); return mi.totalMem / 1048576L; } catch (Throwable t) { return 0; }
    }

    /** Conseil selon la RAM du téléphone (v1.10.54) : chaque navigateur coûte 250 à 400 Mo ; au-delà, Android tue des processus. */
    private View adviceView() {
        long tot = totalRamMb();
        boolean eco = false;
        for (int i = 1; i <= store.count(); i++) if (store.liteOn(i)) eco = true;
        int rec = tot > 0 ? Resilience.recommendedBrowsers(tot, eco) : WebBotStore.MAX;
        boolean over = store.count() > rec;
        String t = "Ce téléphone a " + (tot > 0 ? String.format(java.util.Locale.ROOT, "%.1f", tot / 1024.0) + " Go de RAM" : "une RAM inconnue") + " : " + rec + " navigateur" + (rec > 1 ? "s" : "") + " en même temps, c'est le maximum sûr. "
                + (over ? "Vous en avez " + store.count() + " : les navigateurs en trop se mettent en attente quand la mémoire manque (ils reprennent tout seuls). " : "")
                + "Astuce : pour les navigateurs 2 à 4, essayez l'affichage « Mini 1 px » (Réglages).";
        TextView v = wx.text(t, 11, over ? R.color.amber : R.color.muted, false);
        v.setPadding(0, dp(4), 0, dp(2));
        return v;
    }

    private boolean miui() {
        String m = (Build.MANUFACTURER + " " + Build.BRAND).toLowerCase(java.util.Locale.ROOT);
        return m.contains("xiaomi") || m.contains("redmi") || m.contains("poco");
    }

    /** Démarrage automatique : écran de sécurité Xiaomi s'il existe, sinon les réglages de l'application. */
    private void openAutostart() {
        String how = "Activez TurboPR dans la liste. Puis ouvrez les applis récentes et VERROUILLEZ TurboPR (maintenez sa carte → cadenas), sinon le téléphone la ferme quand vous utilisez Facebook, un appel ou Instagram.";
        if (miui()) {
            try { startActivity(new Intent().setComponent(new android.content.ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"))); toast(how); return; } catch (Throwable ignored) { }
        }
        try { startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))); toast(miui() ? how : "Batterie : « Sans restriction » ; autorisez le démarrage automatique ; verrouillez TurboPR dans les applis récentes."); }
        catch (Throwable t) { toast("Ouverture impossible"); }
    }

    private Button wide(Button b) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Wx.MATCH, Wx.WRAP);
        lp.topMargin = dp(6);
        b.setLayoutParams(lp);
        return b;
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
        LinearLayout c = wx.card(Wx.accent(k.idx));
        LinearLayout.LayoutParams lp0 = (LinearLayout.LayoutParams) c.getLayoutParams();
        lp0.topMargin = dp(2);
        // titre + pastille d'état
        LinearLayout tr = new LinearLayout(this); tr.setOrientation(LinearLayout.HORIZONTAL); tr.setGravity(Gravity.CENTER_VERTICAL);
        k.title = wx.text("", 16, R.color.text, true); k.title.setLetterSpacing(0.08f); k.title.setTextColor(Wx.accent(k.idx)); wx.glowText(k.title, dp(4), wx.alpha(Wx.accent(k.idx), 0x99));
        tr.addView(k.title, new LinearLayout.LayoutParams(0, Wx.WRAP, 1f));
        k.chip = wx.text("", 11, R.color.muted, true);
        k.chip.setPadding(dp(10), dp(4), dp(10), dp(4) + dp(2));
        tr.addView(k.chip);
        c.addView(tr);
        // site : PR.SOCIAL / TurboAbonnés (au choix, comme sur PC)
        LinearLayout rs = new LinearLayout(this); rs.setOrientation(LinearLayout.HORIZONTAL); rs.setPadding(0, dp(5), 0, dp(1));
        k.sitePr = wx.small(wx.ghost("PR.SOCIAL", new View.OnClickListener() { @Override public void onClick(View v) { pickSite(k, "pr"); } }));
        k.siteTa = wx.small(wx.ghost("TurboAbonnés", new View.OnClickListener() { @Override public void onClick(View v) { pickSite(k, "turbo"); } }));
        LinearLayout.LayoutParams a1 = new LinearLayout.LayoutParams(0, Wx.WRAP, 1f); a1.rightMargin = dp(5);
        LinearLayout.LayoutParams a2 = new LinearLayout.LayoutParams(0, Wx.WRAP, 1f); a2.leftMargin = dp(5);
        rs.addView(k.sitePr, a1); rs.addView(k.siteTa, a2);
        c.addView(rs);
        k.status = wx.text("", 12, R.color.text, false);
        k.status.setPadding(0, dp(4), 0, dp(3));
        c.addView(k.status);
        // compteurs : ligne 1 (cadence)
        c.addView(tiles(new LinearLayout[]{
                wx.tile(R.color.pink, "session", k.tSes), wx.tile(R.color.cyan, "aujourd'hui", k.tDay), wx.tile(R.color.violet, "dernière heure", k.tHour)}));
        // compteurs : ligne 2 (résultats lus sur le site)
        c.addView(tiles(new LinearLayout[]{
                wx.tile(R.color.amber, "annulées", k.tCan), wx.tile(R.color.green, "acceptées", k.tPaid), wx.tile(R.color.orange, "en vérif.", k.tVer), wx.tile(R.color.red, "rejetées", k.tRej)}));
        // solde du site
        LinearLayout bal = wx.tile(R.color.green, "solde du compte", k.tBal);
        k.tBal[0].setTextSize(20);
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(Wx.MATCH, Wx.WRAP); bl.topMargin = dp(6);
        c.addView(bal, bl);
        k.age = wx.text("", 10, R.color.muted, false);
        k.age.setPadding(0, dp(4), 0, dp(4));
        c.addView(k.age);
        k.counts = wx.text("", 11, R.color.muted, false);
        c.addView(k.counts);
        // boutons
        LinearLayout r1 = new LinearLayout(this); r1.setOrientation(LinearLayout.HORIZONTAL); r1.setPadding(0, dp(5), 0, 0);
        k.start = wx.small(wx.primary("Démarrer", R.color.green, new View.OnClickListener() { @Override public void onClick(View v) { if (k.alive()) stop(k); else start(k); } }));
        k.pause = wx.small(wx.outline("Pause", R.color.amber, new View.OnClickListener() { @Override public void onClick(View v) { togglePause(k); } }));
        r1.addView(k.start, gap(0, 5)); r1.addView(k.pause, gap(5, 0));
        c.addView(r1);
        LinearLayout r2 = new LinearLayout(this); r2.setOrientation(LinearLayout.HORIZONTAL); r2.setPadding(0, dp(4), 0, 0);
        k.login = wx.small(wx.outline("Connexion", R.color.cyan, new View.OnClickListener() { @Override public void onClick(View v) { openLogin(k); } }));
        k.settings = wx.small(wx.ghost("Réglages", new View.OnClickListener() { @Override public void onClick(View v) { settingsDialog(k); } }));
        k.logBtn = wx.small(wx.ghost("Journal", new View.OnClickListener() { @Override public void onClick(View v) { k.logOpen = !k.logOpen; paint(k); } }));
        r2.addView(k.login, gap(0, 4)); r2.addView(k.settings, gap(4, 4)); r2.addView(k.logBtn, gap(4, 0));
        c.addView(r2);
        k.log = wx.text("", 10, R.color.muted, false); k.log.setTypeface(Typeface.MONOSPACE); k.log.setVisibility(View.GONE);
        k.log.setPadding(0, dp(8), 0, 0);
        c.addView(k.log);
        k.copy = wx.small(wx.ghost("Copier le journal", new View.OnClickListener() { @Override public void onClick(View v) { copyLog(k); } }));
        k.copy.setVisibility(View.GONE);
        c.addView(wide(k.copy));
        k.root = c;
    }

    private LinearLayout tiles(LinearLayout[] ts) {
        LinearLayout r = new LinearLayout(this); r.setOrientation(LinearLayout.HORIZONTAL); r.setPadding(0, dp(4), 0, 0);
        for (int i = 0; i < ts.length; i++) r.addView(ts[i], gap(i == 0 ? 0 : 4, i == ts.length - 1 ? 0 : 4));
        return r;
    }

    private LinearLayout.LayoutParams gap(int l, int r) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, Wx.WRAP, 1f);
        p.leftMargin = dp(l); p.rightMargin = dp(r);
        return p;
    }

    private LinearLayout.LayoutParams w1() { return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f); }

    private static String n(JSONObject o, String k, String d) { return o != null && o.has(k) ? String.valueOf(o.optInt(k)) : d; }

    private static String ago(long at) {
        if (at <= 0) return "";
        long s = Math.max(0, (System.currentTimeMillis() - at) / 1000);
        return s < 90 ? "à l'instant" : s < 5400 ? "il y a " + (s / 60) + " min" : "il y a " + (s / 3600) + " h";
    }

    private void paint(Card k) {
        if (k == null || k.title == null) return;
        JSONObject s = store.settings(k.idx);
        boolean turbo = "turbo".equals(s.optString("site"));
        boolean alive = k.alive();
        k.title.setText("NAVIGATEUR " + k.idx + " · " + Wx.accentName(k.idx));
        k.chip.setText(alive ? (k.last.optBoolean("mem") ? "EN ATTENTE" : "EN MARCHE") : "ARRÊTÉ");
        int ac = alive ? (k.last.optBoolean("mem") ? R.color.amber : R.color.green) : R.color.orange;
        k.chip.setTextColor(wx.c(ac));
        k.chip.setBackground(wx.clay(0xFF2E2E2E, 0xFF111111, 8, wx.alpha(wx.c(ac), 0xCC), 1));
        wx.styleChip(k.sitePr, !turbo, R.color.orange);
        wx.styleChip(k.siteTa, turbo, R.color.cyan);
        k.sitePr.setEnabled(!alive); k.siteTa.setEnabled(!alive);
        k.sitePr.setAlpha(alive && turbo ? 0.5f : 1f); k.siteTa.setAlpha(alive && !turbo ? 0.5f : 1f);
        String st;
        boolean mem = alive && k.last.optBoolean("mem");
        if (mem) st = "EN ATTENTE : le téléphone manque de mémoire. Ce navigateur n'est pas arrêté, il reprend tout seul dès que la mémoire revient (ou touchez « Reprendre »).";
        else if (alive) { st = k.last.optString("status", ""); if (k.last.optBoolean("paused")) st = "En pause : " + st; if (k.last.optBoolean("manual")) st = "(connexion manuelle) " + st; }
        else st = k.endText.isEmpty() ? "Arrêté" : k.endText;
        k.status.setText(st);
        JSONObject o = k.last, inf = o == null ? null : o.optJSONObject("info"), cnt = inf == null ? null : inf.optJSONObject("counts"), bal = inf == null ? null : inf.optJSONObject("balance");
        int mh = o == null ? 0 : o.optInt("maxHour"), md = o == null ? 0 : o.optInt("maxDay");
        k.tSes[0].setText(n(o, "session", "0"));
        k.tDay[0].setText(n(o, "today", "0") + (md > 0 ? "/" + md : ""));
        k.tHour[0].setText(n(o, "hour", "0") + (mh > 0 ? "/" + mh : ""));
        k.tCan[0].setText(n(o, "cancelled", "0"));
        k.tPaid[0].setText(n(cnt, "paid", "—"));
        k.tVer[0].setText(n(cnt, "ver", "—"));
        k.tRej[0].setText(n(cnt, "rej", "—"));
        k.tBal[0].setText(bal != null ? bal.optString("text", "—") : "—");
        long cAt = inf == null ? 0 : inf.optLong("countsAt"), bAt = inf == null ? 0 : inf.optLong("balanceAt");
        String a = "";
        if (cnt != null) a += "statuts " + ago(cAt); else a += "statuts : s'affichent après un passage sur « Mes tâches »";
        a += "  ·  " + (bal != null ? "solde " + ago(bAt) : "solde : lu dès que la page l'affiche");
        k.age.setText(a);
        k.counts.setText(alive ? ((o.optInt("errors") > 0 ? "erreurs " + o.optInt("errors") + " · " : "") + (k.mb > 0 ? "RAM " + k.mb + " Mo · " : "") + (k.free >= 0 ? (k.low ? "MÉMOIRE BASSE : " : "libre ") + k.free + " Mo · " : "") + (o.optString("mode").isEmpty() ? "" : "appui " + o.optString("mode"))) : "");
        k.start.setText(alive ? "Arrêter" : "Démarrer");
        k.start.setTextColor(alive ? 0xFFFFFFFF : 0xFF04260F);
        { int a0 = wx.c(alive ? R.color.red : R.color.green); k.start.setBackground(wx.ripple(wx.clay(Wx.shade(a0, 0.05f), Wx.shade(a0, alive ? -0.55f : -0.42f), 8, alive ? Wx.GOLD : Wx.shade(a0, 0.65f), alive ? 2 : 1), 8)); }
        k.pause.setEnabled(alive);
        k.pause.setAlpha(alive ? 1f : 0.45f);
        k.pause.setText(alive && k.last.optBoolean("paused") ? "Reprendre" : "Pause");
        k.log.setVisibility(k.logOpen ? View.VISIBLE : View.GONE);
        k.copy.setVisibility(k.logOpen ? View.VISIBLE : View.GONE);
        if (k.logOpen) k.log.setText(logText(k));
    }

    private String logText(Card k) {
        if (k.last == null) return "(aucun message)" + diagText(k);
        JSONArray a = k.last.optJSONArray("log");
        if (a == null || a.length() == 0) return "(aucun message)" + diagText(k);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < a.length(); i++) sb.append(a.optString(i)).append('\n');
        return sb.toString() + diagText(k);
    }

    /** Diagnostic ajouté au journal (v1.10.53) : processus, mémoire, silence du robot et événements système (arrêts d'Android, relances). */
    private String diagText(Card k) {
        StringBuilder sb = new StringBuilder("\n— Diagnostic —\n");
        sb.append("version ").append(versionName()).append(" · Android ").append(Build.VERSION.RELEASE).append(" · ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append('\n');
        sb.append("processus actif depuis ").append(k.up / 60).append(" min · mémoire libre ").append(k.free).append(" Mo").append(k.low ? " (BASSE)" : "").append(" · RAM du navigateur ").append(k.mb).append(" Mo\n");
        sb.append("silence du robot : ").append(k.quiet).append(" s · réveils/refontes du chien de garde : ").append(k.wd).append(" · plantages du moteur : ").append(k.rs).append(" · batterie sans restriction : ").append(batteryIgnored() ? "oui" : "NON").append('\n');
        for (String n : k.notes) sb.append(n).append('\n');
        return sb.toString();
    }

    private String versionName() { try { return getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (Throwable t) { return "?"; } }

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
            if (mi.totalMem < 3_500_000_000L && store.count() >= 3) sb.append("\nAttention : avec ").append(store.count()).append(" navigateurs, ce téléphone peut manquer de mémoire : essayez 2 d'abord.");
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
        if (!batteryIgnored()) toast("Conseil : autorisez TurboPR « sans restriction » (bouton Batterie en haut), sinon Android peut arrêter le robot quand l'écran est éteint.");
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
        LinearLayout f = new LinearLayout(this); f.setOrientation(LinearLayout.VERTICAL); f.setPadding(dp(18), dp(8), dp(18), dp(4)); f.setBackgroundColor(wx.cCard());
        final Spinner speed = spinner(new String[]{"1 · Prudent", "2 · Normal", "3 · Rapide", "4 · Turbo", "5 · Ultra Pro (maximum)"}, s.optInt("speed", 5) - 1);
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
        final CheckBox guard = check("Mise en attente automatique si le téléphone manque de mémoire (navigateurs 2 à 4 ; recommandé)", store.memGuard());
        f.addView(guard);
        String lm = store.lite(k.idx);
        f.addView(tv("Mode économie (moins de mémoire : Instagram sans images, vidé entre deux tâches)", 12, R.color.muted));
        final Spinner lite = spinner(new String[]{"Automatique (actif dès 3 navigateurs)", "Toujours actif", "Désactivé"}, "on".equals(lm) ? 1 : "off".equals(lm) ? 2 : 0);
        f.addView(lite);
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
                            o.put("minGap", Math.max(0, val(g1))); o.put("maxGap", Math.max(Math.max(0, val(g1)), val(g2)));
                            o.put("pauseEvery", val(pe)); o.put("pauseMin", Math.max(1, val(p1))); o.put("pauseMax", Math.max(Math.max(1, val(p1)), val(p2)));
                            o.put("testMode", test.isChecked());
                            store.save(k.idx, o);
                            store.setDisplay(k.idx, disp.getSelectedItemPosition() == 1 ? "pixel" : disp.getSelectedItemPosition() == 2 ? "preview" : "ghost"); store.setKeepOn(k.idx, keep.isChecked()); store.setMemGuard(guard.isChecked()); store.setLite(k.idx, lite.getSelectedItemPosition() == 1 ? "on" : lite.getSelectedItemPosition() == 2 ? "off" : "auto");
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
        EditText e = new EditText(this); e.setTextColor(wx.c(R.color.text)); e.setInputType(InputType.TYPE_CLASS_NUMBER); e.setText(String.valueOf(v)); e.setSingleLine(true);
        parent.addView(e);
        return e;
    }

    private CheckBox check(String t, boolean on) { CheckBox c = new CheckBox(this); c.setText(t); c.setTextColor(wx.c(R.color.text)); c.setChecked(on); return c; }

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
        updateBattery();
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
    private TextView tv(String t, int sp, int colorRes) { return wx.text(t, sp, colorRes, false); }

    private int col(int res) { return getResources().getColor(res, getTheme()); }
    private Button batBtn;

    /** Vrai si Android laisse TurboPR tourner sans restriction de batterie (sinon il peut arrêter le robot écran éteint). */
    private boolean batteryIgnored() {
        try { return Build.VERSION.SDK_INT < 23 || ((PowerManager) getSystemService(POWER_SERVICE)).isIgnoringBatteryOptimizations(getPackageName()); }
        catch (Throwable t) { return true; }
    }

    private void updateBattery() {
        if (batBtn == null) return;
        boolean ok = batteryIgnored();
        batBtn.setText(ok ? "Batterie : TurboPR est autorisé en arrière-plan (OK)" : "Batterie : AUTORISER TurboPR en arrière-plan (important)");
        batBtn.setTextColor(ok ? Wx.GREEN : Wx.GOLD);
    }

    private void askBattery() {
        if (batteryIgnored()) { toast("Déjà autorisé. Si le robot s'arrête encore : verrouillez TurboPR dans les applis récentes et autorisez le démarrage automatique (réglages du téléphone)."); return; }
        try { startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + getPackageName()))); }
        catch (Throwable t) {
            try { startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)); } catch (Throwable t2) { toast("Ouverture impossible"); }
        }
    }

    private void toast(String m) { Toast.makeText(this, m, Toast.LENGTH_LONG).show(); }



}
