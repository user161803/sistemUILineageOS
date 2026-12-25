package com.android.systemui.shade;

import android.content.Context;
import android.view.MotionEvent;
import android.widget.FrameLayout;

import de.robv.android.xposed.XposedBridge;

public class NotificationShadeWindowView extends FrameLayout {
    public NotificationShadeWindowView(Context context) {
        super(context);
    }

    @Override
    protected void onAttachedToWindow() {
        XposedBridge.call(NotificationShadeWindowView.class, "onAttachedToWindow", this, () -> {
            super.onAttachedToWindow();
            return null;
        });
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        return (boolean) XposedBridge.call(NotificationShadeWindowView.class, "dispatchTouchEvent",
                this, () -> super.dispatchTouchEvent(event), event);
    }
}
