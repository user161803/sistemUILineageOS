package com.android.systemui.biometrics;

import de.robv.android.xposed.XposedBridge;

/** Imitación: la clase anónima que se entera de cómo ha ido. */
public final class AuthRippleController$keyguardUpdateMonitorCallback$1 {
    /** El de Android está oculto. */
    public enum BiometricSourceType { FINGERPRINT, FACE }

    public int retracted;

    public void onBiometricAuthFailed(BiometricSourceType source) {
        XposedBridge.call(AuthRippleController$keyguardUpdateMonitorCallback$1.class,
                "onBiometricAuthFailed", this, () -> {
                    if (source == BiometricSourceType.FINGERPRINT) retracted++;
                    return null;
                }, source);
    }
}
