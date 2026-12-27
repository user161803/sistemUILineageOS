package dev.sysuitweaks.hook;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.RectF;
import android.graphics.Region;
import android.os.Bundle;
import android.view.Display;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;

import java.util.List;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import dev.sysuitweaks.pill.Happening;
import dev.sysuitweaks.pill.IslandView;
import dev.sysuitweaks.pill.PillView;

/**
 * La isla en el bloqueo. Solo enseña lo que allí no se ve en ningún otro sitio: la música ya tiene su
 * píldora, las notificaciones su burbuja y la carga su texto.
 *
 * La de siempre no vale, porque su ventana queda por debajo de la del bloqueo. Esta es una vista más de esa
 * ventana, la última: así está también por encima del PIN, y se va con ella al desbloquear o al abrir la
 * cámara.
 */
final class LockIsland implements ViewTreeObserver.OnPreDrawListener {
    private static final String WINDOW = "com.android.systemui.shade.NotificationShadeWindowView";
    private static final String STATUS_BAR =
            "com.android.systemui.statusbar.StatusBarStateControllerImpl";
    private static final String QUICK_SETTINGS =
            "com.android.systemui.shade.QuickSettingsControllerImpl";
    private static final int STATE_KEYGUARD = 1;

    interface Listener {
        void onDeed(Happening what, Happening.Deed deed);

        void onLevel(float level);
    }

    private final Listener listener;
    private Object statusBar;
    private Object quickSettings;
    private ViewGroup window;
    private Bundle settings = Bundle.EMPTY;
    private boolean wanted;
    private List<Happening> items = List.of();
    private Frame frame;
    private volatile IslandView island;
    private Gap gap;
    private Region touchable = new Region();
    private boolean broken;

    LockIsland(Listener listener) {
        this.listener = listener;
    }

