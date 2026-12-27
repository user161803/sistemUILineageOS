package com.android.keyguard;

import de.robv.android.xposed.XposedBridge;

/** Imitación: solo lo que usa el módulo. */
public class KeyguardUpdateMonitor {
    public int authenticated;

    public void onFingerprintAuthenticated(int userId, boolean isStrongBiometric) {
        XposedBridge.call(KeyguardUpdateMonitor.class, "onFingerprintAuthenticated", this, () -> {
            authenticated++;
            return null;
        }, userId, isStrongBiometric);
    }
}
