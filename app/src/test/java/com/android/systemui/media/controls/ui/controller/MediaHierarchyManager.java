package com.android.systemui.media.controls.ui.controller;

import de.robv.android.xposed.XposedBridge;

/** Imitación: solo lo que usa el módulo. */
public final class MediaHierarchyManager {
    public boolean allowMediaPlayerOnLockScreen = true;

    public int calculateLocation() {
        return (int) XposedBridge.call(MediaHierarchyManager.class, "calculateLocation", this,
                () -> allowMediaPlayerOnLockScreen ? 2 : 1);
    }
}
