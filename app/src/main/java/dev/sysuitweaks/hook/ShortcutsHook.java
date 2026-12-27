package dev.sysuitweaks.hook;

import android.app.AndroidAppHelper;
import android.graphics.Color;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.ImageView;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import dev.sysuitweaks.Prefs;
import dev.sysuitweaks.pill.PillView;
import dev.sysuitweaks.pill.Scenery;
import dev.sysuitweaks.pill.Shortcut;

/**
 * Los dos accesos directos del bloqueo, con el material de la píldora. Son vistas normales de
 * keyguard_root_view, y SystemUI solo les cambia el icono, el estado y la transparencia.
 */
final class ShortcutsHook implements ViewTreeObserver.OnPreDrawListener {
    private static final String WINDOW = "com.android.systemui.shade.NotificationShadeWindowView";
    private static final String TOUCH =
            "com.android.systemui.keyguard.ui.binder.KeyguardQuickAffordanceOnTouchListener";
    private static final String[] NAMES = {"start_button", "end_button"};

    private final Shortcut[] shortcuts = new Shortcut[NAMES.length];
    private ViewGroup root;
    private WallpaperReader wallpaper;
    /** Lo que hay detrás de todo, o null si no se sabe. */
    private Scenery scenery;
    private Bundle settings = Bundle.EMPTY;
    private boolean following;
    private boolean broken;

    void install(ClassLoader loader) {
        XposedHelpers.findAndHookMethod(WINDOW, loader, "onAttachedToWindow", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                View window = (View) param.thisObject;
                window.post(() -> guard(() -> attach(window)));
            }
        });
        Main.onSettingsChanged(() -> guard(this::apply));
        Main.onCoverChanged(() -> guard(() -> {
            for (Shortcut shortcut : shortcuts) if (shortcut != null) shortcut.recolor();
        }));
        try {
            keepSize(loader);
        } catch (Throwable t) {
            Main.log("shortcuts without: growing in our own way", t);
        }
    }

    /** Al mantenerlos pulsados, Android los agranda la mitad y se echarían encima de la píldora. */
    private void keepSize(ClassLoader loader) {
        Class<?> type = XposedHelpers.findClass(TOUCH, loader);
        if (XposedBridge.hookAllMethods(type, "onTouch", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                View view = (View) param.args[0];
                if (((MotionEvent) param.args[1]).getActionMasked() != MotionEvent.ACTION_DOWN
                        || !isOurs(view)) return;
                guard(() -> {
                    view.animate().cancel();
                    view.setScaleX(1f);
                    view.setScaleY(1f);
                });
            }
        }).isEmpty()) throw new NoSuchMethodError(TOUCH + ".onTouch");
    }

    private boolean isOurs(View view) {
        for (Shortcut shortcut : shortcuts) {
            if (shortcut != null && shortcut.view() == view) return true;
        }
        return false;
    }

    /** Un fallo aquí devuelve los de Android; nunca debe tumbar SystemUI. */
    private void guard(Runnable action) {
        if (broken) return;
        try {
            action.run();
        } catch (Throwable t) {
            broken = true;
            Main.log("the shortcuts have failed and are Android's again", t);
            try {
                remove();
            } catch (Throwable ignored) {
                // Ya se ha registrado el fallo original.
            }
        }
    }

    private void attach(View window) {
        ViewGroup found = window.findViewById(PillHook.id(window, "keyguard_root_view"));
        if (found == null) throw new IllegalStateException("keyguard_root_view is missing");
        if (found == root) return;
        remove();
        root = found;
        apply();
    }

    private void apply() {
        settings = Main.prefs();
        if (root == null) return;
        if (!Prefs.SHORTCUTS_ENABLED.get(settings)) {
            remove();
            return;
        }
        if (!following) {
            following = true;
            root.getViewTreeObserver().addOnPreDrawListener(this);
            wallpaper = new WallpaperReader(AndroidAppHelper.currentApplication(), next -> guard(() -> {
                scenery = next;
                for (Shortcut shortcut : shortcuts) if (shortcut != null) shortcut.setScenery(next);
            }));
        }
        for (Shortcut shortcut : shortcuts) if (shortcut != null) shortcut.dress(settings);
        root.invalidate();
    }

    private void remove() {
        for (int i = 0; i < shortcuts.length; i++) {
            Shortcut old = shortcuts[i];
            shortcuts[i] = null;
            if (old != null) old.undress();
        }
        if (wallpaper != null) wallpaper.stop();
        wallpaper = null;
        scenery = null;
        if (following) root.getViewTreeObserver().removeOnPreDrawListener(this);
        // A la píldora también le hace falta.
        if (following && pill() == null) root.setClipChildren(true);
        following = false;
    }

    @Override
    public boolean onPreDraw() {
        guard(this::follow);
        return true;
    }

    private void follow() {
        if (!following) return;
        // Las sombras y la línea se salen de cada vista. La píldora vuelve a recortarlas al irse.
        if (root.getClipChildren()) root.setClipChildren(false);
        PillView pill = pill();
        int art = pill != null && pill.getVisibility() == View.VISIBLE ? pill.artColor() : Color.BLACK;
        for (int i = 0; i < shortcuts.length; i++) {
            find(i);
            if (shortcuts[i] != null) shortcuts[i].follow(art);
        }
    }

    /** SystemUI puede rehacerlos, p. ej. al girar o plegar. */
    private void find(int i) {
        Shortcut old = shortcuts[i];
        if (old != null && old.view().getParent() == root) return;
        shortcuts[i] = null;
        if (old != null) old.undress();
        if (!(root.findViewById(PillHook.id(root, NAMES[i])) instanceof ImageView view)) return;
        Shortcut next = new Shortcut(view);
        shortcuts[i] = next;
        next.setScenery(scenery);
        next.dress(settings);
    }

    private PillView pill() {
        for (int i = 0; i < root.getChildCount(); i++) {
            if (root.getChildAt(i) instanceof PillView pill) return pill;
        }
        return null;
    }
}
