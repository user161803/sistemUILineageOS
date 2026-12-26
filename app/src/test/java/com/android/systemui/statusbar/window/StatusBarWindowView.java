package com.android.systemui.statusbar.window;

import android.content.Context;
import android.widget.FrameLayout;

import de.robv.android.xposed.XposedBridge;

public class StatusBarWindowView extends FrameLayout {
    public StatusBarWindowView(Context context) {
        super(context);
    }

    @Override
    protected void onAttachedToWindow() {
        XposedBridge.call(StatusBarWindowView.class, "onAttachedToWindow", this, () -> {
            super.onAttachedToWindow();
            return null;
        });
    }
}
