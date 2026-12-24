package dev.sysuitweaks.anim;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;

/** Efecto que sale del sensor al reconocer la huella o el rostro. */
public enum RippleEffect {
    STOCK, RINGS, GLOW, PARTICLES, NONE;

    private static final int RING_COUNT = 3;
    private static final int PARTICLE_COUNT = 48;
    private static final double GOLDEN_ANGLE = Math.PI * (3 - Math.sqrt(5));

    /**
     * @param p progreso lineal 0..1
     * @param cx centro del sensor, en px
     * @param color color de acento; se ignora su alfa
     */
    public void draw(Canvas canvas, Paint paint, float p, float intensity,
            float cx, float cy, float width, float height, int color) {
        if (p < 0f || p >= 1f) return;
        float reach = (float) Math.hypot(Math.max(cx, width - cx), Math.max(cy, height - cy));
        paint.reset();
        paint.setAntiAlias(true);
        switch (this) {
            case RINGS -> {
                paint.setStyle(Paint.Style.STROKE);
                for (int i = 0; i < RING_COUNT; i++) {
                    float q = Ease.range(p, i * 0.15f, 0.7f + i * 0.15f);
                    if (q <= 0f || q >= 1f) continue;
                    paint.setStrokeWidth(width * (0.01f + 0.03f * intensity) * (1f - q));
                    paint.setColor(withAlpha(color, (0.4f + 0.6f * intensity) * (1f - q)));
                    canvas.drawCircle(cx, cy, reach * Ease.out(q), paint);
                }
            }
            case GLOW -> {
                float radius = Math.max(1f, reach * Ease.out(p));
                float alpha = (0.3f + 0.6f * intensity)
                        * Ease.range(p, 0f, 0.15f) * (1f - Ease.range(p, 0.15f, 1f));
                paint.setShader(new RadialGradient(cx, cy, radius,
                        withAlpha(color, alpha), withAlpha(color, 0f), Shader.TileMode.CLAMP));
                canvas.drawCircle(cx, cy, radius, paint);
            }
            case PARTICLES -> {
                for (int i = 0; i < PARTICLE_COUNT; i++) {
                    double angle = i * GOLDEN_ANGLE;
                    // Reparto fijo y desordenado: cada partícula llega a una distancia distinta.
                    double noise = Math.abs(Math.sin(i * 12.9898) * 43758.5453) % 1.0;
                    float far = 0.2f + 0.8f * (float) noise;
                    float distance = reach * (0.4f + 0.6f * intensity) * far * Ease.out(p);
                    float size = width * (0.01f + 0.03f * intensity) * (1.3f - far) * (1f - p);
                    paint.setColor(withAlpha(color, 1f - Ease.in(p)));
                    canvas.drawCircle(cx + (float) Math.cos(angle) * distance,
                            cy + (float) Math.sin(angle) * distance, size, paint);
                }
            }
            case STOCK, NONE -> { }
        }
    }

    private static int withAlpha(int color, float alpha) {
        return (color & 0xFFFFFF) | (Math.round(Ease.clamp(alpha) * 255f) << 24);
    }
}
