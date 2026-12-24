package com.android.keyguard;

import android.view.View;

import de.robv.android.xposed.XposedBridge;

public class KeyguardPinViewController {
    public final View mView;
    public int stockAnimations;

    public KeyguardPinViewController(View view) {
        mView = view;
    }

    public boolean startDisappearAnimation(Runnable finishRunnable) {
        return (boolean) XposedBridge.call(KeyguardPinViewController.class,
                "startDisappearAnimation", this, () -> {
                    stockAnimations++;
                    return true;
                }, finishRunnable);
    }
}
