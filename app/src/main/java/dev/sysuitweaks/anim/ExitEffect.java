package dev.sysuitweaks.anim;

import android.os.Bundle;

import dev.sysuitweaks.Prefs;

/** Cómo desaparece el contenido de la pantalla de bloqueo (reloj y notificaciones). */
public enum ExitEffect {
    STOCK, ZOOM, SHRINK, SLIDE_UP, SLIDE_DOWN, SLIDE_LEFT, SLIDE_RIGHT, SPLIT, CROSS, SPIN, TILT,
    FLIP, BLUR, INSTANT, RANDOM, CUSTOM;

    private static final ExitEffect[] RANDOM_POOL = {ZOOM, SHRINK, SLIDE_UP, SLIDE_DOWN,
            SLIDE_LEFT, SLIDE_RIGHT, SPLIT, CROSS, SPIN, TILT, FLIP, BLUR};

    /**
     * Progreso en el que el contenido ya es invisible. SystemUI recoge el panel de notificaciones
     * poco antes de terminar, y ese salto no debe verse.
     */
    public static final float GONE_AT = 0.85f;

    /** Ajustes de un desbloqueo concreto. */
    public static final class Params {
        public final ExitEffect style;
        public final int duration;
        private final float intensity;
        private final Curve curve;
        private final float stagger;
        private final float fadeStart;
        private final float scale;
        private final float x;
        private final float y;
        private final float rotation;
        private final float tilt;
        private final float flip;
        private final float blur;
        private final boolean mirror;

        public Params(Bundle b) {
            ExitEffect chosen = Prefs.EXIT_STYLE.get(b);
            style = chosen == RANDOM
                    ? RANDOM_POOL[(int) (Math.random() * RANDOM_POOL.length)] : chosen;
            duration = style == INSTANT ? 1 : Prefs.EXIT_DURATION.get(b);
            intensity = Prefs.EXIT_INTENSITY.percent(b);
            curve = Prefs.MOTION.get(b).leaving(Prefs.EXIT_CURVE.get(b));
            stagger = Prefs.EXIT_STAGGER.percent(b);
            fadeStart = Prefs.EXIT_FADE_START.percent(b);
            scale = Prefs.EXIT_SCALE.percent(b);
            x = Prefs.EXIT_X.percent(b);
            y = Prefs.EXIT_Y.percent(b);
            rotation = Prefs.EXIT_ROTATION.get(b);
            tilt = Prefs.EXIT_TILT.get(b);
            flip = Prefs.EXIT_FLIP.get(b);
            blur = Prefs.EXIT_BLUR.percent(b);
            mirror = Prefs.EXIT_MIRROR.get(b);
        }

        /**
         * @param p progreso lineal 0..1
         * @param notifications false para el reloj y el resto del bloqueo
         */
        public void pose(float p, boolean notifications, float width, float height, Pose out) {
            out.reset();
            if (style == STOCK) return;
            if (style == INSTANT) {
                out.alpha = 0f;
                return;
            }
            // Todo ocurre antes de GONE_AT; con desfase, las notificaciones salen más tarde.
            float shift = stagger * GONE_AT;
            float q = notifications
                    ? Ease.range(p, shift, GONE_AT) : Ease.range(p, 0f, GONE_AT - shift);
            out.alpha = 1f - Ease.range(q, fadeStart, 1f);
            style.move(curve.apply(q, style.autoCurve()), notifications ? 1f : -1f, this,
                    width, height, out);
            out.scale = Math.max(0f, out.scale);
            out.blur = Math.max(0f, out.blur);
        }
    }

    private Curve autoCurve() {
        return switch (this) {
            case SHRINK -> Curve.DECELERATE;
            case BLUR, CUSTOM -> Curve.LINEAR;
            default -> Curve.ACCELERATE;
        };
    }

    /** @param side -1 para el reloj, 1 para las notificaciones */
    private void move(float t, float side, Params c, float width, float height, Pose out) {
        float i = c.intensity;
        float far = 0.15f + 0.85f * i;
        switch (this) {
            case ZOOM -> out.scale = 1f + (0.1f + 0.6f * i) * t;
            case SHRINK -> out.scale = 1f - (0.05f + 0.45f * i) * t;
            case SLIDE_UP -> out.y = -height * far * t;
            case SLIDE_DOWN -> out.y = height * far * t;
            case SLIDE_LEFT -> out.x = -width * far * t;
            case SLIDE_RIGHT -> out.x = width * far * t;
            case SPLIT -> out.y = side * height * (0.1f + 0.5f * i) * t;
            case CROSS -> out.x = side * width * far * t;
            case SPIN -> {
                out.rotation = (20f + 160f * i) * t;
                out.scale = 1f - 0.7f * t;
            }
            case TILT -> {
                out.tilt = (20f + 60f * i) * t;
                out.scale = 1f - 0.3f * t;
            }
            case FLIP -> out.flip = (30f + 60f * i) * t;
            case BLUR -> {
                out.blur = height * (0.01f + 0.04f * i) * t;
                out.scale = 1f + 0.05f * t;
            }
            case CUSTOM -> {
                float direction = c.mirror ? -side : 1f;
                out.scale = 1f + (c.scale - 1f) * t;
                out.x = direction * width * c.x * t;
                out.y = direction * height * c.y * t;
                out.rotation = direction * c.rotation * t;
                out.tilt = direction * c.tilt * t;
                out.flip = direction * c.flip * t;
                out.blur = height * 0.05f * c.blur * t;
            }
            case STOCK, INSTANT, RANDOM -> { }
        }
    }
}
