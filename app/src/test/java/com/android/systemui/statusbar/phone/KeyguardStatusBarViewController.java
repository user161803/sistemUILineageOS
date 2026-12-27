package com.android.systemui.statusbar.phone;

import android.view.ViewGroup;

import com.android.systemui.statusbar.phone.ui.TintedIconManager;

import de.robv.android.xposed.XposedBridge;

/** Imitación. */
public class KeyguardStatusBarViewController {
    public final KeyguardStatusBarView mView;
    public final TintedIconManager icons = new TintedIconManager();
    public ViewGroup mBatteryComposeView;

    public KeyguardStatusBarViewController(KeyguardStatusBarView view, ViewGroup battery) {
        mView = view;
        mBatteryComposeView = battery;
    }

    public void onViewAttached() {
        XposedBridge.call(KeyguardStatusBarViewController.class, "onViewAttached", this, () -> {
            mView.onThemeChanged(icons);
            if (mBatteryComposeView != null) mView.addView(mBatteryComposeView);
            return null;
        });
    }
}
