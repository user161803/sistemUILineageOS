package de.robv.android.xposed;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;

public final class XposedHelpers {
    public static Class<?> findClass(String name, ClassLoader loader) {
        try {
            return Class.forName(name, false, loader);
        } catch (ClassNotFoundException e) {
            throw new AssertionError(e);
        }
    }

    public static Class<?> findClassIfExists(String name, ClassLoader loader) {
        try {
            return Class.forName(name, false, loader);
        } catch (ClassNotFoundException e) {
            return null;
        }
    }

    public static Field findField(Class<?> type, String name) {
        for (Class<?> c = type; c != null; c = c.getSuperclass()) {
            try {
                Field field = c.getDeclaredField(name);
                field.setAccessible(true);
                return field;
            } catch (NoSuchFieldException ignored) { }
        }
        throw new NoSuchFieldError(type.getName() + "#" + name);
    }

    public static Method findMethodExact(Class<?> type, String name, Object... params) {
        try {
            Method method = type.getDeclaredMethod(
                    name, Arrays.copyOf(params, params.length, Class[].class));
            method.setAccessible(true);
            return method;
        } catch (NoSuchMethodException e) {
            throw new NoSuchMethodError(type.getName() + "#" + name);
        }
    }

    public static Method findMethodExact(Class<?> type, String name, Class<?>... params) {
        return findMethodExact(type, name, (Object[]) params);
    }

    public static Method findMethodExact(
            String type, ClassLoader loader, String name, Object... params) {
        return findMethodExact(findClass(type, loader), name, params);
    }

    public static XC_MethodHook.Unhook findAndHookMethod(
            Class<?> type, String name, Object... paramsAndHook) {
        int last = paramsAndHook.length - 1;
        return XposedBridge.hookMethod(
                findMethodExact(type, name, Arrays.copyOf(paramsAndHook, last)),
                (XC_MethodHook) paramsAndHook[last]);
    }

    public static XC_MethodHook.Unhook findAndHookMethod(
            String type, ClassLoader loader, String name, Object... paramsAndHook) {
        return findAndHookMethod(findClass(type, loader), name, paramsAndHook);
    }

    public static Object callMethod(Object target, String name, Object... args) {
        for (Class<?> c = target.getClass(); c != null; c = c.getSuperclass()) {
            for (Method m : c.getDeclaredMethods()) {
                if (!m.getName().equals(name) || m.getParameterCount() != args.length) continue;
                try {
                    m.setAccessible(true);
                    return m.invoke(target, args);
                } catch (ReflectiveOperationException e) {
                    throw new AssertionError(e);
                }
            }
        }
        throw new NoSuchMethodError(target.getClass().getName() + "#" + name);
    }

    public static Object callStaticMethod(Class<?> type, String name, Object... args) {
        for (Method m : type.getDeclaredMethods()) {
            if (!m.getName().equals(name) || m.getParameterCount() != args.length) continue;
            try {
                m.setAccessible(true);
                return m.invoke(null, args);
            } catch (ReflectiveOperationException e) {
                throw new AssertionError(e);
            }
        }
        throw new NoSuchMethodError(type.getName() + "#" + name);
    }

    public static Object newInstance(Class<?> type, Object... args) {
        try {
            for (Constructor<?> one : type.getDeclaredConstructors()) {
                if (args.length > 0 && one.getParameterCount() == args.length) {
                    return one.newInstance(args);
                }
            }
            return type.getDeclaredConstructor().newInstance();
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    public static Object getObjectField(Object target, String name) {
        try {
            return findField(target.getClass(), name).get(target);
        } catch (IllegalAccessException e) {
            throw new AssertionError(e);
        }
    }

    public static Object getStaticObjectField(Class<?> type, String name) {
        try {
            return findField(type, name).get(null);
        } catch (IllegalAccessException e) {
            throw new AssertionError(e);
        }
    }

    public static void setObjectField(Object target, String name, Object value) {
        try {
            findField(target.getClass(), name).set(target, value);
        } catch (IllegalAccessException e) {
            throw new AssertionError(e);
        }
    }

    public static boolean getBooleanField(Object target, String name) {
        return (boolean) getObjectField(target, name);
    }

    public static void setBooleanField(Object target, String name, boolean value) {
        setObjectField(target, name, value);
    }

    public static int getIntField(Object target, String name) {
        return (int) getObjectField(target, name);
    }

    public static void setIntField(Object target, String name, int value) {
        setObjectField(target, name, value);
    }

    public static void setFloatField(Object target, String name, float value) {
        setObjectField(target, name, value);
    }

    public static float getFloatField(Object target, String name) {
        return (float) getObjectField(target, name);
    }
}
