package dev.sysuitweaks.hook;

import android.graphics.Canvas;
import android.os.Bundle;
import android.view.View;

import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.Map;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedHelpers;
import dev.sysuitweaks.Prefs;
import dev.sysuitweaks.pill.BackDrop;

/**
 * El gesto de volver, en plasma. Android dibuja su flecha en un solo sitio, con unos valores que mueve él
 * con sus muelles: se leen esos valores y se pinta la gota en su lugar.
 */
final class BackHook {
    private static final String PANEL = "com.android.systemui.navigationbar.gestural.BackPanel";
    /** Las esquinas que busca la de Android: hasta 16 dp mientras se tira, 24 cuando ya se vuelve. */
    private static final float READY_CORNER_DP = 20f;

    private final Map<View, BackDrop> drops = new HashMap<>();
    private final BackDrop.Pull pull = new BackDrop.Pull();
    /** Donde dibuja la suya Android, que además apunta cuánto ha tardado: no se ve en ninguna parte. */
    private final Canvas nowhere = new Canvas();
    private Bundle settings = Bundle.EMPTY;
    private boolean broken;

    private Field isLeft;
    private Field pointsLeft;
    private Field twice;
    private Field across;
    private Field down;
    private Field width;
    private Field scale;
    private Field pivot;
    private Field alpha;
    private Field corner;
    private Field arrowLong;
    private Field arrowHalf;
    private Field arrowAlpha;
    private Field now;
    private Field resting;

    void install(ClassLoader loader) {
        Class<?> panel = XposedHelpers.findClass(PANEL, loader);
        isLeft = XposedHelpers.findField(panel, "isLeftPanel");
        pointsLeft = XposedHelpers.findField(panel, "arrowsPointLeft");
        twice = XposedHelpers.findField(panel, "triggerLongSwipe");
        across = XposedHelpers.findField(panel, "horizontalTranslation");
        down = XposedHelpers.findField(panel, "verticalTranslation");
        width = XposedHelpers.findField(panel, "backgroundWidth");
        scale = XposedHelpers.findField(panel, "scale");
        pivot = XposedHelpers.findField(panel, "scalePivotX");
        alpha = XposedHelpers.findField(panel, "backgroundAlpha");
        corner = XposedHelpers.findField(panel, "backgroundEdgeCornerRadius");
        arrowLong = XposedHelpers.findField(panel, "arrowLength");
        arrowHalf = XposedHelpers.findField(panel, "arrowHeight");
        arrowAlpha = XposedHelpers.findField(panel, "arrowAlpha");
        now = XposedHelpers.findField(across.getType(), "pos");
        resting = XposedHelpers.findField(across.getType(), "restingPosition");
        XposedHelpers.findAndHookMethod(panel, "onDraw", Canvas.class, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                if (broken || !Prefs.BACK_ENABLED.get(settings)) return;
                try {
                    draw((View) param.thisObject, (Canvas) param.args[0]);
                    param.args[0] = nowhere;
                } catch (Throwable t) {
                    broken = true;
                    Main.log("the back gesture has failed and is Android's again", t);
                }
            }
        });
        Main.onSettingsChanged(() -> {
            settings = Main.prefs();
            for (BackDrop drop : drops.values()) drop.setSettings(settings);
        });
        Main.onCoverChanged(() -> {
            for (BackDrop drop : drops.values()) drop.recolor();
        });
    }

    private void draw(View panel, Canvas canvas) throws IllegalAccessException {
        BackDrop drop = drops.get(panel);
        if (drop == null) {
            drop = new BackDrop(panel);
            drop.setSettings(settings);
            drops.put(panel, drop);
            panel.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                @Override
                public void onViewAttachedToWindow(View view) {}

                @Override
                public void onViewDetachedFromWindow(View view) {
                    view.removeOnAttachStateChangeListener(this);
                    drops.remove(view);
                }
            });
        }
        boolean left = isLeft.getBoolean(panel);
        float middle = now(pivot, panel);
        pull.reach = now(across, panel) + middle + (now(width, panel) - middle) * now(scale, panel);
        pull.shown = now(alpha, panel);
        pull.ready = resting.getFloat(corner.get(panel))
                > READY_CORNER_DP * panel.getResources().getDisplayMetrics().density;
        pull.arrowLong = now(arrowLong, panel);
        pull.arrowHalf = now(arrowHalf, panel);
        pull.arrowShown = now(arrowAlpha, panel);
        pull.inwards = !pointsLeft.getBoolean(panel);
        pull.twice = twice.getBoolean(panel);
        drop.draw(canvas, left, left ? 0f : panel.getWidth(),
                panel.getHeight() / 2f + now(down, panel), pull);
    }

    private float now(Field value, View panel) throws IllegalAccessException {
        return now.getFloat(value.get(panel));
    }
}
