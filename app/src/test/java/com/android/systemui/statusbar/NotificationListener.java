package com.android.systemui.statusbar;

import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import de.robv.android.xposed.XposedBridge;

/** Imitación: solo lo que usa el módulo. */
public final class NotificationListener extends NotificationListenerService {
    @Override
    public void onListenerConnected() {
        XposedBridge.call(NotificationListener.class, "onListenerConnected", this, () -> null);
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn, RankingMap ranks) {
        XposedBridge.call(NotificationListener.class, "onNotificationPosted", this, () -> null,
                sbn, ranks);
    }

    @Override
    public void onNotificationRemoved(StatusBarNotification sbn, RankingMap ranks, int reason) {
        XposedBridge.call(NotificationListener.class, "onNotificationRemoved", this, () -> null,
                sbn, ranks, reason);
    }
}
