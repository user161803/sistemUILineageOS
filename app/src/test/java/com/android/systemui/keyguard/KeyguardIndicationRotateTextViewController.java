package com.android.systemui.keyguard;

import de.robv.android.xposed.XposedBridge;

/** Imitación: solo lo que usa el módulo. */
public final class KeyguardIndicationRotateTextViewController {
    public int mCurrIndicationType = -1;

    public void updateIndication(int type, Object indication, boolean now) {
        XposedBridge.call(KeyguardIndicationRotateTextViewController.class, "updateIndication",
                this, () -> mCurrIndicationType = indication == null ? -1 : type);
    }
}
