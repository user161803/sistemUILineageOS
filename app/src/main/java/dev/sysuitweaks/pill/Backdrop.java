package dev.sysuitweaks.pill;

import android.annotation.SuppressLint;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.view.View;
import android.view.WindowManager;

/**
 * Fondo de pantalla desenfocado y teñido. El desenfoque lo hace el sistema con lo que hay detrás de la
 * ventana; si no puede (ahorro de batería, vista previa), los colores son casi opacos.
 */
final class Backdrop {
    private static final float WITHOUT_BLUR = 0.9f;
    private static final int NUDGE_MS = 400;

    /**
     * Tres manchas muy difusas que van y vienen despacio sobre el degradado. Mezclar colores nunca da uno
     * más claro que el más claro de ellos, así que el texto se lee igual. El ruido evita que se vean
     * escalones.
     */
    private static final String FLOW = """
            uniform float2 size;
            uniform float time;
            uniform float3 upper;
            uniform float3 lower;
            uniform float3 accent;

            float spot(float2 p, float2 at, float tight) {
                float2 away = p - at;
                return exp(-dot(away, away) * tight);
            }

            half4 main(float2 at) {
                float tall = size.y / size.x;
                float2 p = at / size.x;
                float3 color = mix(upper, lower, smoothstep(0.0, 1.0, at.y / size.y));
                float2 a = float2(0.22 + 0.30 * sin(time * 0.31), tall * (0.24 + 0.18 * cos(time * 0.23)));
                float2 b = float2(0.80 + 0.30 * cos(time * 0.27), tall * (0.50 + 0.22 * sin(time * 0.21)));
                float2 c = float2(0.40 + 0.38 * sin(time * 0.19 + 2.0),
                        tall * (0.82 + 0.14 * cos(time * 0.25 + 1.0)));
                color = mix(color, accent, 0.95 * spot(p, a, 2.6));
                color = mix(color, lower, 0.85 * spot(p, b, 3.2));
                color = mix(color, mix(upper, accent, 0.5), 0.75 * spot(p, c, 3.4));
                float grain = fract(sin(dot(at, float2(12.9898, 78.233))) * 43758.5453) - 0.5;
                return half4(half3(clamp(color + grain / 160.0, 0.0, 1.0)), 1.0);
            }
            """;

    private final View view;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private Drawable blur;
    private boolean nudged;
    private long nudgedAt;
    private RuntimeShader flow;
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
     * con el panel quieto, el fondo se queda nítido. Por eso, a pantalla completa, cada poco se
     * alarga o se encoge un píxel que cae fuera, y así vuelve a mandarla.
     *
     * @param radius desenfoque en px
     * @param upper color de arriba, que se funde con el de abajo
     * @param accent otro, que va y viene entre los dos
     * @param time por dónde van las manchas, en segundos, o -1 para dejar solo el degradado
     * @param opacity 0..1, cuánto tapan esos colores
     * @param progress 0..1, cuánto desenfoca
     * @param filled 0..1, cuánto se ven los colores
     */
    void draw(Canvas canvas, RectF shape, float corner, int radius, int upper, int lower,
            int accent, float time, float opacity, float progress, float filled) {
        boolean blurs = blur != null && radius > 0 && canvas.isHardwareAccelerated()
                && view.getContext().getSystemService(WindowManager.class)
                        .isCrossWindowBlurEnabled();
        if (blurs) {
            try {
                call("setBlurRadius", int.class, Math.round(radius * progress));
                call("setCornerRadius", float.class, corner);
                int right = Math.round(shape.right);
                long now = SystemClock.uptimeMillis();
                if (right < view.getWidth()) {
                    nudged = false;
                } else if (now - nudgedAt >= NUDGE_MS) {
                    nudged = !nudged;
                    nudgedAt = now;
                }
                blur.setBounds(Math.round(shape.left), Math.round(shape.top),
                        nudged ? right + 1 : right, Math.round(shape.bottom));
                blur.draw(canvas);
            } catch (ReflectiveOperationException e) {
                blur = null;
                blurs = false;
            }
        }
        if (!blurs && radius > 0) opacity = Math.max(opacity, WITHOUT_BLUR);
        // Sin la GPU, p. ej. en una captura, Android no admite este tipo de pintura.
        paint.setShader(time >= 0f && canvas.isHardwareAccelerated()
                ? flow(upper, lower, accent, time) : gradient(upper, lower));
        paint.setAlpha(Math.round(255 * opacity * filled));
        canvas.drawRoundRect(shape, corner, corner, paint);
    }

    private Shader flow(int upper, int lower, int accent, float time) {
        if (flow == null) flow = new RuntimeShader(FLOW);
        flow.setFloatUniform("size", Math.max(1, view.getWidth()), Math.max(1, view.getHeight()));
        flow.setFloatUniform("time", time);
        color("upper", upper);
        color("lower", lower);
        color("accent", accent);
        return flow;
    }

    private void color(String name, int color) {
        flow.setFloatUniform(name, Color.red(color) / 255f, Color.green(color) / 255f,
                Color.blue(color) / 255f);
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
