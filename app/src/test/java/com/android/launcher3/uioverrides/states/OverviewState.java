package com.android.launcher3.uioverrides.states;

import com.android.launcher3.views.ScrimColors;

import de.robv.android.xposed.XposedBridge;

/** Imitación. */
public class OverviewState {
    public static final int STOCK = 0xFF303436;

    public ScrimColors getWorkspaceScrimColor(Object launcher) {
        return (ScrimColors) XposedBridge.call(OverviewState.class, "getWorkspaceScrimColor", this,
                () -> new ScrimColors(STOCK, 0), launcher);
    }
}
