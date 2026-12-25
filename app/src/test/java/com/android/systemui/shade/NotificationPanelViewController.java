package com.android.systemui.shade;

import com.android.systemui.media.controls.domain.pipeline.MediaDataManager;

import de.robv.android.xposed.XposedBridge;

public class NotificationPanelViewController {
    private final MediaDataManager mMediaDataManager;
    public int collapses;
    public boolean hasNotifications;

    public NotificationPanelViewController() {
        this(null);
    }

    public NotificationPanelViewController(MediaDataManager media) {
        mMediaDataManager = media;
        XposedBridge.call(NotificationPanelViewController.class, "<init>", this, () -> null);
    }

    /** Como computeDesiredClockSizeForSingleShade(), que en la build real está integrado. */
    public boolean usesSmallClock() {
        return hasNotifications || mMediaDataManager.hasActiveMedia();
    }

    public boolean hasAnyMedia() {
        return mMediaDataManager.hasAnyMedia();
    }

    public void instantCollapse() {
        XposedBridge.call(NotificationPanelViewController.class, "instantCollapse", this,
                () -> collapses++);
    }
}
