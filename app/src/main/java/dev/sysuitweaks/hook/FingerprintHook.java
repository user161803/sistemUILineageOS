package dev.sysuitweaks.hook;

import android.app.AndroidAppHelper;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;
import android.widget.ImageView;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import dev.sysuitweaks.Prefs;
import dev.sysuitweaks.pill.PillView;
import dev.sysuitweaks.pill.PrintView;
import dev.sysuitweaks.pill.Scenery;

/**
 * El icono de la huella: el del bloqueo y el que sale encima de las apps. El de Android sigue ahí, sin
 * dibujarse: dice qué toca enseñar, dónde y con cuánta fuerza. El sensor ni se toca.
 */
final class FingerprintHook {
    private static final String VIEW = "com.android.systemui.keyguard.ui.view.DeviceEntryIconView";
    private static final String STATUS_BAR = "com.android.systemui.statusbar.StatusBarStateControllerImpl";
    private static final String SENSOR = "com.android.systemui.biometrics.UdfpsController";
    private static final String MONITOR = "com.android.keyguard.KeyguardUpdateMonitor";
    private static final String FAILURES =
            "com.android.systemui.biometrics.AuthRippleController$keyguardUpdateMonitorCallback$1";
    private static final int STATE_KEYGUARD = 1;
    private static final float UNSEEN = 0.02f;

    /** Los que están en pantalla: casi siempre uno. */
    private final List<Mine> shown = new ArrayList<>();
    private final Looper main = Looper.getMainLooper();
    private Object statusBar;
    private Bundle settings = Bundle.EMPTY;
    private WallpaperReader wallpaper;
    /** Lo que hay detrás de todo, o null si no se sabe. */
    private Scenery scenery;
    private boolean broken;

