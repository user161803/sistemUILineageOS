package dev.sysuitweaks.pill;

import android.os.Bundle;

import java.util.List;

/** Las doce teclas: nacen por filas, y la que se toca aparta un poco a las de al lado. */
public final class PinPad {
    public static final int COLUMNS = 3;
    /** Android enseña cada fila a la vez que nacen sus teclas. */
    private static final int FIRST_MS = 45;
    private static final int STEP_MS = 25;
    private static final float PUSH_DP = 3f;

    /** Por filas. */
    private final List<PinKey> keys;
    private final float push;
    private float slowdown = 1f;

    /** @param density los px que mide un dp */
    public PinPad(List<PinKey> keys, float density) {
        this.keys = keys;
        push = PUSH_DP * density;
        for (PinKey key : keys) key.setPad(this);
    }

    public void dress(Bundle settings, float slowdown) {
        this.slowdown = slowdown;
        for (PinKey key : keys) key.dress(settings, slowdown);
    }

    public void undress() {
        for (PinKey key : keys) key.undress();
    }

    public void setScenery(Scenery scenery) {
        for (PinKey key : keys) key.setScenery(scenery);
    }

    public void recolor() {
        for (PinKey key : keys) key.recolor();
    }

    /** De arriba abajo, y en cada fila la del medio primero. */
    public void enter() {
        for (int i = 0; i < keys.size(); i++) {
            int steps = 2 * (i / COLUMNS) + Math.abs(i % COLUMNS - 1);
            keys.get(i).enter((long) ((FIRST_MS + steps * STEP_MS) * slowdown));
        }
    }

    public void follow() {
        for (PinKey key : keys) key.follow();
    }

    public boolean isMoving() {
        return keys.stream().anyMatch(PinKey::isMoving);
    }

    void onPress(PinKey pressed, boolean down) {
        int which = keys.indexOf(pressed);
        for (int i = 0; i < keys.size(); i++) {
            int across = i % COLUMNS - which % COLUMNS;
            int along = i / COLUMNS - which / COLUMNS;
            int far = across * across + along * along;
            if (far == 0 || far > 2) continue;
            // Las de las esquinas están más lejos.
            float much = down ? push / far : 0f;
            keys.get(i).push(across * much, along * much);
        }
    }
}
