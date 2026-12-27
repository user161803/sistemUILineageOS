package com.android.systemui.keyguard.ui.binder;

import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewPropertyAnimator;

import de.robv.android.xposed.XposedBridge;

/** Imitación: mientras se mantiene pulsado, el acceso crece hasta la mitad más. */
public final class KeyguardQuickAffordanceOnTouchListener implements View.OnTouchListener {
    public View view;
    public ViewPropertyAnimator longPressAnimator;

    public void cancel() {
        if (longPressAnimator != null) longPressAnimator.cancel();
        longPressAnimator = null;
        view.animate().scaleX(1f).scaleY(1f);
    }

    @Override
    public boolean onTouch(View touched, MotionEvent event) {
        return (boolean) XposedBridge.call(KeyguardQuickAffordanceOnTouchListener.class, "onTouch", this, () -> {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN -> longPressAnimator = view.animate().scaleX(1.5f).scaleY(1.5f)
                        .setDuration(ViewConfiguration.getLongPressTimeout());
                case MotionEvent.ACTION_UP -> cancel();
                case MotionEvent.ACTION_CANCEL -> {
                    cancel();
                    return true;
                }
                default -> { }
            }
            return false;
        }, touched, event);
    }
}
