package com.android.systemui.qs.panels.ui.compose.infinitegrid;

import androidx.compose.runtime.Composer;

import com.android.systemui.qs.panels.ui.viewmodel.TileUiState;

import de.robv.android.xposed.XposedBridge;

/** Imitación: los colores y las esquinas de Android. */
public final class TileDefaults {
    public static TileColors getColorForState(
            TileUiState tile, boolean iconOnly, Composer composer, int changed) {
        return (TileColors) XposedBridge.call(TileDefaults.class, "getColorForState", null,
                () -> new TileColors(1L, 2L, 3L, 4L, 5L), tile, iconOnly, composer, changed);
    }

    /** @return el radio al que va; el de verdad, una forma que lo sigue */
    public static float animateShapeAsState(
            float radius, String label, Composer composer, int changed) {
        Object[] args = {radius, label, composer, changed};
        return (float) XposedBridge.call(TileDefaults.class, "animateShapeAsState", null,
                () -> args[0], args);
    }
}
