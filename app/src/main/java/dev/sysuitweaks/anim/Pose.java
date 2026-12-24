package dev.sysuitweaks.anim;

import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.view.View;

/** Transformación de una vista en un fotograma, relativa a su estado de reposo. */
public final class Pose {
    public float alpha = 1f;
    public float scale = 1f;
    /** Desplazamiento en px. */
    public float x;
    public float y;
    /** Grados: giro en el plano, inclinación hacia atrás y giro como una puerta. */
    public float rotation;
    public float tilt;
    public float flip;
    /** Radio de desenfoque en px. */
    public float blur;

    void reset() {
        alpha = scale = 1f;
        x = y = rotation = tilt = flip = blur = 0f;
    }

    /** Estado de reposo de una vista, para poder devolverla a él. */
    public static final class Base {
        private final View view;
        private final float alpha;
        private final float scaleX;
        private final float scaleY;
        private final float x;
        private final float y;
        private final float rotation;
        private final float rotationX;
        private final float rotationY;
        private boolean blurred;

        public Base(View view) {
            this.view = view;
            alpha = view.getAlpha();
            scaleX = view.getScaleX();
            scaleY = view.getScaleY();
            x = view.getTranslationX();
            y = view.getTranslationY();
            rotation = view.getRotation();
            rotationX = view.getRotationX();
            rotationY = view.getRotationY();
        }

        /** Aplica todo salvo el alfa. */
        public void transform(Pose pose) {
            view.setScaleX(scaleX * pose.scale);
            view.setScaleY(scaleY * pose.scale);
            view.setTranslationX(x + pose.x);
            view.setTranslationY(y + pose.y);
            view.setRotation(rotation + pose.rotation);
            view.setRotationX(rotationX + pose.tilt);
            view.setRotationY(rotationY + pose.flip);
            // SystemUI tiene sus propios efectos: solo se toca si lo hemos puesto nosotros.
            if (pose.blur > 0f) {
                view.setRenderEffect(RenderEffect.createBlurEffect(
                        pose.blur, pose.blur, Shader.TileMode.DECAL));
                blurred = true;
            } else if (blurred) {
                view.setRenderEffect(null);
                blurred = false;
            }
        }

        public void apply(Pose pose) {
            transform(pose);
            view.setAlpha(alpha * pose.alpha);
        }

        /** Devuelve todo a su sitio salvo el alfa. */
        public void restoreTransform() {
            transform(new Pose());
        }

        public void restore() {
            apply(new Pose());
        }
    }
}
