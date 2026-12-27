package com.android.keyguard;

import android.animation.AnimatorSet;
import android.animation.ValueAnimator;

/** Imitación: cómo crece una tecla al tocarla. */
public class NumPadAnimator {
    public AnimatorSet mExpandAnimatorSet;
    public AnimatorSet mContractAnimatorSet;
    /** Lo que ha hecho Android. */
    public float expanded;

    public NumPadAnimator() {
        reloadColors();
    }

    /** Al cambiar de tema las rehace. */
    public void reloadColors() {
        mExpandAnimatorSet = set(0f, 1f);
        mContractAnimatorSet = set(1f, 0f);
    }

    private AnimatorSet set(float from, float to) {
        ValueAnimator animator = ValueAnimator.ofFloat(from, to);
        animator.addUpdateListener(a -> expanded = (float) a.getAnimatedValue());
        AnimatorSet set = new AnimatorSet();
        set.playTogether(animator);
        return set;
    }

    void touch(boolean down) {
        mExpandAnimatorSet.cancel();
        mContractAnimatorSet.cancel();
        (down ? mExpandAnimatorSet : mContractAnimatorSet).start();
    }
}
