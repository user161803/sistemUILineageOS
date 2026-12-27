package com.android.quickstep;

import android.content.Context;
import android.graphics.Rect;

import com.android.quickstep.orientation.RecentsPagedOrientationHandler;

import de.robv.android.xposed.XposedBridge;

/** Imitación: cuánto mide una tarjeta. */
public abstract class BaseContainerInterface {
    public final void calculateTaskSize(Context context, Object profile, Rect out,
            RecentsPagedOrientationHandler handler) {
        XposedBridge.call(BaseContainerInterface.class, "calculateTaskSize", this, () -> {
            out.set(173, 280, 907, 1927);
            return null;
        }, context, profile, out, handler);
    }
}
