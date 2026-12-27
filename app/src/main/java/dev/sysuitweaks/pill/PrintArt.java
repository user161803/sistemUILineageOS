package dev.sysuitweaks.pill;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.RectF;

import java.util.ArrayList;
import java.util.List;

/**
 * Un dibujo hecho de líneas, en un cuadrado de {@link #SIDE}: la huella o el candado. Cada línea se
 * alarga desde su centro, empezando por la de más adentro.
 */
final class PrintArt {
    static final float SIDE = 24f;
    /** Lo que se retrasa la última línea, en veces lo que tarda una. */
    private static final float SPREAD = 0.7f;
    /** Lo que hay de un punto al siguiente. */
    private static final float PITCH = 1.75f;
    private static final float CENTER_X = 12f;
    private static final float CENTER_Y = 13f;
    /** Una huella es más alta que ancha. */
    private static final float TALL = 1.12f;
    /** Lo que sube el arco del candado al abrirse, y lo que se queda corto por ese lado. */
    private static final float LIFT = 1.4f;
    private static final float CUT = 5.4f;
    /** La onda que las recorre: lo que tarda en llegar a la última y lo que las engorda. */
    private static final float WAVE = 0.55f;
    private static final float SWELL = 0.55f;

    private static final class Line {
        final Path path;
        final PathMeasure measure;
        final float length;
        final float weight;
        /** Los sitios de sus puntos: x, y. */
        final float[] dots;

        Line(Path path, float weight) {
            this.path = path;
            this.weight = weight;
            measure = new PathMeasure(path, false);
            length = measure.getLength();
            int count = Math.max(1, Math.round(length / PITCH)) + 1;
            dots = new float[2 * count];
            float[] at = new float[2];
            for (int i = 0; i < count; i++) {
                measure.getPosTan(length * i / (count - 1), at, null);
                dots[2 * i] = at[0];
                dots[2 * i + 1] = at[1];
            }
        }
    }

    private final List<Line> lines = new ArrayList<>();
    private final boolean dotted;
    private final float width;
    private final Path part = new Path();

    private PrintArt(float width, boolean dotted) {
        this.width = width;
        this.dotted = dotted;
    }

    static PrintArt print(PrintStyle style) {
        PrintArt art = new PrintArt(style.width, style == PrintStyle.DOTS);
        if (style == PrintStyle.RING) {
            Path middle = new Path();
            middle.addCircle(SIDE / 2f, SIDE / 2f, 1.2f, Path.Direction.CW);
            art.lines.add(new Line(middle, 2f));
            Path ring = new Path();
            // Desde abajo, para que se cierre arriba.
            ring.addArc(new RectF(3.8f, 3.8f, 20.2f, 20.2f), 90f, 359.9f);
            art.lines.add(new Line(ring, 1f));
            return art;
        }
        art.ridge(1.75f, -90f, 90f, -0.7f, 5.2f, -0.6f, 7.6f);
        art.ridge(4f, -90f, 90f, -1.3f, 7.4f, -0.5f, 4f);
        art.ridge(6.25f, -90f, 62f, -0.7f, 3.4f, 0f, 0f);
        art.ridge(6.25f, 82f, 90f, 0f, 0f, -1.6f, 6.6f);
        art.ridge(8.5f, -14f, 90f, 0f, 0f, -0.6f, 2.6f);
        art.ridge(8.5f, -90f, -34f, -0.25f, 1.2f, 0f, 0f);
        return art;
    }

    /** El cuerpo y el ojo; el arco, que es lo que se mueve, va aparte. */
    static PrintArt lock(PrintStyle style) {
        PrintArt art = new PrintArt(style == PrintStyle.DOTS ? PrintStyle.LINES.width : style.width, false);
        Path eye = new Path();
        eye.moveTo(12f, 14.4f);
        eye.lineTo(12f, 16.4f);
        art.lines.add(new Line(eye, 1f));
        Path body = new Path();
        body.addRoundRect(5.6f, 10.6f, 18.4f, 20.2f, 3f, 3f, Path.Direction.CW);
        art.lines.add(new Line(body, 1f));
        return art;
    }

