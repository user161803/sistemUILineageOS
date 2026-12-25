package com.android.systemui.media.controls.ui.controller;

import com.android.systemui.statusbar.StatusBarStateControllerImpl;

import de.robv.android.xposed.XposedBridge;

/** Imitación: solo lo que usa el módulo. */
public final class KeyguardMediaController {
    public boolean allowMediaPlayerOnLockScreen = true;
    public final StatusBarStateControllerImpl statusBarStateController =
            new StatusBarStateControllerImpl();
    public boolean visible;

    public void refreshMediaPosition(String reason) {
        XposedBridge.call(KeyguardMediaController.class, "refreshMediaPosition", this,
                () -> visible = allowMediaPlayerOnLockScreen);
    }
}
