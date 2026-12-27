package dev.sysuitweaks.pill;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.Bundle;
import android.view.View;

import dev.sysuitweaks.Prefs;
import dev.sysuitweaks.anim.Motion;

/**
 * Los puntos de las páginas. El de la página en la que se está es una gota: al pasar a otra se estira hasta
 * tocar su punto, se afina por el medio y recoge la cola. Va con el dedo, que es quien dice por dónde anda.
 */
public final class PageDots {
    /** Lo grande que es la gota respecto a un punto. */
    private static final float DROP = 1.45f;
    private static final float DOT_ALPHA = 0.5f;
    /** En qué parte del camino llega la punta, y en cuál sale la cola. */
    private static final float ARRIVES = 0.62f;
    private static final float LEAVES = 0.38f;
    /** Lo que adelgaza estirada: lo que gana de largo lo pierde de ancho. */
    private static final float THINNER = 0.38f;
    private static final float WAIST = 0.52f;
    /** A cuántos anchos de una punta a la otra empieza la cintura, y a cuántos ya es la más fina. */
    private static final float PARTS = 0.5f;
    private static final float WHOLE = 1.3f;
    /** A qué distancia de la gota un punto ya tiene su tamaño, en páginas. */
    private static final float CLEAR = 0.45f;
    /** Lo que se hincha al tragarse un punto, en tamaños por segundo. */
    private static final float GULP = 5f;
    private static final int GULP_MS = 440;
    private static final float LOOSE = 0.5f;

    private final View view;
    private final Outline outline;
    private final Glide gulp;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private Bundle settings = Bundle.EMPTY;
    private Motion motion = Motion.NATURAL;
    private float slowdown = 1f;
    private int main;
    private int page = -1;

    public PageDots(View view) {
        this.view = view;
        outline = new Outline(view);
        gulp = new Glide(view::invalidate, 1f / 500);
    }

    public void dress(Bundle settings, float slowdown) {
        this.settings = settings;
        this.slowdown = slowdown;
        motion = Prefs.MOTION.get(settings);
        outline.setSettings(settings);
        main = TileLook.of(view.getContext(), settings, true).on();
        view.invalidate();
    }

    /**
     * @param radius el de un punto
     * @param pitch lo que hay de uno al siguiente
     * @param position en qué página está, y con decimales entre dos; puede pasarse un poco de los extremos
     * @param color el de los puntos; el de la gota también, si no lleva línea de color
     * @param alpha 0..1
     * @param sizes lo que mide cada uno respecto a lo normal, o null si están todos
     */
    public void draw(Canvas canvas, float radius, float pitch, int count, float position, int color,
            float alpha, float[] sizes) {
        if (count < 1) return;
        int now = Math.max(0, Math.min(count - 1, Math.round(position)));
        if (page >= 0 && page != now) {
            gulp.kick(GULP / slowdown, GULP_MS * motion.pace() * slowdown, motion.damping(LOOSE));
        }
        page = now;

        int before = (int) Math.floor(position);
        float way = position - before;
        float from = before + ease((way - LEAVES) / (1f - LEAVES));
        float to = before + ease(way / ARRIVES);
        float first = view.getWidth() / 2f - pitch * (count - 1) / 2f;
        float y = view.getHeight() / 2f;

        paint.setColor(PillView.withAlpha(color, DOT_ALPHA * alpha));
        for (int i = 0; i < count; i++) {
            float away = Math.max(from - i, i - to);
            float size = Blob.clamp(away / CLEAR) * size(sizes, i);
            if (size > 0f) canvas.drawCircle(first + i * pitch, y, radius * size, paint);
        }

        boolean onDark = Color.luminance(color) > 0.4f;
        int drop = outline.isOn() ? Outline.color(view.getContext(), settings, main, false,
                onDark ? Color.WHITE : Color.BLACK) : color;
        paint.setColor(PillView.withAlpha(drop, alpha));
        float stretch = to - from;
        float full = radius * DROP * (1f + gulp.get()) * size(sizes, now);
        // La cola se vacía en la punta.
        float tail = full * (1f - THINNER * stretch * (0.4f + 1.2f * way));
        float head = full * (1f - THINNER * stretch * (1.6f - 1.2f * way));
        drop(canvas, first + from * pitch, first + to * pitch, y, tail, head);
    }

    private static float size(float[] sizes, int which) {
        return sizes == null || which >= sizes.length ? 1f : Math.max(0f, sizes[which]);
    }

    private void drop(Canvas canvas, float from, float to, float y, float tail, float head) {
        if (to - from < 0.5f) {
            canvas.drawCircle((from + to) / 2f, y, Math.max(tail, head), paint);
            return;
        }
        // Recién salida es una cápsula; la cintura aparece según se separan las puntas.
        float apart = ease(((to - from) / (tail + head) - PARTS) / (WHOLE - PARTS));
        float waist = (tail + head) / 2f * (1f - WAIST * apart);
        float middle = (from + to) / 2f;
        float left = (middle - from) / 2f;
        float right = (to - middle) / 2f;
        path.rewind();
        path.moveTo(from, y - tail);
        path.cubicTo(from + left, y - tail, middle - left, y - waist, middle, y - waist);
        path.cubicTo(middle + right, y - waist, to - right, y - head, to, y - head);
        path.arcTo(to - head, y - head, to + head, y + head, -90f, 180f, false);
        path.cubicTo(to - right, y + head, middle + right, y + waist, middle, y + waist);
        path.cubicTo(middle - left, y + waist, from + left, y + tail, from, y + tail);
        path.arcTo(from - tail, y - tail, from + tail, y + tail, 90f, 180f, false);
        path.close();
        canvas.drawPath(path, paint);
    }

    private static float ease(float part) {
        part = Blob.clamp(part);
        return part * part * (3f - 2f * part);
    }
}
