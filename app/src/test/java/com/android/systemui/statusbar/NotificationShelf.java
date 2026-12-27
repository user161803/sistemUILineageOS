package com.android.systemui.statusbar;

import android.content.Context;

import com.android.systemui.statusbar.notification.row.ActivatableNotificationView;

/** Imitación: donde se recogen las que no caben. */
public class NotificationShelf extends ActivatableNotificationView {
    public int mPaddingBetweenElements;

    public NotificationShelf(Context context) {
        super(context);
        onFinishInflate();
    }
}
