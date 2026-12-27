package com.android.systemui.biometrics;

import android.view.View;

import de.robv.android.xposed.XposedBridge;

/** Imitación: solo lo que usa el módulo. */
public class UdfpsController {
    public boolean mOnFingerDown;

    public void onFingerDown(long requestId, int pointerId, float x, float y, float minor, float major,
            float orientation, long time, long gestureStart, boolean isAod) {
        XposedBridge.call(UdfpsController.class, "onFingerDown", this, () -> {
            mOnFingerDown = true;
            return null;
        }, requestId, pointerId, x, y, minor, major, orientation, time, gestureStart, isAod);
    }

    public void onFingerUp(long requestId, View view, int pointerId, float x, float y, float minor,
            float major, float orientation, long time, long gestureStart, boolean isAod) {
        XposedBridge.call(UdfpsController.class, "onFingerUp", this, () -> {
            mOnFingerDown = false;
            return null;
        }, requestId, view, pointerId, x, y, minor, major, orientation, time, gestureStart, isAod);
    }
}
