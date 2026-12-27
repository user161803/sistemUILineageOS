package dev.sysuitweaks.pill;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.view.View;

/** La línea de color que rodea por dentro la tarjeta de una app en recientes. */
public final class CardLine extends Drawable {
    /** Menos que esto no se nota, y no merece la pena volver a dibujar la tarjeta. */
    private static final float STEP = 1f / 64;

    private final View view;
    private final Outline outline;
    private final RectF shape = new RectF();
    /** Lo que la oscurece. */
    private final Paint black = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float corner;
    private float strength;
    /** El de la app; 0 si aún no se ha puesto. */
    private int app;

    /** @param view la que la lleva encima */
    public CardLine(View view) {
        this.view = view;
        outline = new Outline(view);
        black.setAlpha(0);
    }

    public void dress(Bundle settings) {
        outline.setSettings(settings);
        app = 0;
        view.invalidate();
    }

    /** El que más destaca del icono, que se queda como estaba; gris si no se puede mirar. */
    public static int colorOf(Drawable icon) {
        Drawable.ConstantState state = icon.getConstantState();
        if (state != null) return Palette.of(state.newDrawable().mutate());
        Rect bounds = icon.copyBounds();
        int alpha = icon.getAlpha();
        try {
            return Palette.of(icon);
        } finally {
            icon.setBounds(bounds);
            icon.setAlpha(alpha);
        }
    }

    /** @param app el de la app; el ajuste de la línea dice si es ese u otro */
    public void setColor(int app) {
        if (this.app == app) return;
        this.app = app;
        outline.setColor(outline.color(app, false, Color.WHITE), strength == 0f);
    }

    /**
     * Se llama antes de dibujar cada fotograma.
     *
     * @param shade cuánto se oscurece la tarjeta, 0..1
     */
    public void follow(float left, float top, float right, float bottom, float corner, float strength,
            float shade) {
        float now = Math.round(strength / STEP) * STEP;
        int dark = Math.round(255 * Math.max(0f, Math.min(1f, shade)));
        if (now == this.strength && dark == black.getAlpha()
                && (now == 0f && dark == 0 || corner == this.corner && shape.left == left
                && shape.top == top && shape.right == right && shape.bottom == bottom)) return;
        shape.set(left, top, right, bottom);
        this.corner = corner;
        this.strength = now;
        black.setAlpha(dark);
        view.invalidate();
    }

    @Override
    public void draw(Canvas canvas) {
        if (black.getAlpha() > 0) canvas.drawRoundRect(shape, corner, corner, black);
        if (strength > 0f) outline.draw(canvas, shape, corner, outline.shown(), strength);
    }

    @Override
    public void setAlpha(int alpha) {}

    @Override
    public void setColorFilter(ColorFilter filter) {}

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
