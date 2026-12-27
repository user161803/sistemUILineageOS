package dev.sysuitweaks.pill;

import android.content.Context;
import android.graphics.Color;
import android.os.Bundle;

import dev.sysuitweaks.Prefs;

/**
 * De qué están hechos los botones de los ajustes rápidos y la barra de brillo: lo mismo que la isla y
 * que las tarjetas del panel, y encendidos, del color que se haya elegido.
 *
 * @param off el fondo de lo apagado
 * @param weak el de lo que no se puede usar
 * @param badge el del icono que tiene su propio sitio dentro del botón
 * @param ink lo escrito
 * @param soft lo escrito que importa menos
 * @param on el fondo de lo encendido
 * @param onInk lo escrito encima de ese
 * @param line la línea que lo rodea; transparente si no lleva
 * @param corner las esquinas de un botón, en dp
 */
public record TileLook(int off, int weak, int badge, int ink, int soft, int on, int onInk, int line,
        float corner) {
    /** Lo que mide de alto un botón de Android, y el icono de los que hacen dos cosas. */
    public static final int HEIGHT_DP = 72;
    private static final int BADGE_DP = 56;
    public static final float LINE_DP = 1f;
    /** Lo claro que es lo encendido con el tema oscuro, y con el claro. */
    private static final float ON_DARK = 0.45f;
    private static final float ON_LIGHT = 0.16f;

    public static TileLook of(Context context, Bundle settings, boolean dark) {
        int start = dark ? Color.BLACK : Color.WHITE;
        int ink = dark ? Color.WHITE : Color.BLACK;
        boolean clear = Prefs.PILL_MATERIAL.get(settings) != Material.PLAIN;
        float opacity = clear ? Prefs.PANEL_OPACITY.percent(settings) : 1f;
        int on;
        if (Prefs.CONTROLS_COLOR.get(settings) == MainColor.Use.MAIN) {
            int main = Outline.main(context, settings);
            on = dark ? Tone.lighten(main, ON_DARK) : Tone.darken(main, ON_LIGHT);
        } else {
            on = context.getColor(dark ? android.R.color.system_primary_dark
                    : android.R.color.system_primary_light);
        }
        int line = Prefs.OUTLINE.get(settings)
                ? Outline.color(context, settings, on, false, ink)
                : clear || Prefs.PILL_BORDER.get(settings) ? PillView.withAlpha(ink, 0.1f)
                : Color.TRANSPARENT;
        return new TileLook(PillView.withAlpha(start, opacity),
                PillView.withAlpha(start, 0.5f * opacity), PillView.withAlpha(ink, 0.14f), ink,
                PillView.withAlpha(ink, 0.72f), on, inkOn(on), line,
                HEIGHT_DP / 2f * Prefs.PILL_CORNERS.percent(settings));
    }

    /** Más o menos la de Android, para enseñar en la vista previa lo que no se cambia. */
    public static TileLook stock(boolean dark) {
        int ink = dark ? Color.WHITE : Color.BLACK;
        int on = dark ? 0xFFB1C5FF : 0xFF485D92;
        return new TileLook(PillView.withAlpha(ink, 0.14f), PillView.withAlpha(ink, 0.07f),
                PillView.withAlpha(ink, 0.14f), ink, PillView.withAlpha(ink, 0.8f), on, inkOn(on),
                Color.TRANSPARENT, 24f);
    }

    private static int inkOn(int color) {
        return Tone.contrast(color, Color.BLACK) >= Tone.contrast(color, Color.WHITE)
                ? Color.BLACK : Color.WHITE;
    }

    /** Las esquinas del icono que tiene su propio sitio, en dp. */
    public float badgeCorner() {
        return corner * BADGE_DP / HEIGHT_DP;
    }
}
