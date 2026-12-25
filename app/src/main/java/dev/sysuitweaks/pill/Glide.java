package dev.sysuitweaks.pill;

import android.animation.ValueAnimator;
import android.view.Choreographer;

/**
 * Un recorrido en píxeles que sigue al dedo y, al soltarlo, continúa con la velocidad que llevaba:
 * con un muelle sin rebote si va a un sitio fijo, o frenando poco a poco si se desliza una lista.
 */
public final class Glide {
    /** Lo que frena por segundo: lo mismo que las listas de iOS (0,998 por milisegundo). */
    private static final float FRICTION = 2f;
    private static final float BOUND_MS = 420f;
    private static final float STILL_PX = 0.5f;
    private static final float STILL_SPEED = 20f;
    private static final float FIRST_STEP = 0.008f;
    private static final float LONGEST_STEP = 0.034f;

    private final Runnable onChange;
    private final Choreographer.FrameCallback tick = this::tick;
    private float value;
    private float target;
    private float speed;
    private float stiffness;
    private float min;
    private float max;
    private boolean coasting;
    private boolean moving;
    private long last;

    /** @param onChange se llama antes de dibujar cada fotograma en que cambia */
    public Glide(Runnable onChange) {
        this.onChange = onChange;
    }

    public float get() {
        return value;
    }

    /** Dónde acabará si nadie lo toca. */
    public float target() {
        return target;
    }

    public boolean isMoving() {
        return moving;
    }

    /** Lo pone ahí al momento, p. ej. porque lo lleva el dedo. */
    public void set(float value) {
        stop();
        target = value;
        if (this.value == value) return;
        this.value = value;
        onChange.run();
    }

    /** Lo deja donde esté. */
    public void stop() {
        if (moving) Choreographer.getInstance().removeFrameCallback(tick);
        moving = false;
        speed = 0f;
        target = value;
    }

    /** Cambia el origen del que se mide, sin que se note en lo que esté haciendo. */
    public void shift(float by) {
        value += by;
        target += by;
        min += by;
        max += by;
    }

    /** Va hasta ahí sin perder la velocidad que ya tuviera. */
    public void springTo(float target, float millis) {
        if (this.target == target && (moving || value == target)) return;
        springTo(target, speed, millis);
    }

    public void springTo(float target, float speed, float millis) {
        this.target = target;
        coasting = false;
        stiffness = (float) (2 * Math.PI) * 1000f / Math.max(1f, millis);
        start(speed);
    }

    /** Se desliza hasta pararse solo o llegar a un extremo. */
    public void fling(float speed, float min, float max) {
        this.min = min;
        this.max = max;
        target = Math.max(min, Math.min(max, landing(value, speed)));
        coasting = true;
        start(speed);
    }

    /** Hasta dónde llegaría algo que se suelta a esa velocidad. */
    public static float landing(float value, float speed) {
        return value + speed / FRICTION;
    }

    private void start(float speed) {
        if (!ValueAnimator.areAnimatorsEnabled()) {
            set(target);
            return;
        }
        this.speed = speed;
        if (moving) return;
        moving = true;
        last = 0;
        Choreographer.getInstance().postFrameCallback(tick);
    }

    private void tick(long nanos) {
        if (!moving) return;
        // Tras un parón sigue por donde iba en vez de dar un salto.
        float seconds = last == 0 ? FIRST_STEP : Math.min(LONGEST_STEP, (nanos - last) / 1e9f);
        last = nanos;
        if (coasting) coast(seconds); else spring(seconds);
        if (moving) Choreographer.getInstance().postFrameCallback(tick);
        onChange.run();
    }

    private void coast(float seconds) {
        float left = (float) Math.exp(-FRICTION * seconds);
        value += speed / FRICTION * (1f - left);
        speed *= left;
        boolean past = value > max && speed >= 0f || value < min && speed <= 0f;
        if (past) {
            // El extremo lo frena en vez de pararlo en seco.
            target = value > max ? max : min;
            coasting = false;
            stiffness = (float) (2 * Math.PI) * 1000f / BOUND_MS;
        } else if (Math.abs(speed) < STILL_SPEED) {
            moving = false;
            speed = 0f;
            target = value;
        }
    }

    /** Solución exacta de un muelle con amortiguación crítica: no depende de los fotogramas. */
    private void spring(float seconds) {
        float away = value - target;
        float push = speed + stiffness * away;
        float left = (float) Math.exp(-stiffness * seconds);
        value = target + (away + push * seconds) * left;
        speed = (speed - stiffness * push * seconds) * left;
        if (Math.abs(value - target) < STILL_PX && Math.abs(speed) < STILL_SPEED) {
            value = target;
            moving = false;
            speed = 0f;
        }
    }
}
