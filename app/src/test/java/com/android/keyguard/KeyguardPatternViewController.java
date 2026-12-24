package com.android.keyguard;

import android.view.View;

import de.robv.android.xposed.XposedBridge;

public class KeyguardPatternViewController {
    public final View mView;
    public int stockAnimations;

    public KeyguardPatternViewController(View view) {
        mView = view;
    }

    public boolean startDisappearAnimation(Runnable finishRunnable) {
        return (boolean) XposedBridge.call(KeyguardPatternViewController.class,
                "startDisappearAnimation", this, () -> {
                    stockAnimations++;
                    return true;
                }, finishRunnable);
    }
}
