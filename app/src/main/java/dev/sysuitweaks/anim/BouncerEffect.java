package dev.sysuitweaks.anim;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.graphics.Rect;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.LinearInterpolator;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

import dev.sysuitweaks.Prefs;

/** Cómo desaparece el teclado de PIN o el patrón al acertar. */
public enum BouncerEffect {
    STOCK, ZOOM, SHRINK, SLIDE_UP, SLIDE_DOWN, SPIN, FLIP, BLUR, CASCADE, EXPLODE, POP, KEY_FLIP,
    INSTANT, RANDOM;

    private static final BouncerEffect[] RANDOM_POOL = {ZOOM, SHRINK, SLIDE_UP, SLIDE_DOWN, SPIN,
            FLIP, BLUR, CASCADE, EXPLODE, POP, KEY_FLIP};
    /** Con menos teclas (p. ej. el patrón, que es una sola vista) se mueve el conjunto. */
    private static final int MIN_KEYS = 6;

    /** Orden en que salen las teclas. */
    public enum Order { TOP_DOWN, BOTTOM_UP, CENTER_OUT, EDGES_IN, RANDOM }

    /** Si el estilo mueve cada tecla por separado. */
    public boolean isPerKey() {
        return this == CASCADE || this == EXPLODE || this == POP || this == KEY_FLIP;
    }

    /** Ajustes de una reproducción concreta. */
    public static final class Params {
        public final BouncerEffect style;
        public final int duration;
        private final float intensity;
        private final Curve curve;
        private final Order order;
        private final float stagger;

        public Params(Bundle b) {
            BouncerEffect chosen = Prefs.BOUNCER_STYLE.get(b);
            style = chosen == RANDOM
                    ? RANDOM_POOL[(int) (Math.random() * RANDOM_POOL.length)] : chosen;
            duration = style == INSTANT ? 0 : Prefs.BOUNCER_DURATION.get(b);
            intensity = Prefs.BOUNCER_INTENSITY.percent(b);
            curve = Prefs.MOTION.get(b).leaving(Prefs.BOUNCER_CURVE.get(b));
            order = Prefs.BOUNCER_ORDER.get(b);
            stagger = Prefs.BOUNCER_STAGGER.percent(b);
        }

