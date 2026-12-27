package com.android.systemui.statusbar.phone;

import android.content.Context;
import android.widget.FrameLayout;

import de.robv.android.xposed.XposedBridge;

/** Imitación. */
public class PhoneStatusBarView extends FrameLayout {
    public PhoneStatusBarView(Context context) {
        super(context);
    }

    @Override
    protected void onAttachedToWindow() {
        XposedBridge.call(PhoneStatusBarView.class, "onAttachedToWindow", this, () -> {
            super.onAttachedToWindow();
            return null;
        });
    }
}
