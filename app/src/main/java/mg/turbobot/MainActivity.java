package mg.turbobot;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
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
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.view.animation.LinearInterpolator;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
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

/**
 * Interface « gamer » de TurboBot :
 *  - ecran principal : choix du site (TURBO / PR.SOCIAL), etat en direct (etapes + dernieres actions),
 *    gros bouton POWER pour activer / desactiver la tache ;
 *  - bouton flottant « PARAMETRES » : vitesse, panneau flottant, protection du compte, application, outils, aide.
 */
public class MainActivity extends Activity {

    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    private Prefs prefs;
    private final Handler ui = new Handler(Looper.getMainLooper());

    // ecran principal
    private TextView tvAccess, tvBrowser, tvStatus, tvCounters, tvPowerLabel, tvPowerHint, tvEvents;
    private TextView tvDone, tvToday, tvTime, capDone, capToday, capTime;
    private final TextView[] stepChips = new TextView[5];
    private LinearLayout modeTurbo, modePr;
    private PowerView power;
    private ImageView logo;
    private ObjectAnimator floatAnim;
    private int toggleState = -1;
    private int pillColor = 0;
    private int lastPhase = -2;
    private int lastModeStyled = -1;

    // parametres
    private FrameLayout rootFrame;
    private View settingsPanel;
    private boolean settingsOpen;
    private LinearLayout logCard;
    private TextView tvLog, tvSpeedDesc, tvBrowserSet;
    private final Button[] speedBtns = new Button[5];
    private final Map<String, EditText> fields = new LinkedHashMap<>();

