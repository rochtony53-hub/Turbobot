package mg.turbobot;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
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
    private static final Typeface GX = Typeface.create("sans-serif-condensed", Typeface.NORMAL);
    private static final Typeface GX_BOLD = Typeface.create("sans-serif-condensed", Typeface.BOLD);

    private Prefs prefs;
    private LicenseManager license;
    private ScrollView scroll;
    private View licenseCardView;
    private TextView tvLicStatus, tvLicInfo, tvDevice;
    private EditText etToken;
    // Contact de l'administrateur : WhatsApp par numero (sans le « + »), Telegram par nom d'utilisateur
    private static final String CONTACT_NUMBER = "261386610309";
    private static final String TELEGRAM_USER = "afreebotelegram";
    private final Handler ui = new Handler(Looper.getMainLooper());

    // ecran principal
    private TextView tvAccess, tvBrowser, tvStatus, tvCounters, tvPowerLabel, tvPowerHint, tvEvents;
    private TextView tvDone, tvToday, tvTime, capDone, capToday, capTime, statsTv;
    private final TextView[] stepChips = new TextView[5];
    private LinearLayout modeTurbo, modePr;
    // v1.10.55 : Navigateurs intégrés 1 à 4 (défaut) ou Ancien mode (5)
    private NavPanel navPanel;
    private LinearLayout modeNav, modeOld;
    private View siteSelectorView, stateCardView;
    private int lastSwitchStyled = -1;
    private GxViews.PowerButton power;
    private View fabView, fab2View;
    private ImageView logo;
    private ObjectAnimator floatAnim;
    private static final boolean ANIMATE_LOGO = false;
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
        prefs = new Prefs(this);
        light = prefs.uiLight();                         // v1.10.41 : mode clair par defaut
        setTheme(light ? R.style.AppThemeLight : R.style.AppTheme);
        super.onCreate(savedInstanceState);
        license = new LicenseManager(this);
        setContentView(buildUi());
        if (light && Build.VERSION.SDK_INT >= 26) {
            try { getWindow().getDecorView().setSystemUiVisibility(getWindow().getDecorView().getSystemUiVisibility() | 0x10); } catch (Throwable ignored) { }   // icones sombres sur la barre du bas
        }
        refresh();
        if (reopenSettings) {
            reopenSettings = false;
            ui.post(new Runnable() { @Override public void run() { openSettings(); } });
        }
    }

    private boolean light;
    private static boolean reopenSettings;

    @Override
    protected void onResume() {
        super.onResume();
        if (navPanel != null) navPanel.onResume();
        refresh();
        ui.removeCallbacks(refresher);
        ui.postDelayed(refresher, 600);
        startFloat();
        try { UpdateManager.check(this, false, updChanged); } catch (Throwable ignored) { }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (navPanel != null) navPanel.onPause();
        ui.removeCallbacks(refresher);
        stopFloat();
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
        if (logo == null || !ANIMATE_LOGO) return;        // v1.10.41 : logo FIXE (plus de flottement)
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
        int v = getColor(colorRes);
        if (!light) return v;
        // palette du mode clair (les couleurs vives restent, celles qui n'ont plus de contraste sur fond clair sont assombries)
        if (colorRes == R.color.bg) return getColor(R.color.bg_light);
        if (colorRes == R.color.text) return getColor(R.color.text_light);
        if (colorRes == R.color.muted) return getColor(R.color.muted_light);
        if (colorRes == R.color.field) return 0xFFF1F3FA;       // v1.10.43 : fond des cases de saisie (jeton, valeurs) CLAIR en mode clair (avant : reste noir, texte noir = illisible)
        if (colorRes == R.color.border) return 0xFFB4BBD2;
        if (colorRes == R.color.green) return 0xFF0B9B5E;
        if (colorRes == R.color.amber) return 0xFFB86E00;
        if (colorRes == R.color.violet) return 0xFF7B3FE0;
        if (colorRes == R.color.orange) return 0xFFE06400;
        return v;
    }

    /** Couleurs « panneau » selon le mode (clair / sombre). */
    private int cCard() { return light ? 0xFFFFFFFF : 0xFF222222; }
    private int cTile() { return light ? 0xFFEEF0F8 : 0xFF161616; }
    private int cChip() { return light ? 0xFFE4E8F2 : 0xFF2E2E2E; }
    private int cBar() { return light ? 0xFFFFFFFF : 0xFF1E1E1E; }
    private int cGhost() { return light ? 0xFFE3E6F0 : 0xFF343434; }
    private int cGhostText() { return light ? 0xFF3A3F55 : 0xFFD9C79A; }
    /** Fond teinte d'une couleur d'accent (sombre : tres fonce ; clair : tres pale) et la couleur du texte qui va dessus. */
    private int tintBg(int accent, float dark) { return light ? shade(accent, 0.84f) : shade(accent, dark); }
    private int tintFg(int accent) { return light ? shade(accent, -0.30f) : accent; }
    private void glowText(TextView t, int radiusPx, int color) { if (!light) t.setShadowLayer(radiusPx, 0, 0, color); }

    // =====================================================================
    //  Construction de l'interface
    // =====================================================================

    private View buildUi() {
        rootFrame = new FrameLayout(this);
        rootFrame.setBackgroundColor(c(R.color.bg));
        addAppBackground(rootFrame);

        // ---------- ecran principal ----------
        ScrollView sv = new ScrollView(this);
        scroll = sv;
        sv.setFillViewport(false);
        sv.setVerticalScrollBarEnabled(false);
        sv.setVerticalFadingEdgeEnabled(false);       // v1.10.29 : plus de voile qui « delave » le texte en bas de l'ecran

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(20), dp(16), dp(110));
        root.setClipChildren(false);
        sv.addView(root, new ViewGroup.LayoutParams(MATCH, WRAP));

        root.addView(buildHeader());
        root.addView(buildModeSwitch());
        siteSelectorView = buildModeSelector();
        root.addView(siteSelectorView);
        root.addView(buildPowerZone());
        navPanel = new NavPanel(this, license);
        root.addView(navPanel.view());
        stateCardView = buildStateCard();
        root.addView(stateCardView);
        licenseCardView = buildLicenseCard();
        root.addView(licenseCardView);
        rootFrame.addView(sv, new FrameLayout.LayoutParams(MATCH, MATCH));

        // ---------- bouton flottant Parametres (engrenage, en bas a gauche comme AfreeBot) ----------
        GxViews.GearButton fab = new GxViews.GearButton(this);
        fab.setContentDescription("Paramètres");
        fab.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                openSettings();
            }
        });
        FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(dp(58), dp(58), Gravity.BOTTOM | Gravity.START);
        flp.leftMargin = dp(18);
        flp.bottomMargin = dp(22);
        rootFrame.addView(fab, flp);
        fabView = fab;

        // ---------- bouton flottant « multi-compte » (icone seule, en face de l'engrenage, en bas a droite) ----------
        GxViews.MultiButton multi = new GxViews.MultiButton(this);
        multi.setContentDescription("Navigateurs intégrés (multi-compte)");
        multi.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                try { startActivity(new Intent(MainActivity.this, WebBotsActivity.class)); } catch (Throwable t) { toast("Ouverture impossible"); }
            }
        });
        FrameLayout.LayoutParams mlp = new FrameLayout.LayoutParams(dp(58), dp(58), Gravity.BOTTOM | Gravity.END);
        mlp.rightMargin = dp(18);
        mlp.bottomMargin = dp(22);
        rootFrame.addView(multi, mlp);
        fab2View = multi;

        // ---------- panneau Parametres (au-dessus) ----------
        FrameLayout spWrap = new FrameLayout(this);
        spWrap.setBackgroundColor(c(R.color.bg));
        addAppBackground(spWrap);                                   // meme fond que l'accueil
        spWrap.addView(buildSettingsPanel(), new FrameLayout.LayoutParams(MATCH, MATCH));
        settingsPanel = spWrap;
        settingsPanel.setVisibility(View.GONE);
        rootFrame.addView(settingsPanel, new FrameLayout.LayoutParams(MATCH, MATCH));
        return rootFrame;
    }

    /** Fond de l'application (image fournie) + voile sombre pour garder les cartes lisibles : le meme sur l'accueil et les parametres. */
    private void addAppBackground(FrameLayout f) {
        try {
            ImageView bgImg = new ImageView(this);
            bgImg.setImageResource(R.drawable.bg_app);
            bgImg.setScaleType(ImageView.ScaleType.CENTER_CROP);
            f.addView(bgImg, new FrameLayout.LayoutParams(MATCH, MATCH));
            View dim = new View(this);
            dim.setBackgroundColor(light ? 0xEFF3F4FA : 0xC20A0A0F);
            f.addView(dim, new FrameLayout.LayoutParams(MATCH, MATCH));
        } catch (Throwable ignored) { }
    }

    /** Panneau « argile 3D » gamer : coins coupes + epaisseur. */
    private Drawable clayCut(int base, int cutDp, int depthDp) {
        return new GxViews.ClayCutDrawable(base, dp(cutDp), dp(depthDp));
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
        logo.setContentDescription("OneSpace TurboPR");
        row.addView(logo, new LinearLayout.LayoutParams(dp(40), dp(40)));       // v1.10.41 : logo petit

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        TextView title = text("TURBOPR", 30, R.color.text, true);
        title.setLetterSpacing(0.16f);
        glowText(title, dp(12), c(R.color.cyan));
        TextView sub = text("ABONNER · LIKER · TURBOABONNES & PR.SOCIAL " + versionName().toUpperCase(Locale.ROOT), 11, R.color.cyan, true);
        sub.setLetterSpacing(0.12f);
        sub.setPadding(0, dp(2), 0, 0);
        col.addView(title);
        col.addView(sub);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, WRAP, 1f);
        clp.leftMargin = dp(12);
        row.addView(col, clp);
        return row;
    }

    /** Deux grosses tuiles : TURBO (cyan) / PR.SOCIAL (orange). */
    /** v1.10.55 : « Navigateurs 1–4 » (arrière-plan, étapes de chacun) ou « Ancien mode » (5e option : l'ancien flux, inchangé). */
    private View buildModeSwitch() {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        TextView cap = text("MODE DE TRAVAIL", 11, R.color.muted, true);
        cap.setLetterSpacing(0.12f);
        cap.setPadding(dp(4), 0, 0, dp(6));
        wrap.addView(cap);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        modeNav = switchTile("NAVIGATEURS", "1 à 4 · arrière-plan", false);
        modeOld = switchTile("ANCIEN MODE", "5 · curseur, appli du site", true);
        LinearLayout.LayoutParams a = new LinearLayout.LayoutParams(0, WRAP, 1f);
        a.rightMargin = dp(6);
        LinearLayout.LayoutParams b = new LinearLayout.LayoutParams(0, WRAP, 1f);
        b.leftMargin = dp(6);
        row.addView(modeNav, a);
        row.addView(modeOld, b);
        wrap.addView(row);
        LinearLayout.LayoutParams wl = new LinearLayout.LayoutParams(MATCH, WRAP);
        wl.bottomMargin = dp(8);
        wrap.setLayoutParams(wl);
        return wrap;
    }

    private LinearLayout switchTile(String title, String sub, final boolean old) {
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setGravity(Gravity.CENTER);
        TextView a = text(title, 14, R.color.text, true);
        a.setGravity(Gravity.CENTER);
        a.setLetterSpacing(0.08f);
        TextView b = text(sub, 10, R.color.muted, false);
        b.setGravity(Gravity.CENTER);
        t.addView(a);
        t.addView(b);
        t.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (navPanel.anyAlive() || TurboBotService.isRunning()) { toast("Désactivez d'abord la tâche pour changer de mode"); return; }
                if (prefs.mode5() != old) {
                    v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                    prefs.setMode5(old);
                    toggleState = -1;
                    lastModeStyled = -1;
                    lastSwitchStyled = -1;
                    refresh();
                }
            }
        });
        return t;
    }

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
        try {
            Drawable ic = getResources().getDrawable(Prefs.SITE_PR.equals(site) ? R.drawable.ic_site_pr : R.drawable.ic_site_turbo, getTheme());
            ic.setBounds(0, 0, dp(46), dp(46));
            a.setCompoundDrawables(null, ic, null, null);
            a.setCompoundDrawablePadding(dp(6));
        } catch (Throwable ignored) { }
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

    /** Eclaircit (f > 0) ou assombrit (f < 0) une couleur opaque. */
    private int shade(int color, float f) {
        int r = (color >> 16) & 0xFF, g = (color >> 8) & 0xFF, b = color & 0xFF;
        if (f >= 0) { r += (int) ((255 - r) * f); g += (int) ((255 - g) * f); b += (int) ((255 - b) * f); }
        else { r = (int) (r * (1 + f)); g = (int) (g * (1 + f)); b = (int) (b * (1 + f)); }
        return 0xFF000000 | (Math.max(0, Math.min(255, r)) << 16) | (Math.max(0, Math.min(255, g)) << 8) | Math.max(0, Math.min(255, b));
    }

    /** Tuile « argile 3D » : opaque, colorée, avec épaisseur (ombre dure dessous) et reflet en haut. */
    private Drawable clay(int base, int radiusDp, boolean pressedLook) {
        int depth = dp(pressedLook ? 3 : 7);
        GradientDrawable shadow = new GradientDrawable();
        shadow.setColor(shade(base, -0.45f));
        shadow.setCornerRadius(dp(radiusDp));
        GradientDrawable body = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{shade(base, 0.28f), base, shade(base, -0.12f)});
        body.setCornerRadius(dp(radiusDp));
        body.setStroke(dp(1), shade(base, 0.45f));
        GradientDrawable gloss = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x66FFFFFF, 0x00FFFFFF});
        gloss.setCornerRadius(dp(radiusDp));
        android.graphics.drawable.LayerDrawable ld = new android.graphics.drawable.LayerDrawable(new Drawable[]{shadow, body, gloss});
        ld.setLayerInset(0, 0, depth, 0, 0);
        ld.setLayerInset(1, 0, 0, 0, depth);
        ld.setLayerInset(2, dp(5), dp(3), dp(5), depth + dp(26));
        return ld;
    }

    private void styleTile(LinearLayout t, boolean selected, int c1, int c2, boolean locked) {
        TextView a = (TextView) t.getChildAt(0);
        TextView b = (TextView) t.getChildAt(1);
        int base = selected ? c1 : shade(c1, -0.38f);       // choisie : couleur vive ; l'autre : même couleur, plus sombre (jamais transparente)
        t.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), clayCut(base, 16, selected ? 7 : 3), null));
        t.setPadding(dp(8), dp(14), dp(8), dp(selected ? 19 : 17));
        a.setTextColor(0xFFFFFFFF);
        a.setShadowLayer(dp(2), 0, dp(1), shade(base, -0.6f));
        b.setTextColor(selected ? 0xFFFFFFFF : 0xFFE6E6E6);
        if (selected) glow(t, c1); else t.setElevation(0f);
        t.setAlpha(locked && !selected ? 0.8f : 1f);
    }

    /** Zone centrale : gros bouton POWER. */
    private View buildPowerZone() {
        LinearLayout z = new LinearLayout(this);
        z.setOrientation(LinearLayout.VERTICAL);
        z.setGravity(Gravity.CENTER_HORIZONTAL);
        z.setPadding(0, dp(10), 0, dp(10));

        power = new GxViews.PowerButton(this);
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
            t.setBackground(clayCut(cChip(), 7, 3));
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
        panel.setClickable(true);   // ne laisse pas passer les touches vers l'ecran principal

        // barre du haut
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(8), dp(14), dp(16), dp(10) + dp(6));
        bar.setBackground(clayCut(cBar(), 14, 6));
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
        glowText(t, dp(8), c(R.color.violet));
        tc.addView(t);
        tc.addView(text("Réglages du robot", 12, R.color.muted, false));
        bar.addView(tc, new LinearLayout.LayoutParams(0, WRAP, 1f));
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(MATCH, WRAP);
        barLp.setMargins(dp(10), dp(8), dp(10), dp(4));
        panel.addView(bar, barLp);

        ScrollView sv = new ScrollView(this);
        sv.setVerticalScrollBarEnabled(false);
        sv.setVerticalFadingEdgeEnabled(false);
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
        root.addView(buildUpdateCard());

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
        hud.addView(text("Tout est dans le panneau : pause, ×N vitesse (Prudent à Ultra Pro, en direct) et ARRÊT. Glissez le panneau où vous voulez ; il s'écarte seul s'il gêne un appui du robot.", 11, R.color.muted, false));
        LinearLayout crow = new LinearLayout(this);
        crow.setOrientation(LinearLayout.HORIZONTAL);
        crow.setGravity(Gravity.CENTER_VERTICAL);
        crow.setPadding(0, dp(10), 0, 0);
        TextView ctx = text("Curseur souris visible : une flèche glisse vers chaque appui du robot et « clique ».", 12, R.color.muted, false);
        crow.addView(ctx, new LinearLayout.LayoutParams(0, WRAP, 1f));
        Switch csw = new Switch(this);
        csw.setChecked(prefs.cursor());
        int[][] cst = {{android.R.attr.state_checked}, {}};
        csw.setThumbTintList(new ColorStateList(cst, new int[]{c(R.color.cyan), c(R.color.muted)}));
        csw.setTrackTintList(new ColorStateList(cst, new int[]{alpha(c(R.color.cyan), 0x77), alpha(c(R.color.muted), 0x55)}));
        csw.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(android.widget.CompoundButton b, boolean on) { prefs.setCursor(on); }
        });
        LinearLayout.LayoutParams cswl = new LinearLayout.LayoutParams(WRAP, WRAP);
        cswl.leftMargin = dp(10);
        crow.addView(csw, cswl);
        hud.addView(crow);
        hud.addView(outlineButton("Remettre le bloc flottant en haut", R.color.cyan, new View.OnClickListener() {
            @Override public void onClick(View v) { prefs.resetDock(); toast("Position remise : prise en compte à la prochaine activation"); }
        }));
        root.addView(hud);

        // ----- Protection du compte -----
        LinearLayout prot = card();
        prot.addView(sectionTitle("Protection du compte Instagram", R.color.violet));
        addField(prot, "max_hour", "Limite de tâches par heure (0 = illimité) : pause puis reprise automatique", String.valueOf(prefs.maxPerHour()), false);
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

        // ----- Commentaires Instagram (taches « Commenter ») -----
        LinearLayout cm = card();
        cm.addView(sectionTitle("Commentaires Instagram", R.color.pink));
        TextView cml = text("Un commentaire par ligne : le robot en colle un au hasard sur les tâches « Commenter ». Vide = ces tâches sont ignorées. Positif ou neutre, sans lien.", 12, R.color.muted, false);
        cml.setPadding(0, 0, 0, dp(6));
        cm.addView(cml);
        final EditText cme = new EditText(this);
        cme.setText(prefs.comments());
        cme.setTextColor(c(R.color.text));
        cme.setHintTextColor(c(R.color.muted));
        cme.setHint("Super contenu !\nTrès beau 👌\nMerci pour le partage");
        cme.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        cme.setMinLines(4);
        cme.setGravity(Gravity.TOP | Gravity.START);
        cme.setBackground(rounded(c(R.color.field), 12, c(R.color.border), 1));
        cme.setPadding(dp(14), dp(11), dp(14), dp(11));
        cme.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence x, int a1, int b1, int c1) { }
            @Override public void onTextChanged(CharSequence x, int a1, int b1, int c1) { }
            @Override public void afterTextChanged(android.text.Editable e) { prefs.setComments(e.toString()); }
        });
        cm.addView(cme, new LinearLayout.LayoutParams(MATCH, WRAP));
        cm.addView(outlineButton("Charger 35 commentaires anglais (modèle)", R.color.cyan, new View.OnClickListener() {
            @Override public void onClick(View v) { cme.setText(Prefs.SAMPLE_COMMENTS); toast("35 commentaires chargés : modifiez-les à votre goût"); }
        }));
        cm.addView(ghostButton("Vider la liste (les tâches « Commenter » seront ignorées)", new View.OnClickListener() {
            @Override public void onClick(View v) { cme.setText(""); }
        }));
        root.addView(cm);

        // ----- Reseaux des taches (PR.SOCIAL et TurboAbonnes) : Instagram + TikTok coches par defaut -----
        LinearLayout nc = card();
        nc.addView(sectionTitle("Réseaux des tâches", R.color.blue));
        nc.addView(text("Le robot fait les réseaux cochés, et seulement « Abonnement » et « J'aime ». Jamais de partage ni de commentaire.", 11, R.color.muted, false));
        View rowIg = switchRow("Instagram", prefs.netIg(), new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(android.widget.CompoundButton b, boolean on) {
                if (!on && !prefs.netTt() && !prefs.netX() && !prefs.netFb()) { b.setChecked(true); toast("Au moins un réseau doit rester coché"); return; }
                prefs.setNetIg(on);
            }
        });
        View rowTt = switchRow("TikTok", prefs.netTt(), new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(android.widget.CompoundButton b, boolean on) {
                if (!on && !prefs.netIg() && !prefs.netX() && !prefs.netFb()) { b.setChecked(true); toast("Au moins un réseau doit rester coché"); return; }
                prefs.setNetTt(on);
            }
        });
        View rowX = switchRow("X (Twitter) : PR.SOCIAL, Abonnement + J'aime", prefs.netX(), new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(android.widget.CompoundButton b, boolean on) {
                if (!on && !prefs.netIg() && !prefs.netTt() && !prefs.netFb()) { b.setChecked(true); toast("Au moins un réseau doit rester coché"); return; }
                prefs.setNetX(on);
            }
        });
        View rowFb = switchRow("Facebook : TurboAbonnes, S'abonner (avec capture)", prefs.netFb(), new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(android.widget.CompoundButton b, boolean on) {
                if (!on && !prefs.netIg() && !prefs.netTt() && !prefs.netX()) { b.setChecked(true); toast("Au moins un réseau doit rester coché"); return; }
                prefs.setNetFb(on);
            }
        });
        nc.addView(rowIg);
        nc.addView(rowTt);
        nc.addView(rowX);
        nc.addView(switchRow("X : « Commenter » (copier, répondre, capture) : PR.SOCIAL", prefs.xComment(), new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(android.widget.CompoundButton b, boolean on) { prefs.setXComment(on); }
        }));
        nc.addView(rowFb);
        root.addView(nc);

        // ----- Outils : notifications, mode test, statistiques -----
        LinearLayout tl = card();
        tl.addView(sectionTitle("Outils", R.color.cyan));
        tl.addView(switchRow("Mode clair (décoché : mode sombre). L'écran se recharge.", prefs.uiLight(), new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(android.widget.CompoundButton b, boolean on) {
                if (on == prefs.uiLight()) return;
                prefs.setUiLight(on);
                reopenSettings = true;
                recreate();
            }
        }));
        tl.addView(switchRow("Notifications : arrêt du robot, plus de tâche pendant 10 min, mode test.", prefs.notif(), new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(android.widget.CompoundButton b, boolean on) {
                prefs.setNotif(on);
                if (on && Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 77);
                }
            }
        }));
        tl.addView(switchRow("Ne pas déranger pendant le robot (plus de bannières WhatsApp / appels dans les captures ; alarmes gardées). Android demande une autorisation une fois.", prefs.dnd(), new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(android.widget.CompoundButton b, boolean on) {
                prefs.setDnd(on);
                if (on && Build.VERSION.SDK_INT >= 23) {
                    try {
                        android.app.NotificationManager nm = (android.app.NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
                        if (nm != null && !nm.isNotificationPolicyAccessGranted()) {
                            toast("Autorisez TurboPR dans « Ne pas déranger »");
                            startActivity(new Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS));
                        }
                    } catch (Throwable t) { toast("Réglages indisponibles"); }
                }
            }
        }));
        tl.addView(switchRow("Mode test : le robot s'arrête juste avant d'envoyer (commentaire collé, capture jointe, « Vérifier »). Pour vérifier un flux sans rien valider.", prefs.testMode(), new android.widget.CompoundButton.OnCheckedChangeListener() {
            @Override public void onCheckedChanged(android.widget.CompoundButton b, boolean on) { prefs.setTestMode(on); }
        }));
        tl.addView(text("Dump automatique : à chaque annulation ou arrêt, l'écran et le journal sont enregistrés. Utilisez « Partager le dernier dump ».", 11, R.color.muted, false));
        TextView stTitle = text("Statistiques (7 derniers jours, site choisi)", 12, R.color.text, true);
        stTitle.setPadding(0, dp(12), 0, dp(4));
        tl.addView(stTitle);
        statsTv = text(prefs.statsText(), 11, R.color.muted, false);
        tl.addView(statsTv);
        root.addView(tl);

        // ----- Application / navigateur -----
        LinearLayout app = card();
        app.addView(sectionTitle("Application du site", R.color.cyan));
        tvBrowserSet = text("", 12, R.color.muted, false);
        app.addView(tvBrowserSet);
        btnPick = outlineButton("Choisir l'application (navigateur ou appli du site)", R.color.cyan, new View.OnClickListener() {
            @Override public void onClick(View v) { pickBrowser(null); }
        });
        app.addView(btnPick);
        btnWebOpen = outlineButton("Ouvrir TurboAbonnes (WebView) : connexion", R.color.cyan, new View.OnClickListener() {
            @Override public void onClick(View v) {
                try { startActivity(new Intent(MainActivity.this, TurboWebActivity.class)); } catch (Throwable t) { toast("Ouverture impossible"); }
            }
        });
        app.addView(btnWebOpen);
        btnWebToggle = outlineButton("Mode WebView", R.color.cyan, new View.OnClickListener() {
            @Override public void onClick(View v) {
                prefs.setTurboWeb(!prefs.turboWeb());
                refresh();
            }
        });
        app.addView(btnWebToggle);
        root.addView(app);

        // ----- Outils -----
        LinearLayout actions = card();
        actions.addView(sectionTitle("Outils", R.color.blue));
        actions.addView(outlineButton("Activer l'accessibilité", R.color.blue, new View.OnClickListener() {
            @Override public void onClick(View v) { showAccessibilityDialog(); }
        }));
        btnBattery = outlineButton(batteryLabel(), R.color.blue, new View.OnClickListener() {
            @Override public void onClick(View v) { openBatterySettings(); }
        });
        actions.addView(btnBattery);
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

        TextView foot = text("TurboPR " + versionName() + " · Aucune donnée personnelle n'est envoyée : seule l'heure en ligne est lue pour vérifier la licence.",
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
                b.setBackground(ripple(clayCut(accent, 10, 5), 10));
                b.setElevation(0f);
            } else {
                b.setTextColor(tintFg(accent));
                b.setBackground(ripple(clayCut(tintBg(accent, -0.62f), 10, 3), 10));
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
        if (fabView != null) fabView.setVisibility(View.GONE);
        if (fab2View != null) fab2View.setVisibility(View.GONE);
        refresh();
        settingsPanel.setVisibility(View.VISIBLE);
        settingsPanel.setTranslationX(rootFrame.getWidth() > 0 ? rootFrame.getWidth() : dp(400));
        settingsPanel.animate().translationX(0f).setDuration(220).setInterpolator(new AccelerateDecelerateInterpolator()).start();
    }

    private void closeSettings() {
        if (!settingsOpen) return;
        settingsOpen = false;
        if (fabView != null) fabView.setVisibility(View.VISIBLE);
        if (fab2View != null) fab2View.setVisibility(View.VISIBLE);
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

    // ---------- Mise a jour en ligne (v1.11.0) ----------

    private TextView tvUpd;
    private Button btnUpdCheck, btnUpdInstall;
    private AlertDialog updDialog;

    private final Runnable updChanged = new Runnable() {
        @Override public void run() {
            try {
                updateUpdateCard();
                maybePromptUpdate();
            } catch (Throwable ignored) { }
        }
    };

    private View buildUpdateCard() {
        LinearLayout card = card();
        card.addView(sectionTitle("Mise à jour", R.color.cyan));
        tvUpd = text("", 13, R.color.text, false);
        tvUpd.setPadding(0, 0, 0, dp(4));
        card.addView(tvUpd, new LinearLayout.LayoutParams(MATCH, WRAP));
        btnUpdInstall = primaryButton("Télécharger et installer", R.color.violet, R.color.blue, new View.OnClickListener() {
            @Override public void onClick(View v) { UpdateManager.downloadAndInstall(MainActivity.this, updChanged); }
        });
        card.addView(btnUpdInstall);
        btnUpdCheck = outlineButton("Vérifier les mises à jour", R.color.cyan, new View.OnClickListener() {
            @Override public void onClick(View v) { UpdateManager.check(MainActivity.this, true, updChanged); }
        });
        card.addView(btnUpdCheck);
        updateUpdateCard();
        return card;
    }

    private String updateText() {
        UpdateLogic.Manifest m = UpdateManager.manifest;
        String cur = versionName();
        switch (UpdateManager.phase) {
            case UpdateManager.CHECKING:
                return "Vérification en cours…";
            case UpdateManager.UPTODATE:
                return "Vous avez la dernière version (" + cur + ").";
            case UpdateManager.AVAILABLE:
                return m == null ? cur : "Nouvelle version disponible : " + m.versionName
                        + (m.notes.isEmpty() ? "" : "\n" + m.notes);
            case UpdateManager.DOWNLOADING:
                return "Téléchargement… " + UpdateManager.percent + " %";
            case UpdateManager.INSTALLING:
                return "Installation : confirmez si Android vous le demande. L'application va se relancer.";
            case UpdateManager.ERROR:
                switch (UpdateManager.error) {
                    case UpdateManager.E_NET: return "Pas de connexion ou serveur injoignable. Réessayez plus tard.";
                    case UpdateManager.E_BAD: return "Mise à jour refusée : fichier non signé ou invalide.";
                    case UpdateManager.E_NOKEY: return "Clé de vérification absente dans cette application.";
                    case UpdateManager.E_HASH: return "Fichier téléchargé incorrect : installation annulée.";
                    case UpdateManager.E_PERM: return "Autorisez « Installer des applis inconnues » pour TurboBot, puis revenez et touchez à nouveau le bouton.";
                    case UpdateManager.E_INSTALL: return "Installation impossible : " + UpdateManager.detail;
                    default: return "Téléchargement impossible. Réessayez.";
                }
            default:
                return "Version installée : " + cur;
        }
    }

    private void updateUpdateCard() {
        if (tvUpd == null) return;
        tvUpd.setText(updateText());
        int ph = UpdateManager.phase;
        boolean canInstall = UpdateManager.manifest != null
                && (ph == UpdateManager.AVAILABLE || ph == UpdateManager.INSTALLING
                || (ph == UpdateManager.ERROR && UpdateManager.error != UpdateManager.E_NOKEY && UpdateManager.error != UpdateManager.E_BAD));
        btnUpdInstall.setVisibility(canInstall ? View.VISIBLE : View.GONE);
        boolean busy = ph == UpdateManager.CHECKING || ph == UpdateManager.DOWNLOADING;
        btnUpdCheck.setEnabled(!busy);
        btnUpdInstall.setEnabled(ph != UpdateManager.DOWNLOADING);
    }

    /** Propose la mise a jour une fois par version (le bouton reste dans les Parametres). */
    private void maybePromptUpdate() {
        UpdateLogic.Manifest m = UpdateManager.manifest;
        if (m == null || UpdateManager.phase != UpdateManager.AVAILABLE) return;
        if (isFinishing() || (updDialog != null && updDialog.isShowing())) return;
        if (UpdateManager.dismissedCode(this) == m.versionCode) return;
        final int code = m.versionCode;
        updDialog = new AlertDialog.Builder(this)
                .setTitle("Mise à jour disponible")
                .setMessage("TurboBot " + m.versionName + (m.notes.isEmpty() ? "" : "\n\n" + m.notes))
                .setPositiveButton("Installer", new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int w) { UpdateManager.downloadAndInstall(MainActivity.this, updChanged); }
                })
                .setNegativeButton("Plus tard", new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int w) { UpdateManager.dismiss(MainActivity.this, code); }
                })
                .show();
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
        t.setTypeface(bold ? GX_BOLD : GX);
        t.setLetterSpacing(bold ? 0.05f : 0.03f);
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

    /** Forme gamer a coins coupes (haut-gauche / bas-droit), comme AfreeBot. */
    private Drawable cut(int fill, int strokeColor, int strokeDp, int cutDp) {
        return new GxViews.CutDrawable(fill, fill, strokeColor, dp(strokeDp), dp(cutDp));
    }

    private Drawable cutGradient(int from, int to, int cutDp) {
        return new GxViews.CutDrawable(from, to, 0, 0f, dp(cutDp));
    }

    private Drawable ripple(Drawable content, int radiusDp) {
        Drawable mask = new GxViews.CutDrawable(0xFFFFFFFF, 0xFFFFFFFF, 0, 0f, dp(Math.min(radiusDp, 10)));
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
        TextView st = text(s, 15, R.color.text, true);
        st.setAllCaps(true);
        st.setLetterSpacing(0.14f);
        row.addView(st);
        return row;
    }

    private View switchRow(String label, boolean on, android.widget.CompoundButton.OnCheckedChangeListener l) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(8), 0, dp(4));
        row.addView(text(label, 12, R.color.muted, false), new LinearLayout.LayoutParams(0, WRAP, 1f));
        Switch sw = new Switch(this);
        sw.setChecked(on);
        int[][] st = {{android.R.attr.state_checked}, {}};
        sw.setThumbTintList(new ColorStateList(st, new int[]{c(R.color.cyan), c(R.color.muted)}));
        sw.setTrackTintList(new ColorStateList(st, new int[]{alpha(c(R.color.cyan), 0x77), alpha(c(R.color.muted), 0x55)}));
        sw.setOnCheckedChangeListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(WRAP, WRAP);
        lp.leftMargin = dp(10);
        row.addView(sw, lp);
        return row;
    }

    private LinearLayout card() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(clayCut(cCard(), 16, 6));
        card.setPadding(dp(16), dp(16), dp(16), dp(16) + dp(6));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH, WRAP);
        lp.bottomMargin = dp(14);
        card.setLayoutParams(lp);
        return card;
    }

    private LinearLayout statTile(int accentRes, String caption, TextView[] refs) {
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setGravity(Gravity.CENTER);
        t.setBackground(clayCut(cTile(), 9, 4));
        t.setPadding(dp(6), dp(12), dp(6), dp(10) + dp(4));
        TextView v = text("0", 22, accentRes, true);
        v.setGravity(Gravity.CENTER);
        glowText(v, dp(6), c(accentRes));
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
        b.setAllCaps(true);
        b.setTypeface(GX_BOLD);
        b.setLetterSpacing(0.08f);
        b.setTextSize(14);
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
        b.setBackground(ripple(clayCut(c(fromRes), 10, 5), 10));
        b.setPadding(dp(16), dp(12), dp(16), dp(12) + dp(5));
        return b;
    }

    /** Bouton a contour neon, fond translucide. */
    private Button outlineButton(String label, int accentRes, View.OnClickListener l) {
        Button b = baseButton(label, l);
        int a = c(accentRes);
        b.setTextColor(light ? shade(a, -0.35f) : shade(a, 0.25f));
        b.setBackground(ripple(clayCut(tintBg(a, -0.62f), 10, 5), 10));
        b.setPadding(dp(16), dp(12), dp(16), dp(12) + dp(5));
        return b;
    }

    /** Icone vectorielle a gauche du texte d'un bouton (icones generiques, a remplacer par vos propres fichiers si besoin). */
    private Button withIcon(Button b, int res, int color) {
        try {
            Drawable d = getResources().getDrawable(res, getTheme()).mutate();
            d.setTint(color);
            d.setBounds(0, 0, dp(22), dp(22));
            b.setCompoundDrawables(d, null, null, null);
            b.setCompoundDrawablePadding(dp(10));
            b.setPadding(dp(18), b.getPaddingTop(), dp(18), b.getPaddingBottom());
        } catch (Throwable ignored) { }
        return b;
    }

    /** Bouton discret (action secondaire). */
    private Button ghostButton(String label, View.OnClickListener l) {
        Button b = baseButton(label, l);
        b.setTextColor(cGhostText());
        b.setBackground(ripple(clayCut(cGhost(), 10, 4), 10));
        b.setPadding(dp(16), dp(12), dp(16), dp(12) + dp(4));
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
                        + "2. Choisissez « TurboPR » dans les applications installées.\n"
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

    /** v1.10.29 : etat de l'optimisation batterie (le robot a besoin de tourner ecran allume, en arriere-plan). */
    private String batteryLabel() {
        boolean ok = false;
        try {
            android.os.PowerManager pm = (android.os.PowerManager) getSystemService(Context.POWER_SERVICE);
            ok = pm != null && Build.VERSION.SDK_INT >= 23 && pm.isIgnoringBatteryOptimizations(getPackageName());
        } catch (Throwable ignored) { }
        return ok ? "Batterie : arrière-plan autorisé ✓" : "Autoriser l'arrière-plan (batterie) : à faire";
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
            send.putExtra(Intent.EXTRA_SUBJECT, "TurboPR dump");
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
        String key = prefs.isPr() ? "prsocial" : "turboabonnes";
        for (AppItem a : launcherApps()) {
            if (a.label.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "").contains(key)) return a.pkg;
        }
        return null;
    }

    /** Memorise une appli pour le site choisi si on en trouve une sans ambiguite. Retourne vrai si elle est connue. */
    private boolean ensureBrowser() {
        if (!prefs.isPr() && prefs.turboWeb()) return true;       // v1.10.0 : TurboAbonnes s'ouvre dans la WebView de TurboPR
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

    private Button btnWebOpen, btnWebToggle, btnPick, btnBattery;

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
        if (!prefs.isPr() && prefs.turboWeb()) {
            try { startActivity(new Intent(this, TurboWebActivity.class)); return true; } catch (Throwable t) { return false; }
        }
        Intent launch = getPackageManager().getLaunchIntentForPackage(prefs.browserPkg());
        if (launch == null) return false;
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try { startActivity(launch); return true; } catch (Throwable t) { return false; }
    }

    // =====================================================================
    //  Etat
    // =====================================================================

    /** Montre l'ancien mode (site, état, étapes d'accessibilité) ou les navigateurs intégrés, et colore le sélecteur. */
    private void showOldMode(boolean old) {
        if (siteSelectorView != null) siteSelectorView.setVisibility(old ? View.VISIBLE : View.GONE);
        if (stateCardView != null) stateCardView.setVisibility(old ? View.VISIBLE : View.GONE);
        if (navPanel != null) navPanel.view().setVisibility(old ? View.GONE : View.VISIBLE);
        int key = old ? 1 : 0;
        if (key != lastSwitchStyled) {
            lastSwitchStyled = key;
            styleTile(modeNav, !old, c(R.color.amber), c(R.color.orange), false);
            styleTile(modeOld, old, c(R.color.violet), c(R.color.blue), false);
        }
    }

    /** Accueil en mode « Navigateurs » : cartes Nav 1..N avec leurs étapes, et gros bouton pour tous. */
    private void refreshNav() {
        showOldMode(false);
        navPanel.refresh();
        boolean run = navPanel.anyAlive();
        updateLicenseCard();
        int st = 8 + (run ? 1 : 0);
        if (st != toggleState) {
            toggleState = st;
            power.setOn(run);
            tvPowerLabel.setText(run ? "DÉSACTIVER LES NAVIGATEURS" : "ACTIVER LES NAVIGATEURS");
            tvPowerLabel.setTextColor(c(run ? R.color.pink : R.color.green));
            glowText(tvPowerLabel, dp(10), c(run ? R.color.red : R.color.green));
        }
        int n = navPanel.aliveCount();
        tvPowerHint.setText(run
                ? n + " navigateur" + (n > 1 ? "s" : "") + " en marche en arrière-plan · session " + navPanel.sessionTotal() + " · aujourd'hui " + navPanel.todayTotal() + ". Touchez pour tout arrêter."
                : "Connectez-vous une fois dans chaque navigateur (bouton « Connexion »), puis touchez le bouton : tous démarrent ensemble, sans l'appli du site.");
        if (logCard != null && logCard.getVisibility() == View.VISIBLE) tvLog.setText(TurboBotService.logText());
    }

    private void refresh() {
        ensureBrowserQuiet();
        try { if (btnBattery != null) btnBattery.setText(batteryLabel()); } catch (Throwable ignored) { }
        if (!prefs.mode5()) { refreshNav(); return; }
        showOldMode(true);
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
        boolean webMode = !pr && prefs.turboWeb();
        String where = webMode ? "WebView TurboPR" : (bp.isEmpty() ? "pas encore choisie" : appLabel(bp));
        tvBrowser.setText(webMode ? prefs.siteName() + " · vitesse : " + Prefs.speedName(prefs.speed())
                : prefs.siteName() + " · application : " + where + " · vitesse : " + Prefs.speedName(prefs.speed()));
        if (btnWebOpen != null) btnWebOpen.setVisibility(webMode ? View.VISIBLE : View.GONE);
        if (btnPick != null) btnPick.setVisibility(webMode ? View.GONE : View.VISIBLE);
        if (btnWebToggle != null) {
            btnWebToggle.setVisibility(pr ? View.GONE : View.VISIBLE);
            btnWebToggle.setText("Mode WebView : " + (prefs.turboWeb() ? "activé" : "désactivé") + " (toucher pour changer)");
        }
        if (tvBrowserSet != null) {
            tvBrowserSet.setVisibility(webMode ? View.GONE : View.VISIBLE);
            tvBrowserSet.setText(webMode ? ""
                    : prefs.siteName() + " s'ouvre dans : " + (bp.isEmpty() ? "pas encore choisie" : appLabel(bp) + "\n" + bp)
                    + (pr ? "\nAstuce : si PR.SOCIAL est installé comme appli (PWA), choisissez-la ici." : ""));
        }

        tvStatus.setText(running ? TurboBotService.status : (enabled ? TurboBotService.status : "Inactif"));
        int pc = c(running ? R.color.green : R.color.amber);
        if (pc != pillColor) {
            pillColor = pc;
            tvStatus.setTextColor(tintFg(pc));
            tvStatus.setBackground(clayCut(tintBg(pc, -0.72f), 12, 4));
        }

        // etapes + dernieres actions
        int ph = running ? TurboBotService.phase : -1;
        int accent = c(pr ? R.color.orange : R.color.cyan);
        for (int i = 0; i < 5; i++) {
            TextView t = stepChips[i];
            int chip = (i == ph) ? 1 : (ph >= 0 && i < ph ? 2 : 0);
            if (t.getTag() == null || ((Integer) t.getTag()) != chip + 10 * (pr ? 1 : 0)) {
                t.setTag(chip + 10 * (pr ? 1 : 0));
                if (chip == 1) { t.setBackground(clayCut(accent, 7, 3)); t.setTextColor(c(R.color.ink)); }
                else if (chip == 2) { t.setBackground(clayCut(tintBg(c(R.color.green), -0.55f), 7, 3)); t.setTextColor(tintFg(c(R.color.green))); }
                else { t.setBackground(clayCut(cChip(), 7, 3)); t.setTextColor(c(R.color.muted)); }
            }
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
        int capH = prefs.maxPerHour();
        tvCounters.setText("Total cumulé : " + prefs.total() + " tâches validées" + (capH > 0 ? "\nDernière heure : " + prefs.doneLastHour() + "/" + capH : ""));
        if (statsTv != null) statsTv.setText(prefs.statsText());

        updateLicenseCard();

        int st = (running ? 1 : 0) + (pr ? 2 : 0);
        if (st != toggleState) {
            toggleState = st;
            stylePower(running);
        }
        if (logCard != null && logCard.getVisibility() == View.VISIBLE) tvLog.setText(TurboBotService.logText());
    }

    /** Bouton POWER : vert/cyan au repos, rouge/rose en marche. */
    private void stylePower(boolean running) {
        power.setOn(running);
        tvPowerLabel.setText(running ? "DÉSACTIVER LA TÂCHE" : "ACTIVER LA TÂCHE");
        tvPowerLabel.setTextColor(c(running ? R.color.pink : R.color.green));
        glowText(tvPowerLabel, dp(10), c(running ? R.color.red : R.color.green));
        tvPowerHint.setText(running
                ? "Le robot travaille sur " + prefs.siteName() + ". Touchez pour arrêter."
                : "Ouvrez " + prefs.siteName() + " sur la page « Tâches », puis touchez le bouton.");
    }

    private void onToggle() {
        if (!prefs.mode5()) {                                   // Navigateurs intégrés 1 à 4 : tous ensemble
            navPanel.toggleAll();
            refresh();
            return;
        }
        if (TurboBotService.isRunning()) {
            TurboBotService.stopBot("arrêt manuel");
            refresh();
            return;
        }
        if (!license.isActive()) {
            toast("Licence requise : entrez un jeton (ou demandez-en un sur WhatsApp ou Telegram)");
            if (scroll != null && licenseCardView != null) scroll.smoothScrollTo(0, licenseCardView.getTop());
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

    // =====================================================================
    //  Licence : jeton, code appareil, contact WhatsApp / Telegram
    // =====================================================================

    private View buildLicenseCard() {
        LinearLayout card = card();
        card.addView(sectionTitle("Licence", R.color.green));

        tvLicStatus = text("", 14, R.color.amber, true);
        tvLicInfo = text("", 12, R.color.muted, false);
        tvLicInfo.setPadding(0, dp(4), 0, 0);
        card.addView(tvLicStatus);
        card.addView(tvLicInfo);

        tvDevice = text("", 14, R.color.text, true);
        tvDevice.setPadding(0, dp(8), 0, dp(4));
        tvDevice.setTextIsSelectable(true);
        tvDevice.setOnClickListener(new View.OnClickListener() {        // v1.10.29 : un appui sur le code appareil le copie
            @Override public void onClick(View v) {
                copyText("TurboPR", license.deviceCode());
                toast("Code appareil copié");
            }
        });
        card.addView(tvDevice);
        // v1.10.32 : le bouton « Copier » est juste sous le code appareil (il etait tout en bas de la carte)
        card.addView(ghostButton("Copier mon code appareil", new View.OnClickListener() {
            @Override public void onClick(View v) {
                copyText("TurboPR", license.deviceCode());
                toast("Code appareil copié");
            }
        }));

        etToken = new EditText(this);
        etToken.setHint("Collez votre jeton ici");
        etToken.setHintTextColor(c(R.color.muted));
        etToken.setTextColor(c(R.color.text));
        etToken.setTextSize(12);
        etToken.setTypeface(Typeface.MONOSPACE);
        etToken.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        etToken.setMinLines(3);
        etToken.setGravity(Gravity.TOP | Gravity.START);
        StateListDrawable bg = new StateListDrawable();
        bg.addState(new int[]{android.R.attr.state_focused}, cut(c(R.color.field), c(R.color.green), 2, 8));
        bg.addState(new int[]{}, cut(c(R.color.field), c(R.color.border), 1, 8));
        etToken.setBackground(bg);
        etToken.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams ep = new LinearLayout.LayoutParams(MATCH, WRAP);
        ep.topMargin = dp(10);
        card.addView(etToken, ep);

        card.addView(primaryButton("Activer le jeton", R.color.green, R.color.cyan, new View.OnClickListener() {
            @Override public void onClick(View v) { onActivateToken(); }
        }));
        TextView ask = text("Demander un jeton :", 12, R.color.muted, false);
        ask.setPadding(0, dp(10), 0, 0);
        card.addView(ask);
        card.addView(withIcon(outlineButton("WhatsApp", R.color.green, new View.OnClickListener() {
            @Override public void onClick(View v) { openWhatsApp(); }
        }), R.drawable.ic_chat, c(R.color.green)));
        card.addView(withIcon(outlineButton("Telegram", R.color.cyan, new View.OnClickListener() {
            @Override public void onClick(View v) { openTelegram(); }
        }), R.drawable.ic_send, c(R.color.cyan)));
        TextView num = text("WhatsApp +" + CONTACT_NUMBER + "  ·  Telegram @" + TELEGRAM_USER, 12, R.color.muted, false);
        num.setGravity(Gravity.CENTER);
        num.setPadding(0, dp(2), 0, 0);
        card.addView(num);
        return card;
    }

    private void updateLicenseCard() {
        if (tvLicStatus == null) return;
        int st = license.status();
        int color;
        String title;
        String info;
        switch (st) {
            case LicenseManager.ACTIVE:
                color = R.color.green;
                title = "● Licence active";
                info = "Expire le " + LicenseManager.formatDate(license.expiresAt())
                        + " · reste " + LicenseManager.formatRemaining(license.remainingMs());
                break;
            case LicenseManager.EXPIRED:
                color = R.color.red;
                title = "● Licence expirée";
                info = "Demandez un nouveau jeton sur WhatsApp ou Telegram, puis collez-le ci-dessous.";
                break;
            case LicenseManager.CLOCK:
                color = R.color.red;
                title = "● Heure du téléphone incorrecte";
                info = "Remettez l'heure exacte (réglage automatique) pour continuer.";
                break;
            case LicenseManager.TAMPERED:
                color = R.color.red;
                title = "● Données de licence invalides";
                info = "Collez un nouveau jeton pour réactiver la licence.";
                break;
            case LicenseManager.NO_KEY:
                color = R.color.red;
                title = "● Licence non configurée";
                info = "Cette version ne contient pas de clé de licence.";
                break;
            default:
                color = R.color.amber;
                title = "● Licence requise";
                info = "Collez le jeton reçu de l'administrateur pour utiliser TurboPR.";
                break;
        }
        // setText seulement si ca change : sinon la selection du code appareil (appui long) serait effacee toutes les 600 ms
        if (!title.contentEquals(tvLicStatus.getText())) tvLicStatus.setText(title);
        tvLicStatus.setTextColor(c(color));
        if (!info.contentEquals(tvLicInfo.getText())) tvLicInfo.setText(info);
        String dev = "Code appareil : " + license.deviceCode();
        if (!dev.contentEquals(tvDevice.getText())) tvDevice.setText(dev);
    }

    private void onActivateToken() {
        String token = etToken.getText().toString().trim();
        if (token.isEmpty()) {
            toast("Collez d'abord le jeton");
            return;
        }
        final AlertDialog wait = new AlertDialog.Builder(this)
                .setTitle("Activation…")
                .setMessage("Vérification du jeton et de la date en ligne.")
                .setCancelable(false)
                .show();
        final String tk = token;
        new Thread(new Runnable() {
            @Override public void run() {
                int res;
                try {
                    res = license.activate(tk);
                } catch (Throwable e) {
                    res = LicenseManager.A_NO_NET;
                }
                final int r = res;
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        try { wait.dismiss(); } catch (Throwable ignored) { }
                        if (isFinishing()) return;
                        new AlertDialog.Builder(MainActivity.this)
                                .setTitle(r == LicenseManager.A_OK ? "Licence activée" : "Jeton refusé")
                                .setMessage(LicenseManager.describeActivation(r)
                                        + (r == LicenseManager.A_OK
                                        ? "\n\nValable jusqu'au " + LicenseManager.formatDate(license.expiresAt()) + "." : ""))
                                .setPositiveButton("OK", null)
                                .show();
                        if (r == LicenseManager.A_OK) etToken.setText("");
                        refresh();
                    }
                });
            }
        }, "turbobot-activate").start();
    }

    private String tokenRequestMessage() {
        return "Bonjour, je souhaite obtenir un jeton TurboPR.\nCode appareil : " + license.deviceCode();
    }

    /** WhatsApp : le message (avec le code appareil) est deja ecrit dans la discussion. */
    private void openWhatsApp() {
        try {
            Uri u = Uri.parse("https://wa.me/" + CONTACT_NUMBER + "?text=" + Uri.encode(tokenRequestMessage()));
            startActivity(new Intent(Intent.ACTION_VIEW, u));
        } catch (Throwable e) {
            toast("Impossible d'ouvrir WhatsApp");
        }
    }

    /** Telegram : un lien ne peut pas pre-ecrire le message ; il est copie dans le presse-papiers (a coller dans la discussion). */
    private void openTelegram() {
        copyText("TurboPR", tokenRequestMessage());
        toast("Message copié : collez-le dans Telegram");
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("tg://resolve?domain=" + TELEGRAM_USER)));
        } catch (Throwable e) {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/" + TELEGRAM_USER)));
            } catch (Throwable e2) {
                toast("Impossible d'ouvrir Telegram");
            }
        }
    }

    private void copyText(String label, String text) {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText(label, text));
        } catch (Throwable ignored) { }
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
        double maxHour = num("max_hour");
        double maxDay = num("max_day");
        double minGap = num("min_gap");
        double maxGap = num("max_gap");
        double pauseEvery = num("pause_every");
        double pauseMin = num("pause_min");
        double pauseMax = num("pause_max");
        if (bad("Limite par heure", maxHour, 0, 10000)) return false;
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
        prefs.setMaxPerHour((int) Math.round(maxHour));
        prefs.save((int) Math.round(maxDay), (int) Math.round(minGap), (int) Math.round(maxGap),
                (int) Math.round(pauseEvery), (int) Math.round(pauseMin), (int) Math.round(pauseMax));
        return true;
    }

    /** A la fermeture du panneau : enregistre si les valeurs sont valides (sans message d'erreur). */
    private void saveSettingsQuiet() {
        try {
            double a = num("max_day"), b = num("min_gap"), cc = num("max_gap"), d = num("pause_every"), e = num("pause_min"), f = num("pause_max");
            double h = num("max_hour");
            if (!Double.isNaN(h) && h >= 0 && h <= 10000) prefs.setMaxPerHour((int) Math.round(h));
            if (Double.isNaN(a) || Double.isNaN(b) || Double.isNaN(cc) || Double.isNaN(d) || Double.isNaN(e) || Double.isNaN(f)) return;
            if (a < 0 || a > 100000 || b < 1 || b > 3600 || cc < b || cc > 7200 || d < 0 || d > 10000 || e < 1 || e > 3600 || f < e || f > 7200) return;
            prefs.save((int) Math.round(a), (int) Math.round(b), (int) Math.round(cc), (int) Math.round(d), (int) Math.round(e), (int) Math.round(f));
        } catch (Throwable ignored) { }
    }

    private void resetSettings() {
        prefs.resetDefaults();
        fields.get("max_hour").setText(String.valueOf(Prefs.DEF_MAX_PER_HOUR));
        fields.get("max_day").setText(String.valueOf(Prefs.DEF_MAX_PER_DAY));
        fields.get("min_gap").setText(String.valueOf(Prefs.DEF_MIN_GAP_S));
        fields.get("max_gap").setText(String.valueOf(Prefs.DEF_MAX_GAP_S));
        fields.get("pause_every").setText(String.valueOf(Prefs.DEF_PAUSE_EVERY));
        fields.get("pause_min").setText(String.valueOf(Prefs.DEF_PAUSE_MIN_S));
        fields.get("pause_max").setText(String.valueOf(Prefs.DEF_PAUSE_MAX_S));
        toast("Valeurs par défaut rétablies");
    }
}
