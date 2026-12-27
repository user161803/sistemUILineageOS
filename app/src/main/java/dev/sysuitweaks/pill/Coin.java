package dev.sysuitweaks.pill;

import android.animation.TimeInterpolator;
import android.graphics.Camera;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.view.animation.PathInterpolator;

import dev.sysuitweaks.anim.Motion;

/** Al cambiar de canción la carátula da dos vueltas como una moneda, se pasa un poco y vuelve. */
final class Coin {
    private static final int FLIP_MS = 390;
    private static final int UNFLIP_MS = 293;
    private static final float BOUNCE = 0.56f;
    private static final int TURNS = 720;
    private static final int TOO_FAR = 18;
    private static final TimeInterpolator FLIPPING = new PathInterpolator(0.22f, 0.9f, 0.3f, 1f);

    private final Runnable onChange;
    private final Camera camera = new Camera();
    private final Matrix matrix = new Matrix();
    /** Los grados que lleva girados. */
    final Glide glide = new Glide(this::turned, 1f);
    private Motion motion = Motion.NATURAL;
    private float pace = 1f;

    Coin(Runnable onChange) {
        this.onChange = onChange;
    }

    /** @param pace por cuánto se multiplican los tiempos */
    void flip(Motion motion, float pace) {
        this.motion = motion;
        this.pace = pace;
        glide.set(0f);
        glide.easeTo(TURNS + TOO_FAR, FLIP_MS * pace, FLIPPING);
    }

    private void turned() {
        if (!glide.isMoving() && glide.get() > TURNS) {
            glide.bounceTo(TURNS, UNFLIP_MS * pace, motion.damping(BOUNCE));
        } else if (!glide.isMoving() && glide.get() == TURNS) {
            glide.set(0f);
        }
        onChange.run();
    }

    /** Gira lo que se dibuje después alrededor de ese punto. */
    void turn(Canvas canvas, float x, float y, float density) {
        if (glide.get() == 0f) return;
        camera.save();
        camera.setLocation(0f, 0f, -8f * density);
        camera.rotateY(glide.get());
        camera.getMatrix(matrix);
        camera.restore();
        matrix.preTranslate(-x, -y);
        matrix.postTranslate(x, y);
        canvas.concat(matrix);
    }
}
