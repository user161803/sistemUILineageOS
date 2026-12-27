package dev.sysuitweaks.hook;

import android.animation.ObjectAnimator;
import android.animation.StateListAnimator;
import android.graphics.Matrix;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.util.FloatProperty;
import android.view.View;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import dev.sysuitweaks.Prefs;
import dev.sysuitweaks.anim.Motion;
import dev.sysuitweaks.pill.Glide;

/** Los iconos y las carpetas se hunden al tocarlos y vuelven con un muelle; los de Android crecen. */
final class PressHook {
    private static final String LAUNCHER = "com.android.launcher3.";
    /** El de los fondos de las carpetas es otro. */
    private static final int KEY = 0x5E000002;
    private static final float SUNK = 0.88f;
    /** Lo que crecen con el ratón encima, como en Android. */
    private static final float HOVERED = 1.1f;
    private static final int DOWN_MS = 190;
    private static final int UP_MS = 460;
    private static final float LOOSE = 0.5f;

    private final Map<Drawable, Sink> sinks = new WeakHashMap<>();
    private final Set<View> folders = Collections.newSetFromMap(new WeakHashMap<>());
    private final Matrix matrix = new Matrix();
    private Bundle settings = Bundle.EMPTY;
    private boolean broken;

    private Field animates;
    private Field pressed;
    private Field hovered;
    private Field hovers;
    private Field scale;
    private Field animation;
    private Field folderBack;
    private Field folderName;
    private Method folderShape;
    private Field shapeBounds;

