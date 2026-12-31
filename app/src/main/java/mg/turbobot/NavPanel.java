package mg.turbobot;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

/**
 * v1.10.55 — Accueil : les navigateurs intégrés 1 à 4 côte à côte (une carte par navigateur, à sa couleur) avec les ÉTAPES EN DIRECT
 * (TÂCHE → COMMENCÉ → LIEN → VÉRIFICATION → SUIVANTE), l'état, les compteurs et Connexion / Démarrer / Pause. Le gros bouton de l'Accueil les lance / les arrête tous.
 * Même moteur et mêmes réglages que l'écran « Navigateurs intégrés » (WebBotStore).
 */
final class NavPanel {
    private static final String[] PHASES = {"TÂCHE", "COMMENCÉ", "LIEN", "VÉRIF.", "SUIVANTE"};

    private static final class Row {
        int idx;
        LinearLayout box;
        TextView title, chip, status, counters;
        final TextView[] steps = new TextView[5];
        Button conn, start, pause;
        JSONObject last;
        long lastAt;
        boolean ended;
        boolean alive() { return last != null && !ended && System.currentTimeMillis() - lastAt < 9000L; }
    }

    private final Activity act;
    private final Wx wx;
    private final WebBotStore store;
    private final LicenseManager lic;
    private final LinearLayout root;
    private final Row[] rows = new Row[WebBotStore.MAX + 1];
    private boolean rxOn;

    NavPanel(Activity a, LicenseManager lic) {
        act = a; this.lic = lic; wx = new Wx(a); store = new WebBotStore(a);
        root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        for (int i = 1; i <= WebBotStore.MAX; i++) { rows[i] = build(i); root.addView(rows[i].box); }
        Button manage = wx.ghost("Réglages des navigateurs, nombre et mode arrière-plan", new View.OnClickListener() {
            @Override public void onClick(View v) { try { act.startActivity(new Intent(act, WebBotsActivity.class)); } catch (Throwable t) { toast("Ouverture impossible"); } }
        });
        wx.small(manage);
        LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(Wx.MATCH, Wx.WRAP);
        mp.bottomMargin = wx.dp(8);
        root.addView(manage, mp);
        Button guide = wx.small(wx.ghost("Mode arrière-plan : guide (batterie, démarrage auto, verrouillage)", new View.OnClickListener() {
            @Override public void onClick(View v) { BackgroundGuide.showGuide(act); }
        }));
        root.addView(guide, new LinearLayout.LayoutParams(Wx.MATCH, Wx.WRAP));
    }

    View view() { return root; }

