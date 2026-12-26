package dev.sysuitweaks.pill;

import android.os.Bundle;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction;
import android.widget.Button;
import android.widget.SeekBar;

/** Lo que necesita TalkBack para leer y manejar lo que dibujamos a mano. */
final class Spoken {
    /** Lo que avanza una barra de cada vez. */
    private static final float STEP = 0.05f;

    private Spoken() {}

    static void button(AccessibilityNodeInfo info) {
        info.setClassName(Button.class.getName());
    }

    /**
     * Dice qué pasa al hacer algo: «toca dos veces para…».
     *
     * @param action una de las de {@link AccessibilityNodeInfo}
     */
    static void says(AccessibilityNodeInfo info, int action, String what) {
        info.addAction(new AccessibilityAction(action, what));
    }

    /**
     * @param value 0..1
     * @param words cómo se lee ese valor
     */
    static void bar(AccessibilityNodeInfo info, float value, String words) {
        info.setClassName(SeekBar.class.getName());
        info.setRangeInfo(new AccessibilityNodeInfo.RangeInfo(
                AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_PERCENT, 0f, 100f, 100f * value));
        info.setStateDescription(words);
        info.addAction(AccessibilityAction.ACTION_SET_PROGRESS);
        if (value < 1f) info.addAction(AccessibilityAction.ACTION_SCROLL_FORWARD);
        if (value > 0f) info.addAction(AccessibilityAction.ACTION_SCROLL_BACKWARD);
    }

    /** @return a qué valor hay que llevar la barra, 0..1, o NaN si no se pide eso */
    static float asked(float value, int action, Bundle arguments) {
        float next = Float.NaN;
        if (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) next = value + STEP;
        else if (action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) next = value - STEP;
        else if (action == AccessibilityAction.ACTION_SET_PROGRESS.getId() && arguments != null) {
            next = arguments.getFloat(
                    AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE, Float.NaN) / 100f;
        }
        return Float.isNaN(next) ? next : Math.max(0f, Math.min(1f, next));
    }
}
