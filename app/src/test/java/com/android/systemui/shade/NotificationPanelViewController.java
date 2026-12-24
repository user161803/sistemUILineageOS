package com.android.systemui.shade;

import de.robv.android.xposed.XposedBridge;

public class NotificationPanelViewController {
    public int collapses;

    public void instantCollapse() {
        XposedBridge.call(NotificationPanelViewController.class, "instantCollapse", this,
                () -> collapses++);
    }
}
