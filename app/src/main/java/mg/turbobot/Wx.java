package mg.turbobot;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.LinearGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * v1.10.50 — Briques graphiques des écrans Navigateurs intégrés, dans les MÊMES couleurs et la même argile que le panneau flottant (HUD) du robot :
 * argile noir/charbon, liseré et texte OR, étapes orange, vert « en cours », rouge « ARRÊT », coins arrondis. Toujours sombre (comme le HUD).
 */
final class Wx {
    static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT, WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
    private static final Typeface GX = Typeface.create("sans-serif-condensed", Typeface.NORMAL);
    private static final Typeface GX_BOLD = Typeface.create("sans-serif-condensed", Typeface.BOLD);
    // palette du HUD (TurboBotService)
    static final int GOLD_HI = 0xFFFFF3C0, GOLD = 0xFFFFC83D, GOLD_LO = 0xFFC98A12, RIM = 0xFFE8B23A, BEIGE = 0xFFD9C79A, ORANGE = 0xFFFF9A3D, MINT = 0xFF7DFFB8, GREEN = 0xFF5BE38F, RED = 0xFFE04A5A;

    final Context ctx;
    final boolean light = false;

    Wx(Context c) { ctx = c; }

    int dp(int v) { return Math.round(v * ctx.getResources().getDisplayMetrics().density); }

    /** Les couleurs d'application demandées par les écrans sont traduites dans la palette du HUD. */
    int c(int colorRes) {
        if (colorRes == R.color.bg) return 0xFF0A0A0F;
        if (colorRes == R.color.text) return 0xFFFFFFFF;
        if (colorRes == R.color.muted) return BEIGE;
        if (colorRes == R.color.cyan || colorRes == R.color.amber) return GOLD;
        if (colorRes == R.color.pink || colorRes == R.color.orange) return ORANGE;
        if (colorRes == R.color.violet) return MINT;
        if (colorRes == R.color.green) return GREEN;
        if (colorRes == R.color.red) return RED;
        if (colorRes == R.color.ink) return 0xFF2A1A00;
        if (colorRes == R.color.field) return 0xFF1A1A1A;
        return ctx.getColor(colorRes);
    }

    int cCard() { return 0xFF222222; }
    int cGhostText() { return GOLD; }
    int tintFg(int accent) { return accent; }
    int tintBg(int accent, float dark) { return shade(accent, -0.62f); }
    int alpha(int color, int a) { return (color & 0x00FFFFFF) | (a << 24); }

    static int shade(int color, float f) {
        int r = (color >> 16) & 0xFF, g = (color >> 8) & 0xFF, b = color & 0xFF;
        if (f >= 0) { r += (int) ((255 - r) * f); g += (int) ((255 - g) * f); b += (int) ((255 - b) * f); }
        else { r = (int) (r * (1 + f)); g = (int) (g * (1 + f)); b = (int) (b * (1 + f)); }
        return 0xFF000000 | (Math.max(0, Math.min(255, r)) << 16) | (Math.max(0, Math.min(255, g)) << 8) | Math.max(0, Math.min(255, b));
    }

