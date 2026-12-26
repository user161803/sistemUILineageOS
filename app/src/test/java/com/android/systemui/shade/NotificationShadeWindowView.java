package com.android.systemui.shade;

import android.content.Context;
import android.graphics.Rect;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewParent;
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

    /** Cuántas veces ha pedido algo volver a dibujarse. */
    public int invalidations;

    @Override
    public void onDescendantInvalidated(View child, View target) {
        invalidations++;
        super.onDescendantInvalidated(child, target);
    }

    @Override
    @SuppressWarnings("deprecation")
    public ViewParent invalidateChildInParent(int[] location, Rect dirty) {
        invalidations++;
        return super.invalidateChildInParent(location, dirty);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        return (boolean) XposedBridge.call(NotificationShadeWindowView.class, "dispatchTouchEvent",
                this, () -> super.dispatchTouchEvent(event), event);
    }
}
