package com.android.systemui.deviceentry.data.repository;

import de.robv.android.xposed.XposedBridge;

/** Imitación; se llama como la que genera Kotlin. */
public final class DeviceEntryFaceAuthRepositoryImpl$faceAuthCallback$1 {
    private void call(String method, Object... args) {
        XposedBridge.call(getClass(), method, this, () -> null, args);
    }

    public void onAuthenticationSucceeded(Object result) {
        call("onAuthenticationSucceeded", result);
    }

    public void onAuthenticationFailed() {
        call("onAuthenticationFailed");
    }

    public void onAuthenticationError(int code, CharSequence text) {
        call("onAuthenticationError", code, text);
    }
}
