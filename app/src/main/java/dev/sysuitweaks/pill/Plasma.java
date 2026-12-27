package dev.sysuitweaks.pill;

import android.graphics.Matrix;
import android.graphics.Path;
import android.graphics.RectF;

/**
 * El contorno del plasma: sale de un borde de la pantalla, como un líquido espeso, se redondea hacia
 * dentro y vuelve a él. Se mide en dos ejes, desde el borde hacia dentro y a lo largo de él, así que es
 * el mismo en cualquier borde.
 */
final class Plasma {
    enum Edge { LEFT, RIGHT, BOTTOM }

    /** Un poco más redondo que un cuarto de círculo. */
    private static final float ROUND = 0.6f;
    /** Lo más que se come la punta redonda de lo que sobresale. */
    private static final float TIP = 0.62f;
    /** Con más, las curvas se pasarían de largo y se arrugarían. */
    private static final float SOFT = 0.67f;

    final Path path = new Path();
    /** Lo que ocupa, sin contar lo que se abre al juntarse con el borde. */
    final RectF body = new RectF();

    /** Lo que sobresale. */
    float depth;
    /** Dónde empieza y dónde acaba a lo largo del borde. */
    float from;
    float to;
    float corner;
    /** Lo que se abre al juntarse con el borde, como una gota pegada a un cristal. */
    float flare;
    /** Lo tendidos que tiene los hombros: cuánto se estrecha por cada px que se aleja del borde. */
    float slope;
    /** La panza que hace, y a qué altura. */
    float bulge;
    float bulgeAt;
    /** Lo que se sale de la pantalla, para que ahí no se le vea el canto. */
    float beyond;

    private final Matrix matrix = new Matrix();

    /** Lo que se estrecha por cada lado entre el borde y la punta. */
    float narrows() {
        float across = Math.min(corner, TIP * depth);
        // Lo recto entre las dos curvas va igual de inclinado, y así no se nota dónde empieza.
        return slope * (depth - across - Math.min(flare, depth - across));
    }

    /** La inclinación con la que solo es un bulto en el borde, sin hombros. */
    float softest() {
        float across = Math.min(corner, TIP * depth);
        float along = Math.min(corner, (to - from) / 2f);
        return SOFT * Math.min(flare / Math.min(flare, depth - across), along / across);
    }

    /** @param at dónde está el borde, en px */
    void pour(Edge edge, float at) {
        float across = Math.min(corner, TIP * depth);
        float along = Math.min(corner, (to - from) / 2f);
        float open = Math.min(flare, depth - across);
        float fall = narrows();

        // Como si el borde fuera el izquierdo; luego se lleva al suyo.
        path.rewind();
        path.moveTo(-beyond, from - flare);
        path.lineTo(0f, from - flare);
        path.cubicTo(0f, from - flare + ROUND * flare,
                open - ROUND * open, from - slope * ROUND * open, open, from);
        path.lineTo(depth - across, from + fall);
        path.cubicTo(depth - across + ROUND * across, from + fall + slope * ROUND * across,
                depth, from + along - ROUND * along, depth, from + along);
        float start = from + along;
        float end = to - along;
        float middle = Math.max(lerp(start, end, 0.2f), Math.min(lerp(start, end, 0.8f), bulgeAt));
        path.cubicTo(depth, lerp(start, middle, 0.5f),
                depth + bulge, lerp(start, middle, 0.5f), depth + bulge, middle);
        path.cubicTo(depth + bulge, lerp(middle, end, 0.5f),
                depth, lerp(middle, end, 0.5f), depth, end);
        path.cubicTo(depth, to - along + ROUND * along,
                depth - across + ROUND * across, to - fall - slope * ROUND * across,
                depth - across, to - fall);
        path.lineTo(open, to);
        path.cubicTo(open - ROUND * open, to + slope * ROUND * open,
                0f, to + flare - ROUND * flare, 0f, to + flare);
        path.lineTo(-beyond, to + flare);
        path.close();
        body.set(0f, from, depth + Math.max(0f, bulge), to);

        matrix.setValues(switch (edge) {
            case LEFT -> new float[] {1f, 0f, at, 0f, 1f, 0f, 0f, 0f, 1f};
            case RIGHT -> new float[] {-1f, 0f, at, 0f, 1f, 0f, 0f, 0f, 1f};
            case BOTTOM -> new float[] {0f, 1f, 0f, -1f, 0f, at, 0f, 0f, 1f};
        });
        path.transform(matrix);
        matrix.mapRect(body);
    }

    private static float lerp(float from, float to, float progress) {
        return from + (to - from) * progress;
    }
}
