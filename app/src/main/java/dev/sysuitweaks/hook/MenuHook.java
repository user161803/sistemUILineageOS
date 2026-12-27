package dev.sysuitweaks.hook;

import android.animation.AnimatorSet;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.ViewTreeObserver;
import android.widget.ImageView;
import android.widget.TextView;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import dev.sysuitweaks.Prefs;
import dev.sysuitweaks.pill.MenuCard;

/**
 * El menú de mantener pulsado algo en el escritorio. Qué opciones hay, dónde sale y qué hace cada una es
 * del launcher: aquí se cambian los trozos de los que está hecho por una sola {@link MenuCard tarjeta}, y
 * la manera de abrirse.
 */
final class MenuHook {
    private static final String LAUNCHER = "com.android.launcher3.";
    /** Donde se guarda lo nuestro en cada vista; ninguno del launcher empieza así. */
    private static final int KEY = 0x5E000001;
    /** De qué tamaño es la gota al salir de algo más grande que un icono, p. ej. un widget. */
    private static final float DROP_DP = 52f;
    /** Un poco menos que el icono, que así la tapa. */
    private static final float SMALLER = 0.86f;

    private final Set<View> menus = Collections.newSetFromMap(new WeakHashMap<>());
    private Bundle settings = Bundle.EMPTY;
    private boolean broken;
    /** Si otro módulo vuelve a poner los fondos de Android. */
    private boolean contested;

    private Class<?> launcher;
    private Class<?> label;
    private Class<?> row;
    private Method isGroup;
    private Method locate;