    GradientDrawable clay(int top, int bottom, int radiusDp, int stroke, int strokeDp) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{top, bottom});
        g.setCornerRadius(dp(radiusDp));
        if (strokeDp > 0) g.setStroke(dp(strokeDp), stroke);
        return g;
    }

    /** Argile d'une couleur de base (haut clair, bas foncé), coins arrondis. */
    Drawable clayCut(int base, int radiusDp, int depthDp) { return clay(shade(base, 0.10f), shade(base, -0.38f), radiusDp, 0, 0); }

    Drawable ripple(Drawable content, int radiusDp) {
        GradientDrawable mask = new GradientDrawable();
        mask.setColor(0xFFFFFFFF);
        mask.setCornerRadius(dp(radiusDp));
        return new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), content, mask);
    }

    TextView text(String s, int sp, int colorRes, boolean bold) {
        TextView t = new TextView(ctx);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(c(colorRes));
        t.setTypeface(bold ? GX_BOLD : GX);
        t.setLetterSpacing(bold ? 0.05f : 0.03f);
        return t;
    }

    /** Texte doré brillant (dégradé vertical), comme les titres du HUD. */
    void gold(TextView v) {
        float h = v.getTextSize();
        v.getPaint().setShader(new LinearGradient(0, 0, 0, h * 1.25f, new int[]{GOLD_HI, GOLD, GOLD_LO}, new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        v.setShadowLayer(dp(2), 0, dp(1), 0xB0000000);
    }

    void glowText(TextView t, int radiusPx, int color) { t.setShadowLayer(radiusPx, 0, 0, color); }

    /** Fond de l'application (même image que l'accueil) sous un voile sombre. */
    void background(FrameLayout f) {
        f.setBackgroundColor(0xFF0A0A0F);
        try {
            ImageView bg = new ImageView(ctx);
            bg.setImageResource(R.drawable.bg_app);
            bg.setScaleType(ImageView.ScaleType.CENTER_CROP);
            f.addView(bg, new FrameLayout.LayoutParams(MATCH, MATCH));
            View dim = new View(ctx);
            dim.setBackgroundColor(0xD80A0A0F);
            f.addView(dim, new FrameLayout.LayoutParams(MATCH, MATCH));
        } catch (Throwable ignored) { }
    }

    /** Panneau en argile : ombre portée, corps charbon, liseré or, reflet clair (clayPanel du HUD). */
    private Drawable panel(int rim) {
        GradientDrawable shadow = clay(0xFF000000, 0xFF000000, 16, 0, 0);
        GradientDrawable body = clay(0xF52A2A2A, 0xF5000000, 16, rim, 2);
        GradientDrawable shine = new GradientDrawable();
        shine.setColor(0);
        shine.setCornerRadius(dp(14));
        shine.setStroke(dp(1), 0x40FFF3C0);
        LayerDrawable ld = new LayerDrawable(new Drawable[]{shadow, body, shine});
        ld.setLayerInset(0, 0, dp(3), 0, 0);
        ld.setLayerInset(1, 0, 0, 0, dp(3));
        ld.setLayerInset(2, dp(3), dp(3), dp(3), dp(6));
        return ld;
    }

    LinearLayout card() { return card(RIM); }

    /** Couleur propre à chaque navigateur (1 orange, 2 bleu, 3 vert, 4 rose) pour les reconnaître d'un coup d'œil. */
    static int accent(int idx) { return idx == 2 ? 0xFF4FC3F7 : idx == 3 ? 0xFF5BE38F : idx == 4 ? 0xFFE05CC8 : 0xFFFF9A3D; }
    static String accentName(int idx) { return idx == 2 ? "BLEU" : idx == 3 ? "VERT" : idx == 4 ? "ROSE" : "ORANGE"; }

    /** Pastille « N1 » aux couleurs du navigateur. */
    TextView badge(int idx) {
        TextView t = text("N" + idx, 12, R.color.text, true);
        int a = accent(idx);
        t.setTextColor(0xFF1A1000);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(8), dp(3), dp(8), dp(3));
        t.setBackground(clay(shade(a, 0.15f), shade(a, -0.2f), 8, 0, 0));
        return t;
    }

    /** Bouton-icône (vecteur Android / SVG, jamais d'emoji) : argile sombre, liseré et icône de la couleur donnée. */
    ImageView icon(int res, int tint, String desc, View.OnClickListener l) {
        ImageView v = new ImageView(ctx);
        v.setImageResource(res);
        v.setColorFilter(tint);
        v.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        v.setPadding(dp(6), dp(5), dp(6), dp(5));
        v.setBackground(ripple(clay(0xFF343434, 0xFF121212, 8, alpha(tint, 0xAA), 1), 8));
        v.setContentDescription(desc);
        v.setOnClickListener(l);
        return v;
    }

    LinearLayout card(int rim) {
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(panel(rim));
        card.setPadding(dp(11), dp(10), dp(11), dp(10) + dp(5));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH, WRAP);
        lp.bottomMargin = dp(10);
        card.setLayoutParams(lp);
        return card;
    }

    /** Petite tuile de compteur (argile sombre) : valeur colorée, légende beige. refs[0] = valeur, refs[1] = légende. */
    LinearLayout tile(int accentRes, String caption, TextView[] refs) {
        LinearLayout t = new LinearLayout(ctx);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setGravity(Gravity.CENTER);
        t.setBackground(clay(0xFF2E2E2E, 0xFF111111, 8, 0x66FFC83D, 1));
        t.setPadding(dp(3), dp(5), dp(3), dp(4));
        TextView v = text("0", 15, accentRes, true);
        v.setGravity(Gravity.CENTER);
        v.setSingleLine(true);
        glowText(v, dp(4), alpha(c(accentRes), 0x99));
        TextView cap = text(caption, 9, R.color.muted, false);
        cap.setGravity(Gravity.CENTER);
        cap.setSingleLine(true);
        t.addView(v, new LinearLayout.LayoutParams(MATCH, WRAP));
        t.addView(cap, new LinearLayout.LayoutParams(MATCH, WRAP));
        refs[0] = v; refs[1] = cap;
        return t;
    }

    private Button base(String label, View.OnClickListener l, int sp) {
        Button b = new Button(ctx);
        b.setText(label);
        b.setAllCaps(true);
        b.setTypeface(GX_BOLD);
        b.setLetterSpacing(0.06f);
        b.setTextSize(sp);
        b.setStateListAnimator(null);
        b.setMinHeight(0); b.setMinimumHeight(0); b.setMinWidth(0); b.setMinimumWidth(0);
        b.setOnClickListener(l);
        b.setPadding(dp(8), dp(7), dp(8), dp(7));
        return b;
    }

    /** Version compacte d'un bouton (barres d'outils : ~30 dp de haut, texte 11, pas de majuscules forcées). */
    Button small(Button b) {
        b.setTag("small");
        b.setAllCaps(false);
        b.setTextSize(11);
        b.setLetterSpacing(0.02f);
        b.setSingleLine(true);
        b.setPadding(dp(6), dp(5), dp(6), dp(5));
        return b;
    }

    /** Bouton plein de couleur d'accent (vert « Démarrer », rouge « ARRÊT »…), texte sombre ou blanc selon le fond. */
    Button primary(String label, int accentRes, View.OnClickListener l) {
        Button b = base(label, l, 13);
        int a = c(accentRes);
        boolean red = a == RED;
        b.setTextColor(red ? 0xFFFFFFFF : 0xFF04260F);
        b.setBackground(ripple(clay(shade(a, 0.05f), shade(a, red ? -0.55f : -0.42f), 8, red ? GOLD : shade(a, 0.65f), red ? 2 : 1), 8));
        return b;
    }

    /** Bouton sombre à liseré de la couleur d'accent, texte de cette couleur. */
    Button outline(String label, int accentRes, View.OnClickListener l) {
        Button b = base(label, l, 12);
        int a = c(accentRes);
        b.setTextColor(a);
        b.setBackground(ripple(clay(0xFF343434, 0xFF121212, 8, alpha(a, 0xAA), 1), 8));
        return b;
    }

    /** Bouton discret : argile sombre, liseré et texte or (boutons du HUD). */
    Button ghost(String label, View.OnClickListener l) {
        Button b = base(label, l, 12);
        b.setTextColor(GOLD);
        b.setBackground(ripple(clay(0xFF343434, 0xFF121212, 8, 0xAAFFC83D, 1), 8));
        return b;
    }

    /** Puce « site » : choisie = or plein (comme l'étape en cours du HUD), sinon bouton sombre. */
    void styleChip(Button b, boolean on, int accentRes) {
        if (on) { b.setTextColor(0xFF2A1A00); b.setBackground(ripple(clay(0xFFFFE28A, 0xFFD99A1E, 8, 0, 0), 8)); }
        else { b.setTextColor(GOLD); b.setBackground(ripple(clay(0xFF343434, 0xFF121212, 8, 0xAAFFC83D, 1), 8)); }
        if ("small".equals(b.getTag())) b.setPadding(dp(6), dp(5), dp(6), dp(5)); else b.setPadding(dp(8), dp(7), dp(8), dp(7));
    }
}
