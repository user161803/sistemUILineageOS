package dev.sysuitweaks.pill;

import android.graphics.RectF;
import android.view.View;
import android.view.ViewConfiguration;

import dev.sysuitweaks.anim.Motion;

/** Cómo se mueven la píldora y la burbuja: nacen como una gota, se estiran, y se hinchan bajo el dedo. */
final class Blob {
    private static final int BIRTH_MS = 502;
    private static final float BIRTH_BOUNCE = 0.63f;
    private static final float SMALLEST = 0.4f;
    private static final int STRETCH_WAIT_MS = 90;
    private static final int LEAVE_MS = 271;
    private static final int WIDTH_MS = 460;
    private static final float WIDTH_BOUNCE = 0.74f;
    private static final int CLEAR_MS = 433;
    private static final float SWELL = 0.045f;
    private static final int PRESS_MS = 200;
    private static final int DEEPEN_MS = 420;
    private static final int RELEASE_MS = 433;
    private static final float RELEASE_BOUNCE = 0.54f;
    private static final float GLOW = 0.1f;
    /** Lo que se encoge y se estira al llevarse una sorpresa. */
    private static final float JOLT_PER_SECOND = 1.5f;

    private final View view;
    private Motion motion = Motion.NATURAL;
    /** 0 sin nacer, 1 de su tamaño. */
    private final Glide born;
    /** 0 una gota, 1 del todo estirada. */
    private final Glide grown;
    /** Lo que ocupa estirada, en px. */
    private final Glide width;
    /** Lo desenfocado que está lo de dentro. */
    private final Glide haze;
    /** 1 pulsada, 2 a punto de abrirse. */
    private final Glide press;
    private final Glide jolt;
    private final Glide[] all;
    private final Runnable stretch;
    private final Runnable deepen;

    /** @param onChange se llama cada vez que cambia algo */
    Blob(View view, Runnable onChange) {
        this.view = view;
        born = new Glide(onChange, 1f / 250);
        grown = new Glide(onChange, 1f / 500);
        width = new Glide(onChange, 1f);
        haze = Glide.fraction(onChange);
        press = Glide.fraction(onChange);
        jolt = new Glide(onChange, 1f / 500);
        all = new Glide[] {born, grown, width, haze, press, jolt};
        stretch = () -> grown.bounceTo(1f, BIRTH_MS * motion.pace(), motion.damping(BIRTH_BOUNCE));
        deepen = () -> press.springTo(2f, DEEPEN_MS * motion.pace());
    }

    /** Ya nacida y estirada, para quien no la haga nacer. Aparte: avisa a la vista, que tiene que estar hecha. */
    void start() {
        born.set(1f);
        grown.set(1f);
    }

    void setMotion(Motion motion) {
        this.motion = motion;
    }

    void appear(boolean visible, boolean atOnce) {
        view.removeCallbacks(stretch);
        float target = visible ? 1f : 0f;
        if (atOnce) {
            born.set(target);
            grown.set(target);
            haze.set(0f);
            return;
        }
        float pace = motion.pace();
        if (!visible) {
            for (Glide glide : new Glide[] {grown, born}) glide.springTo(0f, LEAVE_MS * pace);
            haze.springTo(1f, LEAVE_MS * pace);
            return;
        }
        if (born.get() < 0.05f) haze.set(1f);
        born.bounceTo(1f, BIRTH_MS * pace, motion.damping(BIRTH_BOUNCE));
        haze.springTo(0f, CLEAR_MS * pace);
        view.postDelayed(stretch, (long) (STRETCH_WAIT_MS * pace));
    }

    /** @param opens si al mantenerla pulsada se va a abrir: entonces sigue hinchándose */
    void press(boolean opens) {
        press.springTo(1f, PRESS_MS * motion.pace());
        if (opens) view.postDelayed(deepen, ViewConfiguration.getTapTimeout());
    }

    void release() {
        view.removeCallbacks(deepen);
        if (press.target() == 0f) return;
        press.bounceTo(0f, RELEASE_MS * motion.pace(), motion.damping(RELEASE_BOUNCE));
    }

    void jolt() {
        jolt.kick(JOLT_PER_SECOND / motion.pace(), RELEASE_MS * motion.pace(),
                motion.damping(RELEASE_BOUNCE));
    }

    /** @param atOnce sin que se vea el camino */
    void setWidth(float target, boolean atOnce) {
        if (atOnce || width.get() == 0f) width.set(target);
        else width.bounceTo(target, WIDTH_MS * motion.pace(), motion.damping(WIDTH_BOUNCE));
    }

    /** Lo que ocupa ahora, entre una gota de ese alto y lo que haga falta. */
    float width(float height) {
        return Math.max(height, height + (width.get() - height) * grown.get());
    }

    float scale() {
        return (SMALLEST + (1f - SMALLEST) * born.get()) * (1f + SWELL * press.get())
                * (1f + jolt.get());
    }

    /** 0 sin salir, 1 en su sitio; al llegar se pasa un poco. */
    float risen() {
        return Math.max(0f, born.get());
    }

    /** 0 suelta, 1 pulsada, 2 a punto de abrirse. */
    float pressed() {
        return press.get();
    }

    /** 0..1, cuánto se ve de lo que no cabe en una gota. */
    float room() {
        return clamp(2f * grown.get() - 0.6f);
    }

    float haze() {
        return clamp(haze.get());
    }

    /** 0..1, la luz que tiene encima por estar pulsada. */
    float glow() {
        return GLOW * clamp(press.get());
    }

    /** Cómo se ve algo de esa forma, contando lo que se hincha. */
    void swell(RectF shape) {
        float less = (1f - scale()) / 2f;
        shape.inset(less * shape.width(), less * shape.height());
    }

    boolean isMoving() {
        for (Glide glide : all) {
            if (glide.isMoving()) return true;
        }
        return false;
    }

    /** Todo a su sitio de una vez. */
    void settle() {
        view.removeCallbacks(stretch);
        view.removeCallbacks(deepen);
        if (grown.target() < born.target()) grown.set(born.target());
        press.set(0f);
        for (Glide glide : all) glide.set(glide.target());
    }

    static float clamp(float value) {
        return Math.max(0f, Math.min(1f, value));
    }
}
