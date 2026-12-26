package dev.sysuitweaks.pill;

import android.view.MotionEvent;
import android.view.VelocityTracker;

/** Un dedo, en coordenadas de pantalla: lo que toca se puede estar moviendo debajo de él. */
final class Finger {
    private VelocityTracker tracker;
    private float fromX;
    private float fromY;
    private float x;
    private float y;

    /** Hay que pasarle todos los eventos del gesto. */
    void track(MotionEvent event) {
        x = event.getRawX();
        y = event.getRawY();
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            lift();
            tracker = VelocityTracker.obtain();
            restart();
        }
        if (tracker == null) return;
        MotionEvent onScreen = MotionEvent.obtain(event);
        onScreen.setLocation(x, y);
        tracker.addMovement(onScreen);
        onScreen.recycle();
    }

    boolean isDown() {
        return tracker != null;
    }

    /** Lo recorrido se mide desde aquí. */
    void restart() {
        fromX = x;
        fromY = y;
    }

    float right() {
        return x - fromX;
    }

    float down() {
        return y - fromY;
    }

    /** Hacia la derecha, en píxeles por segundo. */
    float speedRight() {
        tracker.computeCurrentVelocity(1000);
        return tracker.getXVelocity();
    }

    /** Hacia abajo, en píxeles por segundo. */
    float speedDown() {
        tracker.computeCurrentVelocity(1000);
        return tracker.getYVelocity();
    }

    void lift() {
        if (tracker != null) tracker.recycle();
        tracker = null;
    }
}