    /**
     * Un arco de elipse y sus dos patas, que se curvan hacia un lado al bajar.
     *
     * @param from en grados desde arriba, como un reloj
     */
    private void ridge(float radius, float from, float to, float leftX, float leftY, float rightX,
            float rightY) {
        Path path = new Path();
        RectF oval = new RectF(CENTER_X - radius, CENTER_Y - radius * TALL,
                CENTER_X + radius, CENTER_Y + radius * TALL);
        double angle = Math.toRadians(from);
        float x = CENTER_X + radius * (float) Math.sin(angle);
        float y = CENTER_Y - radius * TALL * (float) Math.cos(angle);
        path.moveTo(x + leftX, y + leftY);
        if (leftY > 0f) path.quadTo(x, y + leftY / 2f, x, y);
        path.arcTo(oval, from - 90f, to - from);
        angle = Math.toRadians(to);
        x = CENTER_X + radius * (float) Math.sin(angle);
        y = CENTER_Y - radius * TALL * (float) Math.cos(angle);
        if (rightY > 0f) path.quadTo(x, y + rightY / 2f, x + rightX, y + rightY);
        lines.add(new Line(path, 1f));
    }

    /**
     * @param paint con el color puesto; el grosor se lo cambia
     * @param amount 0 sin dibujar, 1 entero
     * @param wave 0 empieza, 1 ha pasado por todas
     * @param thick en veces el grosor del dibujo
     */
    void draw(Canvas canvas, Paint paint, float amount, float wave, float thick) {
        for (int i = 0; i < lines.size(); i++) {
            float turn = lines.size() == 1 ? 0f : i / (lines.size() - 1f);
            float own = Blob.clamp(amount * (1f + SPREAD) - SPREAD * turn);
            if (own <= 0f) continue;
            draw(canvas, paint, lines.get(i), own, thick * (1f + SWELL * bump(wave, turn)));
        }
    }

    private void draw(Canvas canvas, Paint paint, Line line, float amount, float thick) {
        float wide = width * line.weight * thick;
        if (dotted) {
            int count = line.dots.length / 2;
            float middle = (count - 1) / 2f;
            for (int i = 0; i < count; i++) {
                float size = Blob.clamp(amount * (middle + 1.5f) - Math.abs(i - middle));
                if (size <= 0f) continue;
                paint.setStrokeWidth(wide * size);
                canvas.drawPoint(line.dots[2 * i], line.dots[2 * i + 1], paint);
            }
            return;
        }
        // Una línea muy corta sería un punto gordo que aparece de golpe.
        paint.setStrokeWidth(wide * Math.min(1f, 4f * amount));
        if (amount >= 1f) {
            canvas.drawPath(line.path, paint);
            return;
        }
        part.rewind();
        line.measure.getSegment(line.length * (0.5f - amount / 2f), line.length * (0.5f + amount / 2f),
                part, true);
        canvas.drawPath(part, paint);
    }

    /**
     * El arco del candado.
     *
     * @param open 0 cerrado, 1 abierto; al rebotar puede pasarse
     */
    void drawShackle(Canvas canvas, Paint paint, Path path, PathMeasure measure, float amount, float open,
            float thick) {
        float own = Blob.clamp(amount * (1f + SPREAD) - SPREAD);
        if (own <= 0f) return;
        float top = 7.6f - LIFT * open;
        path.rewind();
        path.moveTo(8.2f, 10.6f);
        path.lineTo(8.2f, top);
        path.arcTo(8.2f, top - 3.8f, 15.8f, top + 3.8f, 180f, 180f, false);
        path.lineTo(15.8f, top + 3f);
        measure.setPath(path, false);
        float length = measure.getLength() - CUT * Blob.clamp(open);
        part.rewind();
        measure.getSegment(0f, length * own, part, true);
        paint.setStrokeWidth(width * thick * Math.min(1f, 4f * own));
        canvas.drawPath(part, paint);
    }

    /** Lo alta que está la onda en una línea: sube y baja una vez. */
    private static float bump(float wave, float turn) {
        float at = (wave - WAVE * turn) / (1f - WAVE);
        return at <= 0f || at >= 1f ? 0f : (float) Math.sin(Math.PI * at);
    }
}
