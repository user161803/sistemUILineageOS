package com.android.launcher3.folder;

import android.animation.AnimatorSet;

import com.android.launcher3.anim.SpringAnimationBuilder;

import de.robv.android.xposed.XposedBridge;

/** Imitación: crea los muelles de una carpeta. */
public class FolderAnimationSpringBuilderManager {
    public static final float STIFFNESS = 380f;
    public SpringAnimationBuilder shape;
    public SpringAnimationBuilder fade;

    public AnimatorSet createAnimatorSet(boolean opening) {
        return (AnimatorSet) XposedBridge.call(
                FolderAnimationSpringBuilderManager.class, "createAnimatorSet", this, () -> {
                    shape = new SpringAnimationBuilder(STIFFNESS, 0.8f).computeParams();
                    fade = new SpringAnimationBuilder(STIFFNESS, 0.95f).computeParams();
                    return new AnimatorSet();
                }, opening);
    }
}
