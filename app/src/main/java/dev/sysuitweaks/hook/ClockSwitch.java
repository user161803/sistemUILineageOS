package dev.sysuitweaks.hook;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.List;
import java.util.Map;

import de.robv.android.xposed.XposedHelpers;

/**
 * El panel pone el reloj pequeño si hay notificaciones. Se le puede dar una copia de quien se lo dice,
 * pero sin ninguna, para que lo deje grande. Se cambia el objeto en vez de enganchar el método porque
 * es tan corto que Android lo integra en quien lo llama, y el gancho no actuaría.
 *
 * Los relojes de otros módulos (p. ej. Xmorph) siguen el tamaño del de SystemUI.
 */
final class ClockSwitch {
    private static final String FIELD = "mActiveNotificationsInteractor";

    private final Object panel;
    private final Object real;
    private final Object empty;

    ClockSwitch(Object panel) throws ReflectiveOperationException {
        this.panel = panel;
        real = XposedHelpers.getObjectField(panel, FIELD);
        Object repository = XposedHelpers.getObjectField(real, "repository");
        Object flow = XposedHelpers.getObjectField(repository, "activeNotifications");
        Object state = XposedHelpers.getObjectField(flow, "_state");
        Object store = copy(XposedHelpers.callMethod(flow, "getValue"));
        XposedHelpers.setObjectField(store, "renderList", List.of());
        XposedHelpers.setObjectField(store, "individuals", Map.of());
        empty = with(real, "repository", with(repository, "activeNotifications",
                with(flow, "_state", with(state, "value", store))));
        if ((boolean) XposedHelpers.callMethod(empty, "getAreAnyNotificationsPresentValue")) {
            throw new IllegalStateException("the copy without notifications says there are some");
        }
    }

    void setLarge(boolean large) {
        Object next = large ? empty : real;
        if (XposedHelpers.getObjectField(panel, FIELD) == next) return;
        XposedHelpers.setObjectField(panel, FIELD, next);
        XposedHelpers.callMethod(panel, "positionClockAndNotifications", true);
    }

    private static Object with(Object original, String field, Object value)
            throws ReflectiveOperationException {
        Object copy = copy(original);
        XposedHelpers.setObjectField(copy, field, value);
        return copy;
    }

    /** Sin pasar por el constructor, que registraría la copia en SystemUI. */
    private static Object copy(Object original) throws ReflectiveOperationException {
        Class<?> unsafe = Class.forName("sun.misc.Unsafe");
        Field instance = unsafe.getDeclaredField("theUnsafe");
        instance.setAccessible(true);
        Object copy = unsafe.getMethod("allocateInstance", Class.class)
                .invoke(instance.get(null), original.getClass());
        for (Class<?> c = original.getClass(); c != Object.class; c = c.getSuperclass()) {
            for (Field field : c.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers())) continue;
                field.setAccessible(true);
                field.set(copy, field.get(original));
            }
        }
        return copy;
    }
}
