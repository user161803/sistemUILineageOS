package com.android.systemui.statusbar.notification.data.repository;

/** Imitación: solo lo que usa el módulo. */
public final class ActiveNotificationListRepository {
    /** Como StateFlowImpl y el AtomicRef que lleva dentro. */
    public static final class Flow {
        public final Ref _state = new Ref();

        public Object getValue() {
            return _state.value;
        }
    }

    public static final class Ref {
        public volatile Object value = new ActiveNotificationsStore();
    }

    public final Flow activeNotifications = new Flow();
}
