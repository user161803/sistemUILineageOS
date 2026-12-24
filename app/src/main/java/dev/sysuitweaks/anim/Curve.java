package dev.sysuitweaks.anim;

/** Ritmo del movimiento. Algunas curvas salen de 0..1 a propósito. */
public enum Curve {
    /** La que mejor le va a cada estilo. */
    AUTO, LINEAR, SMOOTH, ACCELERATE, DECELERATE, ANTICIPATE, OVERSHOOT, BOUNCE;

    float apply(float p, Curve auto) {
        float q = p - 1f;
        return switch (this) {
            case AUTO -> auto == AUTO ? p : auto.apply(p, LINEAR);
            case LINEAR -> p;
            case SMOOTH -> p * p * (3f - 2f * p);
            case ACCELERATE -> p * p;
            case DECELERATE -> 1f + q * q * q;
            case ANTICIPATE -> p * p * (2.7f * p - 1.7f);
            case OVERSHOOT -> 1f + q * q * (2.7f * q + 1.7f);
            case BOUNCE -> bounce(p);
        };
    }

    private static float bounce(float p) {
        if (p < 1 / 2.75f) return 7.5625f * p * p;
        if (p < 2 / 2.75f) return 7.5625f * (p -= 1.5f / 2.75f) * p + 0.75f;
        if (p < 2.5f / 2.75f) return 7.5625f * (p -= 2.25f / 2.75f) * p + 0.9375f;
        return 7.5625f * (p -= 2.625f / 2.75f) * p + 0.984375f;
    }
}
