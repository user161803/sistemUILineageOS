package dev.sysuitweaks.hook;

import android.animation.AnimatorSet;
import android.app.AndroidAppHelper;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;
import android.widget.TextView;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedHelpers;
import dev.sysuitweaks.Prefs;
import dev.sysuitweaks.pill.PinDrops;
import dev.sysuitweaks.pill.PinKey;
import dev.sysuitweaks.pill.PinPad;
import dev.sysuitweaks.pill.Scenery;

/**
 * El teclado del PIN. Las teclas, lo que escriben y el desbloqueo son de Android; aquí no se lee nunca lo que
 * se escribe, solo cuántas cifras van. La salida la lleva {@link BouncerHook}.
 */
final class PinHook {
    private static final String GUARD = "com.android.keyguard.";
    private static final int KEY = 0x5E000003;

    private final Set<View> views = Collections.newSetFromMap(new WeakHashMap<>());
    private Bundle settings = Bundle.EMPTY;
    private WallpaperReader wallpaper;
    /** Lo que hay detrás de todo, o null si no se sabe. */
    private Scenery scenery;
    private boolean broken;

    private Class<?> digitKey;
    private Class<?> buttonKey;
    private Class<?> hinting;
    private Field grid;
    private Field entry;
    private Field shapes;
    private Field digitAnimator;
    private Field buttonAnimator;
    private Field expand;
    private Field contract;
    private Field shows;
    private Field digit;
    private Field letters;
    private Field typedHinting;
    private Field lengthHinting;
    private Field typed;
    private Field emptying;

