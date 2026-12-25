package com.android.systemui.statusbar.notification.domain.interactor;

import com.android.systemui.statusbar.notification.data.repository.ActiveNotificationListRepository;
import com.android.systemui.statusbar.notification.data.repository.ActiveNotificationsStore;

/** Imitación: solo lo que usa el módulo. */
public final class ActiveNotificationsInteractor {
    public final ActiveNotificationListRepository repository =
            new ActiveNotificationListRepository();

    public boolean getAreAnyNotificationsPresentValue() {
        return !((ActiveNotificationsStore) repository.activeNotifications.getValue())
                .renderList.isEmpty();
    }
}