        /**
         * Anima {@code view} y llama a {@code onEnd} exactamente una vez. La vista queda invisible
         * y recupera su estado {@code restoreDelay} ms después, cuando ya no está en pantalla.
         */
        public Animator play(View view, long duration, long restoreDelay, Runnable onEnd) {
            Frames frames = new Frames(this, view);
            ValueAnimator animator = ValueAnimator.ofFloat(0f, 1f);
            animator.setInterpolator(new LinearInterpolator());
            animator.setDuration(duration);
            animator.addUpdateListener(a -> frames.at((float) a.getAnimatedValue()));
            animator.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    view.setAlpha(0f);
                    view.postDelayed(frames::restore, restoreDelay);
                    if (onEnd != null) onEnd.run();
                }
            });
            animator.start();
            return animator;
        }

        /** @param dx dirección desde el centro del teclado, -1..1 */
        private void pose(float p, float dx, float dy, float width, float height, Pose out) {
            out.reset();
            out.alpha = 1f - p;
            float t = curve.apply(p, Curve.ACCELERATE);
            float i = intensity;
            float far = height * (0.15f + 0.6f * i);
            switch (style) {
                case ZOOM -> out.scale = 1f + (0.1f + 0.6f * i) * t;
                case SHRINK -> out.scale = 1f - (0.1f + 0.5f * i) * t;
                case SLIDE_UP -> out.y = -far * t;
                case SLIDE_DOWN, CASCADE -> out.y = far * t;
                case SPIN -> {
                    out.rotation = (20f + 160f * i) * t;
                    out.scale = 1f - 0.6f * t;
                }
                case FLIP, KEY_FLIP -> out.flip = (40f + 50f * i) * t;
                case BLUR -> out.blur = height * (0.01f + 0.06f * i) * t;
                case EXPLODE -> {
                    out.x = dx * width * (0.3f + i) * t;
                    out.y = dy * height * (0.3f + i) * t;
                    out.scale = 1f + 0.5f * i * t;
                }
                case POP -> out.scale = 1f - t;
                case STOCK, INSTANT, RANDOM -> { }
            }
            out.scale = Math.max(0f, out.scale);
            out.blur = Math.max(0f, out.blur);
        }

        private List<Key> keys(View root) {
            List<Key> keys = new ArrayList<>();
            collect(root, root, keys);
            switch (order) {
                case TOP_DOWN -> keys.sort(Comparator.comparingDouble(k -> 10 * k.dy + k.dx));
                case BOTTOM_UP -> keys.sort(Comparator.comparingDouble(k -> -10 * k.dy - k.dx));
                case CENTER_OUT -> keys.sort(Comparator.comparingDouble(k -> k.distance()));
                case EDGES_IN -> keys.sort(Comparator.comparingDouble(k -> -k.distance()));
                case RANDOM -> Collections.shuffle(keys);
            }
            for (int i = 0; i < keys.size(); i++) keys.get(i).rank = i / (float) keys.size();
            return keys;
        }

        /** @return los contenedores que recortaban, para volver a activarlo */
        private static List<ViewGroup> unclip(View root, List<Key> keys) {
            List<ViewGroup> changed = new ArrayList<>();
            for (Key key : keys) {
                View view = key.view;
                // Incluye al contenedor del teclado, que lo recorta a él.
                while (view != root.getParent() && view.getParent() instanceof ViewGroup parent) {
                    if (parent.getClipChildren()) {
                        parent.setClipChildren(false);
                        changed.add(parent);
                    }
                    view = parent;
                }
            }
            return changed;
        }

        private static void collect(View root, View view, List<Key> out) {
            if (view.getVisibility() != View.VISIBLE) return;
            if (view != root && view.isClickable()) {
                out.add(new Key((ViewGroup) root, view));
            } else if (view instanceof ViewGroup group) {
                for (int i = 0; i < group.getChildCount(); i++) {
                    collect(root, group.getChildAt(i), out);
                }
            }
        }
    }

    /** Cada momento de la salida de un teclado. */
    public static final class Frames {
        private final Params params;
        private final View view;
        private final List<Key> keys;
        private final boolean perKey;
        private final List<ViewGroup> clipping;
        private final Pose pose = new Pose();
        private final Pose.Base whole;

        /** @param view ya colocada */
        public Frames(Params params, View view) {
            this.params = params;
            this.view = view;
            keys = params.style.isPerKey() ? params.keys(view) : List.of();
            perKey = keys.size() >= MIN_KEYS;
            // Las teclas salen de sus contenedores, que normalmente recortan lo que sobresale.
            clipping = perKey ? Params.unclip(view, keys) : List.of();
            whole = new Pose.Base(view);
        }

        /** @param p progreso lineal 0..1 */
        public void at(float p) {
            if (!perKey) {
                params.pose(p, 0f, 0f, view.getWidth(), view.getHeight(), pose);
                whole.transform(pose);
                view.setAlpha(pose.alpha);
                return;
            }
            for (Key key : keys) {
                float delay = params.stagger * key.rank;
                params.pose(Ease.range(p, delay, delay + 1f - params.stagger), key.dx, key.dy,
                        view.getWidth(), view.getHeight(), pose);
                key.base.apply(pose);
            }
            // Lo que no son teclas (el texto, los puntos) se desvanece al final.
            view.setAlpha(1f - Ease.range(p, 0.6f, 1f));
        }

        public void restore() {
            for (Key key : keys) key.base.restore();
            for (ViewGroup group : clipping) group.setClipChildren(true);
            whole.restoreTransform();
            view.setAlpha(1f);
        }
    }

    private static final class Key {
        final View view;
        final Pose.Base base;
        final float dx;
        final float dy;
        /** Turno de salida, 0..1. */
        float rank;

        Key(ViewGroup root, View view) {
            this.view = view;
            base = new Pose.Base(view);
            Rect bounds = new Rect(0, 0, view.getWidth(), view.getHeight());
            root.offsetDescendantRectToMyCoords(view, bounds);
            dx = 2f * bounds.exactCenterX() / Math.max(1, root.getWidth()) - 1f;
            dy = 2f * bounds.exactCenterY() / Math.max(1, root.getHeight()) - 1f;
        }

        double distance() {
            return Math.hypot(dx, dy);
        }
    }
}
