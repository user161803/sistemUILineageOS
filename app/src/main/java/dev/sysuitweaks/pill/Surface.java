package dev.sysuitweaks.pill;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.os.Bundle;
import android.view.View;

import dev.sysuitweaks.Prefs;

/** De qué están hechos la píldora, la burbuja y el reproductor: fondo, borde de luz y sombra. */
final class Surface {
    /** Luz del borde arriba, en medio y abajo. */
    private static final int[] LIGHT = {0x73FFFFFF, 0x1AFFFFFF, 0x33FFFFFF};
    private static final float[] LIGHT_AT = {0f, 0.55f, 1f};
    private static final float SHADOW = 0.24f;
    /** El desenfoque apaga los colores: esto se los devuelve. */
    static final ColorFilter VIVID = vivid();

    /**
     * {@code d} es la distancia al borde, negativa dentro. Cerca de él se mira más hacia el centro,
     * como a través de un canto redondeado, y cada color se desvía un poco distinto.
     */
    private static final String LENS = """
            uniform shader scene;
            uniform float3 place;
            uniform float2 middle;
            uniform float2 reach;
            uniform float corner;
            uniform float rim;
            uniform float bend;
            uniform float4 tint;

            float edge(float2 p) {
                float2 q = abs(p) - reach + corner;
                return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - corner;
            }

            half4 look(float2 at) {
                return scene.eval(at * place.z + place.xy);
            }

            half4 main(float2 at) {
                float2 p = at - middle;
                float near = clamp(1.0 + edge(p) / rim, 0.0, 1.0);
                float2 away = float2(edge(p + float2(1.0, 0.0)) - edge(p - float2(1.0, 0.0)),
                        edge(p + float2(0.0, 1.0)) - edge(p - float2(0.0, 1.0)));
                away /= max(length(away), 0.001);
                float push = bend * (1.0 - sqrt(max(0.0, 1.0 - near * near)));
                float3 color = float3(look(at - away * push * 0.88).r, look(at - away * push).g,
                        look(at - away * push * 1.12).b);
                float gray = dot(color, float3(0.2126, 0.7152, 0.0722));
                color = mix(float3(gray), color, 1.25);
                color = mix(color, tint.rgb, tint.a);
                float shine = pow(near, 4.0) * dot(away, float2(-0.45, -0.89));
                color += 0.22 * max(shine, 0.0) + 0.10 * max(-shine, 0.0);
                return half4(half3(clamp(color, 0.0, 1.0)), 1.0);
            }
            """;

    private static ColorFilter vivid() {
        ColorMatrix matrix = new ColorMatrix();
        matrix.setSaturation(1.25f);
        return new ColorMatrixColorFilter(matrix);
    }

    private final View view;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint light = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shade = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Shader glow = new LinearGradient(0f, 0f, 0f, 1f, LIGHT, LIGHT_AT,
            Shader.TileMode.CLAMP);
    private final Matrix matrix = new Matrix();
    private final Path outside = new Path();
    private final RectF inner = new RectF();
    private final RectF onScreen = new RectF();
    private final int[] origin = new int[2];
    /** Si ese sitio lo han dicho desde fuera. */
    private boolean pinned;
    private Material material = Material.FROSTED;
    private boolean border;
    private Scenery scenery;
    private RuntimeShader lens;
    private Shader frost;
    private int behind;

    Surface(View view) {
        this.view = view;
        light.setStyle(Paint.Style.STROKE);
    }

    void setSettings(Bundle settings) {
        material = Prefs.PILL_MATERIAL.get(settings);
        border = Prefs.PILL_BORDER.get(settings);
    }

    /** @param scenery o null si no se sabe qué hay detrás, p. ej. con un fondo animado */
    void setScenery(Scenery scenery) {
        this.scenery = scenery;
        lens = null;
        frost = null;
    }

    /** Dónde empieza la vista en la pantalla, para quien lo sepa mejor que ella. */
    void pin(int x, int y) {
        pinned = true;
        origin[0] = x;
        origin[1] = y;
    }

    /** Otra vez donde diga la vista. */
    void unpin() {
        pinned = false;
    }

    private void locate() {
        if (!pinned) view.getLocationOnScreen(origin);
    }

    /**
     * Mira qué tiene detrás ahora mismo.
     *
     * @return si ha cambiado
     */
    boolean look(RectF shape) {
        int now = 0;
        if (scenery != null && material != Material.PLAIN) {
            locate();
            onScreen.set(shape);
            onScreen.offset(origin[0], origin[1]);
            now = scenery.at(onScreen);
        }
        if (now == behind) return false;
        behind = now;
        return true;
    }

    /** El color que hay detrás, o 0 si no se sabe. */
    int behind() {
        return behind;
    }

    /**
     * @param opacity 0..1, cuánto tapa el color
     * @param strength 0..1; en la pantalla siempre activa no queda nada
     */
    void draw(Canvas canvas, RectF shape, float corner, int color, float opacity, float strength) {
        if (strength <= 0f) return;
        shadow(canvas, shape, corner, strength);
        fill(canvas, null, shape, corner, color, opacity, strength);
        edge(canvas, shape, corner, strength);
    }