    void install(ClassLoader loader) {
        Class<?> pin = XposedHelpers.findClass(GUARD + "KeyguardPINView", loader);
        Class<?> field = XposedHelpers.findClass(GUARD + "PasswordTextView", loader);
        Class<?> animator = XposedHelpers.findClass(GUARD + "NumPadAnimator", loader);
        Class<?> free = XposedHelpers.findClass(GUARD + "PinShapeNonHintingView", loader);
        hinting = XposedHelpers.findClass(GUARD + "PinShapeHintingView", loader);
        digitKey = XposedHelpers.findClass(GUARD + "NumPadKey", loader);
        grid = XposedHelpers.findField(pin, "mViews");
        entry = XposedHelpers.findField(pin, "mPasswordEntry");
        shapes = XposedHelpers.findField(field, "mPinShapeInput");
        digitAnimator = XposedHelpers.findField(digitKey, "mAnimator");
        buttonKey = XposedHelpers.findClass(GUARD + "NumPadButton", loader);
        buttonAnimator = XposedHelpers.findField(buttonKey, "mAnimator");
        expand = XposedHelpers.findField(animator, "mExpandAnimatorSet");
        contract = XposedHelpers.findField(animator, "mContractAnimatorSet");
        shows = XposedHelpers.findField(digitKey, "mAnimationsEnabled");
        digit = XposedHelpers.findField(digitKey, "mDigitText");
        letters = XposedHelpers.findField(digitKey, "mKlondikeText");
        typedHinting = XposedHelpers.findField(hinting, "mPosition");
        lengthHinting = XposedHelpers.findField(hinting, "mPinLength");
        typed = XposedHelpers.findField(free, "mPosition");
        emptying = XposedHelpers.findField(free, "mIsAnimatingReset");

        XposedHelpers.findAndHookMethod(pin, "startAppearAnimation", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                guard(() -> dress((ViewGroup) param.thisObject));
            }

            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                guard(() -> {
                    if (!(mine(param.thisObject) instanceof Mine mine) || !mine.dressed) return;
                    // Lo de la otra vez se fue sin que nadie lo viera.
                    mine.drops.clear();
                    mine.pad.enter();
                    mine.pad.follow();
                });
            }
        });
        Main.onSettingsChanged(() -> guard(this::apply));
        Main.onCoverChanged(() -> guard(() -> each(mine -> {
            mine.pad.recolor();
            mine.drops.dress(settings, 1f);
        })));
        try {
            shake(loader);
        } catch (Throwable t) {
            Main.log("PIN pad without: shaking when it's wrong", t);
        }
    }

    private void shake(ClassLoader loader) {
        XposedHelpers.findAndHookMethod(GUARD + "KeyguardPinBasedInputViewController", loader,
                "startErrorAnimation", new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        guard(() -> {
                            Object view = XposedHelpers.getObjectField(param.thisObject, "mView");
                            if (!(mine(view) instanceof Mine mine) || !mine.dressed) return;
                            mine.drops.fail();
                            // Android ya lo ha vaciado.
                            mine.type();
                        });
                    }
                });
    }

    private interface Step {
        void run() throws ReflectiveOperationException;
    }

    private interface Task {
        void run(Mine mine) throws ReflectiveOperationException;
    }

    /** Un fallo aquí devuelve el de Android: nunca debe impedir que se desbloquee. */
    private void guard(Step step) {
        if (broken) return;
        try {
            step.run();
        } catch (Throwable t) {
            broken = true;
            Main.log("the PIN pad has failed and is Android's again", t);
            try {
                apply();
            } catch (Throwable ignored) {
                // Ya se ha registrado el fallo original.
            }
        }
    }

    private static Object mine(Object view) {
        return ((View) view).getTag(KEY);
    }

    private void each(Task task) throws ReflectiveOperationException {
        for (View view : List.copyOf(views)) if (mine(view) instanceof Mine mine) task.run(mine);
    }

    private boolean isOn() {
        return !broken && Prefs.PIN_ENABLED.get(settings);
    }

    private void apply() throws ReflectiveOperationException {
        settings = Main.prefs();
        each(mine -> {
            if (isOn()) mine.dress();
            else mine.undress();
        });
        if (isOn() || wallpaper == null) return;
        wallpaper.stop();
        wallpaper = null;
        scenery = null;
    }

    private void dress(ViewGroup view) throws ReflectiveOperationException {
        if (!isOn()) return;
        if (wallpaper == null) {
            wallpaper = new WallpaperReader(AndroidAppHelper.currentApplication(), next -> guard(() -> {
                scenery = next;
                each(mine -> mine.pad.setScenery(next));
            }));
        }
        if (!(mine(view) instanceof Mine)) {
            view.setTag(KEY, new Mine(view));
            views.add(view);
        }
        ((Mine) mine(view)).dress();
    }

    /** Las animaciones que Android le pone a una tecla al tocarla, y por cuáles se cambian: por nada. */
    private final class Still {
        private final AnimatorSet nothing = new AnimatorSet();
        private final View key;
        private final Field from;
        private Object animator;
        private Object grows;
        private Object shrinks;

        Still(View key) {
            this.key = key;
            from = digitKey.isInstance(key) ? digitAnimator : buttonAnimator;
        }

        /** Las rehace al cambiar de tema. */
        void keep() throws ReflectiveOperationException {
            Object now = from.get(key);
            if (now == null || now == animator && expand.get(now) == nothing) return;
            animator = now;
            grows = expand.get(now);
            shrinks = contract.get(now);
            expand.set(now, nothing);
            contract.set(now, nothing);
        }

        void giveBack() throws ReflectiveOperationException {
            if (animator != null && expand.get(animator) == nothing) {
                expand.set(animator, grows);
                contract.set(animator, shrinks);
            }
            animator = null;
        }
    }

    /** Un teclado de Android, y lo que se le ha puesto. */
    private final class Mine implements ViewTreeObserver.OnPreDrawListener,
            View.OnAttachStateChangeListener {
        final PinPad pad;
        final PinDrops drops;
        boolean dressed;
        private final ViewGroup view;
        private final ViewGroup field;
        private final List<Still> stills = new ArrayList<>();
        private final List<ViewGroup> clipped = new ArrayList<>();
        /** Donde Android enseña lo que se lleva escrito. */
        private View stock;
        private ViewTreeObserver watched;

        Mine(ViewGroup view) throws ReflectiveOperationException {
            this.view = view;
            field = (ViewGroup) entry.get(view);
            List<PinKey> keys = new ArrayList<>();
            View[][] rows = (View[][]) grid.get(view);
            for (View[] row : rows) {
                // La primera es lo que se escribe y la última, la llamada de emergencia, con huecos.
                if (!isKeys(row)) continue;
                for (View one : row) {
                    boolean isDigit = digitKey.isInstance(one);
                    List<TextView> texts = isDigit
                            ? List.of((TextView) digit.get(one), (TextView) letters.get(one)) : List.of();
                    // Si Android esconde cuál se toca, aquí tampoco se ve.
                    keys.add(new PinKey(one, texts, () -> !isDigit || shows(one)));
                    stills.add(new Still(one));
                }
            }
            if (keys.isEmpty()) throw new IllegalStateException("no keys in the PIN pad");
            pad = new PinPad(keys, view.getResources().getDisplayMetrics().density);
            drops = new PinDrops(view.getContext());
        }

        private boolean isKeys(View[] row) {
            if (row.length != PinPad.COLUMNS) return false;
            for (View one : row) if (!digitKey.isInstance(one) && !buttonKey.isInstance(one)) return false;
            return true;
        }

        private boolean shows(View key) {
            try {
                return shows.getBoolean(key);
            } catch (IllegalAccessException e) {
                return false;
            }
        }

        void dress() throws ReflectiveOperationException {
            pad.setScenery(scenery);
            pad.dress(settings, 1f);
            drops.dress(settings, 1f);
            if (!dressed) {
                dressed = true;
                view.addOnAttachStateChangeListener(this);
                watch(view.isAttachedToWindow());
                // La sombra y lo que se hinchan se salen de cada una.
                for (Still still : stills) {
                    if (!(still.key.getParent() instanceof ViewGroup parent) || !parent.getClipChildren()) {
                        continue;
                    }
                    parent.setClipChildren(false);
                    clipped.add(parent);
                }
            }
            type();
            for (Still still : stills) still.keep();
        }

        void undress() throws ReflectiveOperationException {
            if (!dressed) return;
            dressed = false;
            view.removeOnAttachStateChangeListener(this);
            watch(false);
            for (Still still : stills) still.giveBack();
            pad.undress();
            for (ViewGroup parent : clipped) parent.setClipChildren(true);
            clipped.clear();
            showStock();
        }

        private void showStock() {
            if (stock != null) stock.setAlpha(1f);
            stock = null;
            drops.clear();
            if (drops.getParent() != null) field.removeView(drops);
        }

        /** Las cifras que van. Cuáles son, ni se mira. */
        private void type() throws ReflectiveOperationException {
            View now = (View) shapes.get(field);
            if (!Prefs.PIN_DROPS.get(settings) || now == null) {
                showStock();
                return;
            }
            if (now != stock) {
                if (stock != null) stock.setAlpha(1f);
                stock = now;
                now.setAlpha(0f);
            }
            if (drops.getParent() == null) {
                field.addView(drops, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            }
            boolean hints = hinting.isInstance(now);
            drops.setLength(hints ? lengthHinting.getInt(now) : 0);
            // Al vaciarse, Android las va quitando de una en una.
            drops.setCount(hints ? typedHinting.getInt(now)
                    : emptying.getBoolean(now) ? 0 : typed.getInt(now));
        }

        private void watch(boolean on) {
            if (watched != null && watched.isAlive()) watched.removeOnPreDrawListener(this);
            watched = on ? view.getViewTreeObserver() : null;
            if (on) watched.addOnPreDrawListener(this);
        }

        @Override
        public boolean onPreDraw() {
            guard(() -> {
                if (!dressed || !view.isShown()) return;
                for (Still still : stills) still.keep();
                pad.follow();
                type();
            });
            return true;
        }

        @Override
        public void onViewAttachedToWindow(View v) {
            watch(true);
        }

        @Override
        public void onViewDetachedFromWindow(View v) {
            watch(false);
            drops.clear();
        }
    }
}
