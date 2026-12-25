package de.robv.android.xposed;

import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CopyOnWriteArrayList;

/** Imitación para tests: los dobles de SystemUI pasan por {@link #call} en vez de por ART. */
public final class XposedBridge {
    private static final Map<String, List<XC_MethodHook>> HOOKS = new HashMap<>();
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
        HOOKS.computeIfAbsent(method.getDeclaringClass().getName() + "#" + method.getName(),
                k -> new ArrayList<>()).add(callback);
        return null;
    }

    public static Set<XC_MethodHook.Unhook> hookAllMethods(
            Class<?> type, String name, XC_MethodHook callback) {
        Set<XC_MethodHook.Unhook> unhooks = new HashSet<>();
        for (Method method : type.getDeclaredMethods()) {
            if (method.getName().equals(name)) unhooks.add(hookMethod(method, callback));
        }
        return unhooks;
    }

    public static Set<XC_MethodHook.Unhook> hookAllConstructors(
            Class<?> type, XC_MethodHook callback) {
        HOOKS.computeIfAbsent(type.getName() + "#<init>", k -> new ArrayList<>()).add(callback);
        return new HashSet<>();
    }

    public static Object call(Class<?> type, String method, Object self, Callable<Object> original,
            Object... args) {
        List<XC_MethodHook> hooks = HOOKS.getOrDefault(type.getName() + "#" + method, List.of());
        try {
            // Cada hook tiene sus propios "extras", como en Xposed cuando son de clases distintas.
            Callable<Object> next = original;
            for (XC_MethodHook hook : hooks) {
                Callable<Object> inner = next;
                next = () -> run(hook, self, inner, args);
            }
            return next.call();
        } catch (Throwable t) {
            throw new AssertionError(t);
        }
    }

    private static Object run(XC_MethodHook hook, Object self, Callable<Object> original,
            Object[] args) throws Exception {
        XC_MethodHook.MethodHookParam param = new XC_MethodHook.MethodHookParam();
        param.thisObject = self;
        param.args = args;
        try {
            hook.beforeHookedMethod(param);
            if (!param.returnEarly) param.result = original.call();
            hook.afterHookedMethod(param);
        } catch (Throwable t) {
            throw new AssertionError(t);
        }
        return param.result;
    }
}
