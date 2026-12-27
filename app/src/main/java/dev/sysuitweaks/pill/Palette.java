package dev.sysuitweaks.pill;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.Drawable;

/**
 * Los colores de una carátula.
 *
 * @param average el medio
 * @param main el que más destaca
 * @param second otro distinto, o el mismo si no hay más
 */
record Palette(int average, int main, int second) {
    static final Palette NONE = new Palette(Color.BLACK, Color.BLACK, Color.BLACK);
    private static final int SIDE = 24;
    /** En cuántos trozos se parte el círculo de tonos. */
    private static final int HUES = 12;
    /** Parte de la carátula que tiene que tener color para no darla por gris. */
    private static final float COLORFUL = 0.04f;

    /** @return la misma si se puede leer, una copia si está en la memoria gráfica, o null si no hay */
    static Bitmap readable(Bitmap art) {
        if (art == null || art.isRecycled()) return null;
        return art.getConfig() == Bitmap.Config.HARDWARE
                ? art.copy(Bitmap.Config.ARGB_8888, false) : art;
    }

    /** La carátula en miniatura. */
    static int[] pixels(Bitmap art) {
        int[] pixels = new int[SIDE * SIDE];
        Bitmap.createScaledBitmap(art, SIDE, SIDE, true)
                .getPixels(pixels, 0, SIDE, 0, 0, SIDE, SIDE);
        return pixels;
    }

    /** El color que más destaca de un icono, o gris si no se puede mirar. */
    static int of(Drawable icon) {
        Bitmap small = Bitmap.createBitmap(SIDE, SIDE, Bitmap.Config.ARGB_8888);
        try {
            icon.setBounds(0, 0, SIDE, SIDE);
            icon.setAlpha(255);
            icon.draw(new Canvas(small));
        } catch (RuntimeException e) {
            return Color.GRAY; // P. ej. si es una imagen que solo está en la memoria gráfica.
        }
        int main = of(pixels(small)).main();
        return main == 0 ? Color.GRAY : main | 0xFF000000;
    }

    /** @param pixels los de {@link #pixels} */
    static Palette of(int[] pixels) {
        float[][] sums = new float[HUES][4]; // Peso, rojo, verde y azul.
        float[] all = new float[4];
        float[] hsv = new float[3];
        for (int pixel : pixels) {
            add(all, pixel, 1f);
            Color.colorToHSV(pixel, hsv);
            add(sums[(int) (hsv[0] / 360f * HUES) % HUES], pixel, hsv[1] * hsv[1] * hsv[2]);
        }
        int average = color(all);
        int best = heaviest(sums, -1);
        if (around(sums, best)[0] < COLORFUL * pixels.length) {
            return new Palette(average, average, average);
        }
        int other = heaviest(sums, best);
        boolean shows = around(sums, other)[0] > 0.2f * around(sums, best)[0];
        int main = color(around(sums, best));
        return new Palette(average, main, shows ? color(around(sums, other)) : main);
    }

    /** @param except tono que se descarta junto con sus vecinos, o -1 */
    private static int heaviest(float[][] sums, int except) {
        int best = -1;
        for (int i = 0; i < HUES; i++) {
            int apart = Math.abs(i - except);
            if (except >= 0 && Math.min(apart, HUES - apart) < 3) continue;
            if (best < 0 || around(sums, i)[0] > around(sums, best)[0]) best = i;
        }
        return best;
    }

    /** Un tono y la mitad de los de al lado: si cae entre dos, no se queda en nada. */
    private static float[] around(float[][] sums, int hue) {
        float[] total = new float[4];
        for (int i = 0; i < total.length; i++) {
            total[i] = sums[hue][i] + 0.5f * (sums[(hue + 1) % HUES][i]
                    + sums[(hue + HUES - 1) % HUES][i]);
        }
        return total;
    }

    private static void add(float[] sum, int pixel, float weight) {
        sum[0] += weight;
        sum[1] += weight * Color.red(pixel);
        sum[2] += weight * Color.green(pixel);
        sum[3] += weight * Color.blue(pixel);
    }

    private static int color(float[] sum) {
        return Color.rgb(Math.round(sum[1] / sum[0]), Math.round(sum[2] / sum[0]),
                Math.round(sum[3] / sum[0]));
    }
}
