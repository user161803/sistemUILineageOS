package dev.sysuitweaks.hook;

import android.view.View;
import android.view.ViewGroup;

import java.util.function.Supplier;

/**
 * El hueco que una barra de SystemUI deja para la cámara. Con la isla se agranda, y así lo que haya a los
 * lados se aparta solo. SystemUI lo vuelve a medir de vez en cuando, así que hay que repetirlo.
 */
final class Gap {
    private final Supplier<View> bar;
    private View spacer;
    private int wanted;
    /** Lo que mide sin la isla, y lo último que le puso ella. */
    private int own;
    private int set = -1;

    /** @param bar dónde buscarlo; puede dar null */
    Gap(Supplier<View> bar) {
        this.bar = bar;
    }

    /** @param width lo que ocupa la isla, o 0 para dejarlo como estaba */
    void set(int width) {
        wanted = width;
        keep();
    }

    void keep() {
        if (wanted == 0 && set < 0) return;
        if (spacer == null || !spacer.isAttachedToWindow()) {
            View inside = bar.get();
            spacer = inside == null ? null
                    : inside.findViewById(PillHook.id(inside, "cutout_space_view"));
            set = -1;
        }
        if (spacer == null) return;
        ViewGroup.LayoutParams params = spacer.getLayoutParams();
        if (params.width != set) own = params.width;
        set = Math.max(own, wanted);
        if (params.width == set) return;
        params.width = set;
        spacer.setLayoutParams(params);
    }
}
