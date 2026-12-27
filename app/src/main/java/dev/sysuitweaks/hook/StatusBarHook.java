package dev.sysuitweaks.hook;

import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import dev.sysuitweaks.Prefs;
import dev.sysuitweaks.pill.MainColor;
import dev.sysuitweaks.pill.Roll;
import dev.sysuitweaks.pill.Type;

/**
 * La barra de estado, a juego con la isla: el reloj, la batería, el color de todo y qué iconos salen. Dónde va
 * cada cosa y cuándo se enseña lo sigue diciendo Android, con sus ajustes de siempre.
 */
final class StatusBarHook {
    private static final String CLOCK = "com.android.systemui.statusbar.policy.Clock";
    private static final String BAR = "com.android.systemui.statusbar.phone.PhoneStatusBarView";
    private static final String ICONS = "com.android.systemui.statusbar.phone.StatusIconContainer";
    private static final String LOCKED =
            "com.android.systemui.statusbar.phone.KeyguardStatusBarViewController";
    private static final String HEADER = "com.android.systemui.shade.ShadeHeaderController";

    /** Los nombres que les da Android. Los que no están aquí avisan de algo, y salen siempre. */
    private static final Map<Prefs.BoolPref, List<String>> SLOTS = Map.of(
            Prefs.STATUS_ALARM, List.of("alarm_clock"),
            Prefs.STATUS_SILENT, List.of("volume", "mute", "zen"),
            Prefs.STATUS_BLUETOOTH, List.of("bluetooth", "headset"),
            Prefs.STATUS_VPN, List.of("vpn"),
            Prefs.STATUS_HOTSPOT, List.of("hotspot"),
            Prefs.STATUS_NFC, List.of("nfc"),
            Prefs.STATUS_WIFI, List.of("wifi"),
            Prefs.STATUS_MOBILE, List.of("mobile", "stacked_mobile"));

    /** Lo que se apartan los lados cuando la isla crece del todo, y lo que sobresale entonces de la cámara. */
    private static final int ASIDE_DP = 5;
    private static final int GROWN_DP = 120;

    private static final class Time {
        final Typeface face;
        final Roll roll;
        Typeface ours;

        Time(TextView clock) {
            face = clock.getTypeface();
            roll = new Roll(clock);
        }
    }

    private final Map<TextView, Time> clocks = new WeakHashMap<>();
    /** Las barras normales, y donde van los iconos de esta, de la del bloqueo y de la del panel. */
    private final Set<View> bars = Collections.newSetFromMap(new WeakHashMap<>());
    private final Set<View> icons = Collections.newSetFromMap(new WeakHashMap<>());
    private final BarBattery battery = new BarBattery(this::guard);
    private final BarColor color = new BarColor(this::guard, this::tintHome,
            (bar, tone) -> battery.tint(bar, view -> tone));
    /** Buscarlos cuesta, y los lados se mueven en cada fotograma. */
    private final Map<String, Integer> ids = new HashMap<>();
    private Bundle settings = Bundle.EMPTY;
    private List<String> hidden = List.of();
    private int island;
    private boolean on;
    private boolean broken;

