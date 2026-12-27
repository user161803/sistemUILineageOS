package dev.sysuitweaks.pill;

import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Matrix;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.view.View;

import dev.sysuitweaks.Prefs;
import dev.sysuitweaks.anim.Motion;

/**
 * El fondo de un botón que se mueve por la pantalla: del material de la píldora, que enseña siempre lo que
 * le toca detrás. Se hunde al tocarlo, y al aparecer sube hasta su sitio.
 */
public final class Slab extends Drawable {
    private static final float SUNK = 0.08f;
    private static final int DOWN_MS = 90;
    private static final int UP_MS = 420;
    private static final float UP_BOUNCE = 0.5f;
    private static final float SMALLEST = 0.8f;
    private static final float RISE_DP = 14f;
    private static final int BORN_MS = 460;
    private static final float BORN_BOUNCE = 0.62f;
    private static final float DISABLED = 0.38f;
    private static final float SOFT = 0.72f;

    private final View view;
    private final Pane pane;
    private final RectF shape = new RectF();
    private final Matrix matrix = new Matrix();
    private final Glide press = new Glide(this::move, 1f / 500);
    private final Glide born = new Glide(this::move, 1f / 500);
    private final Runnable comes = this::come;
    private final int[] at = new int[2];
    private int wasX;
    private int wasY;
    private Bundle settings = Bundle.EMPTY;
    private Motion motion = Motion.NATURAL;
    private int slowdown = 1;
    /** Negativa si son las del estilo. */
    private float corner = -1f;
    private float opacity;
    private boolean down;
    private boolean here;
    /** Si hay que volver a mirar qué tiene detrás, y si aún no se ha mirado nunca. */
    private boolean stale = true;
    private boolean fresh = true;

    public Slab(View view) {
        this.view = view;
        pane = new Pane(view);
        born.set(1f);
    }

    /** @param scenery el fondo de inicio, o null si no se sabe cómo es */
    public void dress(Bundle settings, Scenery scenery) {
        this.settings = settings;
        motion = Prefs.MOTION.get(settings);
        pane.dress(settings, scenery);
        stale = fresh = true;
        invalidateSelf();
    }

    /** Para verlo más despacio en la vista previa. */
    public void setSlowdown(int slowdown) {
        this.slowdown = slowdown;
    }

    /** @param app el de la línea, o 0 si es el del estilo */
    public void setColor(int app) {
        pane.setColor(app);
    }

    public int color() {
        return pane.color();
    }

    /** Cuando no ocupa la vista entera. */
    public void setShape(Rect shape, float corner) {
        if (this.corner == corner && this.shape.left == shape.left && this.shape.top == shape.top
                && this.shape.right == shape.right && this.shape.bottom == shape.bottom) return;
        this.shape.set(shape);
        this.corner = corner;
        invalidateSelf();
    }

    /** Las del estilo, para algo así de alto. */
    public static float corner(Bundle settings, float height) {
        return Prefs.PILL_CORNERS.percent(settings) * height / 2f;
    }

    /** Si tapa del todo lo que tiene detrás. */
    public boolean covers() {
        return pane.surface.covers();
    }

    /**
     * Se llama antes de dibujar cada fotograma.
     *
     * @return si ha cambiado el color con el que se escribe
     */
    public boolean follow() {
        view.getLocationOnScreen(at);
        boolean moves = at[0] != wasX || at[1] != wasY;
        wasX = at[0];
        wasY = at[1];
        if (moves) {
            stale = true;
            if (covers()) invalidateSelf();
        }
        // Android no le dice lo que mide hasta que lo dibuja, y sin saberlo no se puede mirar.
        if (corner < 0f) shape.set(0f, 0f, view.getWidth(), view.getHeight());
        // En marcha no se decide: el texto cambiaría de color por el camino.
        if (shape.isEmpty() || !stale || moves && !fresh) return false;
        int ink = pane.ink().text();
        opacity = pane.choose(shape, fresh).opacity();
        if (!covers()) opacity = Math.max(opacity, Pane.LEAST_OPACITY);
        boolean changed = fresh || ink != pane.ink().text();
        stale = fresh = false;
        invalidateSelf();
        return changed;
    }

    /** Con qué se escribe encima, también cuando no se puede tocar. */
    public ColorStateList ink() {
        int ink = pane.ink().text();
        return new ColorStateList(new int[][] {{-android.R.attr.state_enabled}, {}},
                new int[] {PillView.withAlpha(ink, DISABLED), ink});
    }

    /** Y lo que importa menos. */
    public int soft() {
        return PillView.withAlpha(pane.ink().text(), SOFT);
    }

    /**
     * @param here si se ve algo de la vista: cuánto, lo dice Android
     * @param wait lo que espera a los que aparecen antes que este, en milisegundos
     */
    public void show(boolean here, long wait) {
        if (this.here == here) return;
        this.here = here;
        view.removeCallbacks(comes);
        born.set(here ? 0f : 1f);
        if (!here) return;
        if (wait > 0) view.postDelayed(comes, wait * slowdown);
        else come();
    }

    /** Si acaba de aparecer y aún no ha empezado a subir. */
    public boolean isWaiting() {
        return here && born.get() == 0f;
    }

    private void come() {
        born.bounceTo(1f, BORN_MS * motion.pace() * slowdown, motion.damping(BORN_BOUNCE));
    }

    /** Deja la vista como la tenía Android. */
    public void undress() {
        view.removeCallbacks(comes);
        press.stop();
        born.stop();
        view.setAnimationMatrix(null);
    }

    private void move() {
        float missing = 1f - born.get();
        float size = (1f - SUNK * press.get()) * (1f - (1f - SMALLEST) * missing);
        if (size == 1f && missing == 0f) {
            view.setAnimationMatrix(null);
            return;
        }
        // Android la aplica antes de desplazar la vista: su centro está donde se ve.
        matrix.setScale(size, size, shape.centerX() + view.getTranslationX(),
                shape.centerY() + view.getTranslationY());
        matrix.postTranslate(0f, missing * RISE_DP * view.getResources().getDisplayMetrics().density);
        view.setAnimationMatrix(matrix);
    }

    @Override
    public boolean isStateful() {
        return true;
    }

    @Override
    protected boolean onStateChange(int[] state) {
        boolean pressed = false;
        for (int one : state) pressed |= one == android.R.attr.state_pressed;
        if (pressed == down) return false;
        down = pressed;
        if (down) press.springTo(1f, DOWN_MS * slowdown);
        else press.bounceTo(0f, UP_MS * motion.pace() * slowdown, motion.damping(UP_BOUNCE));
        return true;
    }

    @Override
    public void draw(Canvas canvas) {
        if (fresh || shape.isEmpty()) return;
        float most = Math.min(shape.width(), shape.height()) / 2f;
        pane.draw(canvas, shape, Math.min(most, corner < 0f ? corner(settings, shape.height()) : corner),
                opacity, 0);
    }

    /** Lo que se ve de la vista ya lo dice ella. */
    @Override
    public void setAlpha(int alpha) {}

    @Override
    public void setColorFilter(ColorFilter filter) {}

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
