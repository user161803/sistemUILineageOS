package dev.sysuitweaks.pill;

import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.os.SystemClock;
import android.view.View;

/**
 * Cómo va el reconocimiento facial: una cara entre cuatro esquinas que mira a los lados mientras busca y,
 * en la otra punta de la isla, un aro que gira y se cierra al reconocerla.
 */
final class FaceScan {
    /** Todo está dibujado en un cuadro de este lado. */
    private static final float BOX = 24f;
    private static final float STROKE = 1.75f;
    private static final float RING_STROKE = 2.2f;
    private static final float RING = 8.6f;
    /** Lo que tarda el aro en dar una vuelta, y la cara en mirar a los dos lados. */
    private static final int TURN_MS = 1000;
    private static final int GLANCE_MS = 1700;
    private static final float GLANCE = 1.1f;
    private static final float ARC = 100f;
    private static final int KNOWN_MS = 420;
    /** Dice que no con la cabeza. */
    private static final float SHAKE_PER_SECOND = 130f;
    private static final int SHAKE_MS = 230;
    private static final float SHAKE_BOUNCE = 0.14f;
    private static final int GREEN = 0xFF30D158;
    private static final int RED = 0xFFFF6961;

    private final View view;
    private final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path corner = new Path();
    private final Path tick = new Path();
    private final Path cross = new Path();
    private final Path line = new Path();
    private final PathMeasure measure = new PathMeasure();
    private final Glide known;
    private final Glide unknown;
    private final Glide shake;
    private Happening.Look look = Happening.Look.LOOKING;

    /** @param onChange se llama antes de cada fotograma en que cambia */
    FaceScan(View view, Runnable onChange) {
        this.view = view;
        known = Glide.fraction(onChange);
        unknown = Glide.fraction(onChange);
        shake = Glide.fraction(onChange);
        pen.setStyle(Paint.Style.STROKE);
        pen.setStrokeCap(Paint.Cap.ROUND);
        pen.setStrokeJoin(Paint.Join.ROUND);
        corner.moveTo(3f, 8.4f);
        corner.lineTo(3f, 7.6f);
        corner.cubicTo(3f, 4.8f, 4.8f, 3f, 7.6f, 3f);
        corner.lineTo(8.4f, 3f);
        tick.moveTo(8.1f, 12.4f);
        tick.lineTo(10.9f, 15.2f);
        tick.lineTo(16f, 9.4f);
        cross.moveTo(9.2f, 9.2f);
        cross.lineTo(14.8f, 14.8f);
        cross.moveTo(14.8f, 9.2f);
        cross.lineTo(9.2f, 14.8f);
    }

    boolean isMoving() {
        return known.isMoving() || unknown.isMoving() || shake.isMoving();
    }

    /** @param fresh si acaba de salir: lo anterior era de otra vez */
    void show(Happening.Look next, boolean fresh, float pace) {
        if (fresh) {
            look = Happening.Look.LOOKING;
            known.set(0f);
            unknown.set(0f);
            shake.set(0f);
        }
        if (next == look) return;
        look = next;
        known.springTo(next == Happening.Look.KNOWN ? 1f : 0f, KNOWN_MS * pace);
        unknown.springTo(next == Happening.Look.UNKNOWN ? 1f : 0f, KNOWN_MS * pace);
        if (next == Happening.Look.UNKNOWN) {
            shake.set(0f);
            shake.kick(SHAKE_PER_SECOND / pace, SHAKE_MS * pace, SHAKE_BOUNCE);
        }
    }

    int color() {
        return Tone.mix(Tone.mix(Color.WHITE, GREEN, clamp(known.get())), RED, clamp(unknown.get()));
    }

