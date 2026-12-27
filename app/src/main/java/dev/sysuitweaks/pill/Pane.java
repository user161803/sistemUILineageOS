package dev.sysuitweaks.pill;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.Bundle;
import android.view.View;

import dev.sysuitweaks.Prefs;

/** Un trozo de la píldora en el escritorio: el mismo color, la misma línea y el fondo de inicio detrás. */
final class Pane {
    /** Lo menos que tapa, sin material, algo que se abre encima de otras cosas. */
    static final float LEAST_OPACITY = 0.92f;

    private final View view;
    final Surface surface;
    private final Outline outline;
    private Bundle settings = Bundle.EMPTY;
    private int base = Color.BLACK;
    private Ink ink = new Ink(Color.WHITE, 0f);

    Pane(View view) {
        this.view = view;
        surface = new Surface(view);
        outline = new Outline(view);
    }

    void dress(Bundle settings, Scenery scenery) {
        this.settings = settings;
        surface.setSettings(settings);
        surface.setScenery(scenery);
        outline.setSettings(settings);
        // Sin nada sonando, la píldora tampoco lleva color.
        int art = MainColor.cover() == 0 ? Color.BLACK : MainColor.cover();
        base = PillView.baseColor(view.getContext(), settings, art);
    }

    /**
     * Elige con qué se escribe y cuánto se tapa lo que hay detrás.
     *
     * @param atOnce si la línea no tiene que pasar poco a poco de un color a otro
     */
    Ink choose(RectF shape, boolean atOnce) {
        surface.look(shape);
        ink = Ink.on(settings, base, surface.behind(), 0f, 1f);
        TileLook look = TileLook.of(view.getContext(), settings, ink.text() != Color.BLACK);
        outline.setColor(outline.color(look.on(), false, ink.text()), atOnce);
        return ink;
    }

    Ink ink() {
        return ink;
    }

    /** @param shade lo que parece que se levanta, en dp */
    void draw(Canvas canvas, RectF shape, float corner, float opacity, int shade) {
        surface.shadow(canvas, shape, corner, 1f, shade);
        surface.fill(canvas, null, shape, corner, base, opacity, 1f);
        surface.edge(canvas, shape, corner, 1f);
        outline.draw(canvas, shape, corner, outline.shown(), 1f);
    }

    /** @param bounds lo que ocupa esa forma, y {@code corner}, más o menos sus esquinas */
    void draw(Canvas canvas, Path path, RectF bounds, float corner, float opacity, int shade) {
        int save = canvas.save();
        // Es una silueta entera: si lo de encima no la tapa, solo por fuera.
        if (!surface.covers()) canvas.clipOutPath(path);
        surface.shadow(canvas, path, 1f, shade);
        canvas.restoreToCount(save);
        surface.fill(canvas, path, bounds, corner, base, opacity, 1f);
        surface.edge(canvas, path, bounds, 1f);
        outline.draw(canvas, path, outline.shown(), 1f);
    }
}
