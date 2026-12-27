package com.android.systemui.statusbar.notification.stack;

import com.android.systemui.statusbar.LockscreenShadeTransitionController;

import de.robv.android.xposed.XposedBridge;

/** Imitación: solo lo que usa el módulo. */
public final class NotificationStackSizeCalculator {
    public final LockscreenShadeTransitionController lockscreenShadeTransitionController =
            new LockscreenShadeTransitionController();
    /** Como kotlin.properties.NotNullVar. */
    public static final class NotNullVar {
        private Object value;
    }

    public final NotNullVar dividerHeight$delegate = new NotNullVar();

    public NotificationStackSizeCalculator() {
        updateResources();
    }

    public void updateResources() {
        XposedBridge.call(NotificationStackSizeCalculator.class, "updateResources", this, () -> {
            dividerHeight$delegate.value = 5f;
            return null;
        });
    }

    public float dividerHeight() {
        return (float) dividerHeight$delegate.value;
    }
}
