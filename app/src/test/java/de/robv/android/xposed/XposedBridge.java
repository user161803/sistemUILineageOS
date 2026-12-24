package de.robv.android.xposed;

import java.lang.reflect.Member;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CopyOnWriteArrayList;

/** Imitación para tests: los dobles de SystemUI pasan por {@link #call} en vez de por ART. */
public final class XposedBridge {
    private static final Map<String, XC_MethodHook> HOOKS = new HashMap<>();
    public static final List<String> LOG = new CopyOnWriteArrayList<>();

    public static void reset() {
        HOOKS.clear();
        LOG.clear();
    }

    public static void log(String text) {
        LOG.add(text);
    }

    public static void log(Throwable t) {
        LOG.add(t.toString());
    }

    public static XC_MethodHook.Unhook hookMethod(Member method, XC_MethodHook callback) {
        HOOKS.put(method.getDeclaringClass().getName() + "#" + method.getName(), callback);
        return null;
    }

    public static Object call(Class<?> type, String method, Object self, Callable<Object> original,
            Object... args) {
        XC_MethodHook hook = HOOKS.get(type.getName() + "#" + method);
        try {
            if (hook == null) return original.call();
            XC_MethodHook.MethodHookParam param = new XC_MethodHook.MethodHookParam();
            param.thisObject = self;
            param.args = args;
            hook.beforeHookedMethod(param);
            if (!param.returnEarly) param.result = original.call();
            hook.afterHookedMethod(param);
            return param.result;
        } catch (Throwable t) {
            throw new AssertionError(t);
        }
    }
}
