package dev.sysuitweaks.anim;

/** El carácter de todo lo que se mueve: cuánto tarda, cuánto rebota y cómo se va el bloqueo. */
public enum Motion {
    /** Cada cosa con lo que mejor le va. */
    NATURAL(1f, 1f, 1f, Curve.AUTO),
    /** Con calma y sin un solo rebote. */
    CALM(1.3f, 0f, 1f, Curve.SMOOTH),
    SPRINGY(1.1f, 1.45f, 0.72f, Curve.ANTICIPATE),
    /** Llega enseguida y se queda quieto. */
    CRISP(0.6f, 0.35f, 1f, Curve.DECELERATE);

    /** Por debajo, más que rebotar tiembla. */
    private static final float LOOSEST = 0.4f;

    private final float pace;
    private final float bounce;
    private final float settling;
    private final Curve leaving;

    Motion(float pace, float bounce, float settling, Curve leaving) {
        this.pace = pace;
        this.bounce = bounce;
        this.settling = settling;
        this.leaving = leaving;
    }

    /** Por cuánto se multiplican los tiempos que no elige el usuario. */
    public float pace() {
        return pace;
    }

    /** @param usual la amortiguación de serie de algo que rebota; 1 es sin rebote */
    public float damping(float usual) {
        return Math.max(Math.min(usual, LOOSEST), 1f - (1f - usual) * bounce);
    }

    /** La amortiguación de lo que de serie no rebota. */
    public float settling() {
        return settling;
    }

    /** @param chosen la curva elegida; solo cambia si es la automática */
    Curve leaving(Curve chosen) {
        return chosen == Curve.AUTO ? leaving : chosen;
    }
}
