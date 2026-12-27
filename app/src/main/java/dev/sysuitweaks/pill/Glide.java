package dev.sysuitweaks.pill;

import android.animation.TimeInterpolator;
import android.animation.ValueAnimator;
import android.view.Choreographer;

/**
 * Un valor que va hacia su destino con un muelle. Si cambia de destino a medias o lo coge el dedo,
 * continúa con la velocidad que llevaba. También puede deslizarse como una lista, frenando poco a poco, o
 * seguir una curva en un tiempo fijo.
 */
public final class Glide {
    /** Lo que frena por segundo: lo mismo que las listas de iOS (0,998 por milisegundo). */
    private static final float FRICTION = 2f;
    private static final float BOUND_MS = 420f;
    /** Amortiguación de lo que se lanza con el dedo: se pasa un poco y vuelve. 1 es sin rebote. */
    public static final float THROWN = 0.8f;
    private static final float STILL = 0.5f;
    private static final float STILL_SPEED = 20f;
    private static final float FIRST_STEP = 0.008f;
    private static final float LONGEST_STEP = 0.034f;

    private final Runnable onChange;
    private final float unit;
    private final Choreographer.FrameCallback tick = this::tick;
    private float value;
    private float target;
    private float speed;
    private float stiffness;
    private float damping = 1f;
    private float min;
    private float max;
    private boolean coasting;
    /** Si va por una curva: cuál, desde dónde, cuánto dura y cuánto lleva. */
    private TimeInterpolator curve;
    private float from;
    private float lasts;
    private float spent;
    private boolean moving;
    private long last;

    /**
     * @param onChange se llama antes de dibujar cada fotograma en que cambia
     * @param unit lo que vale un píxel: 1 si se mide en píxeles, mucho menos si va de 0 a 1
     */
    public Glide(Runnable onChange, float unit) {
        this.onChange = onChange;
        this.unit = unit;
    }

    /** De 0 a 1, para fundidos y cambios pequeños. */
    public static Glide fraction(Runnable onChange) {
        return new Glide(onChange, 1f / 125);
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
        spring(target, speed, millis, 1f);
    }

    /** Como {@link #springTo}, pero se nota que se ha lanzado. */
    public void throwTo(float target, float speed, float millis) {
        throwTo(target, speed, millis, THROWN);
    }

    /** @param damping como en {@link #bounceTo} */
    public void throwTo(float target, float speed, float millis, float damping) {
        spring(target, speed, millis, damping);
    }

    /**
     * Va hasta ahí sin perder la velocidad que tuviera.
     *
     * @param damping 1 sin rebote; cuanto menos, más se pasa antes de quedarse
     */
    public void bounceTo(float target, float millis, float damping) {
        if (this.target == target && (moving || value == target)) return;
        spring(target, speed, millis, damping);
    }

    /** Lo empuja a esa velocidad desde donde esté, y vuelve solo. */
    public void kick(float speed, float millis, float damping) {
        spring(target, speed, millis, damping);
    }

    /** Llega en ese tiempo exacto, siguiendo la curva. */
    public void easeTo(float target, float millis, TimeInterpolator curve) {
        if (this.target == target && (moving || value == target)) return;
        this.target = target;
        this.curve = curve;
        coasting = false;
        from = value;
        spent = 0f;
        lasts = Math.max(1f, millis * ValueAnimator.getDurationScale()) / 1000f;
        start(speed);
    }

    private void spring(float target, float speed, float millis, float damping) {
        this.target = target;
        this.damping = damping;
        coasting = false;
        curve = null;
        stiffness = stiffness(millis * ValueAnimator.getDurationScale());
        start(speed);
    }

    /** @return 0..1, lo que llevaría recorrido un muelle sin rebote que salió parado hace ese rato */
    public static float covered(long elapsed, float millis) {
        if (elapsed <= 0) return 0f;
        float turns = stiffness(millis) * elapsed / 1000f;
        return 1f - (1f + turns) * (float) Math.exp(-turns);
    }

    /** @return lo que llevaría recorrido, y puede pasarse de 1, uno que rebota y salió parado hace ese rato */
    public static float bounced(float elapsed, float millis, float damping) {
        if (elapsed <= 0f) return 0f;
        float turns = stiffness(millis) * elapsed / 1000f;
        if (damping >= 1f) return 1f - (1f + turns) * (float) Math.exp(-turns);
        double swing = Math.sqrt(1f - damping * damping);
        return 1f - (float) (Math.exp(-damping * turns)
                * (Math.cos(swing * turns) + damping / swing * Math.sin(swing * turns)));
    }

    /** @return los milisegundos que tarda ese en quedarse quieto a la vista */
    public static float settles(float millis, float damping) {
        // Lo que falta para entonces no llega a cinco milésimas.
        return 1000f * (damping >= 1f ? 7.5f : 5.3f / damping) / stiffness(millis);
    }

    /**
     * @param from dónde estaba, y {@code speed}, lo que cambiaba por milisegundo
     * @return dónde estaría a ese rato uno sin rebote que va hacia 0
     */
    public static float returned(float elapsed, float millis, float from, float speed) {
        float pull = stiffness(millis) / 1000f;
        return (from + (speed + pull * from) * elapsed) * (float) Math.exp(-pull * elapsed);
    }

    private static float stiffness(float millis) {
        return (float) (2 * Math.PI) * 1000f / Math.max(1f, millis);
    }

    /** Se desliza hasta pararse solo o llegar a un extremo. */
    public void fling(float speed, float min, float max) {
        this.min = min;
        this.max = max;
        target = Math.max(min, Math.min(max, landing(value, speed)));
        coasting = true;
        curve = null;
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
        if (coasting) coast(seconds);
        else if (curve != null) ease(seconds);
        else spring(seconds);
        if (moving) Choreographer.getInstance().postFrameCallback(tick);
        onChange.run();
    }

    private void ease(float seconds) {
        spent += seconds;
        float before = value;
        if (spent < lasts) {
            value = from + (target - from) * curve.getInterpolation(spent / lasts);
            speed = (value - before) / seconds;
        } else {
            value = target;
            moving = false;
            speed = 0f;
        }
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
            damping = 1f;
            stiffness = stiffness(BOUND_MS);
        } else if (Math.abs(speed) < STILL_SPEED * unit) {
            moving = false;
            speed = 0f;
            target = value;
        }
    }

    /** Solución exacta del muelle: no depende de los fotogramas. */
    private void spring(float seconds) {
        float away = value - target;
        float fade = damping * stiffness;
        float push = speed + fade * away;
        float left = (float) Math.exp(-fade * seconds);
        if (damping >= 1f) {
            value = target + (away + push * seconds) * left;
            speed = (speed - stiffness * push * seconds) * left;
        } else {
            float wave = stiffness * (float) Math.sqrt(1f - damping * damping);
            float cos = (float) Math.cos(wave * seconds);
            float sin = (float) Math.sin(wave * seconds);
            float now = left * (away * cos + push / wave * sin);
            value = target + now;
            speed = left * (push * cos - away * wave * sin) - fade * now;
        }
        if (Math.abs(value - target) < STILL * unit && Math.abs(speed) < STILL_SPEED * unit) {
            value = target;
            moving = false;
            speed = 0f;
        }
    }
}
