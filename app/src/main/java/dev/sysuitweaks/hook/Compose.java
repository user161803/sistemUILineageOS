package dev.sysuitweaks.hook;

import android.content.Context;
import android.view.View;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * El Compose que lleva dentro SystemUI: el módulo no trae el suyo, así que todo va por reflexión. Lo de aquí
 * solo se puede usar mientras Android está componiendo, desde un gancho.
 */
final class Compose {
    private static final String RUNTIME = "androidx.compose.runtime.";

    private final ClassLoader loader;
    private final Object unit;
    private final Class<?> function;
    private final Method call0;
    private final Method call1;
    private final Method androidView;
    private final Object version;
    private final Method read;
    private final Method write;
    private int count;

    Compose(ClassLoader loader) throws ReflectiveOperationException {
        this.loader = loader;
        unit = loader.loadClass("kotlin.Unit").getField("INSTANCE").get(null);
        function = loader.loadClass("kotlin.jvm.functions.Function1");
        call1 = function.getMethod("invoke", Object.class);
        call0 = loader.loadClass("kotlin.jvm.functions.Function0").getMethod("invoke");
        androidView = loader.loadClass("androidx.compose.ui.viewinterop.AndroidView_androidKt")
                .getMethod("AndroidView", function, loader.loadClass("androidx.compose.ui.Modifier"),
                        function, loader.loadClass(RUNTIME + "Composer"), int.class, int.class);
        Class<?> state = loader.loadClass(RUNTIME + "ParcelableSnapshotMutableIntState");
        Constructor<?> make = state.getDeclaredConstructor(int.class);
        make.setAccessible(true);
        version = make.newInstance(0);
        read = state.getMethod("getIntValue");
        write = state.getMethod("setIntValue", int.class);
    }

    /** Quien esté componiendo ahora mismo volverá a hacerlo cuando se llame a {@link #refresh}. */
    void follow() {
        call(read, version);
    }

    void refresh() {
        call(write, version, ++count);
    }

    /** Pone una vista normal en el sitio de lo que se iba a componer. */
    void view(Object factory, Object modifier, Object update, Object composer) {
        call(androidView, null, factory, modifier, update, composer, 0, 0);
    }

    Object factory(Function<Context, View> make) {
        return lambda(context -> make.apply((Context) context));
    }

    Object update(Consumer<View> step) {
        return lambda(view -> {
            step.accept((View) view);
            return unit;
        });
    }

    private Object lambda(Function<Object, Object> body) {
        InvocationHandler handler = (proxy, method, args) -> switch (method.getName()) {
            case "invoke" -> body.apply(args[0]);
            // Compose las compara para saber si hay algo nuevo.
            case "equals" -> proxy == args[0];
            case "hashCode" -> System.identityHashCode(proxy);
            default -> "SysuiTweaks";
        };
        return Proxy.newProxyInstance(loader, new Class<?>[] {function}, handler);
    }

    void run(Object lambda) {
        call(call0, lambda);
    }

    void run(Object lambda, Object argument) {
        call(call1, lambda, argument);
    }

    /** Como guarda Compose un color de los de Android. */
    static long color(int argb) {
        return (argb & 0xFFFFFFFFL) << 32;
    }

    /**
     * @param name sin lo que le añade Kotlin detrás de un guion a los que reciben un color o una medida
     * @return el que se llama así y empieza por esos tipos
     */
    static Method find(Class<?> type, String name, Class<?>... first) {
        for (Method method : type.getDeclaredMethods()) {
            Class<?>[] types = method.getParameterTypes();
            String called = method.getName();
            if ((called.equals(name) || called.startsWith(name + "-")) && !called.contains("$")
                    && types.length >= first.length
                    && Arrays.equals(Arrays.copyOf(types, first.length), first)) return method;
        }
        throw new NoSuchMethodError(type.getName() + "." + name);
    }

    private static Object call(Method method, Object target, Object... args) {
        try {
            return method.invoke(target, args);
        } catch (InvocationTargetException e) {
            if (e.getCause() instanceof RuntimeException cause) throw cause;
            if (e.getCause() instanceof Error cause) throw cause;
            throw new IllegalStateException(e.getCause());
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }
}