    private final Runnable refresher = new Runnable() {
        @Override public void run() {
            refresh();
            ui.postDelayed(this, 600);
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
        ui.postDelayed(refresher, 600);
        startFloat();
        if (power != null) power.setAnimating(true);
    }

    @Override
    protected void onPause() {
        super.onPause();
        ui.removeCallbacks(refresher);
        stopFloat();
        if (power != null) power.setAnimating(false);
    }

    @Override
    public void onBackPressed() {
        if (settingsOpen) {
            closeSettings();
            return;
        }
        super.onBackPressed();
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

    // =====================================================================
    //  Construction de l'interface
    // =====================================================================

    private View buildUi() {
        rootFrame = new FrameLayout(this);
        rootFrame.setBackgroundColor(c(R.color.bg));

        // ---------- ecran principal ----------
        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(false);
        sv.setVerticalScrollBarEnabled(false);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(20), dp(16), dp(110));
        root.setClipChildren(false);
        sv.addView(root, new ViewGroup.LayoutParams(MATCH, WRAP));

        root.addView(buildHeader());
        root.addView(buildModeSelector());
        root.addView(buildPowerZone());
        root.addView(buildStateCard());
        rootFrame.addView(sv, new FrameLayout.LayoutParams(MATCH, MATCH));

        // ---------- bouton flottant Parametres ----------
        LinearLayout fab = new LinearLayout(this);
        fab.setOrientation(LinearLayout.HORIZONTAL);
        fab.setGravity(Gravity.CENTER_VERTICAL);
        fab.setPadding(dp(14), dp(10), dp(18), dp(10));
        fab.setBackground(ripple(gradient(c(R.color.violet), c(R.color.pink), 28), 28));
        glow(fab, c(R.color.violet));
        IconView gear = new IconView(this, IconView.GEAR, 0xFFFFFFFF);
        fab.addView(gear, new LinearLayout.LayoutParams(dp(24), dp(24)));
        TextView fabTx = text("PARAMÈTRES", 13, R.color.text, true);
        fabTx.setLetterSpacing(0.08f);
        fabTx.setPadding(dp(8), 0, 0, 0);
        fab.addView(fabTx);
        fab.setContentDescription("Paramètres");
        fab.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                openSettings();
            }
        });
        FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(WRAP, WRAP, Gravity.BOTTOM | Gravity.END);
        flp.rightMargin = dp(16);
        flp.bottomMargin = dp(20);
        rootFrame.addView(fab, flp);

        // ---------- panneau Parametres (au-dessus) ----------
        settingsPanel = buildSettingsPanel();
        settingsPanel.setVisibility(View.GONE);
        rootFrame.addView(settingsPanel, new FrameLayout.LayoutParams(MATCH, MATCH));
        return rootFrame;
    }

    private View buildHeader() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setClipChildren(false);
        row.setPadding(0, 0, 0, dp(14));

        logo = new ImageView(this);
        logo.setImageResource(R.drawable.robot_logo);
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        logo.setContentDescription("Robot TurboBot");
        row.addView(logo, new LinearLayout.LayoutParams(dp(70), dp(70)));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        TextView title = text("TURBOBOT", 28, R.color.text, true);
        title.setLetterSpacing(0.14f);
        title.setShadowLayer(dp(12), 0, 0, c(R.color.cyan));
        TextView sub = text("Abonnements Instagram automatiques · TurboAbonnes & PR.SOCIAL", 12, R.color.muted, false);
        sub.setPadding(0, dp(2), 0, 0);
        col.addView(title);
        col.addView(sub);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, WRAP, 1f);
        clp.leftMargin = dp(12);
        row.addView(col, clp);
        return row;
    }

    /** Deux grosses tuiles : TURBO (cyan) / PR.SOCIAL (orange). */
    private View buildModeSelector() {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        TextView cap = text("SITE À AUTOMATISER", 11, R.color.muted, true);
        cap.setLetterSpacing(0.12f);
        cap.setPadding(dp(4), 0, 0, dp(6));
        wrap.addView(cap);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        modeTurbo = modeTile("TURBO", "TurboAbonnes", Prefs.SITE_TURBO);
        modePr = modeTile("PR.SOCIAL", "pr.social", Prefs.SITE_PR);
        LinearLayout.LayoutParams a = new LinearLayout.LayoutParams(0, WRAP, 1f);
        a.rightMargin = dp(6);
        LinearLayout.LayoutParams b = new LinearLayout.LayoutParams(0, WRAP, 1f);
        b.leftMargin = dp(6);
        row.addView(modeTurbo, a);
        row.addView(modePr, b);
        wrap.addView(row);
        LinearLayout.LayoutParams wl = new LinearLayout.LayoutParams(MATCH, WRAP);
        wl.bottomMargin = dp(8);
        wrap.setLayoutParams(wl);
        return wrap;
    }

    private LinearLayout modeTile(String title, String sub, final String site) {
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(8), dp(14), dp(8), dp(12));
        TextView a = text(title, 17, R.color.text, true);
        a.setLetterSpacing(0.1f);
        a.setGravity(Gravity.CENTER);
        TextView b = text(sub, 11, R.color.muted, false);
        b.setGravity(Gravity.CENTER);
        t.addView(a);
        t.addView(b);
        t.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (TurboBotService.isRunning()) {
                    toast("Désactivez d'abord la tâche pour changer de site");
                    return;
                }
                if (!site.equals(prefs.site())) {
                    v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                    prefs.setSite(site);
                    ensureBrowserQuiet();
                    lastModeStyled = -1;
                    refresh();
                }
            }
        });
        return t;
    }

    private void styleModes() {
        boolean pr = prefs.isPr();
        int st = pr ? 1 : 0;
        boolean running = TurboBotService.isRunning();
        int key = st * 2 + (running ? 1 : 0);
        if (key == lastModeStyled) return;
        lastModeStyled = key;
        styleTile(modeTurbo, !pr, c(R.color.cyan), c(R.color.blue), running);
        styleTile(modePr, pr, c(R.color.orange), c(R.color.pink), running);
    }

    private void styleTile(LinearLayout t, boolean selected, int c1, int c2, boolean locked) {
        TextView a = (TextView) t.getChildAt(0);
        TextView b = (TextView) t.getChildAt(1);
        if (selected) {
            t.setBackground(ripple(gradient(alpha(c1, 0x55), alpha(c2, 0x33), 16, c1, 2), 16));
            a.setTextColor(0xFFFFFFFF);
            a.setShadowLayer(dp(8), 0, 0, c1);
            b.setTextColor(c1);
            glow(t, c1);
        } else {
            t.setBackground(ripple(rounded(c(R.color.card), 16, c(R.color.border), 1), 16));
            a.setTextColor(c(R.color.muted));
            a.setShadowLayer(0, 0, 0, 0);
            b.setTextColor(c(R.color.muted));
            t.setElevation(0f);
        }
        t.setAlpha(locked && !selected ? 0.45f : 1f);
    }

    /** Zone centrale : gros bouton POWER. */
    private View buildPowerZone() {
        LinearLayout z = new LinearLayout(this);
        z.setOrientation(LinearLayout.VERTICAL);
        z.setGravity(Gravity.CENTER_HORIZONTAL);
        z.setPadding(0, dp(10), 0, dp(10));

        power = new PowerView(this);
        power.setContentDescription("Activer ou désactiver la tâche");
        power.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                onToggle();
            }
        });
        power.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View v, MotionEvent e) {
                int a = e.getActionMasked();
                if (a == MotionEvent.ACTION_DOWN) v.animate().scaleX(0.94f).scaleY(0.94f).setDuration(90).start();
                else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) v.animate().scaleX(1f).scaleY(1f).setDuration(140).start();
                return false;
            }
        });
        z.addView(power, new LinearLayout.LayoutParams(dp(210), dp(210)));

        tvPowerLabel = text("ACTIVER LA TÂCHE", 18, R.color.green, true);
        tvPowerLabel.setLetterSpacing(0.1f);
        tvPowerLabel.setGravity(Gravity.CENTER);
        tvPowerLabel.setPadding(0, dp(6), 0, 0);
        z.addView(tvPowerLabel);
        tvPowerHint = text("", 12, R.color.muted, false);
        tvPowerHint.setGravity(Gravity.CENTER);
        tvPowerHint.setPadding(dp(8), dp(2), dp(8), 0);
        z.addView(tvPowerHint);
        return z;
    }

    private View buildStateCard() {
        LinearLayout stateCard = card();
        tvAccess = text("", 14, R.color.text, true);
        tvBrowser = text("", 12, R.color.muted, false);
        tvBrowser.setPadding(0, dp(4), 0, 0);
        stateCard.addView(tvAccess);
        stateCard.addView(tvBrowser);

        tvStatus = text("", 14, R.color.amber, true);
        tvStatus.setGravity(Gravity.CENTER);
        tvStatus.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams stp = new LinearLayout.LayoutParams(MATCH, WRAP);
        stp.topMargin = dp(12);
        stateCard.addView(tvStatus, stp);

        // etapes en direct (comme le panneau flottant)
        LinearLayout steps = new LinearLayout(this);
        steps.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < 5; i++) {
            TextView t = text(TurboBotService.PHASES[i], 9, R.color.muted, true);
            t.setGravity(Gravity.CENTER);
            t.setSingleLine(true);
            t.setPadding(0, dp(7), 0, dp(7));
            t.setBackground(rounded(0x221F2B4D, 8, 0, 0));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, WRAP, 1f);
            lp.leftMargin = i == 0 ? 0 : dp(4);
            steps.addView(t, lp);
            stepChips[i] = t;
        }
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(MATCH, WRAP);
        slp.topMargin = dp(10);
        stateCard.addView(steps, slp);

        tvEvents = text("", 11, R.color.muted, false);
        tvEvents.setTypeface(Typeface.MONOSPACE);
        tvEvents.setPadding(dp(2), dp(8), 0, 0);
        stateCard.addView(tvEvents);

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
        return stateCard;
    }

    // =====================================================================
    //  Panneau PARAMETRES
    // =====================================================================

    private View buildSettingsPanel() {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundColor(c(R.color.bg));
        panel.setClickable(true);   // ne laisse pas passer les touches vers l'ecran principal

        // barre du haut
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(8), dp(14), dp(16), dp(10));
        bar.setBackgroundColor(c(R.color.panel));
        FrameLayout back = new FrameLayout(this);
        back.setBackground(ripple(rounded(0x00000000, 24, 0, 0), 24));
        back.addView(new IconView(this, IconView.BACK, c(R.color.cyan)), new FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER));
        back.setContentDescription("Retour");
        back.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { closeSettings(); }
        });
        bar.addView(back, new LinearLayout.LayoutParams(dp(48), dp(48)));
        LinearLayout tc = new LinearLayout(this);
        tc.setOrientation(LinearLayout.VERTICAL);
        TextView t = text("PARAMÈTRES", 20, R.color.text, true);
        t.setLetterSpacing(0.12f);
        t.setShadowLayer(dp(8), 0, 0, c(R.color.violet));
        tc.addView(t);
        tc.addView(text("Réglages du robot", 12, R.color.muted, false));
        bar.addView(tc, new LinearLayout.LayoutParams(0, WRAP, 1f));
        panel.addView(bar, new LinearLayout.LayoutParams(MATCH, WRAP));
        View line = new View(this);
        line.setBackground(gradient(c(R.color.cyan), c(R.color.pink), 0));
        panel.addView(line, new LinearLayout.LayoutParams(MATCH, dp(2)));

        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(16), dp(16), dp(32));
        sv.addView(root, new ViewGroup.LayoutParams(MATCH, WRAP));
        panel.addView(sv, new LinearLayout.LayoutParams(MATCH, 0, 1f));

        // ----- Vitesse -----
        LinearLayout speed = card();
        speed.addView(sectionTitle("Vitesse du robot", R.color.orange));
        LinearLayout chips = new LinearLayout(this);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < 5; i++) {
            final int lvl = i + 1;
            Button b = new Button(this);
            b.setAllCaps(false);
            b.setText(Prefs.speedName(lvl).replace(" ", "\n"));
            b.setTextSize(11);
            b.setTypeface(Typeface.DEFAULT_BOLD);
            b.setStateListAnimator(null);
            b.setPadding(dp(2), dp(10), dp(2), dp(10));
            b.setMinWidth(0);
            b.setMinimumWidth(0);
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                    prefs.setSpeed(lvl);
                    styleSpeed();
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, WRAP, 1f);
            lp.leftMargin = i == 0 ? 0 : dp(5);
            chips.addView(b, lp);
            speedBtns[i] = b;
        }
        speed.addView(chips);
        tvSpeedDesc = text("", 12, R.color.muted, false);
        tvSpeedDesc.setPadding(0, dp(10), 0, 0);
        speed.addView(tvSpeedDesc);
        speed.addView(text("La vitesse règle la cadence des lectures et des appuis. L'attente entre deux tâches "
                + "(protection du compte, réglage plus bas) ne change jamais. Prise en compte à la prochaine activation.",
                11, R.color.muted, false));
        root.addView(speed);

        // ----- Panneau flottant -----
        LinearLayout hud = card();
        hud.addView(sectionTitle("Panneau de mouvement", R.color.pink));
        LinearLayout hrow = new LinearLayout(this);
        hrow.setOrientation(LinearLayout.HORIZONTAL);
        hrow.setGravity(Gravity.CENTER_VERTICAL);
        TextView htx = text("Afficher le panneau flottant pendant la tâche : étape en cours (Commencer, Instagram, "
                + "Vérification…), appuis, nouveaux essais, « pas entré ».", 12, R.color.muted, false);
        hrow.addView(htx, new LinearLayout.LayoutParams(0, WRAP, 1f));
        Switch sw = new Switch(this);
        sw.setChecked(prefs.hud());
        int[][] states = {{android.R.attr.state_checked}, {}};
        sw.setThumbTintList(new ColorStateList(states, new int[]{c(R.color.cyan), c(R.color.muted)}));
        sw.setTrackTintList(new ColorStateList(states, new int[]{alpha(c(R.color.cyan), 0x77), alpha(c(R.color.muted), 0x55)}));
        sw.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(android.widget.CompoundButton b, boolean on) { prefs.setHud(on); }
        });
        LinearLayout.LayoutParams swl = new LinearLayout.LayoutParams(WRAP, WRAP);
        swl.leftMargin = dp(10);
        hrow.addView(sw, swl);
        hud.addView(hrow);
        hud.addView(text("Le bouton rond ■ arrête tout ; il se déplace tout seul s'il gêne un appui.", 11, R.color.muted, false));
        root.addView(hud);

        // ----- Protection du compte -----
        LinearLayout prot = card();
        prot.addView(sectionTitle("Protection du compte Instagram", R.color.violet));
        addField(prot, "max_day", "Limite de tâches par jour (0 = illimité)", String.valueOf(prefs.maxPerDay()), false);
        addField(prot, "min_gap", "Attente minimale entre deux tâches (s)", String.valueOf(prefs.minGapS()), false);
        addField(prot, "max_gap", "Attente maximale entre deux tâches (s)", String.valueOf(prefs.maxGapS()), false);
        addField(prot, "pause_every", "Pause longue toutes les N tâches (0 = jamais)", String.valueOf(prefs.pauseEvery()), false);
        addField(prot, "pause_min", "Durée de pause minimale (s)", String.valueOf(prefs.pauseMinS()), false);
        addField(prot, "pause_max", "Durée de pause maximale (s)", String.valueOf(prefs.pauseMaxS()), false);
        prot.addView(primaryButton("Enregistrer les réglages", R.color.cyan, R.color.blue, new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (saveSettings()) toast("Réglages enregistrés");
            }
        }));
        prot.addView(ghostButton("Valeurs par défaut", new View.OnClickListener() {
            @Override public void onClick(View v) { resetSettings(); }
        }));
        root.addView(prot);

        // ----- Application / navigateur -----
        LinearLayout app = card();
        app.addView(sectionTitle("Application du site", R.color.cyan));
        tvBrowserSet = text("", 12, R.color.muted, false);
        app.addView(tvBrowserSet);
        app.addView(outlineButton("Choisir l'application (navigateur ou appli du site)", R.color.cyan, new View.OnClickListener() {
            @Override public void onClick(View v) { pickBrowser(null); }
        }));
        root.addView(app);

        // ----- Outils -----
        LinearLayout actions = card();
        actions.addView(sectionTitle("Outils", R.color.blue));
        actions.addView(outlineButton("Activer l'accessibilité", R.color.blue, new View.OnClickListener() {
            @Override public void onClick(View v) { showAccessibilityDialog(); }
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

        logCard = card();
        logCard.addView(sectionTitle("Journal (récent en bas)", R.color.pink));
        tvLog = text("", 11, R.color.muted, false);
        tvLog.setTypeface(Typeface.MONOSPACE);
        tvLog.setTextIsSelectable(true);
        logCard.addView(tvLog);
        logCard.setVisibility(View.GONE);
        root.addView(logCard);

        // ----- Aide -----
        LinearLayout help = card();
        help.addView(sectionTitle("Mode d'emploi", R.color.amber));
        help.addView(text("1. Activez l'accessibilité (Outils).\n"
                + "2. Choisissez le site : TURBO ou PR.SOCIAL.\n"
                + "3. Ouvrez le site sur la page « Tâches » (PR.SOCIAL : le robot touche tout seul l'onglet « Tâches » "
                + "de la barre du bas si besoin).\n"
                + "4. Touchez le gros bouton POWER.\n\n"
                + "TURBO : tâche → Commencer → profil Instagram → Suivre → retour → Vérifier mon abonnement → Tâche suivante.\n\n"
                + "PR.SOCIAL : « Abonnement sur Instagram » → Commencer → lien Instagram → Suivre → retour → "
                + "Vérifier mon abonnement → Tâche suivante. Si la page a été actualisée (bandeau « Tâche en cours »), "
                + "le robot touche d'abord « Continuer », puis « Vérifier ».\n\n"
                + "Le robot ne touche jamais « Le lien ne marche pas » / « Le lien ne fonctionne pas ».", 12, R.color.muted, false));
        root.addView(help);

        TextView foot = text("TurboBot " + versionName() + " · Aucune donnée n'est envoyée : tout reste sur ce téléphone.",
                11, R.color.muted, false);
        foot.setGravity(Gravity.CENTER);
        foot.setPadding(0, dp(10), 0, 0);
        root.addView(foot);

        styleSpeed();
        return panel;
    }

    private void styleSpeed() {
        int cur = prefs.speed();
        for (int i = 0; i < 5; i++) {
            Button b = speedBtns[i];
            if (b == null) continue;
            boolean sel = (i + 1) == cur;
            int accent = i >= 3 ? c(R.color.pink) : (i == 2 ? c(R.color.orange) : c(R.color.cyan));
            if (sel) {
                b.setTextColor(c(R.color.ink));
                b.setBackground(ripple(gradient(accent, c(R.color.violet), 12), 12));
                glow(b, accent);
            } else {
                b.setTextColor(accent);
                b.setBackground(ripple(rounded(alpha(accent, 0x14), 12, alpha(accent, 0x77), 1), 12));
                b.setElevation(0f);
            }
        }
        float f = Prefs.speedFactor(cur);
        String d;
        switch (cur) {
            case 1: d = "Plus lent : lectures espacées, idéal si le téléphone ou le réseau est lent."; break;
            case 2: d = "Cadence d'origine (réglage éprouvé)."; break;
            case 3: d = "Lectures et appuis plus rapprochés."; break;
            case 4: d = "Très rapide : le site et Instagram doivent répondre vite."; break;
            default: d = "Maximum : cadence la plus serrée, plancher de sécurité anti double-tap conservé."; break;
        }
        tvSpeedDesc.setText(Prefs.speedName(cur) + " · ×" + fmt(f) + " — " + d);
    }

    private void openSettings() {
        if (settingsOpen) return;
        settingsOpen = true;
        refresh();
        settingsPanel.setVisibility(View.VISIBLE);
        settingsPanel.setTranslationX(rootFrame.getWidth() > 0 ? rootFrame.getWidth() : dp(400));
        settingsPanel.animate().translationX(0f).setDuration(220).setInterpolator(new AccelerateDecelerateInterpolator()).start();
    }

    private void closeSettings() {
        if (!settingsOpen) return;
        settingsOpen = false;
        saveSettingsQuiet();
        android.view.inputmethod.InputMethodManager imm =
                (android.view.inputmethod.InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(rootFrame.getWindowToken(), 0);
        settingsPanel.animate().translationX(rootFrame.getWidth()).setDuration(200)
                .setInterpolator(new AccelerateDecelerateInterpolator())
                .withEndAction(new Runnable() {
                    @Override public void run() { if (!settingsOpen) settingsPanel.setVisibility(View.GONE); }
                }).start();
    }

    private String versionName() {
        try {
            String v = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            return v == null ? "" : "v" + v;
        } catch (Throwable t) {
            return "";
        }
    }

    // =====================================================================
    //  Briques graphiques
    // =====================================================================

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

    private GradientDrawable gradient(int from, int to, int radiusDp, int strokeColor, int strokeDp) {
        GradientDrawable g = gradient(from, to, radiusDp);
        if (strokeDp > 0) g.setStroke(dp(strokeDp), strokeColor);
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
        row.setPadding(0, 0, 0, dp(8));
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

    // =====================================================================
    //  Vues dessinees : bouton POWER et icones
    // =====================================================================

    /** Gros bouton rond neon avec symbole « power » : vert/cyan au repos, rouge/rose qui tourne quand la tache est active. */
    private static final class PowerView extends View {
        private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint disc = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint glyph = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint halo = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF arc = new RectF();
        private boolean on;
        private int c1 = 0xFF19E68C, c2 = 0xFF22E4FF;
        private float t;                 // 0..1 en boucle
        private ValueAnimator anim;
        private SweepGradient sweep;
        private RadialGradient discShader;
        private float lastW;

        PowerView(Context ctx) {
            super(ctx);
            setLayerType(LAYER_TYPE_SOFTWARE, null);
            glyph.setStyle(Paint.Style.STROKE);
            glyph.setStrokeCap(Paint.Cap.ROUND);
            ring.setStyle(Paint.Style.STROKE);
            rim.setStyle(Paint.Style.STROKE);
            halo.setStyle(Paint.Style.FILL);
        }

        void setOn(boolean running, int a, int b) {
            if (running == on && a == c1 && b == c2) return;
            on = running;
            c1 = a;
            c2 = b;
            sweep = null;
            invalidate();
        }

        void setAnimating(boolean yes) {
            if (!yes) {
                if (anim != null) anim.cancel();
                anim = null;
                return;
            }
            if (anim != null) return;
            anim = ValueAnimator.ofFloat(0f, 1f);
            anim.setDuration(2800);
            anim.setRepeatCount(ValueAnimator.INFINITE);
            anim.setInterpolator(new LinearInterpolator());
            anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override public void onAnimationUpdate(ValueAnimator va) {
                    t = (Float) va.getAnimatedValue();
                    invalidate();
                }
            });
            anim.start();
        }

        @Override protected void onDetachedFromWindow() {
            if (anim != null) anim.cancel();
            anim = null;
            super.onDetachedFromWindow();
        }

        private float dpf(float v) {
            return v * getResources().getDisplayMetrics().density;
        }

        @Override protected void onDraw(Canvas cv) {
            float w = getWidth(), h = getHeight(), cx = w / 2f, cy = h / 2f;
            float rOuter = Math.min(w, h) / 2f - dpf(16);
            float pulse = 0.5f + 0.5f * (float) Math.sin(t * 2 * Math.PI * (on ? 2 : 1));

            // halo lumineux qui respire
            int hc = (c1 & 0x00FFFFFF);
            int a0 = (int) ((on ? 0x66 : 0x38) + pulse * (on ? 0x44 : 0x2A));
            halo.setShader(new RadialGradient(cx, cy, rOuter * 1.35f,
                    new int[]{(a0 << 24) | hc, ((a0 / 3) << 24) | hc, 0x00000000},
                    new float[]{0.55f, 0.82f, 1f}, Shader.TileMode.CLAMP));
            cv.drawCircle(cx, cy, rOuter * 1.35f, halo);

            // anneau neon (tourne quand la tache est active)
            if (sweep == null || lastW != w) {
                lastW = w;
                sweep = new SweepGradient(cx, cy, new int[]{c1, c2, c1}, null);
            }
            ring.setShader(sweep);
            ring.setStrokeWidth(dpf(7));
            ring.setShadowLayer(dpf(14), 0, 0, c1);
            cv.save();
            cv.rotate(on ? t * 360f : 0f, cx, cy);
            cv.drawCircle(cx, cy, rOuter, ring);
            cv.restore();

            // disque interieur
            float rIn = rOuter - dpf(12);
            discShader = new RadialGradient(cx, cy - rIn * 0.35f, rIn * 1.2f, 0xFF1A2650, 0xFF070B16, Shader.TileMode.CLAMP);
            disc.setShader(discShader);
            cv.drawCircle(cx, cy, rIn, disc);
            rim.setColor((0x55 << 24) | hc);
            rim.setStrokeWidth(dpf(1.5f));
            cv.drawCircle(cx, cy, rIn, rim);

            // symbole power
            float g = rIn * 0.46f;
            glyph.setColor(on ? 0xFFFFE3EE : 0xFFE9FFF6);
            glyph.setStrokeWidth(dpf(8));
            glyph.setShadowLayer(dpf(12), 0, 0, on ? c2 : c1);
            arc.set(cx - g, cy - g, cx + g, cy + g);
            cv.drawArc(arc, -55f, 290f, false, glyph);
            cv.drawLine(cx, cy - g * 1.18f, cx, cy - g * 0.05f, glyph);
        }
    }

    /** Petites icones vectorielles dessinees a la main (engrenage, fleche retour). */
    private static final class IconView extends View {
        static final int GEAR = 0, BACK = 1;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int kind;
        private final int color;

        IconView(Context c, int kind, int color) {
            super(c);
            this.kind = kind;
            this.color = color;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
        }

        @Override protected void onDraw(Canvas cv) {
            float w = getWidth(), h = getHeight(), cx = w / 2f, cy = h / 2f, r = Math.min(w, h) / 2f;
            p.setColor(color);
            if (kind == GEAR) {
                p.setStrokeWidth(r * 0.17f);
                cv.drawCircle(cx, cy, r * 0.50f, p);
                cv.drawCircle(cx, cy, r * 0.18f, p);
                p.setStrokeWidth(r * 0.22f);
                for (int i = 0; i < 8; i++) {
                    double a = i * Math.PI / 4.0;
                    float cs = (float) Math.cos(a), sn = (float) Math.sin(a);
                    cv.drawLine(cx + cs * r * 0.66f, cy + sn * r * 0.66f, cx + cs * r * 0.90f, cy + sn * r * 0.90f, p);
                }
            } else {
                p.setStrokeWidth(r * 0.18f);
                cv.drawLine(cx + r * 0.72f, cy, cx - r * 0.72f, cy, p);
                cv.drawLine(cx - r * 0.72f, cy, cx - r * 0.12f, cy - r * 0.62f, p);
                cv.drawLine(cx - r * 0.72f, cy, cx - r * 0.12f, cy + r * 0.62f, p);
            }
        }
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
    //  Navigateur / appli du site : detection, choix, ouverture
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

    /** PR.SOCIAL : une appli installee depuis le site (PWA) s'appelle « PR.SOCIAL » dans la liste des applications. */
    private String findSiteApp() {
        String key = prefs.isPr() ? "pr.social" : "turboabonnes";
        for (AppItem a : launcherApps()) {
            if (a.label.toLowerCase(Locale.ROOT).contains(key)) return a.pkg;
        }
        return null;
    }

    /** Memorise une appli pour le site choisi si on en trouve une sans ambiguite. Retourne vrai si elle est connue. */
    private boolean ensureBrowser() {
        String cur = prefs.browserPkg();
        String site = findSiteApp();
        if (!prefs.browserManual()) {
            // PR.SOCIAL = appli PWA ; TurboAbonnes = navigateur (jamais la PWA PR) : on corrige une ancienne memorisation melangee
            if (prefs.isPr() && site != null && !site.equals(cur)) { prefs.setBrowserPkg(site); return true; }
            if (!prefs.isPr() && cur.startsWith("org.chromium.webapk")) { prefs.setBrowserPkg(""); cur = ""; }
        }
        if (canLaunch(cur)) return true;
        if (site != null) { prefs.setBrowserPkg(site); return true; }
        for (String k : KNOWN_BROWSERS) {
            if (canLaunch(k)) { prefs.setBrowserPkg(k); return true; }
        }
        try {
            Intent v = new Intent(Intent.ACTION_VIEW,
                    Uri.parse(prefs.isPr() ? "https://pr.social/" : "https://app.turboabonnes.com/tasks"));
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
                .setTitle("Application où " + prefs.siteName() + " est ouvert")
                .setItems(labels, (d, which) -> {
                    prefs.setBrowserPkg(apps.get(which).pkg);
                    prefs.setBrowserManual(true);
                    refresh();
                    if (then != null) then.run();
                })
                .setNegativeButton("Annuler", null)
                .show();
    }

    /** Ouvre le navigateur (retombe sur le choix manuel si aucun n'est connu). */
    private void withBrowser(final Runnable after) {
        if (!ensureBrowser()) {
            toast("Application non détectée : choisissez-la dans la liste");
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
        boolean pr = prefs.isPr();
        styleModes();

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
        String where = bp.isEmpty() ? "pas encore choisie" : appLabel(bp);
        tvBrowser.setText(prefs.siteName() + " · application : " + where + " · vitesse : " + Prefs.speedName(prefs.speed()));
        if (tvBrowserSet != null) {
            tvBrowserSet.setText(prefs.siteName() + " s'ouvre dans : " + (bp.isEmpty() ? "pas encore choisie" : appLabel(bp) + "\n" + bp)
                    + (pr ? "\nAstuce : si PR.SOCIAL est installé comme appli (PWA), choisissez-la ici." : ""));
        }

        tvStatus.setText(running ? TurboBotService.status : (enabled ? TurboBotService.status : "Inactif"));
        int pc = c(running ? R.color.green : R.color.amber);
        if (pc != pillColor) {
            pillColor = pc;
            tvStatus.setTextColor(pc);
            tvStatus.setBackground(rounded(alpha(pc, 0x22), 12, alpha(pc, 0x66), 1));
        }

        // etapes + dernieres actions
        int ph = running ? TurboBotService.phase : -1;
        int accent = c(pr ? R.color.orange : R.color.cyan);
        for (int i = 0; i < 5; i++) {
            TextView t = stepChips[i];
            GradientDrawable g = (GradientDrawable) t.getBackground();
            if (i == ph) { g.setColor(accent); t.setTextColor(c(R.color.ink)); }
            else if (ph >= 0 && i < ph) { g.setColor(alpha(c(R.color.green), 0x44)); t.setTextColor(c(R.color.green)); }
            else { g.setColor(0x221F2B4D); t.setTextColor(c(R.color.muted)); }
        }
        if (running) {
            String[] ev = TurboBotService.recentEvents();
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < ev.length && i < 3; i++) {
                if (i > 0) sb.append('\n');
                sb.append(i == 0 ? "› " : "  ").append(ev[i]);
            }
            tvEvents.setText(sb.toString());
            tvEvents.setVisibility(View.VISIBLE);
        } else {
            tvEvents.setText("");
            tvEvents.setVisibility(View.GONE);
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

        int st = (running ? 1 : 0) + (pr ? 2 : 0);
        if (st != toggleState) {
            toggleState = st;
            stylePower(running);
        }
        if (logCard != null && logCard.getVisibility() == View.VISIBLE) tvLog.setText(TurboBotService.logText());
    }

    /** Bouton POWER : vert/cyan au repos, rouge/rose en marche. */
    private void stylePower(boolean running) {
        power.setOn(running, c(running ? R.color.red : R.color.green), c(running ? R.color.pink : R.color.cyan));
        tvPowerLabel.setText(running ? "DÉSACTIVER LA TÂCHE" : "ACTIVER LA TÂCHE");
        tvPowerLabel.setTextColor(c(running ? R.color.pink : R.color.green));
        tvPowerLabel.setShadowLayer(dp(10), 0, 0, c(running ? R.color.red : R.color.green));
        tvPowerHint.setText(running
                ? "Le robot travaille sur " + prefs.siteName() + ". Touchez pour arrêter."
                : "Ouvrez " + prefs.siteName() + " sur la page « Tâches », puis touchez le bouton.");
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
        if (!saveSettings()) {
            openSettings();
            return;
        }
        withBrowser(new Runnable() {
            @Override public void run() {
                if (!TurboBotService.startBot()) {
                    toast("Impossible de démarrer la tâche");
                    return;
                }
                if (!openBrowser()) {
                    TurboBotService.stopBot("ouverture de l'application impossible");
                    toast("Ouverture impossible : choisissez l'application à nouveau");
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
        toast("Ouverture de l'application : dump dans 6 s");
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

    /** A la fermeture du panneau : enregistre si les valeurs sont valides (sans message d'erreur). */
    private void saveSettingsQuiet() {
        try {
            double a = num("max_day"), b = num("min_gap"), cc = num("max_gap"), d = num("pause_every"), e = num("pause_min"), f = num("pause_max");
            if (Double.isNaN(a) || Double.isNaN(b) || Double.isNaN(cc) || Double.isNaN(d) || Double.isNaN(e) || Double.isNaN(f)) return;
            if (a < 0 || a > 100000 || b < 1 || b > 3600 || cc < b || cc > 7200 || d < 0 || d > 10000 || e < 1 || e > 3600 || f < e || f > 7200) return;
            prefs.save((int) Math.round(a), (int) Math.round(b), (int) Math.round(cc), (int) Math.round(d), (int) Math.round(e), (int) Math.round(f));
        } catch (Throwable ignored) { }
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
