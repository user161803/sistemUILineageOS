package dev.sysuitweaks.pill;

import android.annotation.SuppressLint;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.WindowManager;

/**
 * Fondo de pantalla desenfocado y teñido. El desenfoque lo hace el sistema con lo que hay detrás de la
 * ventana; si no puede (ahorro de batería, vista previa), los colores son casi opacos.
 */
final class Backdrop {
    private static final float WITHOUT_BLUR = 0.9f;

    private final View view;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private Drawable blur;
    private boolean nudged;
    private Shader gradient;
    private int upper;
    private int lower;
    private int height;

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
     * Android solo manda la zona desenfocada al compositor cuando cambia de sitio: si allí se pierde
     * con el panel quieto, el fondo se queda nítido. Por eso, a pantalla completa, cada dibujo la
     * alarga o la encoge un píxel que cae fuera, y así vuelve a mandarla.
     *
     * @param radius desenfoque en px
     * @param upper color de arriba, que se funde con el de abajo
     * @param opacity 0..1, cuánto tapan esos colores
     * @param progress 0..1, cuánto se ve
     */
    void draw(Canvas canvas, RectF shape, float corner, int radius, int upper, int lower,
            float opacity, float progress) {
        boolean blurs = blur != null && radius > 0 && canvas.isHardwareAccelerated()
                && view.getContext().getSystemService(WindowManager.class)
                        .isCrossWindowBlurEnabled();
        if (blurs) {
            try {
                call("setBlurRadius", int.class, Math.round(radius * progress));
                call("setCornerRadius", float.class, corner);
                int right = Math.round(shape.right);
                nudged = right >= view.getWidth() && !nudged;
                blur.setBounds(Math.round(shape.left), Math.round(shape.top),
                        nudged ? right + 1 : right, Math.round(shape.bottom));
                blur.draw(canvas);
            } catch (ReflectiveOperationException e) {
                blur = null;
                blurs = false;
            }
        }
        if (!blurs && radius > 0) opacity = Math.max(opacity, WITHOUT_BLUR);
        paint.setShader(gradient(upper, lower));
        paint.setAlpha(Math.round(255 * opacity * progress));
        canvas.drawRoundRect(shape, corner, corner, paint);
    }

    /** De arriba abajo de la vista entera, así que no cambia al abrirse. */
    private Shader gradient(int upper, int lower) {
        int height = Math.max(1, view.getHeight());
        if (gradient == null || upper != this.upper || lower != this.lower || height != this.height) {
            this.upper = upper;
            this.lower = lower;
            this.height = height;
            gradient = new LinearGradient(0f, 0f, 0f, height, upper, lower, Shader.TileMode.CLAMP);
        }
        return gradient;
    }

    private void call(String method, Class<?> type, Object value)
            throws ReflectiveOperationException {
        blur.getClass().getMethod(method, type).invoke(blur, value);
    }
}
