package dev.sysuitweaks.anim;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.LinearInterpolator;

import java.util.ArrayList;
import java.util.List;

/** Cómo desaparece el teclado de PIN o el patrón al acertar. */
public enum BouncerEffect {
    STOCK, ZOOM, SHRINK, SLIDE_UP, CASCADE, INSTANT;

    /** Con menos teclas (p. ej. el patrón, que es una sola vista) la cascada mueve el conjunto. */
    private static final int MIN_KEYS = 6;

    /**
     * Anima {@code view} y llama a {@code onEnd} exactamente una vez. La vista queda invisible y
     * recupera su estado {@code restoreDelay} ms después, cuando ya no está en pantalla.
     */
    public Animator play(View view, long duration, float intensity, long restoreDelay,
            Runnable onEnd) {
        List<View> keys = new ArrayList<>();
        if (this == CASCADE) collectKeys(view, view, keys);
        if (keys.size() < MIN_KEYS) keys.clear();
        float[] keyAlpha = new float[keys.size()];
        float[] keyY = new float[keys.size()];
        for (int i = 0; i < keyAlpha.length; i++) {
            keyAlpha[i] = keys.get(i).getAlpha();
            keyY[i] = keys.get(i).getTranslationY();
        }

        ValueAnimator animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setInterpolator(new LinearInterpolator());
        animator.setDuration(this == INSTANT ? 0 : duration);
        animator.addUpdateListener(a -> {
            float p = (float) a.getAnimatedValue();
            if (keys.isEmpty()) {
                applyWhole(view, p, intensity);
                return;
            }
            float fall = view.getHeight() * (0.15f + 0.6f * intensity);
            for (int i = 0; i < keyAlpha.length; i++) {
                float delay = 0.5f * i / keyAlpha.length;
                float q = Ease.range(p, delay, delay + 0.5f);
                keys.get(i).setTranslationY(keyY[i] + fall * Ease.in(q));
                keys.get(i).setAlpha(keyAlpha[i] * (1f - q));
            }
            view.setAlpha(1f - Ease.range(p, 0.6f, 1f));
        });
        animator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                view.setAlpha(0f);
                view.postDelayed(() -> {
                    for (int i = 0; i < keyAlpha.length; i++) {
                        keys.get(i).setAlpha(keyAlpha[i]);
                        keys.get(i).setTranslationY(keyY[i]);
                    }
                    view.setAlpha(1f);
                    view.setScaleX(1f);
                    view.setScaleY(1f);
                    view.setTranslationY(0f);
                }, restoreDelay);
                if (onEnd != null) onEnd.run();
            }
        });
        animator.start();
        return animator;
    }

    private void applyWhole(View view, float p, float intensity) {
        view.setAlpha(1f - p);
        switch (this) {
            case ZOOM -> scale(view, Ease.lerp(1f, 1.1f + 0.6f * intensity, Ease.in(p)));
            case SHRINK -> scale(view, Ease.lerp(1f, 0.9f - 0.5f * intensity, Ease.in(p)));
            case SLIDE_UP -> view.setTranslationY(
                    -view.getHeight() * (0.15f + 0.6f * intensity) * Ease.in(p));
            case CASCADE -> view.setTranslationY(
                    view.getHeight() * (0.15f + 0.6f * intensity) * Ease.in(p));
            case STOCK, INSTANT -> { }
        }
    }

    private static void scale(View view, float scale) {
        view.setScaleX(scale);
        view.setScaleY(scale);
    }

    private static void collectKeys(View root, View view, List<View> out) {
        if (view.getVisibility() != View.VISIBLE) return;
        if (view != root && view.isClickable()) {
            out.add(view);
        } else if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                collectKeys(root, group.getChildAt(i), out);
            }
        }
    }
}
