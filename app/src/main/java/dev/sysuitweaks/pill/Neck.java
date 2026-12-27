package dev.sysuitweaks.pill;

import android.graphics.Path;

/** Dos gotas que se tocan: pegadas son una cápsula, y al separarse les queda una cintura. */
final class Neck {
    private Neck() {}

    /**
     * Las dos con lo que las une.
     *
     * @param left el radio de la de la izquierda
     * @param right el de la otra
     * @param waist la mitad de lo que mide por el medio
     */
    static void join(Path path, float from, float to, float y, float left, float right, float waist) {
        float middle = (from + to) / 2f;
        float reach = (to - from) / 4f;
        path.moveTo(from, y - left);
        // Con las curvas planas donde se juntan no hay muescas.
        path.cubicTo(from + reach, y - left, middle - reach, y - waist, middle, y - waist);
        path.cubicTo(middle + reach, y - waist, to - reach, y - right, to, y - right);
        path.arcTo(to - right, y - right, to + right, y + right, -90f, 180f, false);
        path.cubicTo(to - reach, y + right, middle + reach, y + waist, middle, y + waist);
        path.cubicTo(middle - reach, y + waist, from + reach, y + left, from, y + left);
        path.arcTo(from - left, y - left, from + left, y + left, 90f, 180f, false);
        path.close();
    }

    /**
     * @param starts a cuántos anchos de una a la otra empieza a notarse la cintura
     * @param ends a cuántos ya ha llegado a lo más que cambia
     * @return 0..1, cuánto se han separado
     */
    static float apart(float distance, float left, float right, float starts, float ends) {
        return ease((distance / (left + right) - starts) / (ends - starts));
    }

    static float ease(float part) {
        part = Blob.clamp(part);
        return part * part * (3f - 2f * part);
    }
}
