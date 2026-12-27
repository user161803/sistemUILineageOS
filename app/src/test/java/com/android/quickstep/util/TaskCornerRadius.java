package com.android.quickstep.util;

import android.content.Context;

import de.robv.android.xposed.XposedBridge;

/** Imitación. */
public class TaskCornerRadius {
    public static final float STOCK = 73.5f;

    public static float get(Context context) {
        return (float) XposedBridge.call(TaskCornerRadius.class, "get", null, () -> STOCK, context);
    }
}
