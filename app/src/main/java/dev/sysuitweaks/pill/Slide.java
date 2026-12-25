package dev.sysuitweaks.pill;

import android.animation.ValueAnimator;
import android.view.animation.PathInterpolator;

/** Un valor que va hacia su destino con una animación. */
public final class Slide {
    private final Runnable onChange;
    private ValueAnimator animator;
    private float value;
    private float target;

    /** @param onChange se llama en cada fotograma de la animación */
    public Slide(Runnable onChange) {
        this.onChange = onChange;
    }

    public float get() {
        return value;
    }

    public float target() {
        return target;
    }

    public void to(float target, long millis) {
        if (this.target == target) return;
        this.target = target;
        cancel();
        if (value == target) return;
        ValueAnimator next = ValueAnimator.ofFloat(value, target);
        next.setDuration(millis);
        next.setInterpolator(new PathInterpolator(0.2f, 0f, 0f, 1f));
        next.addUpdateListener(a -> {
            value = (float) a.getAnimatedValue();
            onChange.run();
        });
        animator = next;
        next.start();
    }

    /** Lo pone ahí al momento, p. ej. porque lo lleva el dedo. */
    public void set(float value) {
        cancel();
        target = value;
        if (this.value == value) return;
        this.value = value;
        onChange.run();
    }

    private void cancel() {
        if (animator != null) animator.cancel();
        animator = null;
    }
}
