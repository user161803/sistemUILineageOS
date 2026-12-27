package dev.sysuitweaks.hook;

import android.graphics.Canvas;
import android.graphics.Point;
import android.view.View;
import android.view.animation.AnimationUtils;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import dev.sysuitweaks.Prefs;
import dev.sysuitweaks.anim.RippleEffect;
import dev.sysuitweaks.pill.MainColor;

/**
 * Sustituye la onda de AuthRippleView. Se engancha a onDraw porque startUnlockedRipple tiene un
 * único llamador y R8 puede haberlo integrado en él. El ciclo de vida sigue siendo el original.
 */
final class RippleHook {
    private static final String VIEW = "com.android.systemui.biometrics.AuthRippleView";

    private Object currentRipple;
    private long startTime;
    private RippleEffect.Params params;
    private boolean broken;

    void install(ClassLoader loader) {
        Class<?> view = XposedHelpers.findClass(VIEW, loader);
        // Comprobar ya los campos: si faltan, falla aquí y queda la onda original.
        for (String field : new String[] {
                "drawRipple", "drawDwell", "origin", 
                "unlockedRippleAnimator", "lockScreenColorVal"}) {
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
                    Main.log("ripple failed, using the original", t);
                }
            }

            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                if (param.getObjectExtra("dwell") != null) {
                    XposedHelpers.setBooleanField(param.thisObject, "drawDwell", true);
                }
                if (param.getObjectExtra("custom") == null) return;
                XposedHelpers.setBooleanField(param.thisObject, "drawRipple", true);
                try {
                    drawCustom((View) param.thisObject, (Canvas) param.args[0]);
                } catch (Throwable t) {
                    broken = true;
                    Main.log("ripple failed, using the original", t);
                }
            }
        });
    }

    private void before(XC_MethodHook.MethodHookParam param) {
        Object view = param.thisObject;
        if (XposedHelpers.getBooleanField(view, "drawDwell")
                && Prefs.RIPPLE_HIDE_DWELL.get(Main.prefs())) {
            XposedHelpers.setBooleanField(view, "drawDwell", false);
            param.setObjectExtra("dwell", true);
        }
        if (!XposedHelpers.getBooleanField(view, "drawRipple")) return;
        Object ripple = XposedHelpers.getObjectField(view, "unlockedRippleAnimator");
        if (ripple == null) return;
        if (ripple != currentRipple) {
            currentRipple = ripple;
            startTime = AnimationUtils.currentAnimationTimeMillis();
            params = new RippleEffect.Params(Main.prefs());
        }
        if (params.style == RippleEffect.STOCK) return;
        // El original aún dibuja el efecto de mantener el dedo, pero no su onda.
        XposedHelpers.setBooleanField(view, "drawRipple", false);
        param.setObjectExtra("custom", true);
    }

    private void drawCustom(View view, Canvas canvas) {
        Point origin = (Point) XposedHelpers.getObjectField(view, "origin");
        int accent = MainColor.light(
                Main.prefs(), XposedHelpers.getIntField(view, "lockScreenColorVal"));
        float p = (AnimationUtils.currentAnimationTimeMillis() - startTime)
                / (float) params.duration;
        params.draw(canvas, p, origin.x, origin.y, view.getWidth(), view.getHeight(), accent);
    }
}
