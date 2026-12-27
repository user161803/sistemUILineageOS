package com.android.systemui.shade;

import de.robv.android.xposed.XposedBridge;

/** Imitación: solo lo que usa el módulo. */
public final class QuickSettingsControllerImpl {
    public float mExpansionHeight;
    public int mMinExpansionHeight;
    public float mTransitioningToFullShadeProgress;

    public QuickSettingsControllerImpl() {
        XposedBridge.call(QuickSettingsControllerImpl.class, "<init>", this, () -> null);
    }
}
