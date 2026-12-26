package dev.sysuitweaks.pill;

import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.view.View;

/** Tres barras que suben y bajan mientras suena algo; sin animaciones, se quedan a distinta altura. */
final class Equalizer {
    private final View view;
    private final int beatMs;
    private final Runnable beat;

    /** @param beatMs cada cuánto se repinta; con más se ve igual de vivo y gasta menos */
    Equalizer(View view, int beatMs) {
        this.view = view;
        this.beatMs = beatMs;
        beat = view::invalidate;
    }

    /** @param moving si no, se quedan bajas */
    void draw(Canvas canvas, float size, Paint paint, boolean moving) {
        boolean lively = moving && ValueAnimator.areAnimatorsEnabled();
        double t = lively ? SystemClock.uptimeMillis() / 1000.0 : 0;
        float bar = size / 7f;
        for (int i = 0; i < 3; i++) {
            float level = moving ? (float) (0.55 + 0.4 * Math.sin(t * (5 + 2 * i) + 2 * i)) : 0.25f;
            float left = size / 2 + (i - 1) * 2 * bar - bar / 2;
            float height = size * 0.75f * level;
            canvas.drawRoundRect(left, (size - height) / 2, left + bar, (size + height) / 2,
                    bar / 2, bar / 2, paint);
        }
        // Solo uno pendiente: si cada dibujo dejara el suyo, tras una animación no pararían nunca.
        view.removeCallbacks(beat);
        if (lively) view.postDelayed(beat, beatMs);
    }
}
