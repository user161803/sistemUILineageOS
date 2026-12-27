package com.android.systemui.media.controls.ui.animation;

import android.animation.ValueAnimator;

import de.robv.android.xposed.XposedBridge;
import kotlin.Unit;
import kotlin.jvm.functions.Function1;

/** Imitación: un color que cambia poco a poco al cambiar de canción. */
public final class AnimatingColorTransition {
    public final Function1<Integer, Unit> applyColor;
    public int currentColor;

    AnimatingColorTransition(int color, Function1<Integer, Unit> applyColor) {
        this.applyColor = applyColor;
        currentColor = color;
        applyColor.invoke(color);
    }

    public void onAnimationUpdate(ValueAnimator animator) {
        XposedBridge.call(AnimatingColorTransition.class, "onAnimationUpdate", this, () -> {
            applyColor.invoke(currentColor);
            return null;
        }, animator);
    }
}
