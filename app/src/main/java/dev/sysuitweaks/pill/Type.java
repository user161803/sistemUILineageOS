package dev.sysuitweaks.pill;

import android.annotation.SuppressLint;
import android.content.res.Resources;
import android.graphics.Typeface;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.View;

import dev.sysuitweaks.Prefs;

/** La letra con que se escribe todo lo nuestro. */
public final class Type {
    /** Lo gruesa que es la letra del reloj de la barra de estado. */
    public enum Weight {
        ANDROID(0), REGULAR(400), SEMIBOLD(600), BOLD(700);

        /** 0 para dejar la de Android. */
        public final int value;

        Weight(int value) {
            this.value = value;
        }
    }

    private Type() {}

    /** @param weight grosor: 400 es el normal y 700 la negrita */
    public static Typeface of(View view, Bundle settings, int weight) {
        String family = Prefs.PILL_FONT.get(settings) ? system(view.getResources())
                : "sans-serif";
        return Typeface.create(Typeface.create(family, Typeface.NORMAL), weight, false);
    }

    /**
     * La letra del sistema puede ser enorme, y hay sitios que no crecen con ella.
     *
     * @param sp el tamaño elegido
     * @param most lo más que cabe, en px
     */
    static float fit(View view, int sp, float most) {
        return Math.min(most, TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp,
                view.getResources().getDisplayMetrics()));
    }

    /** La que usa el resto de SystemUI, que en muchos móviles no es la de Android. */
    @SuppressLint("DiscouragedApi")
    private static String system(Resources resources) {
        int id = resources.getIdentifier("config_bodyFontFamily", "string", "android");
        String family = id == 0 ? "" : resources.getString(id);
        return family.isEmpty() ? "sans-serif" : family;
    }
}
