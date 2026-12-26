package dev.sysuitweaks.pill;

import android.view.HapticFeedbackConstants;
import android.view.View;

/**
 * Vibra al pasar el punto en que soltar ya cuenta, y más flojo si el dedo se arrepiente. Android no hace
 * nada si el usuario tiene apagada la vibración al tocar.
 */
public final class Pulse {
    private final View view;
    private boolean from;
    private boolean now;

    public Pulse(View view) {
        this.view = view;
    }

    /** @param side a qué lado del punto está cuando lo coge el dedo */
    public void start(boolean side) {
        from = now = side;
    }

    public void at(boolean side) {
        if (side == now) return;
        now = side;
        view.performHapticFeedback(side != from
                ? HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE
                : HapticFeedbackConstants.GESTURE_THRESHOLD_DEACTIVATE);
    }
}
