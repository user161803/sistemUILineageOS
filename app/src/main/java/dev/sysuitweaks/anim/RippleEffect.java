package dev.sysuitweaks.anim;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.os.Bundle;

import dev.sysuitweaks.Prefs;

/** Efecto que sale del sensor al reconocer la huella o el rostro. */
public enum RippleEffect {
    STOCK, RINGS, HEXAGONS, WAVE, GLOW, PARTICLES, CONFETTI, SPIRAL, RANDOM, NONE;

    private static final RippleEffect[] RANDOM_POOL = {
            RINGS, HEXAGONS, WAVE, GLOW, PARTICLES, CONFETTI, SPIRAL};
    private static final int SPIRAL_ARMS = 3;

    public enum ColorMode { ACCENT, WHITE, CUSTOM, RAINBOW }

    /** Ajustes de una reproducción concreta. */
    public static final class Params {
        public final RippleEffect style;
        public final int duration;
        private final Curve curve;
        private final float opacity;
        private final float size;
        private final float reach;
        private final int rings;
        private final int particles;
        private final ColorMode colorMode;
        private final int customColor;
        private final Paint paint = new Paint();
        private final Path path = new Path();
        private final float[] hsv = {0f, 0.65f, 1f};

        public Params(Bundle b) {
            RippleEffect chosen = Prefs.RIPPLE_STYLE.get(b);
            style = chosen == RANDOM
                    ? RANDOM_POOL[(int) (Math.random() * RANDOM_POOL.length)] : chosen;
            duration = Prefs.RIPPLE_DURATION.get(b);
            curve = Prefs.RIPPLE_CURVE.get(b);
            opacity = Prefs.RIPPLE_OPACITY.percent(b);
            size = Prefs.RIPPLE_SIZE.percent(b);
            reach = Prefs.RIPPLE_REACH.percent(b);
            rings = Prefs.RIPPLE_RINGS.get(b);
            particles = Prefs.RIPPLE_PARTICLES.get(b);
            colorMode = Prefs.RIPPLE_COLOR.get(b);
            customColor = Prefs.customColor(b);
        }

        /**
         * @param p progreso lineal 0..1
         * @param cx centro del sensor, en px
         * @param accent color de acento del sistema
         */
        public void draw(Canvas canvas, float p, float cx, float cy, float width, float height,
                int accent) {
            if (p < 0f || p >= 1f) return;
            float far = reach
                    * (float) Math.hypot(Math.max(cx, width - cx), Math.max(cy, height - cy));
            paint.reset();
            paint.setAntiAlias(true);
            switch (style) {
                case RINGS, HEXAGONS -> rings(canvas, p, cx, cy, far, width, accent);
                case WAVE -> wave(canvas, p, cx, cy, far, accent);
                case GLOW -> glow(canvas, p, cx, cy, far, accent);
                case PARTICLES -> particles(canvas, p, cx, cy, far, width, accent);
                case CONFETTI -> confetti(canvas, p, cx, cy, far, width, height, accent);
                case SPIRAL -> spiral(canvas, p, cx, cy, far, width, accent);
                case STOCK, RANDOM, NONE -> { }
            }
        }

        private void rings(Canvas canvas, float p, float cx, float cy, float far, float width,
                int accent) {
            paint.setStyle(Paint.Style.STROKE);
            for (int i = 0; i < rings; i++) {
                // Los anillos salen repartidos en el primer 45 % del tiempo.
                float start = 0.45f * i / rings;
                float q = Ease.range(p, start, start + 0.55f);
                if (q <= 0f || q >= 1f) continue;
                paint.setStrokeWidth(width * 0.05f * size * (1f - q));
                paint.setColor(color(accent, i / (float) rings, 1f - q));
                float radius = far * grow(q);
                if (style == RINGS) {
                    canvas.drawCircle(cx, cy, radius, paint);
                } else {
                    hexagon(cx, cy, radius, 30f * q + 10f * i);
                    canvas.drawPath(path, paint);
                }
            }
        }

        private void hexagon(float cx, float cy, float radius, float degrees) {
            path.rewind();
            for (int i = 0; i < 6; i++) {
                double angle = Math.toRadians(degrees + 60 * i);
                float x = cx + radius * (float) Math.cos(angle);
                float y = cy + radius * (float) Math.sin(angle);
                if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
            }
            path.close();
        }

