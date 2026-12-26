package dev.sysuitweaks.pill;

import android.graphics.Color;

/** Cuentas con colores: mezclas, y si un texto se lee encima. */
final class Tone {
    /** El contraste mínimo que piden las pautas de accesibilidad para un texto normal. */
    static final float READABLE = 4.5f;

    private Tone() {}

    /** Mezcla los tres componentes; la opacidad del resultado es total. */
    static int mix(int from, int to, float amount) {
        return Color.rgb(part(Color.red(from), Color.red(to), amount),
                part(Color.green(from), Color.green(to), amount),
                part(Color.blue(from), Color.blue(to), amount));
    }

    private static int part(int from, int to, float amount) {
        return Math.round(from + (to - from) * amount);
    }

    static float contrast(int one, int other) {
        float a = Color.luminance(one);
        float b = Color.luminance(other);
        return (Math.max(a, b) + 0.05f) / (Math.min(a, b) + 0.05f);
    }

    /**
     * Cuánto hay que tapar lo de detrás para que se lea un texto.
     *
     * @param textAlpha opacidad del texto, que deja ver el fondo a través
     * @param least lo mínimo que se quiere tapar en cualquier caso
     * @return entre {@code least} y 1, o 2 si no se leería ni tapándolo del todo
     */
    static float opacityFor(int text, float textAlpha, int fill, int behind, float least) {
        for (float opacity = least; opacity < 1f; opacity += 0.01f) {
            if (isReadable(text, textAlpha, mix(behind, fill, opacity))) return opacity;
        }
        return isReadable(text, textAlpha, fill) ? 1f : 2f;
    }

    private static boolean isReadable(int text, float textAlpha, int background) {
        return contrast(mix(background, text, textAlpha), background) >= READABLE;
    }

    /** El mismo color, oscurecido hasta que su luminancia no pase de ahí. */
    static int darken(int color, float luminance) {
        float[] hsv = new float[3];
        Color.colorToHSV(color, hsv);
        int result = color;
        while (Color.luminance(result) > luminance) {
            hsv[2] *= 0.95f;
            result = Color.HSVToColor(hsv);
        }
        return result;
    }

    /** El mismo color, aclarado hasta que su luminancia llegue ahí: para verse sobre negro. */
    static int lighten(int color, float luminance) {
        int result = color;
        for (float white = 0f; white < 1f && Color.luminance(result) < luminance; white += 0.05f) {
            result = mix(color, Color.WHITE, white);
        }
        return result;
    }
}
