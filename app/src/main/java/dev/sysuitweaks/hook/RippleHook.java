package dev.sysuitweaks.hook;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Point;
import android.view.View;
import android.view.animation.AnimationUtils;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import dev.sysuitweaks.Prefs;
import dev.sysuitweaks.anim.RippleEffect;

/**
 * Sustituye la onda de AuthRippleView. Se engancha a onDraw porque startUnlockedRipple tiene un
 * único llamador y R8 puede haberlo integrado en él. El ciclo de vida sigue siendo el original.
 */
final class RippleHook {
    private static final String VIEW = "com.android.systemui.biometrics.AuthRippleView";

    private final Paint paint = new Paint();
    private Object currentRipple;
    private long startTime;
    private RippleEffect style = RippleEffect.STOCK;
    private float duration;
    private float intensity;
    private boolean broken;

    void install(ClassLoader loader) {
        Class<?> view = XposedHelpers.findClass(VIEW, loader);
        // Comprobar ya los campos: si faltan, falla aquí y queda la onda original.
        for (String field : new String[] {
                "drawRipple", "origin", "unlockedRippleAnimator", "lockScreenColorVal"}) {
            XposedHelpers.findField(view, field);
        }
        XposedBridge.hookMethod(XposedHelpers.findMethodExact(view, "onDraw", Canvas.class),
                new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                if (broken) return;
                try {
                    before(param);
                } catch (Throwable t) {
                    broken = true;
                    Main.log("fallo en la onda, se usa la original", t);
                }
            }

            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                if (param.getObjectExtra("custom") == null) return;
                XposedHelpers.setBooleanField(param.thisObject, "drawRipple", true);
                try {
                    drawCustom((View) param.thisObject, (Canvas) param.args[0]);
                } catch (Throwable t) {
                    broken = true;
                    Main.log("fallo en la onda, se usa la original", t);
                }
            }
        });
    }

    private void before(XC_MethodHook.MethodHookParam param) {
        if (!XposedHelpers.getBooleanField(param.thisObject, "drawRipple")) return;
        Object ripple = XposedHelpers.getObjectField(param.thisObject, "unlockedRippleAnimator");
        if (ripple == null) return;
        if (ripple != currentRipple) {
            currentRipple = ripple;
            startTime = AnimationUtils.currentAnimationTimeMillis();
            var prefs = Main.prefs();
            style = Prefs.rippleStyle(prefs);
            duration = Prefs.rippleDuration(prefs);
            intensity = Prefs.intensity(prefs, Prefs.RIPPLE_INTENSITY);
        }
        if (style == RippleEffect.STOCK) return;
        // El original aún dibuja el efecto de mantener el dedo, pero no su onda.
        XposedHelpers.setBooleanField(param.thisObject, "drawRipple", false);
        param.setObjectExtra("custom", true);
    }

    private void drawCustom(View view, Canvas canvas) {
        Point origin = (Point) XposedHelpers.getObjectField(view, "origin");
        int color = XposedHelpers.getIntField(view, "lockScreenColorVal");
        float p = (AnimationUtils.currentAnimationTimeMillis() - startTime) / duration;
        style.draw(canvas, paint, p, intensity, origin.x, origin.y,
                view.getWidth(), view.getHeight(), color);
    }
}
