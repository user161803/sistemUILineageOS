package com.android.systemui.statusbar.notification;

import java.util.HashMap;
import java.util.Map;

/** Imitación: solo lo que usa el módulo. */
public final class RoundableState {
    public final Map<Object, Float> topRoundnessMap = new HashMap<>();
    public final Map<Object, Float> bottomRoundnessMap = new HashMap<>();
    public float topRoundness;
    public float bottomRoundness;
    public float maxRadius;

    public RoundableState(float maxRadius) {
        this.maxRadius = maxRadius;
    }

    static float ask(Map<Object, Float> asked, Object source, float value) {
        if (value == 0f) asked.remove(source);
        else asked.put(source, value);
        return asked.values().stream().max(Float::compare).orElse(0f);
    }
}
