package dev.sysuitweaks.pill;

import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.Bundle;
import android.view.View;

/**
 * Una carpeta cerrada, con el material de la píldora. La forma, el sitio y los iconos de dentro son de
 * Android: aquí solo se pinta lo que tienen debajo.
 */
public final class FolderTile {
    static final int SHADE_DP = 6;

    private final Pane pane;
    private boolean chosen;

    /** @param view la que la dibuja */
    public FolderTile(View view) {
        pane = new Pane(view);
    }

    /** @param scenery el fondo de inicio, o null si no se sabe cómo es */
    public void dress(Bundle settings, Scenery scenery) {
        pane.dress(settings, scenery);
    }

    /**
     * Al pasar de página no se vuelve a pintar, así que lo que enseña de detrás es lo que tendrá al pararse.
     *
     * @param path la forma, si no es un rectángulo redondeado; si lo es, null
     * @param x dónde empieza la vista en la pantalla, con su página quieta
     */
    public void draw(Canvas canvas, Path path, RectF bounds, float corner, int x, int y) {
        if (bounds.isEmpty()) return;
        pane.surface.pin(x, y);
        float opacity = pane.choose(bounds, !chosen).opacity();
        chosen = true;
        if (path == null) pane.draw(canvas, bounds, corner, opacity, SHADE_DP);
        else pane.draw(canvas, path, bounds, bounds.width() / 2f, opacity, SHADE_DP);
    }
}
