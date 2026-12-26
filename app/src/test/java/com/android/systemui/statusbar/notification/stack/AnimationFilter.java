package com.android.systemui.statusbar.notification.stack;

import de.robv.android.xposed.XposedBridge;

/** Imitación: solo lo que usa el módulo. */
public final class AnimationFilter {
    public boolean hasDelays;

    public void combineFilter(AnimationFilter other) {
        XposedBridge.call(AnimationFilter.class, "combineFilter", this, () -> {
            hasDelays |= other.hasDelays;
            return null;
        }, other);
    }
}
