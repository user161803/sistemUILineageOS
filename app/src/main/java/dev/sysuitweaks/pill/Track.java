package dev.sysuitweaks.pill;

import android.graphics.Bitmap;

/**
 * Lo que suena ahora.
 *
 * @param art carátula, o null
 * @param position posición en ms cuando el reloj elapsedRealtime marcaba {@code positionAt}
 * @param duration 0 si no se conoce (p. ej. una radio)
 * @param seekable si la app permite saltar a otro punto
 */
public record Track(String title, String artist, Bitmap art, boolean playing, long position,
        long positionAt, float speed, long duration, boolean seekable) {

    /** @return 0..1, o -1 si no se conoce */
    float progress(long now) {
        if (duration <= 0 || position < 0) return -1f;
        return Math.min(1f, (float) at(now) / duration);
    }

    /** @return por dónde va, en ms */
    long at(long now) {
        return Math.max(0, position + (playing ? (long) ((now - positionAt) * speed) : 0));
    }
}
