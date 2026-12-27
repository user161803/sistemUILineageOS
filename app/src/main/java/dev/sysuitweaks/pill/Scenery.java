package dev.sysuitweaks.pill;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.RectF;
import android.graphics.Shader;

/** El fondo de pantalla, pequeño y borroso: sirve para saber qué hay detrás de algo. */
public final class Scenery {
    private static final int WIDTH = 135;
    private static final int BLUR = 2;
    /** Con tres ya parece un desenfoque de verdad. */
    private static final int PASSES = 3;
    /** Android amplía el fondo hasta un 10 %, que es como está en inicio; en el bloqueo se queda en esto. */
    private static final float ZOOM = 1.03f;
    private static final float HOME_ZOOM = 1.1f;

    private final Bitmap small;
    private final int[] pixels;
    /** Píxeles de la imagen pequeña por cada uno de la pantalla. */
    private final float scale;
    private float left;
    private float top;
    /** El color más claro que tiene. */
    final int brightest;

    /** @param width tamaño de la pantalla, que la imagen cubre entera */
    public static Scenery of(Bitmap wallpaper, int width, int height) {
        return new Scenery(wallpaper, width, height, ZOOM);
    }

    /** @param blurred el de otra, que en el launcher llega ya hecho; ver {@link #blurred} */
    public static Scenery atHome(Bitmap blurred, int width, int height) {
        return new Scenery(blurred, width, height, HOME_ZOOM, 0);
    }

    Scenery(Bitmap wallpaper, int width, int height, float zoom) {
        this(wallpaper, width, height, zoom, PASSES);
    }

    private Scenery(Bitmap wallpaper, int width, int height, float zoom, int passes) {
        int w = WIDTH;
        int h = Math.max(1, Math.round((float) w * wallpaper.getHeight() / wallpaper.getWidth()));
        pixels = new int[w * h];
        Bitmap.createScaledBitmap(wallpaper, w, h, true).getPixels(pixels, 0, w, 0, 0, w, h);
        for (int i = 0; i < passes; i++) {
            blur(w, h, 1, w);
            blur(h, w, w, 1);
        }
        small = Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888);
        scale = 1f / (Math.max((float) width / w, (float) height / h) * zoom);
        left = (w - width * scale) / 2f;
        top = (h - height * scale) / 2f;
        int best = Color.BLACK;
        for (int pixel : pixels) {
            if (Color.luminance(pixel) > Color.luminance(best)) best = pixel;
        }
        brightest = best;
    }

    /** Dónde empieza, si no es en la esquina de la pantalla. */
    public void startAt(int x, int y) {
        left = -x * scale;
        top = -y * scale;
    }

    /** Media de cada píxel con sus vecinos de fila. */
    private void blur(int length, int rows, int step, int nextRow) {
        int[] row = new int[length];
        for (int r = 0; r < rows; r++) {
            for (int i = 0; i < length; i++) row[i] = pixels[r * nextRow + i * step];
            for (int i = 0; i < length; i++) {
                int red = 0;
                int green = 0;
                int blue = 0;
                for (int j = i - BLUR; j <= i + BLUR; j++) {
                    int pixel = row[Math.max(0, Math.min(length - 1, j))];
                    red += Color.red(pixel);
                    green += Color.green(pixel);
                    blue += Color.blue(pixel);
                }
                int count = 2 * BLUR + 1;
                pixels[r * nextRow + i * step] = Color.rgb(red / count, green / count, blue / count);
            }
        }
    }

    /** @return el color medio de esa zona de la pantalla */
    int at(RectF area) {
        int w = small.getWidth();
        int h = small.getHeight();
        int x0 = clamp(left + area.left * scale, w - 1);
        int x1 = clamp(left + area.right * scale, w - 1);
        int y0 = clamp(top + area.top * scale, h - 1);
        int y1 = clamp(top + area.bottom * scale, h - 1);
        long red = 0;
        long green = 0;
        long blue = 0;
        for (int y = y0; y <= y1; y++) {
            for (int x = x0; x <= x1; x++) {
                int pixel = pixels[y * w + x];
                red += Color.red(pixel);
                green += Color.green(pixel);
                blue += Color.blue(pixel);
            }
        }
        long count = (long) (x1 - x0 + 1) * (y1 - y0 + 1);
        return Color.rgb((int) (red / count), (int) (green / count), (int) (blue / count));
    }

    private static int clamp(float value, int max) {
        return Math.max(0, Math.min(max, (int) value));
    }

    Shader shader() {
        BitmapShader shader = new BitmapShader(
                small, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        shader.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
        return shader;
    }

    /** Coloca su {@link #shader} para una vista que empieza ahí de la pantalla. */
    void place(Matrix out, int x, int y) {
        out.setTranslate(-left - x * scale, -top - y * scale);
        out.postScale(1f / scale, 1f / scale);
    }

    /** Todo el fondo, borroso. */
    public Bitmap blurred() {
        return small;
    }

    float scale() {
        return scale;
    }

    float left() {
        return left;
    }

    float top() {
        return top;
    }
}