    void install(ClassLoader loader) {
        Class<?> type = XposedHelpers.findClass(VIEW, loader);
        XposedHelpers.findField(type, "iconView");
        XposedHelpers.findField(type, "bgView");
        XposedBridge.hookAllConstructors(type, new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                guard(() -> new Mine((FrameLayout) param.thisObject));
            }
        });
        XposedBridge.hookAllConstructors(XposedHelpers.findClass(STATUS_BAR, loader), new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                statusBar = param.thisObject;
            }
        });
        Main.onSettingsChanged(() -> guard(this::apply));
        Main.onCoverChanged(() -> guard(() -> each(mine -> mine.print.recolor())));
        listen("knowing when the finger is on it", () -> {
            tell(XposedHelpers.findClass(SENSOR, loader), "onFingerDown", PrintView::press);
            tell(XposedHelpers.findClass(SENSOR, loader), "onFingerUp", PrintView::release);
        });
        listen("knowing when it matches", () -> tell(
                XposedHelpers.findClass(MONITOR, loader), "onFingerprintAuthenticated", PrintView::pass));
        listen("knowing when it doesn't match", () -> tell(
                XposedHelpers.findClass(FAILURES, loader), "onBiometricAuthFailed", PrintView::fail));
    }

    /** Sin esto se queda quieto, pero sigue valiendo. */
    private void listen(String what, Runnable hooks) {
        try {
            hooks.run();
        } catch (Throwable t) {
            Main.log("fingerprint icon without: " + what, t);
        }
    }

    private void tell(Class<?> type, String method, Consumer<PrintView> news) {
        if (XposedBridge.hookAllMethods(type, method, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                // La cara también falla por el mismo sitio.
                if (param.args.length > 0 && param.args[0] instanceof Enum<?> source
                        && !source.name().equals("FINGERPRINT")) return;
                Runnable tell = () -> guard(() -> each(mine -> {
                    if (mine.dressed && mine.seen) news.accept(mine.print);
                }));
                if (main.isCurrentThread()) tell.run(); else new Handler(main).post(tell);
            }
        }).isEmpty()) throw new NoSuchMethodError(type.getName() + "." + method);
    }

    /** Un fallo aquí devuelve el de Android: nunca debe impedir que se desbloquee. */
    private void guard(Runnable action) {
        if (broken) return;
        try {
            action.run();
        } catch (Throwable t) {
            broken = true;
            Main.log("the fingerprint icon has failed and is Android's again", t);
            try {
                each(Mine::undress);
                forget();
            } catch (Throwable ignored) {
                // Ya se ha registrado el fallo original.
            }
        }
    }

    private void each(Consumer<Mine> task) {
        // Copia: al desvestirse o al quitarla de la ventana cambia la lista.
        for (Mine mine : List.copyOf(shown)) task.accept(mine);
    }

    private boolean isOn() {
        return !broken && Prefs.PRINT_ENABLED.get(settings);
    }

    private void apply() {
        settings = Main.prefs();
        each(mine -> {
            if (isOn()) mine.dress();
            else mine.undress();
        });
        if (!isOn()) forget();
    }

    private void forget() {
        if (wallpaper != null) wallpaper.stop();
        wallpaper = null;
        scenery = null;
    }

    private void look() {
        if (wallpaper != null) return;
        wallpaper = new WallpaperReader(AndroidAppHelper.currentApplication(), next -> guard(() -> {
            scenery = next;
            each(mine -> mine.print.setScenery(mine.isLockScreen() ? next : null));
        }));
    }

    /** 0 despierto, 1 en la pantalla siempre activa. */
    private float dozeAmount() {
        if (statusBar == null || XposedHelpers.getIntField(statusBar, "mState") != STATE_KEYGUARD) return 0f;
        return XposedHelpers.getFloatField(statusBar, "mDozeAmount");
    }

    private final class Mine implements View.OnAttachStateChangeListener, ViewTreeObserver.OnPreDrawListener {
        final FrameLayout view;
        final PrintView print;
        private final ImageView icon;
        private final View background;
        private ViewTreeObserver observer;
        boolean dressed;
        boolean seen;
        private float doze;
        /** Si el que lo contiene recortaba lo que se sale, para dejarlo igual. */
        private boolean clipped;

        Mine(FrameLayout view) {
            this.view = view;
            icon = (ImageView) XposedHelpers.getObjectField(view, "iconView");
            background = (View) XposedHelpers.getObjectField(view, "bgView");
            print = new PrintView(view.getContext());
            view.addOnAttachStateChangeListener(this);
        }

        @Override
        public void onViewAttachedToWindow(View v) {
            guard(() -> {
                shown.add(this);
                if (isOn()) dress();
            });
        }

        @Override
        public void onViewDetachedFromWindow(View v) {
            guard(() -> {
                shown.remove(this);
                undress();
            });
        }

        /** El que sale encima de una app no tiene detrás el fondo de pantalla. */
        boolean isLockScreen() {
            return view.getId() == PillHook.id(view, "device_entry_icon_view");
        }

        void dress() {
            look();
            print.dress(settings, 1f);
            if (dressed) return;
            dressed = true;
            seen = false;
            print.setScenery(isLockScreen() ? scenery : null);
            // Por debajo del que recibe los toques, que es el último.
            view.addView(print, view.indexOfChild(icon) + 1, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
            view.setClipChildren(false);
            clipped = view.getParent() instanceof ViewGroup parent && parent.getClipChildren();
            observer = view.getViewTreeObserver();
            observer.addOnPreDrawListener(this);
            view.invalidate();
        }

        void undress() {
            if (!dressed) return;
            dressed = false;
            if (observer.isAlive()) observer.removeOnPreDrawListener(this);
            else view.getViewTreeObserver().removeOnPreDrawListener(this);
            print.rest();
            view.removeView(print);
            view.setClipChildren(true);
            if (clipped && view.getParent() instanceof ViewGroup parent && !hasPill(parent)) {
                parent.setClipChildren(true);
            }
            icon.setTransitionAlpha(1f);
            background.setTransitionAlpha(1f);
        }

        @Override
        public boolean onPreDraw() {
            guard(this::follow);
            return true;
        }

        private void follow() {
            if (!dressed) return;
            boolean visible = view.isShown() && view.getAlpha() > UNSEEN;
            float asleep = dozeAmount();
            PrintView.Figure figure = figure();
            if (!visible) {
                if (seen) print.rest();
                seen = false;
                doze = asleep;
                return;
            }
            // El anillo y lo que se hincha se salen de la vista.
            if (view.getParent() instanceof ViewGroup parent && parent.getClipChildren()) {
                parent.setClipChildren(false);
            }
            boolean always = Prefs.PRINT_AOD.get(settings);
            float mine = always ? 1f : 1f - asleep;
            print.setAlpha(mine);
            icon.setTransitionAlpha(1f - mine);
            background.setTransitionAlpha(Prefs.PRINT_DROP.get(settings) ? 0f : 1f);
            print.setIcon(icon.getLeft() + icon.getPaddingLeft(), icon.getTop() + icon.getPaddingTop(),
                    icon.getRight() - icon.getPaddingRight(), icon.getBottom() - icon.getPaddingBottom());
            if (!seen || print.figure() != figure) print.show(figure, !seen || asleep == 1f);
            if (!seen && asleep < 1f) print.enter(false);
            // Se despierta: ya estaba, así que solo se nota que ha vuelto.
            else if (seen && doze == 1f && asleep < 1f) print.enter(always);
            seen = true;
            doze = asleep;
            ColorStateList tint = icon.getImageTintList();
            print.follow(asleep, tint == null ? Color.WHITE : tint.getDefaultColor(), art());
        }

        /** Lo que Android enseñaría: lo lleva apuntado en el estado de su icono. */
        private PrintView.Figure figure() {
            for (int state : icon.getDrawableState()) {
                if (state == android.R.attr.state_first) return PrintView.Figure.LOCK;
                if (state == android.R.attr.state_middle) return PrintView.Figure.PRINT;
                if (state == android.R.attr.state_last) return PrintView.Figure.OPEN;
            }
            return PrintView.Figure.NONE;
        }

        private int art() {
            ViewParent parent = view.getParent();
            if (!(parent instanceof ViewGroup group)) return Color.BLACK;
            for (int i = 0; i < group.getChildCount(); i++) {
                if (group.getChildAt(i) instanceof PillView pill && pill.getVisibility() == View.VISIBLE) {
                    return pill.artColor();
                }
            }
            return Color.BLACK;
        }

        /** A ella también le hace falta que no se recorte. */
        private boolean hasPill(ViewGroup parent) {
            for (int i = 0; i < parent.getChildCount(); i++) {
                if (parent.getChildAt(i) instanceof PillView) return true;
            }
            return false;
        }
    }
}
