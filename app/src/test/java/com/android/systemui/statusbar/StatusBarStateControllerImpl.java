package com.android.systemui.statusbar;

import de.robv.android.xposed.XposedBridge;

/** Imitación: solo lo que usa el módulo. */
public final class StatusBarStateControllerImpl {
    public int mState = 1;
    public float mDozeAmount;
    public float mDozeAmountTarget;

    public StatusBarStateControllerImpl() {
        XposedBridge.call(StatusBarStateControllerImpl.class, "<init>", this, () -> null);
    }
}
