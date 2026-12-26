package dev.sysuitweaks.pill;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Shader;

/** Carátula recortada en cuadrado y sus colores; una nota si no hay. */
final class Artwork {
    Palette palette = Palette.NONE;
    private final Matrix matrix = new Matrix();
    private Bitmap source;
    private BitmapShader shader;

    void set(Bitmap art) {
        if (art == source) return;
        source = art;
        shader = null;
        palette = Palette.NONE;
        if (art == null || art.isRecycled()) return;
        // Las carátulas pueden venir en memoria gráfica, que no se puede leer.
        Bitmap readable = art.getConfig() == Bitmap.Config.HARDWARE
                ? art.copy(Bitmap.Config.ARGB_8888, false) : art;
        if (readable == null) return;
        palette = Palette.of(readable);
        shader = new BitmapShader(readable, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        shader.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
    }

    void draw(Canvas canvas, float size, float corner, Paint paint) {
        if (shader == null) {
            float u = size / 24f;
            canvas.drawOval(6 * u, 14.5f * u, 12 * u, 19.5f * u, paint);
            canvas.drawRect(10.3f * u, 5 * u, 12 * u, 17 * u, paint);
            canvas.drawRect(10.3f * u, 5 * u, 17 * u, 8.5f * u, paint);
            return;
        }
        int w = source.getWidth();
        int h = source.getHeight();
        float scale = size / Math.min(w, h);
        matrix.setScale(scale, scale);
        matrix.postTranslate((size - w * scale) / 2, (size - h * scale) / 2);
        shader.setLocalMatrix(matrix);
        paint.setShader(shader);
        canvas.drawRoundRect(0, 0, size, size, corner, corner, paint);
        paint.setShader(null);
    }
}
