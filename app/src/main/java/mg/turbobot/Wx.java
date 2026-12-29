package mg.turbobot;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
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
 * v1.10.49 — Briques graphiques « argile 3D » des écrans Navigateurs intégrés : MEMES couleurs, panneaux, boutons et fond que l'accueil de TurboPR
 * (clair par défaut, sombre si réglé), pour que l'écran multi-compte ait exactement l'endroit et l'envers de l'application.
 */
final class Wx {
    static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT, WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;
    private static final Typeface GX = Typeface.create("sans-serif-condensed", Typeface.NORMAL);
    private static final Typeface GX_BOLD = Typeface.create("sans-serif-condensed", Typeface.BOLD);

    final Context ctx;
    final boolean light;

    Wx(Context c) { ctx = c; light = new Prefs(c).uiLight(); }

    int dp(int v) { return Math.round(v * ctx.getResources().getDisplayMetrics().density); }

    int c(int colorRes) {
        int v = ctx.getColor(colorRes);
        if (!light) return v;
        if (colorRes == R.color.bg) return ctx.getColor(R.color.bg_light);
        if (colorRes == R.color.text) return ctx.getColor(R.color.text_light);
        if (colorRes == R.color.muted) return ctx.getColor(R.color.muted_light);
        if (colorRes == R.color.field) return 0xFFF1F3FA;
        if (colorRes == R.color.border) return 0xFFB4BBD2;
        if (colorRes == R.color.green) return 0xFF0B9B5E;
        if (colorRes == R.color.amber) return 0xFFB86E00;
        if (colorRes == R.color.violet) return 0xFF7B3FE0;
        if (colorRes == R.color.orange) return 0xFFE06400;
        return v;
    }

    int cCard() { return light ? 0xFFFFFFFF : 0xFF1A1A24; }
    int cTile() { return light ? 0xFFEEF0F8 : 0xFF12121A; }
    int cChip() { return light ? 0xFFE4E8F2 : 0xFF23232F; }
    int cGhost() { return light ? 0xFFE3E6F0 : 0xFF2B2B3A; }
    int cGhostText() { return light ? 0xFF3A3F55 : 0xFFD2D2E0; }
    int tintBg(int accent, float dark) { return light ? shade(accent, 0.84f) : shade(accent, dark); }
    int tintFg(int accent) { return light ? shade(accent, -0.30f) : accent; }
    int alpha(int color, int a) { return (color & 0x00FFFFFF) | (a << 24); }

    static int shade(int color, float f) {
        int r = (color >> 16) & 0xFF, g = (color >> 8) & 0xFF, b = color & 0xFF;
        if (f >= 0) { r += (int) ((255 - r) * f); g += (int) ((255 - g) * f); b += (int) ((255 - b) * f); }
        else { r = (int) (r * (1 + f)); g = (int) (g * (1 + f)); b = (int) (b * (1 + f)); }
        return 0xFF000000 | (Math.max(0, Math.min(255, r)) << 16) | (Math.max(0, Math.min(255, g)) << 8) | Math.max(0, Math.min(255, b));
    }

    Drawable clayCut(int base, int cutDp, int depthDp) { return new GxViews.ClayCutDrawable(base, dp(cutDp), dp(depthDp)); }

    Drawable ripple(Drawable content, int radiusDp) {
        Drawable mask = new GxViews.CutDrawable(0xFFFFFFFF, 0xFFFFFFFF, 0, 0f, dp(Math.min(radiusDp, 10)));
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

    void glowText(TextView t, int radiusPx, int color) { if (!light) t.setShadowLayer(radiusPx, 0, 0, color); }

    /** Fond de l'application (meme image + voile que l'accueil). */
    void background(FrameLayout f) {
        try {
            ImageView bg = new ImageView(ctx);
            bg.setImageResource(R.drawable.bg_app);
            bg.setScaleType(ImageView.ScaleType.CENTER_CROP);
            f.addView(bg, new FrameLayout.LayoutParams(MATCH, MATCH));
            View dim = new View(ctx);
            dim.setBackgroundColor(light ? 0xEFF3F4FA : 0xC20A0A0F);
            f.addView(dim, new FrameLayout.LayoutParams(MATCH, MATCH));
        } catch (Throwable ignored) { }
        f.setBackgroundColor(c(R.color.bg));
    }

    LinearLayout card() {
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(clayCut(cCard(), 16, 6));
        card.setPadding(dp(14), dp(14), dp(14), dp(14) + dp(6));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH, WRAP);
        lp.bottomMargin = dp(14);
        card.setLayoutParams(lp);
        return card;
    }

    /** Petite tuile de compteur : valeur coloree en haut, legende dessous. refs[0] = valeur, refs[1] = legende. */
    LinearLayout tile(int accentRes, String caption, TextView[] refs) {
        LinearLayout t = new LinearLayout(ctx);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setGravity(Gravity.CENTER);
        t.setBackground(clayCut(cTile(), 9, 4));
        t.setPadding(dp(4), dp(9), dp(4), dp(7) + dp(4));
        TextView v = text("0", 18, accentRes, true);
        v.setGravity(Gravity.CENTER);
        v.setSingleLine(true);
        glowText(v, dp(5), c(accentRes));
        TextView cap = text(caption, 10, R.color.muted, false);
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
        return b;
    }

    /** Bouton plein (couleur d'accent), texte sombre. */
    Button primary(String label, int accentRes, View.OnClickListener l) {
        Button b = base(label, l, 13);
        b.setTextColor(c(R.color.ink));
        b.setBackground(ripple(clayCut(c(accentRes), 10, 4), 10));
        b.setPadding(dp(10), dp(10), dp(10), dp(10) + dp(4));
        return b;
    }

    /** Bouton a contour teinte. */
    Button outline(String label, int accentRes, View.OnClickListener l) {
        Button b = base(label, l, 12);
        int a = c(accentRes);
        b.setTextColor(light ? shade(a, -0.35f) : shade(a, 0.25f));
        b.setBackground(ripple(clayCut(tintBg(a, -0.62f), 10, 4), 10));
        b.setPadding(dp(8), dp(9), dp(8), dp(9) + dp(4));
        return b;
    }

    Button ghost(String label, View.OnClickListener l) {
        Button b = base(label, l, 12);
        b.setTextColor(cGhostText());
        b.setBackground(ripple(clayCut(cGhost(), 10, 4), 10));
        b.setPadding(dp(8), dp(9), dp(8), dp(9) + dp(4));
        return b;
    }

    /** Mise en forme d'une puce « site » (selectionnee = pleine couleur, sinon discrete). */
    void styleChip(Button b, boolean on, int accentRes) {
        int a = c(accentRes);
        if (on) { b.setTextColor(c(R.color.ink)); b.setBackground(ripple(clayCut(a, 10, 4), 10)); }
        else { b.setTextColor(cGhostText()); b.setBackground(ripple(clayCut(cGhost(), 10, 4), 10)); }
        b.setPadding(dp(8), dp(9), dp(8), dp(9) + dp(4));
    }
}
