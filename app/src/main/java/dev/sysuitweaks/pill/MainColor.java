package dev.sysuitweaks.pill;

import android.graphics.Bitmap;
import android.os.Bundle;

import dev.sysuitweaks.Prefs;

/** El color principal: lo lleva cada parte que lo tenga elegido, en el tono que le vaya. */
public final class MainColor {
    /** Si algo que ya tiene su color lleva este en vez del suyo. */
    public enum Use { ANDROID, MAIN }

    /** De dónde sale. */
    public enum From { WALLPAPER, COVER, CUSTOM }

    /** Lo claro que tiene que ser para verse encima de cualquier fondo de pantalla. */
    private static final float LIT = 0.25f;
    /** Para letra e iconos pequeños: sobre algo oscuro, y sobre algo claro. */
    private static final float PALE = 0.5f;
    private static final float DEEP = 0.1f;

    /** El de la carátula de lo que suena; 0 si no la hay. Hilo principal. */
    private static int cover;

    private MainColor() {}

    /**
     * @param art la de lo que suena, o null
     * @return si ha cambiado
     */
    public static boolean setCover(Bitmap art) {
        Bitmap readable = Palette.readable(art);
        return setCover(readable == null ? 0
                : Palette.of(Palette.pixels(readable)).main() | 0xFF000000);
    }

    /** @param color el que ya se ha sacado en otro proceso; ver {@link #cover} */
    public static boolean setCover(int color) {
        if (color == cover) return false;
        cover = color;
        return true;
    }

    /** El de la carátula de lo que suena, o 0. */
    public static int cover() {
        return cover;
    }

    /** @param wallpaper el que saca Android del fondo de pantalla, en el tono que se quiera */
    static int of(Bundle settings, int wallpaper) {
        return switch (Prefs.MAIN_COLOR.get(settings)) {
            case WALLPAPER -> wallpaper;
            case COVER -> cover == 0 ? wallpaper : cover;
            case CUSTOM -> Prefs.mainColor(settings);
        };
    }

    /** Para dibujar con él directamente sobre la pantalla. */
    public static int light(Bundle settings, int wallpaper) {
        int color = of(settings, wallpaper);
        return color == wallpaper ? color : Tone.lighten(color, LIT);
    }

    /** Para letra pequeña encima de algo oscuro. */
    public static int pale(Bundle settings, int wallpaper) {
        return Tone.lighten(of(settings, wallpaper), PALE);
    }

    /** Para letra pequeña encima de algo claro. */
    public static int deep(Bundle settings, int wallpaper) {
        return Tone.darken(of(settings, wallpaper), DEEP);
    }
}
