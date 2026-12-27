package dev.sysuitweaks.pill;

import android.content.res.ColorStateList;
import android.graphics.BlendMode;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;

/**
 * Un fondo que Android puede tomar prestado: al abrir algo desde una vista, o al cerrarlo hacia ella, hace
 * crecer su fondo, y para eso lee y cambia sus esquinas, su tamaño y su transparencia. Solo sabe hacerlo
 * con uno de estos.
 */
abstract class Loan extends GradientDrawable {
    private final RectF bounds = new RectF();
    private int alpha = 255;

    /** Las de la vista: Android las pregunta con el fondo ya estirado, y luego se las devuelve. */
    abstract float corner();

    abstract void paint(Canvas canvas, RectF bounds, float corner, float strength);

    @Override
    public void draw(Canvas canvas) {
        bounds.set(getBounds());
        float[] borrowed = getCornerRadii();
        paint(canvas, bounds, borrowed != null ? borrowed[0] : corner(), alpha / 255f);
    }

    @Override
    public float getCornerRadius() {
        return corner();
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
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }

    /** Los colores de Android no se le ponen a este. */
    @Override
    public void setTintList(ColorStateList tint) {}

    @Override
    public void setTintBlendMode(BlendMode mode) {}

    @Override
    public void setColorFilter(ColorFilter filter) {}
}
