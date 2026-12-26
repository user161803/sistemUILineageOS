package com.android.systemui.statusbar.chips.ui.model;

import java.util.List;

/** Imitación: solo lo que usa el módulo. */
public final class MultipleOngoingActivityChipsModel {
    public final List<Object> active;
    public final List<Object> overflow;
    public final List<Object> inactive;

    public MultipleOngoingActivityChipsModel() {
        this(List.of(), List.of(), List.of());
    }

    public MultipleOngoingActivityChipsModel(
            List<Object> active, List<Object> overflow, List<Object> inactive) {
        this.active = active;
        this.overflow = overflow;
        this.inactive = inactive;
    }

    /** Como OngoingActivityChipModel.Active. */
    public static final class Chip {
        final String key;
        final String notificationKey;

        public Chip(String key, String notificationKey) {
            this.key = key;
            this.notificationKey = notificationKey;
        }
    }
}
