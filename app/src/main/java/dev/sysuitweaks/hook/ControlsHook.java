package dev.sysuitweaks.hook;

import android.app.AndroidAppHelper;
import android.content.Context;
import android.content.res.Configuration;
import android.os.Bundle;
import android.view.View;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.EnumSet;
import java.util.Set;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import dev.sysuitweaks.Prefs;
import dev.sysuitweaks.pill.LightBar;
import dev.sysuitweaks.pill.TileLook;
import dev.sysuitweaks.pill.Type;

/**
 * Los ajustes rápidos, a juego con lo demás: los botones, la barra de brillo y el reproductor. Qué botones hay,
 * dónde van y qué hacen lo sigue diciendo Android; aquí solo se visten.
 */
final class ControlsHook {
    private static final String TILES = "com.android.systemui.qs.panels.ui.compose.infinitegrid.";
    private static final String LIGHT =
            "com.android.systemui.brightness.ui.compose.BrightnessSliderKt";

    /** Cada parte va por su cuenta: si una falla, las otras siguen. */
    private enum Part {
        TILES(Prefs.CONTROLS_TILES, "tiles"),
        LIGHT(Prefs.CONTROLS_LIGHT, "brightness"),
        SONG(Prefs.CONTROLS_SONG, "player");

        final Prefs.BoolPref setting;
        final String title;

        Part(Prefs.BoolPref setting, String title) {
            this.setting = setting;
            this.title = title;
        }
    }

    private interface Install {
        void run() throws ReflectiveOperationException;
    }

    private final Set<Part> broken = EnumSet.noneOf(Part.class);
    private Bundle settings = Bundle.EMPTY;
    private Compose compose;
    private ControlsPlayer player;
    private Object newBar;
    /** El brillo de la barra que se está componiendo, 0..1; NaN si no se está componiendo ninguna. */
    private float level = Float.NaN;
    /** Cuántos colores del botón de brillo automático se han pedido ya; -1 si no se está componiendo. */
    private int autoColors = -1;
    private boolean auto;

    void install(ClassLoader loader) {
        Throwable first = null;
        for (Part part : Part.values()) {
            try {
                Install step = switch (part) {
                    case TILES -> () -> tiles(loader);
                    case LIGHT -> () -> light(loader);
                    case SONG -> () -> song(loader);
                };
                step.run();
            } catch (Throwable t) {
                broken.add(part);
                first = t;
                Main.log("quick settings: without the " + part.title, t);
            }
        }
        if (broken.size() == Part.values().length) throw new IllegalStateException(first);
        Main.onSettingsChanged(this::refresh);
        Main.onCoverChanged(this::refresh);
    }

    private Compose compose(ClassLoader loader) throws ReflectiveOperationException {
        if (compose == null) compose = new Compose(loader);
        return compose;
    }

    private void refresh() {
        settings = Main.prefs();
        // Lo compuesto se entera solo.
        if (compose != null) guard(Part.TILES, compose::refresh);
        if (player != null) guard(Part.SONG, () -> player.set(isOn(Part.SONG), settings));
    }

    private boolean isOn(Part part) {
        return Prefs.CONTROLS_ENABLED.get(settings) && part.setting.get(settings)
                && !broken.contains(part);
    }

