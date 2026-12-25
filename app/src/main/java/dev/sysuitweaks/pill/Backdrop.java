package dev.sysuitweaks.pill;

import android.annotation.SuppressLint;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.view.WindowManager;

/**
 * Fondo de pantalla desenfocado y oscurecido. El desenfoque lo hace el sistema con lo que hay detrás
 * de la ventana; si no puede (ahorro de batería, vista previa), se usa un color casi opaco.
 */
final class Backdrop {
    private static final float WITHOUT_BLUR = 0.9f;

    private final View view;
    private final GradientDrawable plain = new GradientDrawable();
    private Drawable blur;

    Backdrop(View view) {
        this.view = view;
    }

    /** API interna de Android: SystemUI puede usarla, una app normal no. */
    @SuppressLint({"PrivateApi", "BlockedPrivateApi"})
    void attach() {
        blur = null;
        try {
            Object window = View.class.getMethod("getViewRootImpl").invoke(view);
            blur = (Drawable) window.getClass().getMethod("createBackgroundBlurDrawable")
                    .invoke(window);
        } catch (ReflectiveOperationException | RuntimeException e) {
            // Se queda el color liso.
        }
    }

    void detach() {
        blur = null;
    }

    /**
     * @param radius desenfoque en px
     * @param dim 0..1, cuánto se oscurece
     * @param progress 0..1, cuánto se ve
     */
    void draw(Canvas canvas, RectF shape, float corner, int radius, float dim, float progress) {
        boolean blurs = blur != null && radius > 0 && canvas.isHardwareAccelerated()
                && view.getContext().getSystemService(WindowManager.class)
                        .isCrossWindowBlurEnabled();
        float opacity = progress * (blurs || radius == 0 ? dim : Math.max(dim, WITHOUT_BLUR));
        int color = PillView.withAlpha(Color.BLACK, opacity);
        Drawable drawable = plain;
        if (blurs) {
            try {
                call("setBlurRadius", int.class, Math.round(radius * progress));
                call("setCornerRadius", float.class, corner);
                call("setColor", int.class, color);
                drawable = blur;
            } catch (ReflectiveOperationException e) {
                blur = null;
            }
        }
        if (drawable == plain) {
            plain.setColor(color);
            plain.setCornerRadius(corner);
        }
        drawable.setBounds(Math.round(shape.left), Math.round(shape.top),
                Math.round(shape.right), Math.round(shape.bottom));
        drawable.draw(canvas);
    }

    private void call(String method, Class<?> type, Object value)
            throws ReflectiveOperationException {
        blur.getClass().getMethod(method, type).invoke(blur, value);
    }
}
