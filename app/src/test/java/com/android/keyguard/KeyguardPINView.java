package com.android.keyguard;

import android.animation.ValueAnimator;
import android.content.Context;
import android.view.View;
import android.view.animation.PathInterpolator;
import android.widget.RelativeLayout;

import de.robv.android.xposed.XposedBridge;

/** Imitación: el teclado del PIN. */
public class KeyguardPINView extends KeyguardPinBasedInputView {
    private static final int KEY = 220;
    private static final int STEP = 272;
    private static final int FALL = 315;
    private static final PathInterpolator RISE = new PathInterpolator(0f, 0f, 0f, 1f);
    private static final PathInterpolator FADE = new PathInterpolator(0f, 0f, 0.2f, 1f);
    /** Como en Android: la primera fila es lo que se escribe y la última, la llamada de emergencia. */
    public final View[][] mViews = new View[6][3];
    public final View mEcaView;
    private final ValueAnimator mAppearAnimator = ValueAnimator.ofFloat(0f, 1f);

    public KeyguardPINView(Context context) {
        super(context);
        mPasswordEntry = new PasswordTextView(context);
        RelativeLayout row0 = new RelativeLayout(context);
        row0.addView(mPasswordEntry, new RelativeLayout.LayoutParams(LayoutParams.MATCH_PARENT, 210));
        addView(row0, new LayoutParams(LayoutParams.MATCH_PARENT, 210));
        mViews[0][0] = row0;
        mEcaView = new View(context);
        addView(mEcaView, new LayoutParams(1, 1));
        mViews[5][1] = mEcaView;
        mAppearAnimator.setDuration(650);
        mAppearAnimator.addUpdateListener(a -> appear(a.getAnimatedFraction()));
        for (int i = 0; i < 12; i++) {
            View key = i == 9 || i == 11 ? new NumPadButton(context) : new NumPadKey(context, (i + 1) % 11);
            LayoutParams params = new LayoutParams(KEY, KEY);
            params.leftMargin = 60 + i % 3 * STEP;
            params.topMargin = 240 + i / 3 * STEP;
            addView(key, params);
            mViews[1 + i / 3][i % 3] = key;
        }
    }

    public void startAppearAnimation() {
        XposedBridge.call(KeyguardPINView.class, "startAppearAnimation", this, () -> {
            mAppearAnimator.start();
            return null;
        });
    }

    /** Cada fila sube y se ve un poco después que la de encima. */
    private void appear(float fraction) {
        float rise = RISE.getInterpolation(fraction);
        for (int i = 0; i < mViews.length; i++) {
            for (View view : mViews[i]) {
                if (view == null) continue;
                float shown = FADE.getInterpolation(Math.max(0f, Math.min(1f,
                        (fraction - i * 0.075f) / (1f - mViews.length * 0.075f))));
                view.setTranslationY(FALL * (1f - rise));
                if (view instanceof NumPadKey key) key.setProgress(shown);
                else if (view instanceof NumPadButton button) button.setProgress(shown);
                else view.setAlpha(shown);
            }
        }
    }
}
