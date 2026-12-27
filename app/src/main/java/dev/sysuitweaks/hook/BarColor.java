package dev.sysuitweaks.hook;

import android.animation.ArgbEvaluator;
import android.app.AndroidAppHelper;
import android.graphics.Color;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;

import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import dev.sysuitweaks.Prefs;
import dev.sysuitweaks.pill.Glide;
import dev.sysuitweaks.pill.MainColor;

/**
 * El color del reloj y de los iconos de la barra de estado. Android los tiñe todos desde un sitio, que va de
 * un tono claro a otro oscuro según lo que haya debajo: aquí se le cambian esos dos tonos, y lo demás
 * sigue siendo cosa suya. En el bloqueo lo hace la propia barra.
 */
final class BarColor {
    private static final String DISPATCHER = "com.android.systemui.statusbar.phone.DarkIconDispatcherImpl";
    private static final String LOCKED = "com.android.systemui.statusbar.phone.KeyguardStatusBarView";
    private static final String TINTS = "com.android.systemui.plugins.DarkIconDispatcher";
    private static final String PALE = "mLightModeIconColorSingleTone";
    private static final String DEEP = "mDarkModeIconColorSingleTone";
    private static final int CHANGE_MS = 450;

    private final Consumer<Runnable> guard;
    /** Avisa de lo que toca en cada barra: de la normal, quien la tiñe; de la del bloqueo, su color. */
    private final Runnable onHome;
    private final BiConsumer<View, Integer> onLocked;
    /** Los dos tonos de Android de cada uno. */
    private final Map<Object, int[]> own = new WeakHashMap<>();
    /** Cada barra del bloqueo, con quien tiñe sus iconos. */
    private final Map<View, WeakReference<Object>> locked = new WeakHashMap<>();
    private final Glide change = Glide.fraction(this::paint);
    private Method tint;
    private Object home;
    /** El claro y el oscuro; null son los de Android. */
    private int[] from;
    private int[] to;

    BarColor(Consumer<Runnable> guard, Runnable onHome, BiConsumer<View, Integer> onLocked) {
        this.guard = guard;
        this.onHome = onHome;
        this.onLocked = onLocked;
    }

