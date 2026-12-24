package dev.sysuitweaks.anim;

/** Cómo desaparece el contenido de la pantalla de bloqueo (reloj y notificaciones). */
public enum ExitEffect {
    STOCK, ZOOM, SHRINK, SLIDE_UP, SPLIT, BLUR, INSTANT;

    /**
     * Progreso en el que el contenido ya es invisible. SystemUI recoge el panel de notificaciones
     * poco antes de terminar, y ese salto no debe verse.
     */
    public static final float GONE_AT = 0.85f;

    /** Transformación de un fotograma. */
    public static final class Pose {
        public float alpha = 1f;
        public float scale = 1f;
        /** Desplazamiento del reloj y resto del bloqueo, en px. */
        public float clockY;
        /** Desplazamiento de las notificaciones, en px. */
        public float notificationsY;
        /** Radio de desenfoque en px. */
        public float blur;
    }

    /**
     * @param p progreso lineal 0..1
     * @param intensity 0..1
     * @param height alto de la pantalla en px
     */
    public void pose(float p, float intensity, float height, Pose out) {
        p = Ease.clamp(p);
        out.alpha = 1f - Ease.range(p, 0f, GONE_AT);
        out.scale = 1f;
        out.clockY = 0f;
        out.notificationsY = 0f;
        out.blur = 0f;
        switch (this) {
            case ZOOM -> out.scale = Ease.lerp(1f, 1.1f + 0.6f * intensity, Ease.in(p));
            case SHRINK -> out.scale = Ease.lerp(1f, 0.95f - 0.45f * intensity, Ease.out(p));
            case SLIDE_UP -> {
                float y = -height * (0.15f + 0.85f * intensity) * Ease.in(p);
                out.clockY = y;
                out.notificationsY = y;
            }
            case SPLIT -> {
                float y = height * (0.1f + 0.5f * intensity) * Ease.in(p);
                out.clockY = -y;
                out.notificationsY = y;
            }
            case BLUR -> {
                out.blur = height * (0.01f + 0.04f * intensity) * p;
                out.scale = Ease.lerp(1f, 1.05f, p);
            }
            case INSTANT -> out.alpha = 0f;
            case STOCK -> { }
        }
    }
}
