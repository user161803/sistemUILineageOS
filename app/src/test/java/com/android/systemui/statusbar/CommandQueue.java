package com.android.systemui.statusbar;

import de.robv.android.xposed.XposedBridge;

/** Imitación: solo lo que usa el módulo. */
public final class CommandQueue {
    public void onSystemBarAttributesChanged(int display, int appearance, Object[] regions,
            boolean navigation, int behavior, int requestedVisible, String app, Object[] boxes) {
        XposedBridge.call(CommandQueue.class, "onSystemBarAttributesChanged", this, () -> null,
                display, appearance, regions, navigation, behavior, requestedVisible, app, boxes);
    }
}
