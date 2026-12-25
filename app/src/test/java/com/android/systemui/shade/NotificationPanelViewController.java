package com.android.systemui.shade;

import com.android.systemui.media.controls.domain.pipeline.MediaDataManager;
import com.android.systemui.statusbar.notification.domain.interactor.ActiveNotificationsInteractor;

import de.robv.android.xposed.XposedBridge;

public class NotificationPanelViewController {
    private final MediaDataManager mMediaDataManager;
    private final ActiveNotificationsInteractor mActiveNotificationsInteractor =
            new ActiveNotificationsInteractor();
    public int collapses;
    public boolean smallClock = true;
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

    public void positionClockAndNotifications(boolean force) {
        smallClock = mActiveNotificationsInteractor.getAreAnyNotificationsPresentValue();
    }

    public boolean hasAnyMedia() {
        return mMediaDataManager.hasAnyMedia();
    }

    public void instantCollapse() {
        XposedBridge.call(NotificationPanelViewController.class, "instantCollapse", this,
                () -> collapses++);
    }
}
