package dev.sysuitweaks.pill;

import android.graphics.Color;
import android.os.Bundle;

import dev.sysuitweaks.Prefs;

/**
 * Con qué se escribe en la píldora y en la burbuja.
 *
 * @param text color del texto
 * @param opacity 0..1, la del fondo que tiene debajo
 */
record Ink(int text, float opacity) {
    /**
     * @param base color del fondo
     * @param behind lo que se ve a través de él, o 0 si no se sabe
     * @param ambient 1 en la pantalla siempre activa, que es negra
     * @param softest la opacidad de lo más tenue que se escribe, que también se tiene que leer
     */
    static Ink on(Bundle settings, int base, int behind, float ambient, float softest) {
        float opacity = Prefs.PILL_OPACITY.percent(settings);
        PillView.TextColor wanted = Prefs.PILL_TEXT_COLOR.get(settings);
        int text = switch (wanted) {
            // Si el fondo deja ver el de pantalla, blanco: como el resto del bloqueo.
            case AUTO -> opacity * (1f - ambient) >= 0.5f && Color.luminance(base) > 0.4f
                    ? Color.BLACK : Color.WHITE;
            case WHITE -> Color.WHITE;
            case BLACK -> ambient > 0.5f ? Color.WHITE : Color.BLACK;
        };
        if (wanted == PillView.TextColor.AUTO && behind != 0 && ambient < 0.5f) {
            float needed = Tone.opacityFor(text, softest, base, behind, opacity);
            if (needed > 1f) {
                text = text == Color.WHITE ? Color.BLACK : Color.WHITE;
                needed = Tone.opacityFor(text, softest, base, behind, opacity);
            }
            opacity = Math.min(1f, needed);
        }
        return new Ink(text, opacity);
    }
}