        private void wave(Canvas canvas, float p, float cx, float cy, float far, int accent) {
            float radius = Math.max(1f, far * grow(p));
            float inner = Math.max(0f, 0.95f - 0.9f * size);
            int clear = color(accent, p, 0f);
            paint.setShader(new RadialGradient(cx, cy, radius,
                    new int[] {clear, clear, color(accent, p, 1f - p), clear},
                    new float[] {0f, inner, 0.96f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawCircle(cx, cy, radius, paint);
        }

        private void glow(Canvas canvas, float p, float cx, float cy, float far, int accent) {
            float radius = Math.max(1f, far * grow(p));
            float fade = Ease.range(p, 0f, 0.15f) * (1f - Ease.range(p, 0.15f, 1f));
            paint.setShader(new RadialGradient(cx, cy, radius,
                    color(accent, p, fade), color(accent, p, 0f), Shader.TileMode.CLAMP));
            canvas.drawCircle(cx, cy, radius, paint);
        }

        private void particles(Canvas canvas, float p, float cx, float cy, float far, float width,
                int accent) {
            for (int i = 0; i < particles; i++) {
                double angle = 2 * Math.PI * i / particles;
                float mine = 0.2f + 0.8f * Ease.noise(i);
                float distance = 0.7f * far * mine * grow(p);
                paint.setColor(color(accent, i / (float) particles, 1f - p * p));
                canvas.drawCircle(cx + (float) Math.cos(angle) * distance,
                        cy + (float) Math.sin(angle) * distance,
                        width * 0.08f * size * (1.3f - mine) * (1f - p), paint);
            }
        }

        private void confetti(Canvas canvas, float p, float cx, float cy, float far, float width,
                float height, int accent) {
            for (int i = 0; i < particles; i++) {
                float a = Ease.noise(i);
                float b = Ease.noise(i + 500);
                // Sale hacia arriba en abanico y luego cae.
                double angle = Math.PI * (1.1 + 0.8 * a);
                float distance = far * (0.25f + 0.75f * b) * grow(p);
                float side = width * 0.1f * size * (0.6f + 0.6f * a);
                canvas.save();
                canvas.translate(cx + (float) Math.cos(angle) * distance,
                        cy + (float) Math.sin(angle) * distance + height * 0.35f * p * p);
                canvas.rotate(360f * b + 720f * (a - 0.5f) * p);
                paint.setColor(color(accent, i / (float) particles,
                        1f - Ease.range(p, 0.6f, 1f)));
                canvas.drawRect(-side / 2, -side / 4, side / 2, side / 4, paint);
                canvas.restore();
            }
        }

        private void spiral(Canvas canvas, float p, float cx, float cy, float far, float width,
                int accent) {
            for (int i = 0; i < particles; i++) {
                float along = (i / SPIRAL_ARMS + 1f) * SPIRAL_ARMS / particles;
                double angle = 2 * Math.PI * (i % SPIRAL_ARMS) / SPIRAL_ARMS
                        + 4 * along + 3 * p;
                float distance = far * along * grow(p);
                paint.setColor(color(accent, i / (float) particles, 1f - p * p));
                canvas.drawCircle(cx + (float) Math.cos(angle) * distance,
                        cy + (float) Math.sin(angle) * distance,
                        width * 0.04f * size * (0.5f + along) * (1.2f - p), paint);
            }
        }

        private float grow(float p) {
            return Math.max(0f, curve.apply(p, Curve.DECELERATE));
        }

        /** @param position lugar en el arcoíris, 0..1 */
        private int color(int accent, float position, float alpha) {
            int color = switch (colorMode) {
                case ACCENT -> accent;
                case WHITE -> Color.WHITE;
                case CUSTOM -> customColor;
                case RAINBOW -> {
                    hsv[0] = 360f * Ease.clamp(position);
                    yield Color.HSVToColor(hsv);
                }
            };
            return (color & 0xFFFFFF) | (Math.round(Ease.clamp(alpha * opacity) * 255f) << 24);
        }
    }
}
