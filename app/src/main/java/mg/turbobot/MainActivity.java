package mg.turbobot;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class MainActivity extends Activity {

    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    private Prefs prefs;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private TextView tvAccess, tvBrowser, tvStatus, tvCounters, tvLog;
    private TextView tvDone, tvToday, tvTime, capDone, capToday, capTime;
    private LinearLayout logCard;
    private Button btnToggle;
    private ImageView logo;
    private ObjectAnimator floatAnim;
    private int toggleState = -1;
    private int pillColor = 0;
    private final Map<String, EditText> fields = new LinkedHashMap<>();

    private final Runnable refresher = new Runnable() {
        @Override public void run() {
            refresh();
            ui.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = new Prefs(this);
        setContentView(buildUi());
        refresh();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refresh();
        ui.removeCallbacks(refresher);
        ui.postDelayed(refresher, 1000);
        startFloat();
    }

    @Override
    protected void onPause() {
        super.onPause();
        ui.removeCallbacks(refresher);
        stopFloat();
    }

    private void startFloat() {
        if (logo == null) return;
        if (floatAnim == null) {
            floatAnim = ObjectAnimator.ofFloat(logo, View.TRANSLATION_Y, 0f, -dp(4));
            floatAnim.setDuration(1400);
            floatAnim.setRepeatCount(ValueAnimator.INFINITE);
            floatAnim.setRepeatMode(ValueAnimator.REVERSE);
            floatAnim.setInterpolator(new AccelerateDecelerateInterpolator());
        }
        if (!floatAnim.isStarted()) floatAnim.start();
    }

    private void stopFloat() {
        if (floatAnim != null) floatAnim.cancel();
        if (logo != null) logo.setTranslationY(0f);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private int c(int colorRes) {
        return getColor(colorRes);
    }

    private View buildUi() {
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(c(R.color.bg));
        sv.setFillViewport(false);
        sv.setVerticalScrollBarEnabled(false);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(20), dp(16), dp(32));
        root.setClipChildren(false);
        sv.addView(root, new ViewGroup.LayoutParams(MATCH, WRAP));

        root.addView(buildHeader());

        LinearLayout stateCard = card();
        tvAccess = text("", 14, R.color.text, true);
        tvBrowser = text("", 13, R.color.muted, false);
        tvBrowser.setPadding(0, dp(6), 0, 0);
        stateCard.addView(tvAccess);
        stateCard.addView(tvBrowser);

        tvStatus = text("", 14, R.color.amber, true);
        tvStatus.setGravity(Gravity.CENTER);
        tvStatus.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams stp = new LinearLayout.LayoutParams(MATCH, WRAP);
        stp.topMargin = dp(12);
        stateCard.addView(tvStatus, stp);

        LinearLayout tiles = new LinearLayout(this);
        tiles.setOrientation(LinearLayout.HORIZONTAL);
        TextView[] refs = new TextView[2];
        LinearLayout t1 = statTile(R.color.pink, "session", refs);
        tvDone = refs[0];
        capDone = refs[1];
        LinearLayout t2 = statTile(R.color.cyan, "aujourd'hui", refs);
        tvToday = refs[0];
        capToday = refs[1];
        LinearLayout t3 = statTile(R.color.violet, "durée", refs);
        tvTime = refs[0];
        capTime = refs[1];
        LinearLayout.LayoutParams tl1 = new LinearLayout.LayoutParams(0, WRAP, 1f);
        tl1.rightMargin = dp(8);
        LinearLayout.LayoutParams tl2 = new LinearLayout.LayoutParams(0, WRAP, 1f);
        tl2.rightMargin = dp(8);
        LinearLayout.LayoutParams tl3 = new LinearLayout.LayoutParams(0, WRAP, 1f);
        tiles.addView(t1, tl1);
        tiles.addView(t2, tl2);
        tiles.addView(t3, tl3);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(MATCH, WRAP);
        tlp.topMargin = dp(12);
        stateCard.addView(tiles, tlp);

        tvCounters = text("", 12, R.color.muted, false);
        tvCounters.setGravity(Gravity.CENTER);
        tvCounters.setPadding(0, dp(10), 0, 0);
        stateCard.addView(tvCounters);
        root.addView(stateCard);

        btnToggle = primaryButton("ACTIVER LA TÂCHE", R.color.green, R.color.cyan, new View.OnClickListener() {
            @Override public void onClick(View v) { onToggle(); }
        });
        btnToggle.setTextSize(17);
        btnToggle.setMinimumHeight(dp(62));
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(MATCH, WRAP);
        bp.topMargin = dp(2);
        bp.bottomMargin = dp(16);
        btnToggle.setLayoutParams(bp);
        root.addView(btnToggle);

        LinearLayout help = card();
        help.addView(sectionTitle("Mode d'emploi", R.color.amber));
        TextView how = text("1. Activez l'accessibilité (outil ci-dessous).\n"
                + "2. Ouvrez TurboAbonnes sur la page « Tâches ».\n"
                + "3. Touchez « ACTIVER LA TÂCHE » puis revenez sur la page des tâches.\n"
                + "Le robot fait : tâche → Commencer → profil Instagram → Suivre → retour → "
                + "Vérifier mon abonnement → Tâche suivante.\n"
                + "Le bouton rond ■ arrête tout.", 12, R.color.muted, false);
        help.addView(how);
        root.addView(help);

        LinearLayout actions = card();
        actions.addView(sectionTitle("Outils", R.color.cyan));
        actions.addView(outlineButton("Activer l'accessibilité", R.color.blue, new View.OnClickListener() {
            @Override public void onClick(View v) { showAccessibilityDialog(); }
        }));
        actions.addView(outlineButton("Choisir le navigateur", R.color.cyan, new View.OnClickListener() {
            @Override public void onClick(View v) { pickBrowser(null); }
        }));
        actions.addView(outlineButton("Autoriser l'arrière-plan (batterie)", R.color.blue, new View.OnClickListener() {
            @Override public void onClick(View v) { openBatterySettings(); }
        }));
        actions.addView(outlineButton("Dump de l'écran (dans 6 s)", R.color.blue, new View.OnClickListener() {
            @Override public void onClick(View v) { onDump(); }
        }));
        actions.addView(outlineButton("Partager le dernier dump", R.color.blue, new View.OnClickListener() {
            @Override public void onClick(View v) { shareDump(); }
        }));
        actions.addView(outlineButton("Afficher / masquer le journal", R.color.violet, new View.OnClickListener() {
            @Override public void onClick(View v) {
                logCard.setVisibility(logCard.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE);
                refresh();
            }
        }));
        root.addView(actions);

        LinearLayout settings = card();
        settings.addView(sectionTitle("Réglages (protègent votre compte Instagram)", R.color.violet));
        addField(settings, "max_day", "Limite de tâches par jour (0 = illimité)", String.valueOf(prefs.maxPerDay()), false);
        addField(settings, "min_gap", "Attente minimale entre deux tâches (s)", String.valueOf(prefs.minGapS()), false);
        addField(settings, "max_gap", "Attente maximale entre deux tâches (s)", String.valueOf(prefs.maxGapS()), false);
        addField(settings, "pause_every", "Pause longue toutes les N tâches (0 = jamais)", String.valueOf(prefs.pauseEvery()), false);
        addField(settings, "pause_min", "Durée de pause minimale (s)", String.valueOf(prefs.pauseMinS()), false);
        addField(settings, "pause_max", "Durée de pause maximale (s)", String.valueOf(prefs.pauseMaxS()), false);
        settings.addView(primaryButton("Enregistrer les réglages", R.color.cyan, R.color.blue, new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (saveSettings()) toast("Réglages enregistrés");
            }
        }));
        settings.addView(ghostButton("Valeurs par défaut", new View.OnClickListener() {
            @Override public void onClick(View v) { resetSettings(); }
        }));
        root.addView(settings);

        logCard = card();
        logCard.addView(sectionTitle("Journal (récent en bas)", R.color.pink));
        tvLog = text("", 11, R.color.muted, false);
        tvLog.setTypeface(Typeface.MONOSPACE);
        tvLog.setTextIsSelectable(true);
        logCard.addView(tvLog);
        logCard.setVisibility(View.GONE);
        root.addView(logCard);

        TextView foot = text("TurboBot " + versionName() + " · Aucune donnée n'est envoyée : tout reste sur ce téléphone.",
                11, R.color.muted, false);
        foot.setGravity(Gravity.CENTER);
        foot.setPadding(0, dp(10), 0, 0);
        root.addView(foot);
        return sv;
    }

    private View buildHeader() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setClipChildren(false);
        row.setPadding(0, 0, 0, dp(16));

        logo = new ImageView(this);
        logo.setImageResource(R.drawable.robot_logo);
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        logo.setContentDescription("Robot TurboBot");
        row.addView(logo, new LinearLayout.LayoutParams(dp(78), dp(78)));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        TextView title = text("TurboBot", 30, R.color.text, true);
        title.setShadowLayer(dp(10), 0, 0, c(R.color.cyan));
        TextView sub = text("Tâches d'abonnement automatiques pour TurboAbonnes", 13, R.color.muted, false);
        sub.setPadding(0, dp(2), 0, 0);
        col.addView(title);
        col.addView(sub);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, WRAP, 1f);
        clp.leftMargin = dp(12);
        row.addView(col, clp);
        return row;
    }

    private String versionName() {
        try {
            String v = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            return v == null ? "" : "v" + v;
        } catch (Throwable t) {
            return "";
        }
    }

    // ---------- Briques graphiques ----------

    private TextView text(String s, int sp, int colorRes, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(c(colorRes));
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private GradientDrawable rounded(int fill, int radiusDp, int strokeColor, int strokeDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(radiusDp));
        if (strokeDp > 0) g.setStroke(dp(strokeDp), strokeColor);
        return g;
    }

    private GradientDrawable gradient(int from, int to, int radiusDp) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{from, to});
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    private Drawable ripple(Drawable content, int radiusDp) {
        GradientDrawable mask = new GradientDrawable();
        mask.setColor(0xFFFFFFFF);
        mask.setCornerRadius(dp(radiusDp));
        return new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), content, mask);
    }

    /** Lueur coloree sous une vue (Android 9+ pour la couleur, ombre simple avant). */
    private void glow(View v, int color) {
        v.setElevation(dp(6));
        if (Build.VERSION.SDK_INT >= 28) {
            v.setOutlineSpotShadowColor(color);
            v.setOutlineAmbientShadowColor(color);
        }
    }

    private int alpha(int color, int a) {
        return (color & 0x00FFFFFF) | (a << 24);
    }

    private View sectionTitle(String s, int accentRes) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, 0, 0, dp(6));
        View bar = new View(this);
        bar.setBackground(rounded(c(accentRes), 2, 0, 0));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(dp(4), dp(18));
        blp.rightMargin = dp(10);
        row.addView(bar, blp);
        row.addView(text(s, 16, R.color.text, true));
        return row;
    }

    private LinearLayout card() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(rounded(c(R.color.card), 18, c(R.color.border), 1));
        card.setPadding(dp(16), dp(16), dp(16), dp(16));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH, WRAP);
        lp.bottomMargin = dp(14);
        card.setLayoutParams(lp);
        return card;
    }

    private LinearLayout statTile(int accentRes, String caption, TextView[] refs) {
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setGravity(Gravity.CENTER);
        t.setBackground(rounded(c(R.color.field), 14, c(R.color.border), 1));
        t.setPadding(dp(6), dp(12), dp(6), dp(10));
        TextView v = text("0", 22, accentRes, true);
        v.setGravity(Gravity.CENTER);
        v.setShadowLayer(dp(6), 0, 0, c(accentRes));
        TextView cap = text(caption, 11, R.color.muted, false);
        cap.setGravity(Gravity.CENTER);
        t.addView(v, new LinearLayout.LayoutParams(MATCH, WRAP));
        t.addView(cap, new LinearLayout.LayoutParams(MATCH, WRAP));
        refs[0] = v;
        refs[1] = cap;
        return t;
    }

    private Button baseButton(String label, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setStateListAnimator(null);
        b.setPadding(dp(16), dp(12), dp(16), dp(12));
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH, WRAP);
        lp.topMargin = dp(8);
        lp.bottomMargin = dp(4);
        b.setLayoutParams(lp);
        return b;
    }

    /** Bouton plein, degrade neon, texte sombre. */
    private Button primaryButton(String label, int fromRes, int toRes, View.OnClickListener l) {
        Button b = baseButton(label, l);
        b.setTextColor(c(R.color.ink));
        b.setBackground(ripple(gradient(c(fromRes), c(toRes), 14), 14));
        glow(b, c(fromRes));
        return b;
    }

    /** Bouton a contour neon, fond translucide. */
    private Button outlineButton(String label, int accentRes, View.OnClickListener l) {
        Button b = baseButton(label, l);
        int a = c(accentRes);
        b.setTextColor(a);
        b.setBackground(ripple(rounded(alpha(a, 0x14), 14, alpha(a, 0x99), 1), 14));
        return b;
    }

    /** Bouton discret (action secondaire). */
    private Button ghostButton(String label, View.OnClickListener l) {
        Button b = baseButton(label, l);
        b.setTextColor(c(R.color.muted));
        b.setBackground(ripple(rounded(0x00000000, 14, c(R.color.border), 1), 14));
        return b;
    }

    private void addField(LinearLayout parent, String key, String label, String value, boolean decimal) {
        TextView l = text(label, 12, R.color.muted, false);
        l.setPadding(0, dp(10), 0, dp(3));
        parent.addView(l);
        EditText e = new EditText(this);
        e.setText(value);
        e.setTextColor(c(R.color.text));
        e.setHintTextColor(c(R.color.muted));
        e.setSingleLine(true);
        e.setInputType(decimal
                ? (InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL)
                : InputType.TYPE_CLASS_NUMBER);
        StateListDrawable bg = new StateListDrawable();
        bg.addState(new int[]{android.R.attr.state_focused}, rounded(c(R.color.field), 12, c(R.color.cyan), 2));
        bg.addState(new int[]{}, rounded(c(R.color.field), 12, c(R.color.border), 1));
        e.setBackground(bg);
        e.setPadding(dp(14), dp(11), dp(14), dp(11));
        parent.addView(e, new LinearLayout.LayoutParams(MATCH, WRAP));
        fields.put(key, e);
    }

    private static String fmt(double v) {
        if (Math.abs(v - Math.rint(v)) < 0.0001) return String.valueOf((long) Math.rint(v));
        String t = String.format(Locale.US, "%.2f", v);
        while (t.endsWith("0")) t = t.substring(0, t.length() - 1);
        return t;
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }


    /** Style du gros bouton : vert/cyan au repos, rouge/rose quand la tache tourne. */
    private void styleToggle(boolean running) {
        int from = c(running ? R.color.red : R.color.green);
        int to = c(running ? R.color.pink : R.color.cyan);
        btnToggle.setText(running ? "DÉSACTIVER LA TÂCHE" : "ACTIVER LA TÂCHE");
        btnToggle.setTextColor(c(running ? R.color.text : R.color.ink));
        btnToggle.setBackground(ripple(gradient(from, to, 16), 16));
        glow(btnToggle, from);
    }

    // =====================================================================
    //  Activation / desactivation
    // =====================================================================

    private boolean isServiceEnabled() {
        String enabled = Settings.Secure.getString(getContentResolver(),
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (enabled == null || enabled.isEmpty()) return false;
        ComponentName mine = new ComponentName(this, TurboBotService.class);
        for (String s : enabled.split(":")) {
            ComponentName cn = ComponentName.unflattenFromString(s);
            if (cn != null && cn.equals(mine)) return true;
        }
        return false;
    }

    private void showAccessibilityDialog() {
        new AlertDialog.Builder(this)
                .setTitle("Activer l'accessibilité")
                .setMessage("1. Ouvrez les réglages d'accessibilité.\n"
                        + "2. Choisissez « TurboBot » dans les applications installées.\n"
                        + "3. Activez-le et acceptez.\n\n"
                        + "Android 13 et plus : si l'option est grisée, ouvrez « Infos de l'app », "
                        + "puis ⋮ en haut à droite → « Autoriser les paramètres restreints », "
                        + "et recommencez.")
                .setPositiveButton("Réglages d'accessibilité", (d, w) -> {
                    try {
                        startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                    } catch (Throwable t) {
                        toast("Ouvrez Réglages → Accessibilité");
                    }
                })
                .setNeutralButton("Infos de l'app", (d, w) -> openAppInfo())
                .setNegativeButton("Fermer", null)
                .show();
    }

    private void openAppInfo() {
        try {
            Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + getPackageName()));
            startActivity(i);
        } catch (Throwable t) {
            toast("Impossible d'ouvrir les infos de l'app");
        }
    }

    private void openBatterySettings() {
        try {
            startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
        } catch (Throwable t) {
            openAppInfo();
        }
    }

    // =====================================================================

    private void shareDump() {
        File f = TurboBotService.dumpFile(this);
        if (!f.exists() || f.length() == 0) {
            toast("Aucun dump pour l'instant");
            return;
        }
        try (InputStream in = new FileInputStream(f)) {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            String text = new String(bo.toByteArray(), StandardCharsets.UTF_8);
            Intent send = new Intent(Intent.ACTION_SEND);
            send.setType("text/plain");
            send.putExtra(Intent.EXTRA_SUBJECT, "TurboBot dump");
            send.putExtra(Intent.EXTRA_TEXT, text);
            startActivity(Intent.createChooser(send, "Partager le dump"));
        } catch (Throwable t) {
            toast("Lecture du dump impossible");
        }
    }

    // =====================================================================
    //  Reglages : lecture, validation, enregistrement
    // =====================================================================

    private double num(String key) {
        EditText e = fields.get(key);
        if (e == null) return Double.NaN;
        String s = e.getText().toString().trim().replace(',', '.');
        if (s.isEmpty()) return Double.NaN;
        try {
            return Double.parseDouble(s);
        } catch (NumberFormatException ex) {
            return Double.NaN;
        }
    }

    private boolean bad(String name, double v, double lo, double hi) {
        if (Double.isNaN(v) || v < lo || v > hi) {
            toast(name + " : valeur entre " + fmt(lo) + " et " + fmt(hi));
            return true;
        }
        return false;
    }


    // =====================================================================
    //  Navigateur (Chrome...) : detection, choix, ouverture
    // =====================================================================

    private static final class AppItem {
        final String label;
        final String pkg;
        AppItem(String label, String pkg) { this.label = label; this.pkg = pkg; }
    }

    private List<AppItem> launcherApps() {
        PackageManager pm = getPackageManager();
        Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> list = pm.queryIntentActivities(i, 0);
        Map<String, AppItem> byPkg = new LinkedHashMap<>();
        for (ResolveInfo ri : list) {
            if (ri.activityInfo == null) continue;
            String pkg = ri.activityInfo.packageName;
            if (pkg == null || pkg.equals(getPackageName()) || byPkg.containsKey(pkg)) continue;
            CharSequence lab = ri.loadLabel(pm);
            byPkg.put(pkg, new AppItem(lab == null ? pkg : lab.toString(), pkg));
        }
        List<AppItem> out = new ArrayList<>(byPkg.values());
        Collections.sort(out, new Comparator<AppItem>() {
            @Override public int compare(AppItem a, AppItem b) {
                return a.label.compareToIgnoreCase(b.label);
            }
        });
        return out;
    }


    private String appLabel(String pkg) {
        try {
            PackageManager pm = getPackageManager();
            ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
            return String.valueOf(pm.getApplicationLabel(ai));
        } catch (Throwable t) {
            return pkg + " (introuvable)";
        }
    }

    private static final String[] KNOWN_BROWSERS = {
            "com.android.chrome", "com.chrome.beta", "com.sec.android.app.sbrowser",
            "org.mozilla.firefox", "com.brave.browser", "com.microsoft.emmx",
            "com.opera.browser", "com.opera.mini.native", "com.kiwibrowser.browser",
            "com.vivaldi.browser", "com.duckduckgo.mobile.android"
    };

    private boolean canLaunch(String pkg) {
        try { return pkg != null && !pkg.isEmpty() && getPackageManager().getLaunchIntentForPackage(pkg) != null; }
        catch (Throwable t) { return false; }
    }

    /** Memorise un navigateur si on en trouve un sans ambiguite. Retourne vrai si un navigateur est connu. */
    private boolean ensureBrowser() {
        String cur = prefs.browserPkg();
        if (canLaunch(cur)) return true;
        for (String k : KNOWN_BROWSERS) {
            if (canLaunch(k)) { prefs.setBrowserPkg(k); return true; }
        }
        try {
            Intent v = new Intent(Intent.ACTION_VIEW, Uri.parse("https://app.turboabonnes.com/tasks"));
            ResolveInfo ri = getPackageManager().resolveActivity(v, PackageManager.MATCH_DEFAULT_ONLY);
            if (ri != null && ri.activityInfo != null && canLaunch(ri.activityInfo.packageName)
                    && !"android".equals(ri.activityInfo.packageName)) {
                prefs.setBrowserPkg(ri.activityInfo.packageName);
                return true;
            }
        } catch (Throwable ignored) { }
        return false;
    }

    private void ensureBrowserQuiet() {
        if (prefs.browserPkg().isEmpty()) { try { ensureBrowser(); } catch (Throwable ignored) { } }
    }

    private void pickBrowser(final Runnable then) {
        final List<AppItem> apps = launcherApps();
        if (apps.isEmpty()) {
            toast("Aucune application trouvée");
            return;
        }
        CharSequence[] labels = new CharSequence[apps.size()];
        for (int i = 0; i < labels.length; i++) labels[i] = apps.get(i).label + "\n" + apps.get(i).pkg;
        new AlertDialog.Builder(this)
                .setTitle("Choisir le navigateur où TurboAbonnes est ouvert")
                .setItems(labels, (d, which) -> {
                    prefs.setBrowserPkg(apps.get(which).pkg);
                    refresh();
                    if (then != null) then.run();
                })
                .setNegativeButton("Annuler", null)
                .show();
    }

    /** Ouvre le navigateur (retombe sur le choix manuel si aucun n'est connu). */
    private void withBrowser(final Runnable after) {
        if (!ensureBrowser()) {
            toast("Navigateur non détecté : choisissez-le dans la liste");
            pickBrowser(after);
            return;
        }
        after.run();
    }

    private boolean openBrowser() {
        Intent launch = getPackageManager().getLaunchIntentForPackage(prefs.browserPkg());
        if (launch == null) return false;
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try { startActivity(launch); return true; } catch (Throwable t) { return false; }
    }

    // =====================================================================
    //  Etat
    // =====================================================================

    private void refresh() {
        ensureBrowserQuiet();
        boolean enabled = isServiceEnabled();
        boolean connected = TurboBotService.isConnected();
        boolean running = TurboBotService.isRunning();

        if (!enabled) {
            tvAccess.setText("● Accessibilité : désactivée");
            tvAccess.setTextColor(c(R.color.red));
        } else if (!connected) {
            tvAccess.setText("● Accessibilité : activée, démarrage du service…");
            tvAccess.setTextColor(c(R.color.amber));
        } else {
            tvAccess.setText("● Accessibilité : active");
            tvAccess.setTextColor(c(R.color.green));
        }
        String bp = prefs.browserPkg();
        tvBrowser.setText("Navigateur : " + (bp.isEmpty() ? "pas encore choisi" : appLabel(bp) + "\n" + bp));

        tvStatus.setText(running ? TurboBotService.status : (enabled ? TurboBotService.status : "Inactif"));
        int pc = c(running ? R.color.green : R.color.amber);
        if (pc != pillColor) {
            pillColor = pc;
            tvStatus.setTextColor(pc);
            tvStatus.setBackground(rounded(alpha(pc, 0x22), 12, alpha(pc, 0x66), 1));
        }

        int cap = prefs.maxPerDay();
        tvToday.setText(prefs.doneToday() + (cap > 0 ? "/" + cap : ""));
        capToday.setText("aujourd'hui");
        if (running) {
            long s = (SystemClock.elapsedRealtime() - TurboBotService.sessionStartMs) / 1000;
            tvDone.setText(String.valueOf(TurboBotService.sessionDone));
            tvTime.setText(String.format(Locale.US, "%02d:%02d", s / 60, s % 60));
        } else {
            tvDone.setText("0");
            tvTime.setText("--:--");
        }
        capDone.setText("tâches · session");
        capTime.setText("durée");
        tvCounters.setText("Total cumulé : " + prefs.total() + " tâches validées");

        int st = running ? 1 : 0;
        if (st != toggleState) {
            toggleState = st;
            styleToggle(running);
        }
        if (logCard.getVisibility() == View.VISIBLE) tvLog.setText(TurboBotService.logText());
    }

    private void onToggle() {
        if (TurboBotService.isRunning()) {
            TurboBotService.stopBot("arrêt manuel");
            refresh();
            return;
        }
        if (!isServiceEnabled()) {
            showAccessibilityDialog();
            return;
        }
        if (!TurboBotService.isConnected()) {
            toast("Le service démarre, réessayez dans un instant");
            return;
        }
        if (!saveSettings()) return;
        withBrowser(new Runnable() {
            @Override public void run() {
                if (!TurboBotService.startBot()) {
                    toast("Impossible de démarrer la tâche");
                    return;
                }
                if (!openBrowser()) {
                    TurboBotService.stopBot("ouverture du navigateur impossible");
                    toast("Ouverture du navigateur impossible : choisissez-le à nouveau");
                }
                refresh();
            }
        });
    }

    private void onDump() {
        if (!TurboBotService.scheduleDump(6)) {
            toast("Activez d'abord le service d'accessibilité");
            return;
        }
        toast("Ouverture du navigateur : dump dans 6 s");
        if (ensureBrowser()) openBrowser();
    }

    private boolean saveSettings() {
        double maxDay = num("max_day");
        double minGap = num("min_gap");
        double maxGap = num("max_gap");
        double pauseEvery = num("pause_every");
        double pauseMin = num("pause_min");
        double pauseMax = num("pause_max");
        if (bad("Limite par jour", maxDay, 0, 100000)) return false;
        if (bad("Attente minimale", minGap, 1, 3600)) return false;
        if (bad("Attente maximale", maxGap, 1, 7200)) return false;
        if (maxGap < minGap) {
            toast("L'attente maximale doit être supérieure ou égale à la minimale");
            return false;
        }
        if (bad("Pause toutes les N tâches", pauseEvery, 0, 10000)) return false;
        if (bad("Pause minimale", pauseMin, 1, 3600)) return false;
        if (bad("Pause maximale", pauseMax, 1, 7200)) return false;
        if (pauseMax < pauseMin) {
            toast("La pause maximale doit être supérieure ou égale à la minimale");
            return false;
        }
        prefs.save((int) Math.round(maxDay), (int) Math.round(minGap), (int) Math.round(maxGap),
                (int) Math.round(pauseEvery), (int) Math.round(pauseMin), (int) Math.round(pauseMax));
        return true;
    }

    private void resetSettings() {
        prefs.resetDefaults();
        fields.get("max_day").setText(String.valueOf(Prefs.DEF_MAX_PER_DAY));
        fields.get("min_gap").setText(String.valueOf(Prefs.DEF_MIN_GAP_S));
        fields.get("max_gap").setText(String.valueOf(Prefs.DEF_MAX_GAP_S));
        fields.get("pause_every").setText(String.valueOf(Prefs.DEF_PAUSE_EVERY));
        fields.get("pause_min").setText(String.valueOf(Prefs.DEF_PAUSE_MIN_S));
        fields.get("pause_max").setText(String.valueOf(Prefs.DEF_PAUSE_MAX_S));
        toast("Valeurs par défaut rétablies");
    }
}
