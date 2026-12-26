package com.android.systemui.statusbar.notification.interruption;

import com.android.systemui.statusbar.notification.collection.NotificationEntry;

import de.robv.android.xposed.XposedBridge;

/** Imitación: solo lo que usa el módulo. */
public final class KeyguardNotificationVisibilityProviderImpl {
    public boolean locked;
    /** Lo que ya escondería Android. */
    public boolean hides;

    public boolean isLockedOrLocking() {
        return locked;
    }

    public boolean shouldHideNotification(NotificationEntry entry) {
        return (boolean) XposedBridge.call(KeyguardNotificationVisibilityProviderImpl.class,
                "shouldHideNotification", this, () -> locked && hides, entry);
    }
}
