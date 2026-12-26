package com.android.systemui.statusbar.notification.collection;

import android.service.notification.StatusBarNotification;

/** Imitación: solo lo que usa el módulo. */
public final class NotificationEntry {
    final StatusBarNotification mSbn;

    public NotificationEntry(StatusBarNotification sbn) {
        mSbn = sbn;
    }
}
