package mg.turbobot;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.view.View;

/** Elements graphiques : panneaux arrondis (v1.10.41), gros bouton power, bouton parametres. */
final class GxViews {

    private GxViews() { }

    private static int withAlpha(int color, int a) {
        return (color & 0x00FFFFFF) | (Math.max(0, Math.min(255, a)) << 24);
    }

    /** Rectangle a coins coupes en diagonale (haut-gauche et bas-droit), fond uni ou degrade, contour facultatif. */
    static final class CutDrawable extends Drawable {
        private final Paint fillP = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint strokeP = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final int fillColor;
        private final int fillEnd;
        private final int fillA;
        private final int strokeA;
        private final float strokeW;
        private final float cut;
        private int alpha = 255;

        CutDrawable(int fill, int fillEnd, int stroke, float strokeW, float cut) {
            this.fillColor = fill;
            this.fillEnd = fillEnd;
            this.fillA = Color.alpha(fill);
            this.strokeA = Color.alpha(stroke);
            this.strokeW = strokeW;
            this.cut = cut;
            fillP.setStyle(Paint.Style.FILL);
            fillP.setColor(fill);
            strokeP.setStyle(Paint.Style.STROKE);
            strokeP.setStrokeWidth(strokeW);
            strokeP.setStrokeJoin(Paint.Join.ROUND);
            strokeP.setColor(stroke);
        }

        private void applyAlpha() {
            fillP.setAlpha(fillA * alpha / 255);
            strokeP.setAlpha(strokeA * alpha / 255);
        }

        @Override
        protected void onBoundsChange(Rect b) {
            float h = strokeW / 2f;
            float l = b.left + h;
            float t = b.top + h;
            float r = b.right - h;
            float bt = b.bottom - h;
            float k = Math.max(0f, Math.min(cut * 1.15f, Math.min(r - l, bt - t) / 2f));
            path.reset();
            path.addRoundRect(new RectF(l, t, r, bt), k, k, Path.Direction.CW);       // v1.10.41 : panneaux ROND (plus de coins coupes)
            if (fillEnd != fillColor) {
                fillP.setShader(new LinearGradient(b.left, 0f, b.right, 0f, fillColor, fillEnd, Shader.TileMode.CLAMP));
            } else {
                fillP.setShader(null);
            }
            applyAlpha();
        }

        @Override
        public void draw(Canvas canvas) {
            canvas.drawPath(path, fillP);
            if (strokeW > 0f) canvas.drawPath(path, strokeP);
        }

        @Override
        public void setAlpha(int a) {
            alpha = a;
            applyAlpha();
            invalidateSelf();
        }

