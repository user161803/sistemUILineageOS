package com.android.systemui.deviceentry.data.repository;

import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

/** Imitación: solo lo que usa el módulo. */
public final class DeviceEntryFaceAuthRepositoryImpl {
    public enum Event {
        FACE_AUTH_UPDATED_KEYGUARD_VISIBILITY_CHANGED, FACE_AUTH_TRIGGERED_UDFPS_POINTER_DOWN
    }

    public final DeviceEntryFaceAuthRepositoryImpl$faceAuthCallback$1 callback =
            new DeviceEntryFaceAuthRepositoryImpl$faceAuthCallback$1();

    public void requestAuthenticate(Event event, boolean fallbackToDetection) {
        XposedBridge.call(DeviceEntryFaceAuthRepositoryImpl.class, "requestAuthenticate", this, () -> {
            Class<?> faces = XposedHelpers.findClass(
                    "android.hardware.face.FaceManager", getClass().getClassLoader());
            return XposedBridge.call(faces, "authenticate", null, () -> null,
                    null, null, callback, null, null);
        }, event, fallbackToDetection);
    }
}
