package com.android.keyguard;

import android.view.View;

import de.robv.android.xposed.XposedBridge;

/** Imitación. */
public class KeyguardPinBasedInputViewController {
    public final View mView;

    public KeyguardPinBasedInputViewController(View view) {
        mView = view;
    }

    /** Lo que hace SystemUI cuando no era: lo vacía y lo cuenta. */
    public void wrong() {
        ((PinShapeNonHintingView) ((KeyguardPINView) mView).mPasswordEntry.mPinShapeInput).reset();
        startErrorAnimation();
    }

    public void startErrorAnimation() {
        XposedBridge.call(KeyguardPinBasedInputViewController.class, "startErrorAnimation", this, () -> null);
    }
}