    void install(ClassLoader loader) {
        Class<?> icon = XposedHelpers.findClass(LAUNCHER + "icons.FastBitmapDrawable", loader);
        animates = XposedHelpers.findField(icon, "isAnimationEnabled");
        pressed = XposedHelpers.findField(icon, "isPressed");
        hovered = XposedHelpers.findField(icon, "isHovered");
        hovers = XposedHelpers.findField(icon, "hoverScaleEnabledForDisplay");
        scale = XposedHelpers.findField(icon, "scale");
        animation = XposedHelpers.findField(icon, "scaleAnimation");

        XposedHelpers.findAndHookMethod(icon, "onStateChange", int[].class, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                if (!isOn()) return;
                guard(() -> {
                    if (press((Drawable) param.thisObject, (int[]) param.args[0])) param.setResult(true);
                });
            }
        });
        Main.onSettingsChanged(() -> guard(this::apply));
        try {
            sinkFolders(loader);
        } catch (Throwable t) {
            Main.log("icon press without: folders", t);
        }
    }

    private void sinkFolders(ClassLoader loader) {
        Class<?> folder = XposedHelpers.findClass(LAUNCHER + "folder.FolderIcon", loader);
        Class<?> back = XposedHelpers.findClass(LAUNCHER + "folder.PreviewBackground", loader);
        folderBack = XposedHelpers.findField(folder, "mBackground");
        folderName = XposedHelpers.findField(folder, "mFolderName");
        folderShape = XposedHelpers.findMethodExact(back, "getClipPath");
        shapeBounds = XposedHelpers.findField(
                XposedHelpers.findClass(LAUNCHER + "graphics.PathWrapper", loader), "bounds");
        XposedBridge.hookAllConstructors(folder, new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                guard(() -> {
                    View view = (View) param.thisObject;
                    // Un constructor llama a otro.
                    if (folders.add(view) && isOn()) view.setStateListAnimator(states());
                });
            }
        });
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
            Main.log("the icon press has failed and is Android's again", t);
            try {
                apply();
            } catch (Throwable ignored) {
                // Ya se ha registrado el fallo original.
            }
        }
    }

    private boolean isOn() {
        return !broken && Prefs.DESK_ENABLED.get(settings) && Prefs.DESK_PRESS.get(settings);
    }

    private void apply() {
        settings = Main.prefs();
        for (View folder : List.copyOf(folders)) {
            boolean armed = folder.getStateListAnimator() != null;
            if (armed == isOn()) continue;
            folder.setStateListAnimator(isOn() ? states() : null);
            if (!isOn() && folder.getTag(KEY) instanceof Glide glide) glide.set(1f);
        }
    }

    private void go(Glide glide, float target) {
        Motion motion = Prefs.MOTION.get(settings);
        glide.bounceTo(target, (target < 1f ? DOWN_MS : UP_MS) * motion.pace(),
                target < 1f ? 1f : motion.damping(LOOSE));
    }

    // --- iconos ---

    /** @return si se encarga de esto; si no, Android */
    private boolean press(Drawable icon, int[] state) throws ReflectiveOperationException {
        boolean down = false;
        boolean over = false;
        for (int one : state) {
            down |= one == android.R.attr.state_pressed;
            over |= one == android.R.attr.state_hovered;
        }
        if (!animates.getBoolean(icon) || pressed.getBoolean(icon) == down) return false;
        over &= hovers.getBoolean(icon);
        Sink sink = sinks.get(icon);
        if (sink == null) sinks.put(icon, sink = new Sink(icon));
        sink.take(icon);
        pressed.setBoolean(icon, down);
        hovered.setBoolean(icon, over);
        float target = down ? SUNK : over ? HOVERED : 1f;
        if (icon.isVisible()) go(sink.size, target);
        else sink.size.set(target);
        return true;
    }

    /** Lo hundido que está un icono. No lo retiene: los iconos van y vienen. */
    private final class Sink {
        final Glide size = new Glide(() -> guard(this::show), 1f / 500);
        private final WeakReference<Drawable> icon;
        /**
         * No llega a empezar: con ella puesta el launcher sabe que el icono no mide lo normal, y al cogerlo
         * para arrastrarlo sale de ahí. Y si la cambia es que ha decidido otra cosa.
         */
        private final ObjectAnimator mark = new ObjectAnimator();

        Sink(Drawable icon) {
            this.icon = new WeakReference<>(icon);
        }

        void take(Drawable icon) throws ReflectiveOperationException {
            Object running = animation.get(icon);
            if (running == mark) return;
            if (running != null) ((ObjectAnimator) running).cancel();
            animation.set(icon, mark);
            size.set(scale.getFloat(icon));
        }

        private void show() throws ReflectiveOperationException {
            Drawable icon = this.icon.get();
            if (icon == null || animation.get(icon) != mark) {
                size.stop();
                return;
            }
            scale.setFloat(icon, size.get());
            icon.invalidateSelf();
        }
    }

    // --- carpetas ---

    private StateListAnimator states() {
        StateListAnimator states = new StateListAnimator();
        states.addState(new int[] {android.R.attr.state_pressed}, turn(SUNK));
        states.addState(new int[0], turn(1f));
        return states;
    }

    /** No anima nada: avisa de que ha cambiado, y el muelle hace el resto sin perder la velocidad. */
    private ObjectAnimator turn(float target) {
        return ObjectAnimator.ofFloat(null, new FloatProperty<View>("sink") {
            @Override
            public void setValue(View folder, float value) {
                if (value == target) guard(() -> press(folder, target));
            }

            @Override
            public Float get(View folder) {
                return target;
            }
        }, target).setDuration(0);
    }

    private void press(View folder, float target) {
        Glide size = (Glide) folder.getTag(KEY);
        if (size == null) {
            if (target == 1f) return;
            WeakReference<View> weak = new WeakReference<>(folder);
            size = new Glide(() -> guard(() -> show(weak.get())), 1f / 500);
            size.set(1f);
            folder.setTag(KEY, size);
        }
        go(size, target);
    }

    /** Se hunde lo de arriba; el nombre se queda como estaba. */
    private void show(View folder) throws ReflectiveOperationException {
        if (folder == null || !(folder.getTag(KEY) instanceof Glide size)) return;
        View name = (View) folderName.get(folder);
        if (size.get() == 1f && !size.isMoving()) {
            folder.setAnimationMatrix(null);
            if (name != null) name.setAnimationMatrix(null);
            return;
        }
        Object shape = folderShape.invoke(folderBack.get(folder));
        RectF bounds = shape == null ? null : (RectF) shapeBounds.get(shape);
        float x = folder.getWidth() / 2f;
        // Sin saber su forma, por encima del nombre.
        float y = bounds != null && !bounds.isEmpty() ? bounds.centerY()
                : (name != null && name.getPaddingTop() == 0 ? name.getTop() : folder.getHeight()) / 2f;
        if (bounds != null && !bounds.isEmpty()) x = bounds.centerX();
        float now = size.get();
        matrix.setScale(now, now, x, y);
        folder.setAnimationMatrix(matrix);
        if (name == null) return;
        matrix.setScale(1f / now, 1f / now, x - name.getLeft(), y - name.getTop());
        name.setAnimationMatrix(matrix);
    }
}
