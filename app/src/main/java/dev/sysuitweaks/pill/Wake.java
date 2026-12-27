package dev.sysuitweaks.pill;

import android.graphics.Matrix;
import android.os.Bundle;
import android.view.View;

import dev.sysuitweaks.Prefs;
import dev.sysuitweaks.anim.Motion;

/**
 * La estela de algo que sube o baja: lo que lleva dentro lo sigue con retraso, y más cuanto más abajo está.
 * Sale de la velocidad, así que da igual si lo mueve el dedo o una animación, y quieto no se nota.
 */
public final class Wake {
    /** Lo que tarda en alcanzarlo lo de arriba, y lo de abajo. */
    private static final float NEAR_MS = 190f;
    private static final float FAR_MS = 420f;
    private static final float LOOSE = 0.68f;
    /** El retraso con el que ya va por la mitad de lo que puede separarse. */
    private static final float HALF_DP = 100f;
    /** Lo que se separan al subir y, para que no se monten unas en otras, al bajar. */
    private static final float RISE_DP = 130f;
    private static final float FALL_DP = 80f;
    /** Lo que se mueve ya lo de más arriba. */
    private static final float LEAST = 0.18f;
    private static final float SMALLER = 0.16f;
    private static final float BEND_UP_DP = 22f;
    private static final float BEND_DOWN_DP = 12f;

    private final Glide near;
    private final Glide far;
    private final float density;
    private final Matrix matrix = new Matrix();
    private Motion motion = Motion.NATURAL;
    private float slowdown = 1f;
    private float at;

    /**
     * @param scale lo grande que es todo; 1 es lo normal
     * @param onChange se llama en cada fotograma mientras algo no haya llegado
     */
    public Wake(View view, float scale, Runnable onChange) {
        density = view.getResources().getDisplayMetrics().density * scale;
        near = new Glide(onChange, 1f);
        far = new Glide(onChange, 1f);
    }

    /** @param slowdown por cuánto se alarga todo; 1 es lo normal */
    public void dress(Bundle settings, float slowdown) {
        motion = Prefs.MOTION.get(settings);
        this.slowdown = slowdown;
    }

    /** Está ahí, sin que se note cómo ha llegado. */
    public void place(float y) {
        at = y;
        near.set(y);
        far.set(y);
    }

    /** Ha ido hasta ahí. */
    public void follow(float y) {
        if (y == at) return;
        at = y;
        float pace = motion.pace() * slowdown;
        near.bounceTo(y, NEAR_MS * pace, motion.damping(LOOSE));
        far.bounceTo(y, FAR_MS * pace, motion.damping(LOOSE));
    }

    public float at() {
        return at;
    }

    /** Si todo ha llegado. */
    public boolean isStill() {
        return !near.isMoving() && !far.isMoving() && near.get() == at && far.get() == at;
    }

    /** -1..1, lo que se queda atrás; negativo si baja. Se resiste más cuanto más se separa. */
    private float pull(float depth) {
        float behind = near.get() + (far.get() - near.get()) * depth - at;
        return behind / (Math.abs(behind) + HALF_DP * density);
    }

    /**
     * @param depth 0 lo de arriba del todo, 1 lo de abajo
     * @param top lo mismo de lo primero de su lista: eso nunca sube, que se cortaría contra el borde
     * @param side -1..1, de un lado al otro: por el medio va un poco por delante, como el borde
     * @return los píxeles que hay que bajarlo
     */
    public float shift(float depth, float top, float side) {
        depth = Blob.clamp(depth);
        float pull = pull(depth);
        return pull * density * (0.85f + 0.3f * side * side) * (pull > 0f
                ? RISE_DP * (LEAST + (1f - LEAST) * depth) : FALL_DP * Math.max(0f, depth - top));
    }

    /** Lo que mide respecto a lo normal. */
    public float size(float depth) {
        depth = Blob.clamp(depth);
        return 1f - SMALLER * Math.max(0f, pull(depth)) * (LEAST + (1f - LEAST) * depth);
    }

    /** Los píxeles que sobresale por el medio el borde de arriba; negativo si se hunde. */
    public float bend() {
        float pull = pull(0f);
        return pull * (pull > 0f ? BEND_UP_DP : BEND_DOWN_DP) * density;
    }

    /** Coloca una vista donde le toca, sin tocar lo que le haya puesto quien la lleva. */
    public void carry(View view, float depth, float top, float side) {
        float size = size(depth);
        matrix.setScale(size, size, view.getWidth() / 2f, view.getHeight() / 2f);
        matrix.postTranslate(0f, shift(depth, top, side));
        view.setAnimationMatrix(matrix);
    }

    /** La barrita de la que se tira: va con el borde y se estira un poco. */
    public void carryHandle(View view) {
        matrix.setScale(1f + 0.45f * Math.abs(pull(0f)), 1f, view.getWidth() / 2f, 0f);
        matrix.postTranslate(0f, -0.7f * bend());
        view.setAnimationMatrix(matrix);
    }
}
