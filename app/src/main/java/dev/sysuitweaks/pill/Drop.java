package dev.sysuitweaks.pill;

import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.RectF;

/**
 * Una tarjeta que sale de un sitio pequeño, y a mitad de camino es una gota: el lado que más lejos va se
 * adelanta, el que se queda cerca se retrasa, y las esquinas se redondean hasta que llega.
 */
final class Drop {
    /** Lo cerca que se queda de un óvalo a mitad de camino. */
    private static final float ROUNDER = 0.6f;
    private static final float AHEAD = 0.74f;
    private static final float BEHIND = 1.4f;

    final RectF shape = new RectF();
    private final Path path = new Path();
    private float roundX;
    private float roundY;

    /** Tal cual, sin nada de eso. */
    void set(RectF shape, float corner) {
        this.shape.set(shape);
        roundX = roundY = corner;
    }

    /**
     * La que hay puesta, pero como una gota.
     *
     * @param from de dónde sale, y {@code to}, dónde acaba
     * @param part 0 en el primero, 1 en el segundo; puede pasarse un poco
     */
    void bend(RectF from, RectF to, float part) {
        float left = to.left - from.left;
        float top = to.top - from.top;
        float right = to.right - from.right;
        float bottom = to.bottom - from.bottom;
        float most = Math.max(Math.max(Math.abs(left), Math.abs(right)),
                Math.max(Math.abs(top), Math.abs(bottom)));
        if (most == 0f || part <= 0f) return;
        shape.left += astray(left, most, part);
        shape.top += astray(top, most, part);
        shape.right += astray(right, most, part);
        shape.bottom += astray(bottom, most, part);
        float halfway = ROUNDER * 4f * part * Math.max(0f, 1f - part);
        roundX += Math.max(0f, shape.width() / 2f - roundX) * halfway;
        roundY += Math.max(0f, shape.height() / 2f - roundY) * halfway;
    }

    /** @return lo que se aparta un lado de por donde iría, según lo que le toque recorrer */
    private static float astray(float way, float most, float part) {
        float pace = BEHIND + (AHEAD - BEHIND) * Math.abs(way) / most;
        return ((float) Math.pow(part, pace) - part) * way;
    }

    /**
     * @param room lo que se le sale la sombra, en px
     * @param strength 0..1, lo que se ve
     */
    void draw(Canvas canvas, Pane pane, float opacity, int shade, float room, float strength) {
        if (strength <= 0f) return;
        // Toda a la vez: capa a capa, se vería la sombra a través del fondo y se pondría negra.
        boolean fades = strength < 1f;
        if (fades) {
            canvas.saveLayerAlpha(shape.left - room, shape.top - room, shape.right + room,
                    shape.bottom + room, Math.round(255 * strength));
        }
        if (roundX == roundY) {
            pane.draw(canvas, shape, roundX, opacity, shade);
        } else {
            path.rewind();
            path.addRoundRect(shape, roundX, roundY, Path.Direction.CW);
            pane.draw(canvas, path, shape, Math.min(roundX, roundY), opacity, shade);
        }
        if (fades) canvas.restore();
    }
}