        @Override
        public void setColorFilter(ColorFilter cf) {
            fillP.setColorFilter(cf);
            strokeP.setColorFilter(cf);
            invalidateSelf();
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    private static float lum(int c) {
        return (0.299f * ((c >> 16) & 0xFF) + 0.587f * ((c >> 8) & 0xFF) + 0.114f * (c & 0xFF)) / 255f;
    }

    private static int shadeC(int color, float f) {
        int r = (color >> 16) & 0xFF, g = (color >> 8) & 0xFF, b = color & 0xFF;
        if (f >= 0) { r += (int) ((255 - r) * f); g += (int) ((255 - g) * f); b += (int) ((255 - b) * f); }
        else { r = (int) (r * (1 + f)); g = (int) (g * (1 + f)); b = (int) (b * (1 + f)); }
        return 0xFF000000 | (Math.max(0, Math.min(255, r)) << 16) | (Math.max(0, Math.min(255, g)) << 8) | Math.max(0, Math.min(255, b));
    }

    /** Argile 3D « gamer » : opaque, coins coupes (grands en haut-gauche / bas-droit, petits aux deux autres), epaisseur dessous, reflet en haut. */
    static final class ClayCutDrawable extends Drawable {
        private final Paint shadowP = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint bodyP = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint glossP = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint edgeP = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path shadowPath = new Path();
        private final Path bodyPath = new Path();
        private final Path glossPath = new Path();
        private final int base;
        private final float cut;
        private final float depth;

        ClayCutDrawable(int base, float cut, float depth) {
            this.base = base;
            this.cut = cut;
            this.depth = depth;
            boolean pale = lum(base) > 0.72f;           // fond clair (mode clair) : epaisseur et contour doux
            shadowP.setStyle(Paint.Style.FILL);
            shadowP.setColor(shadeC(base, pale ? -0.17f : -0.55f));
            bodyP.setStyle(Paint.Style.FILL);
            glossP.setStyle(Paint.Style.FILL);
            edgeP.setStyle(Paint.Style.STROKE);
            edgeP.setStrokeWidth(Math.max(1f, depth / 4f));
            edgeP.setStrokeJoin(Paint.Join.ROUND);
            edgeP.setColor(shadeC(base, pale ? -0.09f : 0.42f));
        }

        private void poly(Path p, float l, float t, float r, float b, float big, float small) {
            p.reset();
            p.addRoundRect(new RectF(l, t, r, b), big, big, Path.Direction.CW);       // v1.10.41 : panneaux ROND
        }

        @Override
        protected void onBoundsChange(Rect b) {
            float h = edgeP.getStrokeWidth() / 2f;
            float l = b.left + h, t = b.top + h, r = b.right - h, bt = b.bottom - h;
            float bodyB = Math.max(t + 2f, bt - depth);
            float k = Math.max(0f, Math.min(cut * 1.15f, Math.min(r - l, bodyB - t) / 2f));
            float sm = k * 0.38f;
            poly(shadowPath, l, t + depth, r, bt, k, sm);
            poly(bodyPath, l, t, r, bodyB, k, sm);
            float gh = Math.max(2f, (bodyB - t) * 0.42f);
            poly(glossPath, l + h + 2f, t + h + 2f, r - h - 2f, t + gh, Math.max(0f, k - 3f), sm);
            bodyP.setShader(new LinearGradient(0f, t, 0f, bodyB, new int[]{shadeC(base, 0.26f), base, shadeC(base, -0.14f)},
                    new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
            glossP.setShader(new LinearGradient(0f, t, 0f, t + gh, 0x55FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
        }

        @Override
        public void draw(Canvas canvas) {
            canvas.drawPath(shadowPath, shadowP);
            canvas.drawPath(bodyPath, bodyP);
            canvas.drawPath(glossPath, glossP);
            canvas.drawPath(bodyPath, edgeP);
        }

        @Override public void setAlpha(int a) { shadowP.setAlpha(a); bodyP.setAlpha(a); glossP.setAlpha(a); edgeP.setAlpha(a); invalidateSelf(); }
        @Override public void setColorFilter(ColorFilter cf) { invalidateSelf(); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** Gros bouton rond "power" (comme les applications VPN) : bleu au repos, vert + ondes quand actif. */
    static final class PowerButton extends View {
        private static final int OFF_COLOR = 0xFFE04A5A;
        private static final int ON_COLOR = 0xFF5BE38F;
        private static final int BODY_COLOR = 0xFF14141C;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF oval = new RectF();
        private boolean on;

        PowerButton(Context c) {
            super(c);
            setClickable(true);
            setFocusable(true);
        }

        void setOn(boolean v) {
            if (v != on) {
                on = v;
                invalidate();
            }
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            int d = Math.round(220f * getResources().getDisplayMetrics().density);
            int s = Math.min(resolveSize(d, widthSpec), resolveSize(d, heightSpec));
            setMeasuredDimension(s, s);
        }

        @Override
        protected void drawableStateChanged() {
            super.drawableStateChanged();
            invalidate();
        }

        @Override
        protected void onDraw(Canvas cv) {
            float w = getWidth();
            float h = getHeight();
            float cx = w / 2f;
            float cy = h / 2f;
            float dens = getResources().getDisplayMetrics().density;
            float big = Math.min(w, h) / 2f;
            float r = big * 0.60f * (isPressed() ? 0.96f : 1f);
            int col = on ? ON_COLOR : OFF_COLOR;

            // halo lumineux
            p.setStyle(Paint.Style.FILL);
            p.setShader(new RadialGradient(cx, cy, big,
                    new int[]{withAlpha(col, on ? 0x66 : 0x38), withAlpha(col, 0)},
                    new float[]{0.45f, 1f}, Shader.TileMode.CLAMP));
            cv.drawCircle(cx, cy, big, p);
            p.setShader(null);

            // ondes qui s'etendent quand la tache tourne
            if (on) {
                long t = SystemClock.uptimeMillis();
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(2f * dens);
                for (int i = 0; i < 2; i++) {
                    float ph = ((t + i * 1000L) % 2000L) / 2000f;
                    p.setColor(withAlpha(col, Math.round(0x70 * (1f - ph))));
                    cv.drawCircle(cx, cy, r * (1f + 0.5f * ph), p);
                }
            }

            // corps + anneau neon
            p.setStyle(Paint.Style.FILL);
            p.setColor(BODY_COLOR);
            cv.drawCircle(cx, cy, r, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(5f * dens);
            p.setColor(col);
            cv.drawCircle(cx, cy, r, p);
            p.setStrokeWidth(1.5f * dens);
            p.setColor(withAlpha(col, 0x66));
            cv.drawCircle(cx, cy, r * 0.84f, p);

            // symbole power
            float ir = r * 0.40f;
            float oy = r * 0.05f;
            p.setStrokeWidth(6f * dens);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(on ? ON_COLOR : 0xFFF4F4F8);
            oval.set(cx - ir, cy - ir + oy, cx + ir, cy + ir + oy);
            cv.drawArc(oval, -60f, 300f, false, p);
            cv.drawLine(cx, cy - ir * 1.12f + oy, cx, cy - ir * 0.10f + oy, p);
            p.setStrokeCap(Paint.Cap.BUTT);

            if (on) postInvalidateOnAnimation();
        }
    }

    /** Bouton rond flottant "parametres" (engrenage dessine, sans police ni image). */
    static final class GearButton extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF tooth = new RectF();

        GearButton(Context c) {
            super(c);
            setClickable(true);
            setFocusable(true);
        }

        @Override
        protected void drawableStateChanged() {
            super.drawableStateChanged();
            invalidate();
        }

        @Override
        protected void onDraw(Canvas cv) {
            float cx = getWidth() / 2f;
            float cy = getHeight() / 2f;
            float dens = getResources().getDisplayMetrics().density;
            float big = Math.min(getWidth(), getHeight()) / 2f - 1.5f * dens;
            float rr = big * (isPressed() ? 0.94f : 1f);

            p.setStyle(Paint.Style.FILL);
            p.setColor(0xF2101018);
            cv.drawCircle(cx, cy, rr, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2f * dens);
            p.setColor(0xFFE04A5A);
            cv.drawCircle(cx, cy, rr, p);

            // engrenage : disque + 8 dents + trou central
            float body = rr * 0.40f;
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFFF4F4F8);
            cv.drawCircle(cx, cy, body, p);
            float tw = rr * 0.22f;
            for (int i = 0; i < 8; i++) {
                cv.save();
                cv.rotate(i * 45f, cx, cy);
                tooth.set(cx - tw / 2f, cy - body - rr * 0.17f, cx + tw / 2f, cy - body + rr * 0.06f);
                cv.drawRoundRect(tooth, dens, dens, p);
                cv.restore();
            }
            p.setColor(0xFF101018);
            cv.drawCircle(cx, cy, rr * 0.17f, p);
        }
    }

    /** v1.10.49 : bouton flottant « multi-compte » (sans texte, icone seule : 4 petites fenetres = 4 navigateurs), en face de l'engrenage. */
    static final class MultiButton extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();

        MultiButton(Context c) {
            super(c);
            setClickable(true);
            setFocusable(true);
        }

        @Override
        protected void drawableStateChanged() {
            super.drawableStateChanged();
            invalidate();
        }

        @Override
        protected void onDraw(Canvas cv) {
            float cx = getWidth() / 2f, cy = getHeight() / 2f;
            float dens = getResources().getDisplayMetrics().density;
            float big = Math.min(getWidth(), getHeight()) / 2f - 1.5f * dens;
            float rr = big * (isPressed() ? 0.94f : 1f);
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xF2101018);
            cv.drawCircle(cx, cy, rr, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2f * dens);
            p.setColor(0xFF19D3FF);
            cv.drawCircle(cx, cy, rr, p);
            // 2 x 2 petites fenetres (une pastille dans la premiere : « un compte par fenetre »)
            float cell = rr * 0.40f, gap = rr * 0.10f, rad = rr * 0.09f;
            p.setStyle(Paint.Style.FILL);
            for (int i = 0; i < 4; i++) {
                float x0 = cx - gap / 2f - cell + (i % 2) * (cell + gap);
                float y0 = cy - gap / 2f - cell + (i / 2) * (cell + gap);
                r.set(x0, y0, x0 + cell, y0 + cell);
                p.setColor(i == 0 ? 0xFF19D3FF : 0xFFF4F4F8);
                cv.drawRoundRect(r, rad, rad, p);
                p.setColor(0xFF101018);
                cv.drawCircle(x0 + cell / 2f, y0 + cell * 0.36f, cell * 0.14f, p);
                r.set(x0 + cell * 0.22f, y0 + cell * 0.60f, x0 + cell * 0.78f, y0 + cell * 0.84f);
                cv.drawRoundRect(r, cell * 0.10f, cell * 0.10f, p);
            }
        }
    }
}
