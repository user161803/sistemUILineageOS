package dev.sysuitweaks.hook;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.view.View;

import java.lang.ref.WeakReference;
import java.lang.reflect.Method;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import dev.sysuitweaks.Prefs;
import dev.sysuitweaks.anim.ExitEffect;

/**
 * Anima la salida de la pantalla de bloqueo.
 *
 * KeyguardUnlockAnimationController ya tiene un animador ("surfaceBehindEntryAnimator") que hace
 * aparecer lo que hay detrás y, al terminar, retira el bloqueo. Se reutiliza: se le cambia la
 * duración y {@link ExitSession} mueve el bloqueo a su ritmo. Así SystemUI mantiene el control
 * del desbloqueo y un fallo aquí no puede dejar el móvil bloqueado.
 */
final class ExitHook {
    private static final String CONTROLLER =
            "com.android.systemui.keyguard.KeyguardUnlockAnimationController";
    private static final String WINDOW = "com.android.systemui.shade.NotificationShadeWindowView";
    private static final String PANEL =
            "com.android.systemui.shade.NotificationPanelViewController";
    /** StatusBarState.KEYGUARD. */
    private static final int STATE_KEYGUARD = 1;

    private WeakReference<View> window = new WeakReference<>(null);
    private ValueAnimator animator;
    private long stockDuration;
    private long stockDelay;
    private ExitSession session;
    /** Recogida del panel aplazada mientras las notificaciones aún se ven. */
    private Runnable pendingCollapse;

    void install(ClassLoader loader) {
        Class<?> controller = XposedHelpers.findClass(CONTROLLER, loader);
        XposedHelpers.findField(controller, "surfaceBehindEntryAnimator");
        XposedHelpers.findField(controller, "launcherUnlockController");

        installCollapse(loader);
        XposedHelpers.findAndHookMethod(WINDOW, loader, "onAttachedToWindow", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                window = new WeakReference<>((View) param.thisObject);
            }
        });

        XposedHelpers.findAndHookMethod(controller, "onKeyguardGoingAwayChanged",
                new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                try {
                    if (!prepare(param.thisObject)) return;
                    // Sin este controlador, SystemUI trata al launcher como a cualquier app y usa
                    // siempre surfaceBehindEntryAnimator. Se restaura justo después.
                    Object launcher = XposedHelpers.getObjectField(
                            param.thisObject, "launcherUnlockController");
                    param.setObjectExtra("launcher", launcher);
                    XposedHelpers.setObjectField(
                            param.thisObject, "launcherUnlockController", null);
                } catch (Throwable t) {
                    abort();
                    Main.log("fallo al preparar la salida, se usa la original", t);
                }
            }

            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                Object launcher = param.getObjectExtra("launcher");
                if (launcher != null) {
                    XposedHelpers.setObjectField(
                            param.thisObject, "launcherUnlockController", launcher);
                }
            }
        });
    }

    private void installCollapse(ClassLoader loader) {
        try {
            hookShadeCollapse(loader);
        } catch (Throwable t) {
            Main.log("las notificaciones desaparecerán antes que el reloj", t);
        }
    }

    /** @return true si este desbloqueo lo animamos nosotros */
    private boolean prepare(Object controller) {
        abort();
        Object keyguard = Main.fieldOrNull(controller, "keyguardStateController");
        if (!Main.flag(keyguard, "isKeyguardGoingAway", "mKeyguardGoingAway")) return false;

        var prefs = Main.prefs();
        ExitEffect style = Prefs.exitStyle(prefs);
        if (style == ExitEffect.STOCK || !isPlainUnlock(controller, keyguard)) return false;
        View root = window.get();
        if (root == null) return false;
        ExitSession next = ExitSession.create(
                root, style, Prefs.intensity(prefs, Prefs.EXIT_INTENSITY));
        if (next == null) return false;

        attachAnimator(controller);
        long duration = style == ExitEffect.INSTANT ? 1 : Prefs.exitDuration(prefs);
        animator.setDuration(duration);
        animator.setStartDelay(0);
        session = next;
        session.hold(duration, this::abort);
        return true;
    }

    /**
     * Solo el desbloqueo directo desde la pantalla de bloqueo encendida. Al deslizar manda el
     * dedo; con la pantalla apagada el sistema retira el bloqueo en el acto; y con el panel
     * abierto o al tocar una notificación hay otra animación en marcha.
     */
    private static boolean isPlainUnlock(Object controller, Object keyguard) {
        Object statusBar = XposedHelpers.getObjectField(controller, "statusBarStateController");
        Object shadeState = XposedHelpers.getObjectField(XposedHelpers.getObjectField(
                controller, "notificationShadeWindowController"), "mCurrentState");
        Object biometric = XposedHelpers.callMethod(XposedHelpers.getObjectField(
                controller, "biometricUnlockControllerLazy"), "get");
        return (int) XposedHelpers.callMethod(statusBar, "getState") == STATE_KEYGUARD
                && !Main.flag(statusBar, "isDozing", "mIsDozing")
                && !Main.flag(statusBar, "leaveOpenOnKeyguardHide", "mLeaveOpenOnKeyguardHide")
                && !Main.flag(biometric, "isWakeAndUnlock", null)
                && !Main.flag(keyguard, "isDismissingFromSwipe", "mDismissingFromTouch")
                && !Main.flag(keyguard, "isFlingingToDismissKeyguard",
                        "mFlingingToDismissKeyguard")
                && !XposedHelpers.getBooleanField(
                        shadeState, "launchingActivityFromNotification");
    }

    private void attachAnimator(Object controller) {
        ValueAnimator current = (ValueAnimator) XposedHelpers.getObjectField(
                controller, "surfaceBehindEntryAnimator");
        if (current == animator) return;
        animator = current;
        stockDuration = current.getDuration();
        stockDelay = current.getStartDelay();
        current.addUpdateListener(a -> {
            if (a.getDuration() > 0) {
                setProgress(a.getCurrentPlayTime() / (float) a.getDuration());
            }
        });
        current.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                setProgress(1f);
            }
        });
    }

    /**
     * SystemUI recoge el panel de notificaciones a los 25 ms de empezar, y desaparecerían a mitad
     * de la animación. Se aplaza hasta que ya no se ven.
     */
    private void hookShadeCollapse(ClassLoader loader) {
        Method collapse = XposedHelpers.findMethodExact(PANEL, loader, "instantCollapse");
        XposedBridge.hookMethod(collapse, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                if (session == null || !session.isVisible()) return;
                Object panel = param.thisObject;
                pendingCollapse = () -> XposedHelpers.callMethod(panel, "instantCollapse");
                param.setResult(null);
            }
        });
    }

    private void setProgress(float progress) {
        if (session == null) return;
        session.setProgress(progress);
        if (!session.isVisible()) collapseNow();
    }

    private void collapseNow() {
        Runnable collapse = pendingCollapse;
        pendingCollapse = null;
        if (collapse != null) collapse.run();
    }

    /** Suelta la sesión anterior y devuelve al animador sus valores originales. */
    private void abort() {
        if (session != null) {
            session.release();
            session = null;
        }
        collapseNow();
        if (animator != null && !animator.isStarted()) {
            animator.setDuration(stockDuration);
            animator.setStartDelay(stockDelay);
        }
    }
}
