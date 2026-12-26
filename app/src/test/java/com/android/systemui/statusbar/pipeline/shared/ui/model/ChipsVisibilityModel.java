package com.android.systemui.statusbar.pipeline.shared.ui.model;

import com.android.systemui.statusbar.chips.ui.model.MultipleOngoingActivityChipsModel;

import de.robv.android.xposed.XposedBridge;

/** Imitación: solo lo que usa el módulo. */
public final class ChipsVisibilityModel {
    public final MultipleOngoingActivityChipsModel chips;

    public ChipsVisibilityModel(MultipleOngoingActivityChipsModel original, boolean allowed) {
        Object[] args = {original, allowed};
        XposedBridge.call(ChipsVisibilityModel.class, "<init>", this, () -> null, args);
        chips = (MultipleOngoingActivityChipsModel) args[0];
    }
}