    private TileLook look() {
        Context context = AndroidAppHelper.currentApplication();
        boolean dark = (context.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        return TileLook.of(context, settings, dark);
    }

    private void tiles(ClassLoader loader) throws ReflectiveOperationException {
        Compose compose = compose(loader);
        Class<?> defaults = loader.loadClass(TILES + "TileDefaults");
        Constructor<?> colors = loader.loadClass(TILES + "TileColors").getDeclaredConstructor(
                long.class, long.class, long.class, long.class, long.class);
        colors.setAccessible(true);
        XposedBridge.hookMethod(find(defaults, "getColorForState"), new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                guard(Part.TILES, () -> {
                    compose.follow();
                    if (!isOn(Part.TILES) || param.getThrowable() != null) return;
                    param.setResult(paint(colors, param.args[0], (boolean) param.args[1]));
                });
            }
        });
        XposedBridge.hookMethod(find(defaults, "animateShapeAsState"), new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                guard(Part.TILES, () -> {
                    compose.follow();
                    if (!isOn(Part.TILES)) return;
                    // Con lo mismo redondea el botón y el sitio del icono; los distingue el nombre.
                    param.args[0] = "QSTileIconCornerRadius".equals(param.args[1])
                            ? look().badgeCorner() : look().corner();
                });
            }
        });
        XposedBridge.hookMethod(find(loader.loadClass(TILES + "CommonTileDefaults"),
                "getInactiveIconCornerRadius"), new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                guard(Part.TILES, () -> {
                    compose.follow();
                    if (isOn(Part.TILES) && param.getThrowable() == null) {
                        param.setResult(look().badgeCorner());
                    }
                });
            }
        });
        line(loader, compose);
    }

    /** La línea que los rodea. */
    private void line(ClassLoader loader, Compose compose) throws ReflectiveOperationException {
        Class<?> modifier = loader.loadClass("androidx.compose.ui.Modifier");
        Class<?> shape = loader.loadClass("androidx.compose.ui.graphics.Shape");
        Method border = Compose.find(loader.loadClass("androidx.compose.foundation.BorderKt"),
                "border", modifier, float.class, long.class, shape);
        Method tile = find(loader.loadClass(TILES + "TileKt"), "TileExpandable");
        int[] at = {-1, -1};
        for (int i = 0; i < tile.getParameterCount(); i++) {
            if (tile.getParameterTypes()[i] == modifier) at[0] = i;
            if (tile.getParameterTypes()[i] == shape) at[1] = i;
        }
        if (at[0] < 0 || at[1] < 0) throw new NoSuchMethodError("TileExpandable");
        XposedBridge.hookMethod(tile, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                guard(Part.TILES, () -> {
                    compose.follow();
                    if (!isOn(Part.TILES)) return;
                    int color = look().line();
                    if (color >>> 24 == 0) return;
                    try {
                        param.args[at[0]] = border.invoke(null, param.args[at[0]],
                                TileLook.LINE_DP, Compose.color(color), param.args[at[1]]);
                    } catch (ReflectiveOperationException e) {
                        throw new IllegalStateException(e);
                    }
                });
            }
        });
    }

    private Object paint(Constructor<?> colors, Object tile, boolean iconOnly) {
        int state = XposedHelpers.getIntField(tile, "visualState");
        // Los que hacen dos cosas llevan el icono en su propio sitio, y se enciende solo eso.
        boolean split = !iconOnly && XposedHelpers.getBooleanField(tile, "handlesToggleClick");
        TileLook look = look();
        int back;
        int badge;
        int label;
        int second;
        int icon;
        if (state == 2) {
            back = split ? look.off() : look.on();
            badge = look.on();
            label = split ? look.ink() : look.onInk();
            second = split ? look.soft() : look.onInk() & 0xBFFFFFFF;
            icon = look.onInk();
        } else if (state == 1) {
            back = look.off();
            badge = split ? look.badge() : 0;
            label = icon = look.ink();
            second = look.soft();
        } else {
            back = look.weak();
            badge = 0;
            label = second = icon = look.ink() & 0x61FFFFFF;
        }
        try {
            return colors.newInstance(Compose.color(back), Compose.color(badge),
                    Compose.color(label), Compose.color(second), Compose.color(icon));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private void light(ClassLoader loader) throws ReflectiveOperationException {
        Compose compose = compose(loader);
        newBar = compose.factory(LightBar::new);
        Class<?> screen = loader.loadClass(LIGHT);
        XposedBridge.hookMethod(find(screen, "BrightnessSlider"), new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                guard(Part.LIGHT, () -> {
                    int least = XposedHelpers.getIntField(param.args[1], "first");
                    int most = XposedHelpers.getIntField(param.args[1], "last");
                    level = ((int) param.args[0] - least) / (float) Math.max(1, most - least);
                });
            }

            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                level = Float.NaN;
            }
        });
        Class<?> function0 = loader.loadClass("kotlin.jvm.functions.Function0");
        Class<?> function1 = loader.loadClass("kotlin.jvm.functions.Function1");
        // Hay varias que se llaman igual: es la que recibe el valor y lo que se hace al soltarla.
        Method slider = Compose.find(loader.loadClass("androidx.compose.material3.SliderKt"), "Slider",
                float.class, function1, loader.loadClass("androidx.compose.ui.Modifier"),
                boolean.class, function0);
        int range = at(slider, "kotlin.ranges.ClosedFloatingPointRange");
        int composer = at(slider, "androidx.compose.runtime.Composer");
        XposedBridge.hookMethod(slider, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                if (Float.isNaN(level)) return;
                guard(Part.LIGHT, () -> {
                    compose.follow();
                    if (!isOn(Part.LIGHT)) return;
                    Object update = bar(param.args, param.args[range]);
                    compose.view(newBar, param.args[2], update, param.args[composer]);
                    param.setResult(null);
                });
            }
        });
        autoButton(loader, screen, compose);
    }

    private static int at(Method method, String type) {
        Class<?>[] types = method.getParameterTypes();
        for (int i = 0; i < types.length; i++) if (types[i].getName().equals(type)) return i;
        throw new NoSuchMethodError(method.getName() + " without " + type);
    }

    /** Lo que se le dice a la barra cada vez que algo cambia. */
    private Object bar(Object[] args, Object range) {
        float least = XposedHelpers.getFloatField(range, "_start");
        float most = XposedHelpers.getFloatField(range, "_endInclusive");
        float now = level;
        Object change = args[1];
        boolean enabled = (boolean) args[3];
        Object done = args[4];
        LightBar.Listener listener = new LightBar.Listener() {
            @Override
            public void onLevel(float next) {
                guard(Part.LIGHT, () -> compose.run(change, least + next * (most - least)));
            }

            @Override
            public void onDone() {
                guard(Part.LIGHT, () -> compose.run(done));
            }
        };
        return compose.update(view -> guard(Part.LIGHT, () -> dress(view, listener, enabled, now)));
    }

    private void dress(View view, LightBar.Listener listener, boolean enabled, float now) {
        LightBar bar = (LightBar) view;
        bar.setListener(listener);
        bar.setEnabled(enabled);
        bar.setLook(Type.of(bar, settings, 600), look(), Prefs.MOTION.get(settings), 1);
        bar.set(now);
    }

    /** El de brillo automático, que va a su lado: pide primero el color del fondo y luego el del icono. */
    private void autoButton(ClassLoader loader, Class<?> screen, Compose compose)
            throws ReflectiveOperationException {
        XposedBridge.hookMethod(find(screen, "drawAutoBrightnessButton"), new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                auto = (boolean) param.args[0];
                autoColors = 0;
            }

            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                autoColors = -1;
            }
        });
        XposedBridge.hookMethod(find(loader.loadClass(
                "androidx.compose.animation.SingleValueAnimationKt"), "animateColorAsState"),
                new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                if (autoColors < 0) return;
                guard(Part.LIGHT, () -> {
                    compose.follow();
                    int which = autoColors++;
                    if (!isOn(Part.LIGHT) || which > 1) return;
                    TileLook look = look();
                    param.args[0] = Compose.color(which == 0 ? auto ? look.on() : look.off()
                            : auto ? look.onInk() : look.ink());
                });
            }
        });
    }

    private void song(ClassLoader loader) {
        player = new ControlsPlayer(step -> guard(Part.SONG, step));
        player.install(loader);
    }

    private static Method find(Class<?> type, String name) {
        return Compose.find(type, name);
    }

    /** Si algo falla, esa parte vuelve a ser como en Android. */
    private void guard(Part part, Runnable step) {
        if (broken.contains(part)) return;
        try {
            step.run();
        } catch (Throwable t) {
            broken.add(part);
            Main.log("quick settings: the " + part.title + " failed, leaving it as in Android", t);
            try {
                if (part == Part.SONG) player.set(false, settings);
                else compose.refresh();
            } catch (Throwable ignored) {
                // Lo que no se pueda deshacer se queda como está.
            }
        }
    }
}
