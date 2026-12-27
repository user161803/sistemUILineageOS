package dev.sysuitweaks.pill;

import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.widget.TextView;

import dev.sysuitweaks.Prefs;
import dev.sysuitweaks.anim.Motion;

/** El fondo de un campo de búsqueda: al escribir en él, se enciende la línea de color que lo rodea. */
public final class SearchField extends Drawable {
    private static final int FOCUS_MS = 300;
    /** Lo que se aclara al escribir, por si no hay línea. */
    private static final float BRIGHTER = 0.06f;
    /** Lo que crece por cada lado hasta llenar su hueco: fuera de él se cortaría. */
    private static final float GROWS_DP = 2f;
    private static final float LOOSE = 0.6f;

    private final TextView view;
    private final Outline outline;
    private final Glide focus;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF shape = new RectF();
    private TileLook look;
    private Motion motion = Motion.NATURAL;
    private float round = 1f;
    private int around;
    private int alpha = 255;

    /** @param view la que lo lleva de fondo */
    public SearchField(TextView view) {
        this.view = view;
        outline = new Outline(view);
        focus = Glide.fraction(view::invalidate);
    }

    /** También cambia el color de lo que se escribe. */
    public void dress(Bundle settings, TileLook look) {
        this.look = look;
        motion = Prefs.MOTION.get(settings);
        round = Prefs.PILL_CORNERS.percent(settings);
        outline.setSettings(settings);
        around = Outline.color(view.getContext(), settings, look.on(), false, look.ink());
        view.setTextColor(look.ink());
        view.setHintTextColor(look.soft());
        view.setCompoundDrawableTintList(ColorStateList.valueOf(look.soft()));
        view.invalidate();
    }

    @Override
    public boolean isStateful() {
        return true;
    }

    @Override
    protected boolean onStateChange(int[] state) {
        boolean writing = false;
        for (int one : state) writing |= one == android.R.attr.state_focused;
        if (focus.target() == (writing ? 1f : 0f)) return false;
        // Nada que ver todavía: que no se encienda al enseñarlo.
        if (!view.isShown()) focus.set(writing ? 1f : 0f);
        else focus.bounceTo(writing ? 1f : 0f, FOCUS_MS * motion.pace(), motion.damping(LOOSE));
        return true;
    }

    /** 0..1, lo encendida que está la línea. */
    float lit() {
        return Blob.clamp(focus.get());
    }

    @Override
    public void draw(Canvas canvas) {
        if (look == null) return;
        shape.set(getBounds());
        float less = GROWS_DP * view.getResources().getDisplayMetrics().density
                * Math.max(0f, 1f - focus.get());
        shape.inset(less, less);
        float corner = Math.min(shape.width(), shape.height()) / 2f * round;
        float strength = alpha / 255f;
        paint.setColor(PillView.withAlpha(look.ink(), strength
                * (Color.alpha(look.badge()) / 255f + BRIGHTER * lit())));
        canvas.drawRoundRect(shape, corner, corner, paint);
        outline.draw(canvas, shape, corner, around, strength * lit());
    }

    @Override
    public void setAlpha(int alpha) {
        if (this.alpha == alpha) return;
        this.alpha = alpha;
        invalidateSelf();
    }

    @Override
    public int getAlpha() {
        return alpha;
    }

    @Override
    public void setColorFilter(ColorFilter filter) {}

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