    /**
     * Lo de dentro, sin sombra ni borde.
     *
     * @param path si no es un rectángulo redondeado; entonces lo otro es lo que ocupa y, más o menos, sus esquinas
     */
    void fill(Canvas canvas, Path path, RectF shape, float corner, int color, float opacity,
            float strength) {
        if (material == Material.PLAIN || scenery == null) {
            paint.setColor(PillView.withAlpha(color, opacity * strength));
            paint(canvas, path, shape, corner);
            return;
        }
        locate();
        // Sin la GPU, p. ej. en una captura, Android no admite este tipo de pintura.
        boolean bends = material == Material.GLASS && canvas.isHardwareAccelerated();
        paint.setShader(bends ? lens(shape, corner, color, opacity) : frost());
        paint.setColorFilter(bends ? null : VIVID);
        paint.setAlpha(Math.round(255 * strength));
        paint(canvas, path, shape, corner);
        paint.setShader(null);
        paint.setColorFilter(null);
        if (!bends) {
            paint.setColor(PillView.withAlpha(color, opacity * strength));
            paint(canvas, path, shape, corner);
        }
    }

    private void paint(Canvas canvas, Path path, RectF shape, float corner) {
        if (path == null) canvas.drawRoundRect(shape, corner, corner, paint);
        else canvas.drawPath(path, paint);
    }

    /** Si tapa del todo lo que tiene detrás: enseña su propia copia borrosa del fondo. */
    boolean covers() {
        return material != Material.PLAIN && scenery != null;
    }

    /** El fondo de pantalla borroso, justo donde está. */
    private Shader frost() {
        if (frost == null) frost = scenery.shader();
        scenery.place(matrix, origin[0], origin[1]);
        frost.setLocalMatrix(matrix);
        return frost;
    }

    private Shader lens(RectF shape, float corner, int color, float opacity) {
        if (lens == null) {
            lens = new RuntimeShader(LENS);
            lens.setInputShader("scene", scenery.shader());
        }
        float scale = scenery.scale();
        lens.setFloatUniform("place", scenery.left() + origin[0] * scale,
                scenery.top() + origin[1] * scale, scale);
        lens.setFloatUniform("middle", shape.centerX(), shape.centerY());
        lens.setFloatUniform("reach", shape.width() / 2f, shape.height() / 2f);
        lens.setFloatUniform("corner", corner);
        lens.setFloatUniform("rim", Math.min(dp(14), shape.height() / 2f));
        lens.setFloatUniform("bend", dp(26));
        lens.setFloatUniform("tint", Color.red(color) / 255f, Color.green(color) / 255f,
                Color.blue(color) / 255f, opacity);
        return lens;
    }

    void shadow(Canvas canvas, RectF shape, float corner, float strength) {
        shadow(canvas, shape, corner, strength, 10);
    }

    /**
     * Solo por fuera: lo de dentro es translúcido y se vería sucio.
     *
     * @param height lo que parece que se levanta, en dp
     */
    void shadow(Canvas canvas, RectF shape, float corner, float strength, int height) {
        if (material == Material.PLAIN || strength <= 0f || height == 0) return;
        outside.rewind();
        outside.addRoundRect(shape, corner, corner, Path.Direction.CW);
        int save = canvas.save();
        canvas.clipOutPath(outside);
        shade.setShadowLayer(dp(height), 0f, 0.3f * dp(height),
                PillView.withAlpha(Color.BLACK, SHADOW * strength));
        // Un píxel más pequeña que el hueco, para que no asome más que su sombra.
        inner.set(shape);
        inner.inset(1f, 1f);
        canvas.drawRoundRect(inner, corner, corner, shade);
        canvas.restoreToCount(save);
    }

    /** Lo mismo con cualquier forma, siempre que sea opaca: la tapa ella. */
    void shadow(Canvas canvas, Path shape, float strength, int height) {
        if (material == Material.PLAIN || strength <= 0f) return;
        shade.setShadowLayer(dp(height), 0f, 0.3f * dp(height),
                PillView.withAlpha(Color.BLACK, SHADOW * strength));
        canvas.drawPath(shape, shade);
    }

    void edge(Canvas canvas, RectF shape, float corner, float strength) {
        if (strength <= 0f || material == Material.PLAIN && !border) return;
        float width = dp(1);
        inner.set(shape);
        inner.inset(width / 2f, width / 2f);
        lit(shape, width, strength);
        float round = Math.max(0f, corner - width / 2f);
        canvas.drawRoundRect(inner, round, round, light);
    }

    /** @param bounds lo que ocupa la forma */
    void edge(Canvas canvas, Path shape, RectF bounds, float strength) {
        if (strength <= 0f || material == Material.PLAIN && !border) return;
        // La mitad de fuera se recorta.
        lit(bounds, 2f * dp(1), strength);
        int save = canvas.save();
        canvas.clipPath(shape);
        canvas.drawPath(shape, light);
        canvas.restoreToCount(save);
    }

    /** @param inside por donde pasa la línea, ya metida hacia dentro: así no hay que recortar nada */
    void edgeAlong(Canvas canvas, Path inside, RectF bounds, float strength) {
        if (strength <= 0f || material == Material.PLAIN && !border) return;
        lit(bounds, dp(1), strength);
        canvas.drawPath(inside, light);
    }

    /** Lo que mide de ancho. */
    float edgeWidth() {
        return dp(1);
    }

    private void lit(RectF shape, float width, float strength) {
        light.setStrokeWidth(width);
        if (material == Material.PLAIN) {
            light.setShader(null);
            light.setColor(PillView.withAlpha(Color.WHITE, 0.35f * strength));
        } else {
            matrix.setScale(1f, Math.max(1f, shape.height()));
            matrix.postTranslate(0f, shape.top);
            glow.setLocalMatrix(matrix);
            light.setShader(glow);
            light.setAlpha(Math.round(255 * strength));
        }
    }

    private float dp(int value) {
        return value * view.getResources().getDisplayMetrics().density;
    }
}
