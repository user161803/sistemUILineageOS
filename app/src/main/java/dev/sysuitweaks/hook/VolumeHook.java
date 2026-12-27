package dev.sysuitweaks.hook;

import android.app.ActivityManager;
import android.app.AndroidAppHelper;
import android.content.Context;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Region;
import android.graphics.drawable.Drawable;
import android.hardware.display.DisplayManager;
import android.media.AudioManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.SparseArray;
import android.view.AttachedSurfaceControl;
import android.view.Display;
import android.view.DisplayCutout;
import android.view.Gravity;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityManager;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import dev.sysuitweaks.Prefs;
import dev.sysuitweaks.pill.Loudness;
import dev.sysuitweaks.pill.VolumeView;

/**
 * Enseña el volumen al lado de los botones en vez de en el panel de Android. SystemUI pide el panel
 * desde un solo sitio, y ahí se decide quién lo enseña: si aquí no se puede, Android, como siempre. Los
 * avisos de que está demasiado alto van por otro camino y no se tocan.
 */
final class VolumeHook {
    private static final String CONTROLLER = "com.android.systemui.volume.VolumeDialogControllerImpl";
    /** WindowManager.LayoutParams.TYPE_VOLUME_OVERLAY: por encima del bloqueo y del panel. */
    private static final int ABOVE_ALL = 2020;
    /** AudioManager.STREAM_BLUETOOTH_SCO, STREAM_ASSISTANT y desde dónde numera los de otros aparatos. */
    private static final int BLUETOOTH_CALL = 6;
    private static final int ASSISTANT = 11;
    private static final int REMOTE = 100;
    private static final List<Integer> USUAL = List.of(AudioManager.STREAM_MUSIC,
            AudioManager.STREAM_RING, AudioManager.STREAM_NOTIFICATION, AudioManager.STREAM_ALARM);

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Map<String, Drawable> icons = new HashMap<>();
    private volatile Bundle settings = Bundle.EMPTY;
    private volatile Object controller;
    private volatile boolean broken;
    private volatile Context context;
    private volatile VolumeView view;
    private boolean visible;

