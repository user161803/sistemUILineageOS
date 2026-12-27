package com.android.launcher3.anim;

import de.robv.android.xposed.XposedBridge;

/** Imitación: un muelle. */
public class SpringAnimationBuilder {
    private float mStiffness;
    private float mDampingRatio;
    public float stiffness;
    public float damping;

    public SpringAnimationBuilder(float stiffness, float damping) {
        mStiffness = stiffness;
        mDampingRatio = damping;
    }

    public SpringAnimationBuilder computeParams() {
        return (SpringAnimationBuilder) XposedBridge.call(
                SpringAnimationBuilder.class, "computeParams", this, () -> {
                    stiffness = mStiffness;
                    damping = mDampingRatio;
                    return this;
                });
    }
}
