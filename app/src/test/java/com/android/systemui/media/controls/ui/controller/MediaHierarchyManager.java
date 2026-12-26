package com.android.systemui.media.controls.ui.controller;

import de.robv.android.xposed.XposedBridge;

/** Imitación: solo lo que usa el módulo. */
public final class MediaHierarchyManager {
    public float qsExpansion;
    public int statusbarState = 1;

    public int calculateLocation() {
        return (int) XposedBridge.call(MediaHierarchyManager.class, "calculateLocation", this,
                () -> qsExpansion > 0.4f ? 0 : 2);
    }

    public boolean shouldAnimateTransition(int to, int from) {
        return (boolean) XposedBridge.call(MediaHierarchyManager.class, "shouldAnimateTransition",
                this, () -> true, to, from);
    }
}
