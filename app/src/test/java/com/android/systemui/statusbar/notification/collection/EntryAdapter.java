package com.android.systemui.statusbar.notification.collection;

import android.service.notification.NotificationListenerService.Ranking;
import android.service.notification.StatusBarNotification;

/** Imitación: solo lo que usa el módulo. */
public class EntryAdapter {
    private final StatusBarNotification sbn;
    private final Ranking ranking;

    public EntryAdapter(StatusBarNotification sbn, Ranking ranking) {
        this.sbn = sbn;
        this.ranking = ranking;
    }

    public StatusBarNotification getSbn() {
        return sbn;
    }

    public Ranking getRanking() {
        return ranking;
    }
}
