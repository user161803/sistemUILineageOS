package dev.sysuitweaks.pill;

import android.graphics.drawable.Drawable;

import java.util.List;

/**
 * Uno de los volúmenes de Android: el de la música, el del timbre...
 *
 * @param stream el número que le da Android
 * @param icon null para el altavoz de siempre
 * @param level 0 si está callado
 * @param least lo más bajo que deja Android: una alarma nunca se calla del todo
 */
public record Loudness(int stream, String name, Drawable icon, int level, int least, int most) {
    /**
     * Todos a la vez.
     *
     * @param main el que mueven ahora los botones
     * @param ringer como en AudioManager.RINGER_MODE_*
     */
    public record Mix(Loudness main, List<Loudness> all, int ringer) {}

    /** @return 0..1 */
    float part() {
        return most <= 0 ? 0f : Math.max(0f, Math.min(1f, (float) level / most));
    }

    /** @return el nivel que toca en ese punto de la barra */
    int at(float part) {
        return Math.max(least, Math.min(most, Math.round(part * most)));
    }

    boolean isAtEnd() {
        return level <= least || level >= most;
    }
}
