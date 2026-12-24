package dev.sysuitweaks.anim;

/** Curvas sencillas sobre un progreso lineal 0..1. */
final class Ease {
    private Ease() {}

    static float clamp(float x) {
        return x < 0f ? 0f : Math.min(x, 1f);
    }

    /** Reescala el tramo [from, to] de {@code p} a 0..1. */
    static float range(float p, float from, float to) {
        return clamp((p - from) / (to - from));
    }

    static float in(float p) {
        return p * p;
    }

    static float out(float p) {
        float q = 1f - p;
        return 1f - q * q * q;
    }

    static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }
}
