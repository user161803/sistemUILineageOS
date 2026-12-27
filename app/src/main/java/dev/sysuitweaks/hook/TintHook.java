package dev.sysuitweaks.hook;

import android.content.Context;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.WeakHashMap;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import dev.sysuitweaks.Prefs;
import dev.sysuitweaks.pill.IconLook;

/**
 * Los iconos temáticos, con el color principal. Cuáles lo son lo decide Android; los que ya están puestos
 * cambian de color sin que el launcher los tenga que cargar otra vez.
 */
final class TintHook {
    private static final String ICONS = "com.android.launcher3.icons.";

    /** Los que hay por ahí. Se crean también en otros hilos. */
    private final Set<Drawable> icons =
            Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));
    private volatile Bundle settings = Bundle.EMPTY;
    private volatile boolean broken;
    /** El del launcher, en cuanto pregunte por sus colores. */
    private volatile Context context;
    /** Si es ese hilo el que pregunta, quiere los de Android. */
    private volatile Thread asking;
    /** Con los que están pintados; null con los de Android. */
    private volatile IconLook shown;
    /** Los últimos que se han pedido; null si no se piden los nuestros. */
    private volatile IconLook latest;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable again = () -> guard(this::apply);

    private Object source;
    private Method colors;
    private Constructor<?> list;
    private Field listBack;
    private Field listFront;
    private Field delegate;
    private Field factory;
    private Field paint;
    private Method refresh;
    private Class<?> flat;
    private Field flatFront;
    private Class<?> flatInfo;
    private Field infoBack;
    private Field infoFront;
    private Class<?> clock;
    private Field clockFront;
    private Field clockInfo;
    private Field clockInfoFront;
    private Field clockInfoBack;

    void install(ClassLoader loader) {
        Class<?> icon = XposedHelpers.findClass(ICONS + "FastBitmapDrawable", loader);
        flat = XposedHelpers.findClass(ICONS + "mono.ThemedIconDelegate", loader);
        flatInfo = XposedHelpers.findClass(ICONS + "mono.ThemedIconInfo", loader);
        Class<?> palette = XposedHelpers.findClass(ICONS + "mono.ThemedIconDelegate$Companion", loader);
        Class<?> made = XposedHelpers.findClass(ICONS + "mono.ColorList", loader);
        try {
            list = made.getDeclaredConstructor(int.class, int.class, int.class, int.class, int.class);
            list.setAccessible(true);
        } catch (NoSuchMethodException e) {
            throw new NoSuchMethodError("ColorList");
        }
        listBack = XposedHelpers.findField(made, "iconBackgroundColor");
        listFront = XposedHelpers.findField(made, "iconForegroundColor");
        colors = XposedHelpers.findMethodExact(palette, "getColors", Context.class);
        delegate = XposedHelpers.findField(icon, "delegate");
        factory = XposedHelpers.findField(icon, "delegateFactory");
        paint = XposedHelpers.findField(icon, "paint");
        refresh = XposedHelpers.findMethodExact(icon, "updateFilter");
        flatFront = XposedHelpers.findField(flat, "colorFg");
        infoBack = XposedHelpers.findField(flatInfo, "colorBg");
        infoFront = XposedHelpers.findField(flatInfo, "colorFg");
        try {
            clock = XposedHelpers.findClass(ICONS + "ClockDrawableWrapper$ClockDrawableDelegate", loader);
            Class<?> info = XposedHelpers.findClass(
                    ICONS + "ClockDrawableWrapper$ClockAnimationInfo", loader);
            clockFront = XposedHelpers.findField(clock, "themedFgColor");
            clockInfo = XposedHelpers.findField(clock, "animInfo");
            clockInfoFront = XposedHelpers.findField(info, "themeFgColor");
            clockInfoBack = XposedHelpers.findField(info, "shader");
        } catch (Throwable t) {
            clock = null;
            Main.log("icon colors without: changing the clock's until the launcher restarts", t);
        }

        XposedHelpers.findAndHookMethod(palette, "getColors", Context.class, new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                source = param.thisObject;
                Context from = (Context) param.args[0];
                if (context == null) context = from.getApplicationContext();
                if (!isOn() || Thread.currentThread() == asking) return;
                guard(() -> {
                    IconLook look = IconLook.of(from, settings);
                    latest = look;
                    // Los primeros ya nacen así, sin que haya habido que cambiarlos.
                    if (shown == null) shown = look;
                    // Ha cambiado el fondo o el tema: los demás, detrás.
                    else if (!look.equals(shown)) {
                        main.removeCallbacks(again);
                        main.post(again);
                    }
                    // Lo que va en una esquina del icono, al revés: encima de él no se vería.
                    param.setResult(list.newInstance(look.back(), look.front(), look.back(),
                            look.front(), look.back()));
                });
            }
        });
        XposedBridge.hookAllConstructors(icon, new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                guard(() -> {
                    Drawable made = (Drawable) param.thisObject;
                    Object mine = delegate.get(made);
                    if (!isThemed(mine)) return;
                    icons.add(made);
                    // Pidió los colores antes de que cambiaran.
                    IconLook look = latest;
                    if (look != null && front(mine) != look.front()) paint(made, look);
                });
            }
        });
        Main.onSettingsChanged(() -> guard(this::apply));
    }

    private interface Step {
        void run() throws ReflectiveOperationException;
    }

    private void guard(Step step) {
        if (broken) return;
        try {
            step.run();
        } catch (Throwable t) {
            broken = true;
            Main.log("the icon colors have failed and are Android's again", t);
            main.post(() -> {
                try {
                    apply();
                } catch (Throwable ignored) {
                    // Ya se ha registrado el fallo original.
                }
            });
        }
    }

    private boolean isOn() {
        return !broken && Prefs.DESK_ENABLED.get(settings) && Prefs.DESK_THEMED.get(settings);
    }

    private boolean isThemed(Object delegate) throws ReflectiveOperationException {
        return flat.isInstance(delegate)
                || clock != null && clock.isInstance(delegate) && clockFront.getInt(delegate) != 0;
    }

    private int front(Object delegate) throws ReflectiveOperationException {
        return (flat.isInstance(delegate) ? flatFront : clockFront).getInt(delegate);
    }

    private void apply() throws ReflectiveOperationException {
        settings = Main.prefs();
        // Nadie ha preguntado: no hay ninguno.
        if (context == null) return;
        IconLook look = isOn() ? IconLook.of(context, settings) : null;
        latest = look;
        if (Objects.equals(look, shown)) return;
        IconLook next = look == null ? stock() : look;
        List<Drawable> all;
        synchronized (icons) {
            all = new ArrayList<>(icons);
        }
        for (Drawable icon : all) paint(icon, next);
        shown = look;
    }

    private IconLook stock() throws ReflectiveOperationException {
        asking = Thread.currentThread();
        try {
            Object stock = colors.invoke(source, context);
            return new IconLook(listBack.getInt(stock), listFront.getInt(stock));
        } finally {
            asking = null;
        }
    }

    private void paint(Drawable icon, IconLook look) throws ReflectiveOperationException {
        Object mine = delegate.get(icon);
        if (flat.isInstance(mine)) {
            flatFront.setInt(mine, look.front());
            Paint back = (Paint) paint.get(icon);
            int alpha = back.getAlpha();
            back.setColor(look.back());
            back.setAlpha(alpha);
            // De aquí salen las copias.
            Object info = factory.get(icon);
            if (flatInfo.isInstance(info)) {
                infoBack.setInt(info, look.back());
                infoFront.setInt(info, look.front());
            }
        } else {
            Object info = clockInfo.get(mine);
            clockFront.setInt(mine, look.front());
            clockInfoFront.setInt(info, look.front());
            clockInfoBack.set(info, new LinearGradient(0f, 0f, 1f, 1f, look.back(), look.back(),
                    Shader.TileMode.CLAMP));
        }
        refresh.invoke(icon);
    }
}
