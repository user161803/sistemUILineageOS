package dev.sysuitweaks;

import android.animation.ValueAnimator;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import dev.sysuitweaks.anim.BouncerEffect;
import dev.sysuitweaks.anim.ExitEffect;
import dev.sysuitweaks.anim.RippleEffect;

/** Algo que se elige viéndolo: cada opción en pequeño, todas a la vista. */
final class EffectPicker {
    private static final int COLUMNS = 4;
    private static final int EDGE_DP = 8;
    /** Al abrir la página se mueven uno detrás de otro. */
    private static final int FIRST_MS = 350;
    private static final int EACH_MS = 70;

    /** @param title el de su grupo, o 0 si no hace falta */
    record Family(int title, List<Enum<?>> effects) {}

    private final Controls make;
    private final Prefs.EnumPref<?> pref;
    private final Consumer<Enum<?>> onPick;
    private final List<Enum<?>> effects = new ArrayList<>();
    private final List<EffectTile> tiles = new ArrayList<>();
    private Enum<?> chosen;

    EffectPicker(Controls make, Prefs.EnumPref<?> pref, Consumer<Enum<?>> onPick) {
        this.make = make;
        this.pref = pref;
        this.onPick = onPick;
    }

    /** Los que se eligen de uno en uno: ni el de Android ni el de cada vez uno distinto. */
    static List<Family> families(Prefs.EnumPref<?> pref) {
        return switch (pref.key()) {
            case "exit_style" -> List.of(new Family(0, List.of(
                    ExitEffect.ZOOM, ExitEffect.SHRINK, ExitEffect.BLUR, ExitEffect.INSTANT,
                    ExitEffect.SLIDE_UP, ExitEffect.SLIDE_DOWN, ExitEffect.SLIDE_LEFT,
                    ExitEffect.SLIDE_RIGHT,
                    ExitEffect.SPLIT, ExitEffect.CROSS, ExitEffect.SPIN, ExitEffect.TILT,
                    ExitEffect.FLIP, ExitEffect.CUSTOM)));
            case "ripple_style" -> List.of(new Family(0, List.of(
                    RippleEffect.RINGS, RippleEffect.HEXAGONS, RippleEffect.WAVE, RippleEffect.GLOW,
                    RippleEffect.PARTICLES, RippleEffect.CONFETTI, RippleEffect.SPIRAL,
                    RippleEffect.NONE)));
            case "bouncer_style" -> List.of(
                    new Family(R.string.effects_whole, List.of(
                            BouncerEffect.ZOOM, BouncerEffect.SHRINK, BouncerEffect.SLIDE_UP,
                            BouncerEffect.SLIDE_DOWN,
                            BouncerEffect.SPIN, BouncerEffect.FLIP, BouncerEffect.BLUR,
                            BouncerEffect.INSTANT)),
                    new Family(R.string.effects_keys, List.of(
                            BouncerEffect.CASCADE, BouncerEffect.EXPLODE, BouncerEffect.POP,
                            BouncerEffect.KEY_FLIP)));
            default -> List.of(new Family(0, List.of(pref.values())));
        };
    }

    /**
     * @param group donde va, como una fila más
     * @param shows si se mueven al aparecer
     */
    void show(LinearLayout group, Bundle now, boolean shows) {
        LinearLayout all = make.box(group, EDGE_DP);
        String[] names = all.getResources().getStringArray(pref.names());
        chosen = pref.get(now);
        for (Family family : families(pref)) {
            if (family.title() != 0) make.heading(all, family.title());
            LinearLayout row = null;
            for (int i = 0; i < family.effects().size(); i++) {
                if (i % COLUMNS == 0) {
                    row = new LinearLayout(all.getContext());
                    row.setBaselineAligned(false);
                    all.addView(row, Controls.wide());
                }
                add(row, family.effects().get(i), names);
            }
            // Los de una fila a medias, del mismo tamaño que los demás.
            for (int i = family.effects().size(); i % COLUMNS != 0; i++) {
                row.addView(new android.widget.Space(all.getContext()), cell());
            }
        }
        if (!shows || !ValueAnimator.areAnimatorsEnabled()) return;
        for (int i = 0; i < tiles.size(); i++) {
            EffectTile tile = tiles.get(i);
            tile.postDelayed(tile::play, FIRST_MS + (long) EACH_MS * i);
        }
    }

    private void add(LinearLayout row, Enum<?> effect, String[] names) {
        LinearLayout cell = new LinearLayout(row.getContext());
        cell.setOrientation(LinearLayout.VERTICAL);
        EffectTile tile = new EffectTile(row.getContext(), pref, effect.ordinal(), make.accent());
        tile.setContentDescription(names[effect.ordinal()]);
        tile.choose(effect == chosen, true);
        tile.setOnClickListener(v -> {
            tile.play();
            onPick.accept(effect);
        });
        cell.addView(tile, Controls.wide());
        TextView name = make.caption(names[effect.ordinal()]);
        name.setGravity(Gravity.CENTER_HORIZONTAL);
        name.setSelected(effect == chosen);
        // Ya lo dice el dibujo.
        name.setImportantForAccessibility(TextView.IMPORTANT_FOR_ACCESSIBILITY_NO);
        cell.addView(name, Controls.wide());
        row.addView(cell, cell());
        effects.add(effect);
        tiles.add(tile);
        tile.setTag(name);
    }

    private static LinearLayout.LayoutParams cell() {
        return new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
    }

    /** Marca el que está puesto; ninguno si es el de Android o cada vez uno. */
    void refresh(Bundle now) {
        chosen = pref.get(now);
        for (int i = 0; i < tiles.size(); i++) {
            boolean on = effects.get(i) == chosen;
            tiles.get(i).choose(on, false);
            ((TextView) tiles.get(i).getTag()).setSelected(on);
        }
    }

    static int label(Prefs.Section section) {
        return switch (section.key()) {
            case "exit" -> R.string.exit_on;
            case "ripple" -> R.string.ripple_on;
            default -> R.string.bouncer_on;
        };
    }
}
