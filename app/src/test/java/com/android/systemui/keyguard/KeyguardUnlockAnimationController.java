package com.android.systemui.keyguard;

import android.animation.ValueAnimator;

import de.robv.android.xposed.XposedBridge;

/**
 * Doble con los mismos miembros que deja R8 en lineage-24.0-20261223-nightly-akita: los getters
 * triviales de los objetos de estado no existen, solo sus campos.
 */
public class KeyguardUnlockAnimationController {
    public static class KeyguardState {
        public boolean mKeyguardGoingAway;
        public boolean mDismissingFromTouch;
        public boolean mFlingingToDismissKeyguard;
    }

    public static class StatusBarState {
        public int state = 1;
        public boolean dozing;
        public boolean mLeaveOpenOnKeyguardHide;

        public int getState() {
            return state;
        }

        public boolean isDozing() {
            return dozing;
        }
    }

    public static class Biometric {
        public boolean isWakeAndUnlock() {
            return false;
        }
    }

    public static class Lazy {
        public Object get() {
            return new Biometric();
        }
    }

    public static class ShadeWindow {
        public ShadeState mCurrentState = new ShadeState();
    }

    public static class ShadeState {
        public boolean launchingActivityFromNotification;
    }

    public final KeyguardState keyguardStateController = new KeyguardState();
    public final StatusBarState statusBarStateController = new StatusBarState();
    public final Lazy biometricUnlockControllerLazy = new Lazy();
    public final ShadeWindow notificationShadeWindowController = new ShadeWindow();
    public final ValueAnimator surfaceBehindEntryAnimator = ValueAnimator.ofFloat(0f, 1f);
    public Object launcherUnlockController = "launcher";
    public boolean willUnlockWithInWindowLauncherAnimations;

    public KeyguardUnlockAnimationController() {
        surfaceBehindEntryAnimator.setDuration(300);
        surfaceBehindEntryAnimator.setStartDelay(67);
    }

    public void setGoingAway(boolean goingAway) {
        keyguardStateController.mKeyguardGoingAway = goingAway;
        onKeyguardGoingAwayChanged();
    }

    public void onKeyguardGoingAwayChanged() {
        XposedBridge.call(KeyguardUnlockAnimationController.class, "onKeyguardGoingAwayChanged",
                this, () -> willUnlockWithInWindowLauncherAnimations =
                        keyguardStateController.mKeyguardGoingAway
                                && launcherUnlockController != null);
    }
}
