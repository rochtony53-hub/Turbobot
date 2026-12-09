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

/** Elements graphiques "gamer" : forme a coins coupes, gros bouton power, bouton parametres. */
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
            strokeP.setStrokeJoin(Paint.Join.MITER);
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
            float k = Math.max(0f, Math.min(cut, Math.min(r - l, bt - t) / 2f));
            path.reset();
            path.moveTo(l + k, t);
            path.lineTo(r, t);
            path.lineTo(r, bt - k);
            path.lineTo(r - k, bt);
            path.lineTo(l, bt);
            path.lineTo(l, t + k);
            path.close();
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

    /** Gros bouton rond "power" (comme les applications VPN) : bleu au repos, vert + ondes quand actif. */
    static final class PowerButton extends View {
        private static final int OFF_COLOR = 0xFF2D9BFF;
        private static final int ON_COLOR = 0xFF19E68C;
        private static final int BODY_COLOR = 0xFF0A1226;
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
            p.setColor(on ? ON_COLOR : 0xFFEAF2FF);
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
            p.setColor(0xF2081025);
            cv.drawCircle(cx, cy, rr, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2f * dens);
            p.setColor(0xFF19C8FF);
            cv.drawCircle(cx, cy, rr, p);

            // engrenage : disque + 8 dents + trou central
            float body = rr * 0.40f;
            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFFEAF2FF);
            cv.drawCircle(cx, cy, body, p);
            float tw = rr * 0.22f;
            for (int i = 0; i < 8; i++) {
                cv.save();
                cv.rotate(i * 45f, cx, cy);
                tooth.set(cx - tw / 2f, cy - body - rr * 0.17f, cx + tw / 2f, cy - body + rr * 0.06f);
                cv.drawRoundRect(tooth, dens, dens, p);
                cv.restore();
            }
            p.setColor(0xFF081025);
            cv.drawCircle(cx, cy, rr * 0.17f, p);
        }
    }
}