    void install(ClassLoader loader) {
        Class<?> popup = XposedHelpers.findClass(LAUNCHER + "popup.ArrowPopup", loader);
        Class<?> menu = XposedHelpers.findClass(LAUNCHER + "popup.PopupContainer", loader);
        launcher = XposedHelpers.findClass(LAUNCHER + "Launcher", loader);
        label = XposedHelpers.findClass(LAUNCHER + "BubbleTextView", loader);
        row = XposedHelpers.findClass(LAUNCHER + "shortcuts.DeepShortcutView", loader);
        isGroup = XposedHelpers.findMethodExact(popup, "isShortcutContainer", View.class);
        locate = XposedHelpers.findMethodExact(popup, "getTargetObjectLocation", Rect.class);
        XposedHelpers.findField(popup, "mArrow");
        XposedHelpers.findField(popup, "mActivityContext");

        // Con ella acaba de prepararlo, y ya está todo dentro.
        if (XposedBridge.hookAllMethods(popup, "getOpenCloseAnimator",
                new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        if (!menu.isInstance(param.thisObject)) return;
                        ViewGroup view = (ViewGroup) param.thisObject;
                        boolean opening = (boolean) param.args[0];
                        guard(() -> {
                            AnimatorSet moves = opening ? opens(view) : closes(view);
                            if (moves != null) param.setResult(moves);
                        });
                    }
                }).isEmpty()) throw new NoSuchMethodError("getOpenCloseAnimator");
        Main.onSettingsChanged(() -> guard(this::apply));
    }

    private interface Step {
        void run() throws ReflectiveOperationException;
    }

    /** Un fallo aquí devuelve el de Android; nunca debe tumbar el launcher. */
    private void guard(Step step) {
        if (broken) return;
        try {
            step.run();
        } catch (Throwable t) {
            broken = true;
            Main.log("the long-press menu has failed and is Android's again", t);
            try {
                apply();
            } catch (Throwable ignored) {
                // Ya se ha registrado el fallo original.
            }
        }
    }

    private boolean isOn() {
        return !broken && Prefs.MENU_ENABLED.get(settings);
    }

    private void apply() {
        settings = Main.prefs();
        if (isOn()) return;
        for (View menu : List.copyOf(menus)) {
            if (menu.getTag(KEY) instanceof Open mine) mine.undress();
        }
    }

    private AnimatorSet opens(ViewGroup menu) throws ReflectiveOperationException {
        // La barra de tareas tiene los suyos, en su propia ventana.
        if (!isOn() || !launcher.isInstance(XposedHelpers.getObjectField(menu, "mActivityContext"))) {
            return null;
        }
        Open mine = new Open(menu);
        menu.setTag(KEY, mine);
        menus.add(menu);
        mine.dress();
        return alone(mine.card, true);
    }

    private AnimatorSet closes(ViewGroup menu) {
        return menu.getTag(KEY) instanceof Open mine && mine.dressed ? alone(mine.card, false) : null;
    }

    /** En un conjunto, como el de Android: luego le añade lo que mueve en el icono. */
    private static AnimatorSet alone(MenuCard card, boolean opening) {
        AnimatorSet all = new AnimatorSet();
        all.play(card.animator(opening));
        return all;
    }

    /** Lo que se le pone a uno de Android, y cómo se le quita. */
    private final class Open implements View.OnLayoutChangeListener, ViewTreeObserver.OnPreDrawListener,
            View.OnAttachStateChangeListener {
        final MenuCard card;
        private final ViewGroup menu;
        private final View arrow;
        /** Lo que se ha mantenido pulsado, medido desde donde está el menú. */
        private final Rect target = new Rect();
        /** Los trozos de los que está hecho, y las opciones. */
        private final List<View> pieces = new ArrayList<>();
        private final List<View> options = new ArrayList<>();
        private final List<Float> seams = new ArrayList<>();
        private final List<View> painted = new ArrayList<>();
        private final List<Runnable> undo = new ArrayList<>();
        boolean dressed;
        private ViewTreeObserver watched;

        Open(ViewGroup menu) {
            this.menu = menu;
            card = new MenuCard(menu);
            arrow = (View) XposedHelpers.getObjectField(menu, "mArrow");
        }

        /** Todo lo que obliga a medir otra vez, aquí: aún no se ha medido. */
        void dress() throws ReflectiveOperationException {
            dressed = true;
            locate.invoke(menu, target);
            card.dress(settings, Main.scenery());
            // Por debajo del icono que se tiene cogido, y con la sombra de lo que se pinta.
            float raised = menu.getElevation();
            Drawable back = menu.getBackground();
            ViewOutlineProvider outline = menu.getOutlineProvider();
            menu.setElevation(0f);
            menu.setOutlineProvider(null);
            menu.setBackground(card.back());
            undo.add(() -> {
                menu.setElevation(raised);
                menu.setOutlineProvider(outline);
                menu.setBackground(back);
            });
            int shown = arrow.getVisibility();
            undo.add(() -> arrow.setVisibility(shown));
            arrow.setVisibility(View.INVISIBLE);
            gather();
            clear();
            menu.addOnLayoutChangeListener(this);
            menu.addOnAttachStateChangeListener(this);
            watched = menu.getViewTreeObserver();
            watched.addOnPreDrawListener(this);
        }

        void undress() {
            if (!dressed) return;
            dressed = false;
            unwatch();
            menu.removeOnLayoutChangeListener(this);
            menu.removeOnAttachStateChangeListener(this);
            card.undress();
            Collections.reverse(undo);
            undo.forEach(Runnable::run);
            undo.clear();
            menu.invalidate();
        }

        @Override
        public void onLayoutChange(View view, int left, int top, int right, int bottom,
                int oldLeft, int oldTop, int oldRight, int oldBottom) {
            if (dressed) guard(this::lay);
        }

        /** Android ya ha decidido dónde va cada cosa, y aún no se ha dibujado. */
        private void lay() throws ReflectiveOperationException {
            if (menu.getWidth() == 0 || menu.getHeight() == 0) return;
            gather();
            clear();
            card.lay(from(), options, seams);
            for (View option : options) {
                if (painted.contains(option)) continue;
                painted.add(option);
                paint(option, false);
            }
        }

        private void gather() throws ReflectiveOperationException {
            pieces.clear();
            options.clear();
            seams.clear();
            gather(menu);
        }

        private void gather(ViewGroup group) throws ReflectiveOperationException {
            View last = null;
            for (int i = 0; i < group.getChildCount(); i++) {
                View child = group.getChildAt(i);
                if (child.getVisibility() != View.VISIBLE) continue;
                boolean inner = child instanceof ViewGroup && (boolean) isGroup.invoke(menu, child);
                if (inner) {
                    pieces.add(child);
                    gather((ViewGroup) child);
                } else if (row.isInstance(child) || child instanceof ImageView) {
                    pieces.add(child);
                    options.add(child);
                }
                if (group != menu) continue;
                if (last != null) seams.add((last.getBottom() + child.getTop()) / 2f);
                last = child;
            }
        }

        /** Quita los fondos de Android. */
        private void clear() {
            for (View piece : pieces) {
                // Las que son solo un icono llevan ahí lo que se ilumina al tocarlas.
                boolean bare = piece instanceof ImageView;
                Drawable back = piece.getBackground();
                if (bare ? painted.contains(piece) : back == null) continue;
                undo.add(() -> piece.setBackground(back));
                piece.setBackground(bare ? new ColorDrawable(Color.TRANSPARENT) : null);
            }
        }

        /** De dónde sale, medido desde el menú. */
        private RectF from() {
            float drop = DROP_DP * menu.getResources().getDisplayMetrics().density;
            float side = Math.min(target.width(), target.height());
            float x = target.exactCenterX();
            float y = target.exactCenterY();
            if (side > 1.6f * drop) {
                // De la parte que tiene más cerca.
                side = drop;
                float menuX = menu.getX() + menu.getWidth() / 2f;
                float menuY = menu.getY() + menu.getHeight() / 2f;
                x = Math.max(target.left + side / 2f, Math.min(target.right - side / 2f, menuX));
                y = Math.max(target.top + side / 2f, Math.min(target.bottom - side / 2f, menuY));
            }
            float half = SMALLER * side / 2f;
            x -= menu.getX();
            y -= menu.getY();
            return new RectF(x - half, y - half, x + half, y + half);
        }

        private void paint(View view, boolean inside) {
            if (label.isInstance(view)) {
                TextView text = (TextView) view;
                int color = XposedHelpers.getIntField(text, "mTextColor");
                Drawable touch = text.getBackground();
                undo.add(() -> {
                    text.setTextColor(color);
                    text.setBackground(touch);
                });
                text.setTextColor(card.ink());
                text.setBackground(card.touch());
            } else if (view instanceof ImageView image) {
                ColorStateList tint = image.getImageTintList();
                // Dentro de una opción, lo que la añade al escritorio; suelto, una opción sin nombre.
                undo.add(() -> image.setImageTintList(tint));
                image.setImageTintList(ColorStateList.valueOf(inside ? card.soft() : card.ink()));
                if (!inside) image.setBackground(card.touch());
            } else if (view instanceof ViewGroup group) {
                for (int i = 0; i < group.getChildCount(); i++) paint(group.getChildAt(i), true);
            } else if (view.getBackgroundTintList() != null) {
                // El icono de una app no lleva tinte, y se queda con sus colores.
                ColorStateList tint = view.getBackgroundTintList();
                undo.add(() -> view.setBackgroundTintList(tint));
                view.setBackgroundTintList(ColorStateList.valueOf(card.ink()));
            }
        }

        @Override
        public boolean onPreDraw() {
            if (dressed) guard(this::check);
            return true;
        }

        /** Que siga viéndose solo la nuestra. */
        private void check() {
            boolean back = arrow.getVisibility() == View.VISIBLE || menu.getElevation() != 0f;
            for (int i = 0; i < pieces.size() && !back; i++) {
                View piece = pieces.get(i);
                back = piece.getBackground() != null && !(piece instanceof ImageView);
            }
            if (!back) return;
            arrow.setVisibility(View.INVISIBLE);
            menu.setElevation(0f);
            clear();
            if (!contested) Main.log("menu: another module brings Android's back, hiding it");
            contested = true;
        }

        private void unwatch() {
            if (watched != null && watched.isAlive()) watched.removeOnPreDrawListener(this);
            watched = null;
        }

        @Override
        public void onViewAttachedToWindow(View view) {}

        @Override
        public void onViewDetachedFromWindow(View view) {
            unwatch();
        }
    }
}
