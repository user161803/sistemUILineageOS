package com.android.systemui.qs.panels.ui.compose.infinitegrid;

import java.lang.reflect.Method;

import de.robv.android.xposed.XposedBridge;

/** Llama como SystemUI a los que en Kotlin llevan un guion en el nombre, que en Java no se puede escribir. */
public final class Mangled {
    /** @return el primer argumento, tal como lo dejan los ganchos */
    public static long color(Class<?> type, String name, Object... args) {
        for (Method method : type.getDeclaredMethods()) {
            if (!method.getName().split("-")[0].equals(name)) continue;
            XposedBridge.call(type, method.getName(), null, () -> null, args);
            return (long) args[0];
        }
        throw new AssertionError(name);
    }
}