    void install(ClassLoader loader) {
        Class<?> state = XposedHelpers.findClass(STATUS_BAR, loader);
        for (String field : new String[] {"mState", "mDozeAmount", "mDozeAmountTarget"}) {
            XposedHelpers.findField(state, field);
        }
        Class<?> panel = XposedHelpers.findClass(QUICK_SETTINGS, loader);
        for (String field : new String[] {
                "mExpansionHeight", "mMinExpansionHeight", "mTransitioningToFullShadeProgress"}) {
            XposedHelpers.findField(panel, field);
        }
        XposedBridge.hookAllConstructors(state, new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                statusBar = param.thisObject;
            }
        });
        XposedBridge.hookAllConstructors(panel, new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                quickSettings = param.thisObject;
            }
        });
        XposedHelpers.findAndHookMethod(WINDOW, loader, "onAttachedToWindow", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                ViewGroup found = (ViewGroup) param.thisObject;
                found.post(() -> guard(() -> attach(found)));
            }
        });
    }

    /** Un fallo aquí quita solo esta; la de siempre sigue. */
    private void guard(Runnable action) {
        if (broken) return;
        try {
            action.run();
        } catch (Throwable t) {
            broken = true;
            Main.log("the island on the lock screen has failed and is now off", t);
            try {
                remove();
            } catch (Throwable ignored) {
                // Ya se ha registrado el fallo original.
            }
        }
    }

    private void attach(ViewGroup found) {
        Display display = found.getDisplay();
        if (found == window || display == null
                || display.getDisplayId() != Display.DEFAULT_DISPLAY) return;
        remove();
        window = found;
        apply();
    }

    void setSettings(Bundle settings, boolean wanted) {
        this.settings = settings;
        this.wanted = wanted;
        guard(this::apply);
    }

    private void apply() {
        if (window == null || !wanted) {
            remove();
            return;
        }
        if (island == null) add();
        island.setSettings(settings);
        show();
    }

    void recolor() {
        guard(() -> {
            if (island != null) island.recolor();
        });
    }

    /** @param items de más a menos importante */
    void show(List<Happening> items) {
        this.items = items;
        guard(this::show);
    }

    /** Se puede preguntar desde cualquier hilo. */
    boolean isThere() {
        return island != null;
    }

    private void add() {
        Context context = window.getContext();
        ViewGroup in = window;
        gap = new Gap(() -> in.findViewById(PillHook.id(in, "keyguard_header")));
        island = new IslandView(context, new IslandView.Listener() {
            @Override
            public void onOpen(Happening what) {}

            @Override
            public void onDeed(Happening what, Happening.Deed deed) {
                listener.onDeed(what, deed);
            }

            @Override
            public void onLevel(float level) {
                listener.onLevel(level);
            }

            @Override
            public void onAction(PillView.Action action) {}

            @Override
            public void onSeek(long position) {}

            @Override
            public void onPull(MotionEvent event) {}

            @Override
            public void onSpace(Region region, int width) {
                touchable = region;
                gap.set(width);
            }

            @Override
            public void onScreenChange() {
                guard(LockIsland.this::show);
            }
        });
        frame = new Frame(context);
        int height = Math.round(
                IslandView.HEIGHT_DP * context.getResources().getDisplayMetrics().density);
        frame.addView(island, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, height, Gravity.TOP));
        window.addView(frame, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        window.getViewTreeObserver().addOnPreDrawListener(this);
    }

    private void remove() {
        if (island == null) return;
        Frame old = frame;
        frame = null;
        island = null;
        // Lo primero la vista: si algo de lo demás falla, que no se quede puesta.
        window.removeView(old);
        window.getViewTreeObserver().removeOnPreDrawListener(this);
        gap.set(0);
    }

    private void show() {
        if (island == null) return;
        follow();
        island.setItems(items);
    }

    @Override
    public boolean onPreDraw() {
        guard(this::follow);
        return true;
    }

    /** Se ajusta a cómo esté el bloqueo en este fotograma. */
    private void follow() {
        if (island == null || statusBar == null) return;
        // Al desbloquear, la de siempre ya ha crecido justo debajo: el relevo es de golpe y no se nota.
        boolean here = XposedHelpers.getIntField(statusBar, "mState") == STATE_KEYGUARD
                || ExitSession.isRunning();
        frame.setTransitionAlpha(here ? 1f : 0f);
        RectF camera = IslandHook.camera(window.getDisplay());
        if (!camera.isEmpty()) island.setHole(camera);
        island.setTucked(!here || !isAwake() || isPanelDown() || camera.isEmpty());
        gap.keep();
    }

    /** Se mete nada más empezar a dormirse, y sale cuando ya casi ha despertado. */
    private boolean isAwake() {
        return XposedHelpers.getFloatField(statusBar, "mDozeAmountTarget") == 0f
                && XposedHelpers.getFloatField(statusBar, "mDozeAmount") < 0.5f;
    }

    /** Si están bajando los ajustes rápidos o el panel, que ocupan su sitio. */
    private boolean isPanelDown() {
        return quickSettings != null
                && (XposedHelpers.getFloatField(quickSettings, "mExpansionHeight")
                        > XposedHelpers.getIntField(quickSettings, "mMinExpansionHeight")
                || XposedHelpers.getFloatField(quickSettings,
                        "mTransitioningToFullShadeProgress") > 0f);
    }

    /**
     * Comparte la ventana con el bloqueo: solo se queda con los toques que caen en la isla. La ocupa entera
     * para enterarse de los de fuera, que la recogen.
     */
    private final class Frame extends FrameLayout {
        Frame(Context context) {
            super(context);
        }

        @SuppressLint("ClickableViewAccessibility")
        @Override
        public boolean dispatchTouchEvent(MotionEvent event) {
            if (event.getActionMasked() != MotionEvent.ACTION_DOWN || island == null) {
                return super.dispatchTouchEvent(event);
            }
            if (!touchable.contains(Math.round(event.getX()), Math.round(event.getY()))) {
                island.setOpen(false);
                return false;
            }
            // Dentro de la tarjeta se desliza el brillo o se recoge: que no baje el panel.
            getParent().requestDisallowInterceptTouchEvent(island.isOpen());
            return super.dispatchTouchEvent(event);
        }
    }
}
