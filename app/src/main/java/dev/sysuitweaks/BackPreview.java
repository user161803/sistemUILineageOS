package dev.sysuitweaks;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.os.Bundle;
import android.view.View;

import dev.sysuitweaks.anim.Motion;
import dev.sysuitweaks.pill.BackDrop;
import dev.sysuitweaks.pill.Glide;

/**
 * El gesto de volver de la vista previa: se tira un poco y se suelta, que no vuelve, y luego del todo. Los
 * valores los mueve aquí como lo haría Android.
 */
@SuppressLint("ViewConstructor")
final class BackPreview extends View {
    private static final float AT = 0.6f;
    /** Lo que se aleja del borde, en dp: con el dedo cerca, y al estirarla cuando ya vuelve. */
    private static final float NEAR = 38f;
    private static final float STRETCHED = 74f;
    private static final float ARROW_LONG = 6.4f;
    private static final float ARROW_HALF = 7.2f;

    private final BackDrop drop = new BackDrop(this);
    private final BackDrop.Pull pull = new BackDrop.Pull();
    private final Glide reach = new Glide(this::invalidate, 1f / 4);
    private final Glide shown = Glide.fraction(this::invalidate);
    private boolean left = true;

    BackPreview(Context context) {
        super(context);
    }

    /** @return lo que tarda, en milisegundos */
    long play(Bundle settings, int slowdown, PanelPreview.Later later) {
        drop.setSettings(settings);
        Motion motion = Prefs.MOTION.get(settings);
        // Primero desde un lado, sin llegar.
        later.run(300, () -> start(true));
        later.run(320, () -> reach.springTo(NEAR, 420L * slowdown));
        later.run(700 + 500L * slowdown, () -> reach.springTo(0f, 260L * slowdown));
        // Y luego desde el otro, hasta que se enciende.
        long again = 1000 + 900L * slowdown;
        later.run(again, () -> start(false));
        later.run(again + 20, () -> reach.springTo(NEAR, 320L * slowdown));
        later.run(again + 340L * slowdown, () -> {
            pull.ready = true;
            reach.bounceTo(BackDrop.READY_DP, 380L * slowdown, motion.damping(0.6f));
        });
        later.run(again + 400 + 760L * slowdown, () -> reach.springTo(STRETCHED, 420L * slowdown));
        later.run(again + 700 + 1300L * slowdown, () -> shown.springTo(0f, 200L * slowdown));
        return again + 900 + 1500L * slowdown;
    }

    void stop() {
        reach.set(0f);
        shown.set(0f);
        drop.stop();
    }

    private void start(boolean left) {
        this.left = left;
        pull.ready = false;
        reach.set(0f);
        shown.set(1f);
        drop.stop();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float density = getResources().getDisplayMetrics().density;
        pull.reach = Math.max(0f, reach.get()) * density;
        pull.shown = shown.get();
        pull.arrowLong = ARROW_LONG * density;
        pull.arrowHalf = ARROW_HALF * density;
        drop.draw(canvas, left, left ? 0f : getWidth(), AT * getHeight(), pull);
    }
}
