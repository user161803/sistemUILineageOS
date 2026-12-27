package com.android.quickstep;

import android.content.Context;

import com.android.quickstep.util.TaskCornerRadius;

/** Imitación: las esquinas de una tarjeta, entre las suyas y las de la pantalla. */
public class FullscreenDrawParams {
    public static final float WINDOW = 124f;

    private float taskCornerRadius;
    private float windowCornerRadius;
    private float currentCornerRadius;

    public FullscreenDrawParams(Context context) {
        updateCornerRadius(context);
    }

    public final float getTaskCornerRadius() {
        return taskCornerRadius;
    }

    public final float getCurrentCornerRadius() {
        return currentCornerRadius;
    }

    public final void updateCornerRadius(Context context) {
        taskCornerRadius = TaskCornerRadius.get(context);
        windowCornerRadius = WINDOW;
    }

    public final void setProgress(float progress, float parentScale, float taskScale) {
        currentCornerRadius = (taskCornerRadius + (windowCornerRadius - taskCornerRadius) * progress)
                / parentScale / taskScale;
    }
}