    void install(ClassLoader loader) {
        Class<?> dispatcher = XposedHelpers.findClass(DISPATCHER, loader);
        for (String field : new String[] {PALE, DEEP, "mIconTint", "mDarkIntensity", "mTintAreas"}) {
            XposedHelpers.findField(dispatcher, field);
        }
        tint = XposedHelpers.findMethodExact(XposedHelpers.findClass(TINTS, loader), "getTint",
                Collection.class, View.class, int.class);
        hook(dispatcher, "applyDarkIntensity", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                guard.accept(() -> meet(param.thisObject));
            }

            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                if (param.thisObject == home) guard.accept(onHome);
            }
        });
        hook(dispatcher, "setIconsDarkArea", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                if (param.thisObject == home) guard.accept(onHome);
            }
        });
        // Al ponerse la barra: puede que Android aún no haya tenido que teñir nada.
        hook(dispatcher, "addDarkReceiver", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                guard.accept(() -> {
                    if (meet(param.thisObject) && to != null) repaint(param.thisObject);
                });
            }
        });
        Class<?> bar = XposedHelpers.findClass(LOCKED, loader);
        XposedHelpers.findField(bar, "mCarrierLabel");
        hook(bar, "onThemeChanged", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                guard.accept(() -> dress((View) param.thisObject, param.args[0]));
            }
        });
    }

    private static void hook(Class<?> type, String method, XC_MethodHook hook) {
        if (XposedBridge.hookAllMethods(type, method, hook).isEmpty()) {
            throw new NoSuchMethodError(type.getName() + "." + method);
        }
    }

    /** @param on si llevan el color principal; si no, el de Android */
    void set(boolean on, Bundle settings) {
        int[] next = null;
        if (on) {
            int wallpaper = AndroidAppHelper.currentApplication().getColor(
                    android.R.color.system_accent1_200);
            next = new int[] {MainColor.pale(settings, wallpaper),
                    MainColor.deep(settings, wallpaper)};
        }
        if (Arrays.equals(to, next)) return;
        from = change.isMoving() ? now(from, to, change.get()) : to;
        to = next;
        change.set(0f);
        change.springTo(1f, CHANGE_MS);
    }

    /** Los de Android ya, sin fundido: algo ha fallado. */
    void drop() {
        from = to = null;
        change.stop();
        paintAll();
    }

    /** Si los colores no son los de Android. */
    boolean isOurs() {
        return to != null;
    }

    /** El que le toca a algo de la barra normal, según dónde esté; null si aún no se sabe. */
    Integer at(View view) {
        if (home == null) return null;
        try {
            return (Integer) tint.invoke(null, XposedHelpers.getObjectField(home, "mTintAreas"),
                    view, XposedHelpers.getIntField(home, "mIconTint"));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** @return si es nuevo */
    private boolean meet(Object dispatcher) {
        boolean isNew = !own.containsKey(dispatcher);
        if (isNew) {
            own.put(dispatcher, new int[] {XposedHelpers.getIntField(dispatcher, PALE),
                    XposedHelpers.getIntField(dispatcher, DEEP)});
            // El de la pantalla del móvil es el primero; los demás son de pantallas conectadas.
            if (home == null) home = dispatcher;
        }
        give(dispatcher);
        return isNew;
    }

    private void give(Object dispatcher) {
        int[] tones = tones(own.get(dispatcher));
        XposedHelpers.setIntField(dispatcher, PALE, tones[0]);
        XposedHelpers.setIntField(dispatcher, DEEP, tones[1]);
    }

    private int[] tones(int[] android) {
        return now(from == null ? android : from, to == null ? android : to, change.get());
    }

    private static int[] now(int[] from, int[] to, float part) {
        if (from == null || to == null) return to;
        float amount = Math.max(0f, Math.min(1f, part));
        ArgbEvaluator mixer = new ArgbEvaluator();
        return new int[] {(int) mixer.evaluate(amount, from[0], to[0]),
                (int) mixer.evaluate(amount, from[1], to[1])};
    }

    private void paint() {
        guard.accept(this::paintAll);
    }

    private void paintAll() {
        for (Object dispatcher : new ArrayList<>(own.keySet())) repaint(dispatcher);
        for (Map.Entry<View, WeakReference<Object>> one : new ArrayList<>(locked.entrySet())) {
            View bar = one.getKey();
            Object icons = one.getValue().get();
            // Android le vuelve a dar los suyos, y ahí se cambian.
            if (bar.isAttachedToWindow() && icons != null) {
                XposedHelpers.callMethod(bar, "onThemeChanged", icons);
            }
        }
    }

    private void repaint(Object dispatcher) {
        give(dispatcher);
        XposedHelpers.callMethod(dispatcher, "applyDarkIntensity",
                XposedHelpers.getFloatField(dispatcher, "mDarkIntensity"));
    }

    private void dress(View bar, Object icons) {
        locked.put(bar, new WeakReference<>(icons));
        TextView carrier = (TextView) XposedHelpers.getObjectField(bar, "mCarrierLabel");
        int android = carrier.getCurrentTextColor();
        boolean pale = Color.luminance(android) > 0.5f;
        int color = tones(new int[] {android, android})[pale ? 0 : 1];
        if (color != android) {
            carrier.setTextColor(color);
            View clock = bar.findViewById(PillHook.id(bar, "clock"));
            if (clock instanceof TextView text) text.setTextColor(color);
            if (icons != null) {
                XposedHelpers.callMethod(icons, "setTint", color,
                        XposedHelpers.getIntField(icons, "mForegroundColor"));
            }
        }
        onLocked.accept(bar, color);
    }
}
