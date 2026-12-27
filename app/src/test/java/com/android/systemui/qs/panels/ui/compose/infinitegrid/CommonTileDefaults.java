package com.android.systemui.qs.panels.ui.compose.infinitegrid;

import androidx.compose.runtime.Composer;

import de.robv.android.xposed.XposedBridge;

/** Imitación. */
public final class CommonTileDefaults {
    public static float getInactiveIconCornerRadius(Composer composer) {
        return (float) XposedBridge.call(CommonTileDefaults.class, "getInactiveIconCornerRadius", null,
                () -> 50f, composer);
    }
}
