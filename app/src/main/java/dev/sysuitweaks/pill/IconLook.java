package dev.sysuitweaks.pill;

import android.content.Context;
import android.content.res.Configuration;
import android.os.Bundle;

/**
 * Los colores de los iconos temáticos, sacados del principal: el mismo tono en lo oscuro y en lo claro,
 * con el contraste que llevan los de Android.
 *
 * @param back el fondo
 * @param front el dibujo
 */
public record IconLook(int back, int front) {
    private static final float DARK_BACK = 0.03f;
    private static final float DARK_FRONT = 0.5f;
    private static final float LIGHT_BACK = 0.74f;
    private static final float LIGHT_FRONT = 0.07f;

    /** Con el tema claro u oscuro que tenga ese contexto. */
    public static IconLook of(Context context, Bundle settings) {
        boolean dark = (context.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        int main = Outline.main(context, settings);
        return dark ? new IconLook(Tone.darken(main, DARK_BACK), Tone.lighten(main, DARK_FRONT))
                : new IconLook(Tone.lighten(main, LIGHT_BACK), Tone.darken(main, LIGHT_FRONT));
    }
}