    // ------------------------------------------------------------------ construction
    private Row build(final int idx) {
        final Row k = new Row();
        k.idx = idx;
        int ac = Wx.accent(idx);
        k.box = wx.card(ac);
        LinearLayout head = new LinearLayout(act);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        k.title = wx.text("", 15, R.color.text, true);
        k.title.setTextColor(ac);
        k.chip = wx.text("ARRÊTÉ", 10, R.color.muted, true);
        k.chip.setPadding(wx.dp(8), wx.dp(3), wx.dp(8), wx.dp(3));
        head.addView(k.title, new LinearLayout.LayoutParams(0, Wx.WRAP, 1f));
        head.addView(k.chip, new LinearLayout.LayoutParams(Wx.WRAP, Wx.WRAP));
        k.box.addView(head);

        k.status = wx.text("", 12, R.color.muted, false);
        k.status.setPadding(0, wx.dp(5), 0, 0);
        k.status.setMaxLines(3);
        k.box.addView(k.status);

        LinearLayout steps = new LinearLayout(act);
        steps.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < 5; i++) {
            TextView t = wx.text(PHASES[i], 9, R.color.muted, true);
            t.setGravity(Gravity.CENTER);
            t.setSingleLine(true);
            t.setPadding(0, wx.dp(6), 0, wx.dp(6));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Wx.WRAP, 1f);
            lp.leftMargin = i == 0 ? 0 : wx.dp(4);
            steps.addView(t, lp);
            k.steps[i] = t;
        }
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(Wx.MATCH, Wx.WRAP);
        sl.topMargin = wx.dp(8);
        k.box.addView(steps, sl);

        k.counters = wx.text("", 11, R.color.muted, false);
        k.counters.setPadding(0, wx.dp(7), 0, 0);
        k.box.addView(k.counters);

        LinearLayout btns = new LinearLayout(act);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        k.conn = wx.small(wx.ghost("Connexion", new View.OnClickListener() { @Override public void onClick(View v) { openLogin(k); } }));
        k.start = wx.small(wx.ghost("Démarrer", new View.OnClickListener() { @Override public void onClick(View v) { if (k.alive()) stop(k); else start(k, true); } }));
        k.pause = wx.small(wx.ghost("Pause", new View.OnClickListener() { @Override public void onClick(View v) { togglePause(k); } }));
        LinearLayout.LayoutParams b1 = new LinearLayout.LayoutParams(0, Wx.WRAP, 1f);
        LinearLayout.LayoutParams b2 = new LinearLayout.LayoutParams(0, Wx.WRAP, 1f);
        LinearLayout.LayoutParams b3 = new LinearLayout.LayoutParams(0, Wx.WRAP, 1f);
        b2.leftMargin = wx.dp(6); b3.leftMargin = wx.dp(6);
        btns.addView(k.conn, b1); btns.addView(k.start, b2); btns.addView(k.pause, b3);
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(Wx.MATCH, Wx.WRAP);
        bl.topMargin = wx.dp(8);
        k.box.addView(btns, bl);
        return k;
    }

    // ------------------------------------------------------------------ cycle de vie
    private final BroadcastReceiver rx = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            try {
                int idx = i.getIntExtra("idx", 0);
                if (idx < 1 || idx > WebBotStore.MAX || rows[idx] == null) return;
                Row k = rows[idx];
                JSONObject o = new JSONObject(i.getStringExtra("json"));
                String t = o.optString("t");
                long now = System.currentTimeMillis();
                if ("state".equals(t)) { k.last = o; k.lastAt = now; k.ended = false; }
                else if ("hb".equals(t)) { if (k.last == null) k.last = new JSONObject().put("status", "Démarrage…"); k.lastAt = now; k.ended = false; }
                else if ("ended".equals(t)) { k.ended = true; if (k.last != null) k.last.put("status", o.optString("status", "Terminé")); }
            } catch (Throwable ignored) { }
        }
    };

    void onResume() {
        if (!rxOn) {
            IntentFilter f = new IntentFilter(WebBotService.STATE_ACTION);
            try {
                if (Build.VERSION.SDK_INT >= 33) act.registerReceiver(rx, f, Context.RECEIVER_NOT_EXPORTED); else act.registerReceiver(rx, f);
                rxOn = true;
            } catch (Throwable ignored) { }
        }
        try { act.sendBroadcast(new Intent(WebBotService.PING_ACTION).setPackage(act.getPackageName())); } catch (Throwable ignored) { }      // ceux qui tournent déjà répondent
    }

    void onPause() {
        if (rxOn) { try { act.unregisterReceiver(rx); } catch (Throwable ignored) { } rxOn = false; }
    }

    // ------------------------------------------------------------------ état
    boolean anyAlive() { for (int i = 1; i <= WebBotStore.MAX; i++) if (rows[i].alive()) return true; return false; }

    int aliveCount() { int n = 0; for (int i = 1; i <= WebBotStore.MAX; i++) if (rows[i].alive()) n++; return n; }

    /** Somme des « aujourd'hui » de tous les navigateurs en marche. */
    int sessionTotal() { int n = 0; for (int i = 1; i <= WebBotStore.MAX; i++) if (rows[i].alive()) n += rows[i].last.optInt("session"); return n; }

    int todayTotal() { int n = 0; for (int i = 1; i <= WebBotStore.MAX; i++) if (rows[i].last != null) n += rows[i].last.optInt("today"); return n; }

    void refresh() {
        int n = store.count();
        for (int i = 1; i <= WebBotStore.MAX; i++) {
            Row k = rows[i];
            k.box.setVisibility(i <= n || k.alive() ? View.VISIBLE : View.GONE);
            paint(k);
        }
    }

    private static String siteName(String site) { return "turbo".equals(site) ? "TURBOABONNÉS" : "PR.SOCIAL"; }

    private void paint(Row k) {
        boolean alive = k.alive();
        JSONObject l = k.last == null ? new JSONObject() : k.last;
        boolean mem = alive && l.optBoolean("mem");
        boolean paused = alive && l.optBoolean("paused");
        String site = store.settings(k.idx).optString("site", "pr");
        k.title.setText("NAV " + k.idx + " · " + Wx.accentName(k.idx) + " · " + (alive && !l.optString("site", site).equals(site) ? siteName(l.optString("site", site)) + " → " + siteName(site) + " (au redémarrage)" : siteName(site)));
        String chip = !alive ? "ARRÊTÉ" : mem ? "EN ATTENTE" : paused ? "EN PAUSE" : "EN MARCHE";
        int cc = !alive ? Wx.ORANGE : mem ? Wx.GOLD : paused ? Wx.BEIGE : Wx.GREEN;
        k.chip.setText(chip);
        k.chip.setTextColor(cc);
        k.chip.setBackground(wx.clay(0xFF2E2E2E, 0xFF111111, 8, cc, 1));
        String st;
        if (!alive) st = k.ended && k.last != null ? l.optString("status", "Arrêté") : "Arrêté. Touchez « Démarrer » (ou le gros bouton pour tous).";
        else if (mem) st = "En attente : mémoire du téléphone insuffisante. Reprend tout seul.";
        else st = l.optString("status", "");
        k.status.setText(st);
        int ph = alive ? Math.max(-1, Math.min(4, l.optInt("phase", -1))) : -1;
        int ac = Wx.accent(k.idx);
        for (int i = 0; i < 5; i++) {
            TextView t = k.steps[i];
            int bg, fg;
            if (i == ph) { bg = ac; fg = 0xFF2A1A00; }
            else if (ph >= 0 && i < ph) { bg = Wx.shade(Wx.GREEN, -0.55f); fg = Wx.GREEN; }
            else { bg = 0xFF2A2A2A; fg = Wx.BEIGE; }
            GradientDrawable g = new GradientDrawable();
            g.setColor(bg);
            g.setCornerRadius(wx.dp(7));
            g.setStroke(wx.dp(1), i == ph ? Wx.GOLD : 0x33FFFFFF);
            t.setBackground(g);
            t.setTextColor(fg);
        }
        if (alive) {
            int max = l.optInt("maxDay");
            k.counters.setText("session " + l.optInt("session") + "  ·  aujourd'hui " + l.optInt("today") + (max > 0 ? "/" + max : "") + "  ·  dernière heure " + l.optInt("hour")
                    + "\nannulées " + l.optInt("cancelled") + "  ·  ignorées " + l.optInt("skipped") + "  ·  erreurs " + l.optInt("errors"));
        } else {
            k.counters.setText(l.has("today") ? "aujourd'hui " + l.optInt("today") : "");
        }
        k.start.setText(alive ? "Arrêter" : "Démarrer");
        k.start.setTextColor(alive ? Wx.RED : Wx.GREEN);
        k.pause.setEnabled(alive);
        k.pause.setAlpha(alive ? 1f : 0.45f);
        k.pause.setText(paused || mem ? "Reprendre" : "Pause");
    }

    // ------------------------------------------------------------------ actions
    private Class<?> serviceClass(int i) { return i == 1 ? WebBot1.class : i == 2 ? WebBot2.class : i == 3 ? WebBot3.class : WebBot4.class; }
    private Class<?> browserClass(int i) { return i == 1 ? WebBrowser1.class : i == 2 ? WebBrowser2.class : i == 3 ? WebBrowser3.class : WebBrowser4.class; }

    private void toast(String m) { try { Toast.makeText(act, m, Toast.LENGTH_LONG).show(); } catch (Throwable ignored) { } }

    /** Conditions communes (licence, autorisation d'affichage, notifications). Retourne false (avec message) si on ne peut pas démarrer. */
    private boolean ready() {
        if (!lic.isActive()) {
            toast("Licence requise : entrez un jeton (ou demandez-en un sur WhatsApp ou Telegram)");
            return false;
        }
        if (!WebHost.canOverlay(act)) {
            toast("Autorisez « Afficher par-dessus les autres applis » pour TurboPR, puis touchez à nouveau le bouton.");
            try { act.startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + act.getPackageName()))); } catch (Throwable t) { toast("Ouvrez Réglages › Applis › TurboPR › Afficher par-dessus les autres applis"); }
            return false;
        }
        if (Build.VERSION.SDK_INT >= 33 && act.checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) act.requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 78);
        return true;
    }

    private boolean start(Row k, boolean guide) {
        if (k.alive()) return true;
        if (Build.VERSION.SDK_INT < 28 && k.idx > 1) { toast("Plusieurs navigateurs : Android 9 ou plus requis"); return false; }
        if (guide && !ready()) return false;
        JSONObject s = store.settings(k.idx);
        if (!s.optBoolean("kindFollow") && !s.optBoolean("kindLike")) { toast("Navigateur " + k.idx + " : cochez « Abonnement » ou « J'aime » dans ses réglages"); return false; }
        Intent i = new Intent(act, serviceClass(k.idx)).setAction(WebBotService.ACTION_START)
                .putExtra("settings", s.toString()).putExtra("click", store.clickMode(k.idx)).putExtra("display", store.display(k.idx))
                .putExtra("keepOn", store.keepOn(k.idx)).putExtra("licUntil", lic.expiresAt());
        try {
            if (Build.VERSION.SDK_INT >= 26) act.startForegroundService(i); else act.startService(i);
        } catch (Throwable t) { toast("Démarrage impossible : " + t.getMessage()); return false; }
        k.ended = false;
        try { k.last = new JSONObject().put("status", "Démarrage…").put("running", false); } catch (Throwable ignored) { }
        k.lastAt = System.currentTimeMillis();
        if (guide) BackgroundGuide.maybeAsk(act);
        return true;
    }

    private void stop(Row k) {
        try { act.startService(new Intent(act, serviceClass(k.idx)).setAction(WebBotService.ACTION_STOP)); } catch (Throwable ignored) { }
        try { if (k.last != null) k.last.put("status", "Arrêt en cours…"); } catch (Throwable ignored) { }
    }

    private void togglePause(Row k) {
        if (!k.alive()) return;
        boolean p = k.last.optBoolean("paused") || k.last.optBoolean("mem");
        try { act.startService(new Intent(act, serviceClass(k.idx)).setAction(p ? WebBotService.ACTION_RESUME : WebBotService.ACTION_PAUSE)); } catch (Throwable ignored) { }
    }

    private void openLogin(Row k) {
        try { act.startActivity(new Intent(act, browserClass(k.idx)).putExtra("site", store.settings(k.idx).optString("site", "pr"))); }
        catch (Throwable t) { toast("Ouverture impossible : " + t.getMessage()); }
    }

    /** Gros bouton : arrête tous les navigateurs en marche, ou démarre ceux configurés (1 à N). */
    void toggleAll() {
        if (anyAlive()) {
            for (int i = 1; i <= WebBotStore.MAX; i++) if (rows[i].alive()) stop(rows[i]);
            return;
        }
        if (!ready()) return;
        int n = store.count(), ok = 0;
        for (int i = 1; i <= n; i++) if (start(rows[i], false)) ok++;
        if (ok > 0) BackgroundGuide.maybeAsk(act);
    }
}
