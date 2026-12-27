package dev.sysuitweaks.hook;

import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.view.View;
import android.view.WindowManager;

import java.util.ArrayList;
import java.util.List;

import de.robv.android.xposed.XposedHelpers;

/**
 * Desenfoca el escritorio detrás de algo abierto, como hace el propio launcher detrás del cajón de apps: el
 * fondo de pantalla se lo pide a él, y a los iconos les pone el mismo efecto.
 */
final class HomeBlur {
    private static final int RADIUS_DP = 14;
    /** Con cuánta profundidad llega el launcher a su máximo, y cuál es. */
    private static final float DEPTH_AT_MOST = 0.3f;
    private static final float MOST_DP = 30f;
    /** Cada cambio es una vuelta por el gestor de ventanas: solo los que se notan. */
    private static final int STEPS = 14;

    private final List<View> targets = new ArrayList<>();
    private Object depth;
    private float radius;
    private int shown;
    private RenderEffect effect;

    /** @param launcher el de esa pantalla de inicio, o null si no es una de verdad */
    void start(Object launcher) {
        stop();
        if (!(launcher instanceof android.app.Activity screen)
                || !screen.getSystemService(WindowManager.class).isCrossWindowBlurEnabled()) return;
        depth = XposedHelpers.getObjectField(
                XposedHelpers.callMethod(launcher, "getDepthController"), "widgetDepth");
        for (Object target : (List<?>) XposedHelpers.callMethod(launcher, "getDepthBlurTargets")) {
            targets.add((View) target);
        }
        // Los puntos de página van aparte.
        if (Main.fieldOrNull(XposedHelpers.callMethod(launcher, "getWorkspace"), "mPageIndicator")
                instanceof View dots) targets.add(dots);
        radius = RADIUS_DP * screen.getResources().getDisplayMetrics().density;
    }

    /**
     * Se repite en cada fotograma: el launcher quita su efecto cada vez que recalcula el del fondo.
     *
     * @param amount 0 nada, 1 del todo
     */
    void set(float amount) {
        if (depth == null) return;
        int step = Math.round(STEPS * amount);
        if (step != shown) {
            shown = step;
            float part = (float) step / STEPS;
            XposedHelpers.callMethod(
                    depth, "setValue", part * DEPTH_AT_MOST * RADIUS_DP / MOST_DP);
            effect = step == 0 ? null : RenderEffect.createBlurEffect(
                    part * radius, part * radius, Shader.TileMode.DECAL);
        } else if (step == 0) {
            return;
        }
        for (View target : targets) target.setRenderEffect(effect);
    }

    void stop() {
        set(0f);
        targets.clear();
        depth = null;
    }
}