    /** @param moves si está a la vista: mientras busca no para quieta */
    void drawFace(Canvas canvas, float size, float alpha, boolean moves) {
        boolean lively = isLively(moves);
        double glance = lively ? 2 * Math.PI * time(GLANCE_MS) : 0;
        float yes = clamp(known.get());
        float no = clamp(unknown.get());
        // Al reconocerla se abren un instante, y los ojos parpadean.
        float middle = 4f * yes * (1f - yes);
        float spread = (float) (0.35 - 0.35 * Math.cos(2 * glance)) * (1f - yes) + 0.9f * middle;
        pen.setColor(PillView.withAlpha(color(), alpha));
        pen.setStrokeWidth(STROKE);
        canvas.save();
        canvas.scale(size / BOX, size / BOX);
        canvas.translate(shake.get(), 0f);
        for (int i = 0; i < 4; i++) {
            canvas.save();
            canvas.rotate(90f * i, BOX / 2f, BOX / 2f);
            canvas.translate(-spread, -spread);
            canvas.drawPath(corner, pen);
            canvas.restore();
        }
        canvas.translate(GLANCE * (float) Math.sin(glance) * (1f - Math.max(yes, no)), 0f);
        float eye = 0.95f * (1f - middle);
        canvas.drawLine(8.6f, 9.6f - eye, 8.6f, 9.6f + eye, pen);
        canvas.drawLine(15.4f, 9.6f - eye, 15.4f, 9.6f + eye, pen);
        line.rewind();
        line.moveTo(12.3f, 8.8f);
        line.lineTo(12.3f, 11.9f);
        line.quadTo(12.3f, 12.9f, 11.2f, 12.9f);
        canvas.drawPath(line, pen);
        float grin = 1.7f + 1.2f * yes - 3.2f * no;
        float mouth = 15.6f + 0.8f * no;
        line.rewind();
        line.moveTo(8.7f, mouth);
        line.quadTo(12f, mouth + 1.6f * grin, 15.3f, mouth);
        canvas.drawPath(line, pen);
        canvas.restore();
        if (lively) view.postInvalidateOnAnimation();
    }

    void drawMark(Canvas canvas, float size, float alpha, boolean moves) {
        float yes = clamp(known.get());
        float no = clamp(unknown.get());
        float ends = Math.max(yes, no);
        float turned = isLively(moves) || isMoving() ? 360f * time(TURN_MS) : 0f;
        float middle = BOX / 2f;
        canvas.save();
        canvas.scale(size / BOX, size / BOX);
        pen.setStrokeWidth(RING_STROKE);
        pen.setColor(PillView.withAlpha(color(), 0.24f * alpha));
        canvas.drawCircle(middle, middle, RING, pen);
        pen.setColor(PillView.withAlpha(color(), alpha));
        // El hueco se cierra por los dos lados.
        float arc = ARC + (360f - ARC) * ends;
        canvas.drawArc(middle - RING, middle - RING, middle + RING, middle + RING,
                turned - 90f - (arc - ARC) / 2f, arc, false, pen);
        // La señal empieza a escribirse con el aro ya casi cerrado.
        write(canvas, tick, clamp((yes - 0.45f) / 0.55f));
        write(canvas, cross, clamp((no - 0.45f) / 0.55f));
        canvas.restore();
    }

    /** Dibuja los trazos hasta donde se lleve escrito. */
    private void write(Canvas canvas, Path path, float part) {
        if (part <= 0f) return;
        measure.setPath(path, false);
        do {
            line.rewind();
            measure.getSegment(0f, part * measure.getLength(), line, true);
            canvas.drawPath(line, pen);
        } while (measure.nextContour());
    }

    private boolean isLively(boolean moves) {
        return moves && look == Happening.Look.LOOKING && ValueAnimator.areAnimatorsEnabled();
    }

    /** @return 0..1, por dónde va una vuelta que dura eso */
    private static float time(int millis) {
        return SystemClock.uptimeMillis() % millis / (float) millis;
    }

    private static float clamp(float value) {
        return Math.max(0f, Math.min(1f, value));
    }
}
