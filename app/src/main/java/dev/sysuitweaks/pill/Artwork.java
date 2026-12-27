package dev.sysuitweaks.pill;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Shader;
import android.view.View;

import java.util.Arrays;

/** Carátula recortada en cuadrado, y sus colores; una nota si no hay. Se releva con un fundido. */
final class Artwork {
    private static final int RELAY_MS = 450;
    /** Muchas apps cambian primero el título y mandan la carátula un instante después. */
    private static final long PATIENCE_MS = 600;

    Palette palette = Palette.NONE;
    private final View view;
    private final Runnable onPalette;
    private final Matrix matrix = new Matrix();
    private final Runnable clear = () -> show(null, false);
    /** 0 con la de antes, 1 con la de ahora. */
    private final Glide relay;
    private Bitmap source;
    private Bitmap image;
    private Bitmap oldImage;
    private BitmapShader shader;
    private BitmapShader oldShader;
    /** La carátula en miniatura: cada aviso de la app trae una copia nueva de la misma. */
    private int[] print;

    /** @param onPalette se llama al cambiar los colores */
    Artwork(View view, Runnable onPalette) {
        this.view = view;
        this.onPalette = onPalette;
        relay = Glide.fraction(view::invalidate);
        relay.set(1f);
    }

    /** @return 0..1, cuánto hay de carátula y no de nota */
    float filled() {
        float before = oldShader == null ? 0f : 1f;
        float after = shader == null ? 0f : 1f;
        return before + (after - before) * relay.get();
    }

    /** 0..1, lo a medias que está el relevo: cuanto más, menos se distingue cada una. */
    float fog() {
        float now = relay.get();
        return Math.max(0f, 4f * now * (1f - now));
    }

    /** @param atOnce sin fundido, p. ej. porque no se está viendo */
    void set(Bitmap art, boolean atOnce) {
        view.removeCallbacks(clear);
        if (art == source && !(atOnce && relay.isMoving())) return;
        if (art == null && shader != null && !atOnce && view.isShown()) {
            view.postDelayed(clear, PATIENCE_MS);
        } else {
            show(art, atOnce);
        }
    }

    private void show(Bitmap art, boolean atOnce) {
        source = art;
        // Las carátulas pueden venir en memoria gráfica, que no se puede leer.
        Bitmap readable = art == null || art.isRecycled() ? null
                : art.getConfig() == Bitmap.Config.HARDWARE
                        ? art.copy(Bitmap.Config.ARGB_8888, false) : art;
        int[] next = readable == null ? null : Palette.pixels(readable);
        if (Arrays.equals(next, print)) {
            if (atOnce) relay.set(1f);
            return;
        }
        print = next;
        oldImage = image;
        oldShader = shader;
        image = readable;
        shader = null;
        palette = Palette.NONE;
        if (readable != null) {
            palette = Palette.of(next);
            shader = new BitmapShader(readable, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            shader.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
        }
        if (atOnce || !view.isShown()) {
            relay.set(1f);
        } else {
            relay.set(0f);
            relay.springTo(1f, RELAY_MS);
        }
        view.invalidate();
        onPalette.run();
    }

    /**
     * @param note tamaño de la nota, si es lo que toca
     * @param paint con el color de la nota y la opacidad de todo
     */
    void draw(Canvas canvas, float size, float corner, float note, Paint paint) {
        int alpha = paint.getAlpha();
        float now = relay.get();
        // La nueva entra encima de la de antes, que solo se va si no va a quedar tapada.
        if (now < 1f) {
            paint.setAlpha(Math.round(alpha * (shader == null ? 1f - now : 1f)));
            draw(canvas, oldShader, oldImage, size, corner, note, paint);
        }
        paint.setAlpha(Math.round(alpha * now));
        draw(canvas, shader, image, size, corner, note, paint);
        paint.setAlpha(alpha);
    }

    private void draw(Canvas canvas, BitmapShader shader, Bitmap image, float size, float corner,
            float note, Paint paint) {
        if (shader == null) {
            canvas.save();
            canvas.translate((size - note) / 2, (size - note) / 2);
            drawNote(canvas, note, paint);
            canvas.restore();
            return;
        }
        int w = image.getWidth();
        int h = image.getHeight();
        float scale = size / Math.min(w, h);
        matrix.setScale(scale, scale);
        matrix.postTranslate((size - w * scale) / 2, (size - h * scale) / 2);
        shader.setLocalMatrix(matrix);
        paint.setShader(shader);
        canvas.drawRoundRect(0, 0, size, size, corner, corner, paint);
        paint.setShader(null);
    }

    static void drawNote(Canvas canvas, float size, Paint paint) {
        float u = size / 24f;
        canvas.drawOval(6 * u, 14.3f * u, 12 * u, 19.7f * u, paint);
        canvas.drawRoundRect(10.2f * u, 4.6f * u, 12 * u, 17 * u, 0.8f * u, 0.8f * u, paint);
        canvas.drawRoundRect(10.2f * u, 4.6f * u, 17.4f * u, 8.4f * u, 1.4f * u, 1.4f * u, paint);
    }
}
