package dev.sysuitweaks.hook;

import android.animation.Animator;
import android.view.View;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.WeakHashMap;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import dev.sysuitweaks.Prefs;
import dev.sysuitweaks.anim.BouncerEffect;

/**
 * Sustituye la salida del PIN y del patrón. SystemUI no desbloquea hasta que se ejecuta el
 * Runnable, así que hay que llamarlo siempre. La contraseña conserva la animación original, que
 * va sincronizada con el cierre del teclado.
 */
final class BouncerHook {
    /** Para entonces el bouncer ya no se ve. */
    private static final long RESTORE_DELAY_MS = 600;

    private final Map<View, Animator> running = new WeakHashMap<>();

    void install(ClassLoader loader) {
        hook(loader, "com.android.keyguard.KeyguardPinViewController");
        hook(loader, "com.android.keyguard.KeyguardPatternViewController");
    }

    private void hook(ClassLoader loader, String controller) {
        Method method = XposedHelpers.findMethodExact(
                controller, loader, "startDisappearAnimation", Runnable.class);
        XposedBridge.hookMethod(method, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                try {
                    if (animate(param.thisObject, (Runnable) param.args[0])) param.setResult(true);
                } catch (Throwable t) {
                    Main.log("fallo en PIN/patrón, se usa la animación original", t);
                }
            }
        });
    }

    private boolean animate(Object controller, Runnable onFinish) {
        var prefs = Main.prefs();
        BouncerEffect style = Prefs.bouncerStyle(prefs);
        if (style == BouncerEffect.STOCK) return false;
        View view = (View) XposedHelpers.getObjectField(controller, "mView");
        int duration = Prefs.bouncerDuration(prefs);
        float intensity = Prefs.intensity(prefs, Prefs.BOUNCER_INTENSITY);

        Animator previous = running.remove(view);
        if (previous != null) previous.end();
        if (Main.fieldOrNull(view, "mAppearAnimator") instanceof Animator appear) appear.cancel();
        view.animate().cancel();

        Object pattern = Main.fieldOrNull(controller, "mLockPatternView");
        // Animator.start() puede terminar en el acto; se anota después para no dejarlo colgado.
        Animator animator = style.play(view, duration, intensity, RESTORE_DELAY_MS, () -> {
            running.remove(view);
            if (pattern != null) {
                try {
                    XposedHelpers.callMethod(pattern, "clearPattern");
                } catch (Throwable t) {
                    Main.log("no se pudo borrar el patrón", t);
                }
            }
            if (onFinish != null) onFinish.run();
        });
        if (animator.isRunning()) running.put(view, animator);
        return true;
    }
}