    void install(ClassLoader loader) {
        Class<?> clock = XposedHelpers.findClass(CLOCK, loader);
        if (XposedBridge.hookAllMethods(clock, "updateClock", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                param.setObjectExtra("before", ((TextView) param.thisObject).getText());
            }

            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                if (Looper.myLooper() != Looper.getMainLooper()) return;
                guard(() -> tick((TextView) param.thisObject,
                        (CharSequence) param.getObjectExtra("before")));
            }
        }).isEmpty()) {
            throw new NoSuchMethodError(CLOCK + ".updateClock");
        }
        Main.onSettingsChanged(() -> guard(this::apply));
        Main.onCoverChanged(() -> guard(this::recolor));

        optional("the main color", () -> color.install(loader));
        optional("the battery and the icons of notifications", () -> after(loader, BAR,
                "onAttachedToWindow", bar -> enter((View) bar)));
        optional("the battery on the lock screen", () -> after(loader, LOCKED, "onViewAttached",
                controller -> {
            View bar = (View) XposedHelpers.getObjectField(controller, "mView");
            battery.add(bar, (ViewGroup) XposedHelpers.getObjectField(
                    controller, "mBatteryComposeView"), ((TextView) XposedHelpers.getObjectField(
                    bar, "mCarrierLabel")).getCurrentTextColor());
        }));
        optional("the battery above the panel", () -> header(loader));
        optional("choosing the icons", () -> hide(loader));
        optional("making room for the island", () -> Main.onIslandMoves(beyond -> guard(() -> {
            island = beyond;
            aside();
        })));
    }

    private interface Step {
        void run(Object target);
    }

    private void after(ClassLoader loader, String type, String method, Step step) {
        if (XposedBridge.hookAllMethods(XposedHelpers.findClass(type, loader), method,
                new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                // Los estáticos llevan su objeto en el primer argumento.
                Object target = param.thisObject == null ? param.args[0] : param.thisObject;
                guard(() -> step.run(target));
            }
        }).isEmpty()) {
            throw new NoSuchMethodError(type + "." + method);
        }
    }

    private void header(ClassLoader loader) {
        after(loader, HEADER, "onInit", controller -> {
            View header = (View) XposedHelpers.getObjectField(controller, "mView");
            ViewGroup icons = header.findViewById(
                    PillHook.id(header, "hover_system_icons_container"));
            // La acaba de añadir al final.
            ViewGroup compose = (ViewGroup) icons.getChildAt(icons.getChildCount() - 1);
            battery.add(header, compose, clockColor(header));
        });
        // Al cambiar de tema, Android le vuelve a dar al reloj su letra y su color.
        after(loader, HEADER, "access$updateColors", controller -> {
            View header = (View) XposedHelpers.getObjectField(controller, "mView");
            for (TextView clock : new ArrayList<>(clocks.keySet())) weigh(clock);
            battery.tint(header, view -> clockColor(header));
        });
    }

    private void hide(ClassLoader loader) {
        Class<?> container = XposedHelpers.findClass(ICONS, loader);
        Field slots = XposedHelpers.findField(container, "mIgnoredSlots");
        // Solo mientras se colocan: esa lista también la cambia el panel, y así no se estorban.
        XC_MethodHook without = new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                guard(() -> {
                    icons.add((View) param.thisObject);
                    if (hidden.isEmpty()) return;
                    Set<Object> ignored = ignored(slots, param.thisObject);
                    param.setObjectExtra("ours", hidden.stream().filter(ignored::add).toList());
                });
            }

            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                if (param.getObjectExtra("ours") instanceof List<?> ours) {
                    ours.forEach(ignored(slots, param.thisObject)::remove);
                }
            }
        };
        for (String method : new String[] {"onMeasure", "onLayout"}) {
            if (XposedBridge.hookAllMethods(container, method, without).isEmpty()) {
                throw new NoSuchMethodError(ICONS + "." + method);
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static Set<Object> ignored(Field slots, Object container) {
        try {
            return (Set<Object>) slots.get(container);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    private void apply() {
        settings = Main.prefs();
        on = Prefs.STATUS_ENABLED.get(settings);
        hidden = !on ? List.of() : SLOTS.entrySet().stream().filter(one -> !one.getKey().get(settings))
                .flatMap(one -> one.getValue().stream()).toList();
        for (TextView clock : new ArrayList<>(clocks.keySet())) weigh(clock);
        recolor();
        for (View container : icons) container.requestLayout();
        for (View bar : bars) showNotes(bar);
        aside();
    }

    private void recolor() {
        color.set(on && Prefs.STATUS_COLOR.get(settings) == MainColor.Use.MAIN, settings);
        battery.set(settings, on, color.isOurs());
    }

    private void enter(View bar) {
        bars.add(bar);
        ViewGroup compose = bar.findViewById(PillHook.id(bar, "battery_composable_view"));
        if (compose != null) {
            Integer tone = color.at(compose);
            battery.add(bar, compose, tone == null ? clockColor(bar) : tone);
        }
        showNotes(bar);
        aside();
    }

    private static int clockColor(View bar) {
        TextView clock = bar.findViewById(PillHook.id(bar, "clock"));
        return clock.getCurrentTextColor();
    }

    private void tintHome() {
        for (View bar : bars) battery.tint(bar, color::at);
    }

    private void tick(TextView clock, CharSequence before) {
        if (!clocks.containsKey(clock)) clocks.put(clock, new Time(clock));
        weigh(clock);
        // Con segundos no pararía nunca.
        if (!on || !Prefs.STATUS_ROLL.get(settings)
                || XposedHelpers.getBooleanField(clock, "mShowSeconds")) return;
        clocks.get(clock).roll.from(before, Prefs.MOTION.get(settings), 1);
    }

    private void weigh(TextView clock) {
        Time time = clocks.get(clock);
        Type.Weight weight = Prefs.STATUS_CLOCK.get(settings);
        if (on && weight != Type.Weight.ANDROID) {
            time.ours = Type.of(clock, settings, weight.value);
            if (!time.ours.equals(clock.getTypeface())) clock.setTypeface(time.ours);
        } else if (time.ours != null) {
            time.ours = null;
            clock.setTypeface(time.face);
        }
    }

    /** Android esconde a veces los iconos; esto, el sitio donde van. */
    private void showNotes(View bar) {
        View area = bar.findViewById(PillHook.id(bar, "notification_icon_area"));
        if (area == null) return;
        area.setVisibility(on && !Prefs.STATUS_NOTES.get(settings) ? View.GONE : View.VISIBLE);
    }

    /** Los lados se apartan un poco a la vez que la isla crece, con su mismo muelle. */
    private void aside() {
        for (View bar : bars) {
            float density = bar.getResources().getDisplayMetrics().density;
            float grown = !on ? 0f : Math.min(1.2f, island / density / GROWN_DP);
            float move = grown * ASIDE_DP * density
                    * (bar.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL ? -1f : 1f);
            move(bar, "status_bar_start_side_except_heads_up", -move);
            move(bar, "system_icons", move);
        }
    }

    private void move(View bar, String name, float by) {
        View side = bar.findViewById(ids.computeIfAbsent(name, key -> PillHook.id(bar, key)));
        if (side != null) side.setTranslationX(by);
    }

    private static void optional(String what, Runnable step) {
        try {
            step.run();
        } catch (Throwable t) {
            Main.log("status bar: without " + what, t);
        }
    }

    /** Si algo falla, todo vuelve a ser como en Android. */
    private void guard(Runnable step) {
        if (broken) return;
        try {
            step.run();
        } catch (Throwable t) {
            broken = true;
            on = false;
            hidden = List.of();
            Main.log("status bar failed, leaving it as in Android", t);
            List<Runnable> undo = List.of(
                    () -> new ArrayList<>(clocks.keySet()).forEach(this::weigh),
                    color::drop,
                    () -> battery.set(settings, false, false),
                    () -> icons.forEach(View::requestLayout),
                    () -> bars.forEach(this::showNotes),
                    this::aside);
            for (Runnable one : undo) {
                try {
                    one.run();
                } catch (Throwable ignored) {
                    // Lo que no se pueda deshacer se queda como está.
                }
            }
        }
    }
}
