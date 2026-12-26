package com.android.systemui.statusbar.policy;

import de.robv.android.xposed.XposedBridge;

/** Imitación: solo lo que usa el módulo. */
public final class KeyguardStateControllerImpl {
    boolean mShowing;

    public void notifyKeyguardState(boolean showing, boolean occluded) {
        XposedBridge.call(KeyguardStateControllerImpl.class, "notifyKeyguardState", this, () -> {
            mShowing = showing;
            return null;
        }, showing, occluded);
    }
}
