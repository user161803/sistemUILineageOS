package dev.sysuitweaks.anim;

/** Utilidades sobre un progreso lineal 0..1. */
final class Ease {
    private Ease() {}

    static float clamp(float x) {
        return x < 0f ? 0f : Math.min(x, 1f);
    }

    /** Reescala el tramo [from, to] de {@code p} a 0..1. */
    static float range(float p, float from, float to) {
        return clamp((p - from) / (to - from));
    }

    static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    /** Valor 0..1 fijo para cada índice, sin orden aparente. */
    static float noise(int i) {
        return (float) (Math.abs(Math.sin((i + 1) * 12.9898) * 43758.5453) % 1.0);
    }
}
