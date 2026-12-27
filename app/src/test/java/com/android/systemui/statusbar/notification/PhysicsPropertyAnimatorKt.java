package com.android.systemui.statusbar.notification;

import android.view.View;

import java.util.Map;
import java.util.WeakHashMap;

/** Imitación: solo lo que usa el módulo. */
public final class PhysicsPropertyAnimatorKt {
    public static final class PropertyData {
        public PhysicsPropertyAnimator.SpringAnimation animator;
    }

    private static final Map<View, PropertyData> DATA = new WeakHashMap<>();

    public static PropertyData obtainPropertyData(View view, Object property) {
        return DATA.computeIfAbsent(view, v -> new PropertyData());
    }
}