    void install(ClassLoader loader) {
        Class<?> type = XposedHelpers.findClass(CONTROLLER, loader);
        // Si falta algo de lo que se le va a pedir, mejor no quitar el panel.
        for (String method : new String[] {
                "setStreamVolume", "setActiveStream", "setRingerMode", "notifyVisible", "userActivity"}) {
            if (Arrays.stream(type.getMethods()).noneMatch(m -> m.getName().equals(method))) {
                throw new NoSuchMethodError(CONTROLLER + "." + method);
            }
        }
        XposedHelpers.findField(type, "mState");
        XposedBridge.hookAllConstructors(type, new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                controller = param.thisObject;
            }
        });
        String callbacks = CONTROLLER + "$C";
        IslandHook.hook(loader, callbacks, "onStateChanged", 1, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                if (view == null || broken) return;
                try {
                    Loudness.Mix mix = read(param.args[0]);
                    handler.post(() -> guard(() -> {
                        if (view != null && mix != null) view.update(mix);
                    }));
                } catch (Throwable t) {
                    fail(t);
                }
            }
        });
        IslandHook.hook(loader, callbacks, "onDismissRequested", 1, hides(VolumeView::hide));
        IslandHook.hook(loader, callbacks, "onScreenOff", 0, hides(VolumeView::vanish));
        IslandHook.hook(loader, callbacks, "onShowRequested", 3, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                if (broken) return;
                try {
                    if (takes((boolean) param.args[1], (int) param.args[2])) param.setResult(null);
                } catch (Throwable t) {
                    fail(t);
                }
            }
        });
        Main.onSettingsChanged(() -> guard(this::apply));
        Main.onCoverChanged(() -> guard(() -> {
            if (view != null) view.recolor();
        }));
    }

    private XC_MethodHook hides(Consumer<VolumeView> how) {
        return new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                handler.post(() -> guard(() -> {
                    if (view != null) how.accept(view);
                }));
            }
        };
    }

    /**
     * Llega en el hilo de SystemUI para el volumen. Ante la duda, false: que lo enseñe Android.
     *
     * @param lockTask si hay una app fijada, que limita lo que se puede hacer
     */
    private boolean takes(boolean locked, int lockTask) {
        Object source = controller;
        if (view == null || source == null || lockTask != ActivityManager.LOCK_TASK_MODE_NONE
                || !Prefs.VOLUME_ENABLED.get(settings)
                || locked && !Prefs.VOLUME_LOCKED.get(settings)
                // El de Android está pensado para usarlo sin ver.
                || context.getSystemService(AccessibilityManager.class).isTouchExplorationEnabled()) {
            return false;
        }
        Loudness.Mix mix = read(XposedHelpers.getObjectField(source, "mState"));
        if (mix == null) return false;
        handler.post(() -> guard(() -> {
            if (view == null) return;
            place(view, false);
            view.show(mix);
        }));
        return true;
    }

    /** Junto a los botones; tumbado ya no están a ese lado, y va al centro y lejos de la cámara. */
    private void place(VolumeView view, boolean first) {
        WindowManager manager = context.getSystemService(WindowManager.class);
        Display display = context.getSystemService(DisplayManager.class)
                .getDisplay(Display.DEFAULT_DISPLAY);
        Rect screen = manager.getMaximumWindowMetrics().getBounds();
        DisplayCutout cutout = display.getCutout();
        boolean upright = screen.height() >= screen.width();
        boolean right = Prefs.VOLUME_SIDE.get(settings) == VolumeView.Side.RIGHT;
        if (cutout != null && (right ? cutout.getSafeInsetRight() : cutout.getSafeInsetLeft()) > 0) {
            right = !right;
        }
        int height = VolumeView.height(context, settings);
        int top = VolumeView.top(context, settings, screen.height(),
                upright ? Prefs.VOLUME_HEIGHT.percent(settings) : 0.5f);
        int gravity = Gravity.TOP | (right ? Gravity.RIGHT : Gravity.LEFT);
        WindowManager.LayoutParams params = first ? window()
                : (WindowManager.LayoutParams) view.getLayoutParams();
        if (!first && params.y == top && params.height == height && params.gravity == gravity) return;
        params.y = top;
        params.height = height;
        params.gravity = gravity;
        view.setSide(right ? VolumeView.Side.RIGHT : VolumeView.Side.LEFT);
        if (first) manager.addView(view, params); else manager.updateViewLayout(view, params);
    }

    /** Pequeña y a un lado: deja pasar los toques de alrededor y no quita el foco a nadie. */
    private WindowManager.LayoutParams window() {
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                Math.round(VolumeView.WIDTH_DP * context.getResources().getDisplayMetrics().density),
                0, ABOVE_ALL,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                        | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT);
        params.setTitle("SysuiTweaksVolume");
        params.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING;
        params.setFitInsetsTypes(0);
        params.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        return params;
    }

    /** @return null si no se sabe cuál se está moviendo */
    private Loudness.Mix read(Object state) {
        SparseArray<?> states = (SparseArray<?>) XposedHelpers.getObjectField(state, "states");
        int active = XposedHelpers.getIntField(state, "activeStream");
        if (active < 0) active = AudioManager.STREAM_MUSIC;
        List<Integer> streams = new ArrayList<>(USUAL);
        if (!streams.contains(active)) streams.add(0, active);
        List<Loudness> all = new ArrayList<>();
        Loudness main = null;
        for (int stream : streams) {
            Object one = states.get(stream);
            if (one == null) continue;
            Loudness found = read(stream, one);
            all.add(found);
            if (stream == active) main = found;
        }
        return main == null ? null : new Loudness.Mix(main, List.copyOf(all),
                XposedHelpers.getIntField(state, "ringerModeInternal"));
    }

    private Loudness read(int stream, Object state) {
        boolean muted = XposedHelpers.getBooleanField(state, "muted");
        boolean wireless = XposedHelpers.getBooleanField(state, "routedToBluetooth");
        String elsewhere = (String) XposedHelpers.getObjectField(state, "remoteLabel");
        String name = switch (stream) {
            case AudioManager.STREAM_MUSIC -> "Media";
            case AudioManager.STREAM_RING -> "Ring";
            case AudioManager.STREAM_NOTIFICATION -> "Notifications";
            case AudioManager.STREAM_ALARM -> "Alarms";
            case AudioManager.STREAM_VOICE_CALL, BLUETOOTH_CALL -> "Call";
            case AudioManager.STREAM_ACCESSIBILITY -> "Accessibility";
            case ASSISTANT -> "Assistant";
            default -> stream >= REMOTE && elsewhere != null && !elsewhere.isEmpty()
                    ? elsewhere : "Volume";
        };
        String icon = switch (stream) {
            case AudioManager.STREAM_MUSIC -> wireless ? "ic_volume_media_bt" : null;
            case AudioManager.STREAM_RING -> muted ? "ic_volume_ringer_mute" : "ic_volume_ringer";
            case AudioManager.STREAM_NOTIFICATION -> "ic_notifications_active";
            case AudioManager.STREAM_ALARM -> "ic_volume_alarm";
            case AudioManager.STREAM_VOICE_CALL -> "ic_phone_expressive";
            case BLUETOOTH_CALL -> "ic_volume_bt_sco";
            case AudioManager.STREAM_ACCESSIBILITY -> "ic_volume_accessibility";
            default -> stream >= REMOTE ? "ic_volume_remote" : null;
        };
        return new Loudness(stream, name, icon == null ? null : icon(icon),
                muted ? 0 : XposedHelpers.getIntField(state, "level"),
                XposedHelpers.getIntField(state, "levelMin"),
                XposedHelpers.getIntField(state, "levelMax"));
    }

    private synchronized Drawable icon(String name) {
        return icons.computeIfAbsent(name, missing -> SystemIcons.own(context, missing));
    }

    private void fail(Throwable t) {
        broken = true;
        Main.log("the volume goes back to Android", t);
        handler.post(() -> {
            try {
                remove();
            } catch (Throwable ignored) {
                // Ya se ha registrado el fallo original.
            }
        });
    }

    /** Un fallo aquí devuelve el panel de Android; nunca debe tumbar SystemUI. */
    private void guard(Runnable action) {
        if (broken) return;
        try {
            action.run();
        } catch (Throwable t) {
            fail(t);
        }
    }

    private void apply() {
        settings = Main.prefs();
        if (!Prefs.VOLUME_ENABLED.get(settings)) {
            remove();
            return;
        }
        if (view == null) add();
        view.setSettings(settings);
        place(view, false);
    }

    private void add() {
        context = AndroidAppHelper.currentApplication();
        VolumeView next = new VolumeView(context, new VolumeView.Listener() {
            @Override
            public void onLevel(Loudness what, int level) {
                guard(() -> {
                    XposedHelpers.callMethod(controller, "setActiveStream", what.stream(), false);
                    XposedHelpers.callMethod(
                            controller, "setStreamVolume", what.stream(), level, false);
                });
            }

            @Override
            public void onRinger(int mode) {
                guard(() -> ringer(mode));
            }

            @Override
            public void onTouch() {
                guard(() -> XposedHelpers.callMethod(controller, "userActivity"));
            }

            @Override
            public void onSpace(Region region) {
                guard(() -> claim(region));
            }

            @Override
            public int patience(int millis) {
                return context.getSystemService(AccessibilityManager.class)
                        .getRecommendedTimeoutMillis(millis, AccessibilityManager.FLAG_CONTENT_TEXT
                                | AccessibilityManager.FLAG_CONTENT_CONTROLS);
            }
        });
        next.setSettings(settings);
        place(next, true);
        view = next;
    }

    private void ringer(int mode) {
        XposedHelpers.callMethod(controller, "setRingerMode", mode, false);
        if (mode != AudioManager.RINGER_MODE_NORMAL) return;
        // Que suene de verdad, como hace el panel de Android.
        Object states = XposedHelpers.getObjectField(
                XposedHelpers.getObjectField(controller, "mState"), "states");
        Object ring = ((SparseArray<?>) states).get(AudioManager.STREAM_RING);
        if (ring == null || XposedHelpers.getIntField(ring, "level") > 0) return;
        XposedHelpers.callMethod(
                controller, "setStreamVolume", AudioManager.STREAM_RING, 1, false);
    }

    private void remove() {
        if (view == null) return;
        VolumeView old = view;
        view = null;
        context.getSystemService(WindowManager.class).removeViewImmediate(old);
        tell(false);
    }

    private void claim(Region region) {
        if (view == null) return;
        AttachedSurfaceControl surface = view.getRootSurfaceControl();
        if (surface != null) surface.setTouchableRegion(region);
        tell(view.isOut());
    }

    /** Android trata distinto los botones según se esté viendo el volumen o no. */
    private void tell(boolean shown) {
        if (visible == shown || controller == null) return;
        visible = shown;
        XposedHelpers.callMethod(controller, "notifyVisible", shown);
    }
}
