package com.android.systemui.biometrics.domain.interactor;

import de.robv.android.xposed.XposedBridge;

/** Imitación: solo lo que usa el módulo. */
public final class UdfpsOverlayInteractor {
    public boolean handles = true;

    public UdfpsOverlayInteractor() {
        XposedBridge.call(UdfpsOverlayInteractor.class, "<init>", this, () -> null);
    }

    public void setHandleTouches(boolean handles) {
        this.handles = handles;
    }
}
