package dev.sysuitweaks.hook;

import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.TextView;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedHelpers;
import dev.sysuitweaks.Prefs;
import dev.sysuitweaks.pill.DrawerSheet;
import dev.sysuitweaks.pill.SearchField;
import dev.sysuitweaks.pill.Wake;

/**
 * El cajón de apps y su buscador. Lo que hay dentro, cuándo se abre, hasta dónde ha subido y lo que se
 * desenfoca detrás es del launcher: aquí se pinta el fondo que sube y el campo donde se escribe, y lo de
 * dentro lo sigue como en un líquido.
 */
final class DrawerHook {
    private static final String DRAWER = "com.android.launcher3.allapps.ActivityAllAppsContainerView";
    /** Donde se guarda lo nuestro en cada vista; ninguno del launcher empieza así. */
    private static final int KEY = 0x5E000001;

    private final Set<View> drawers = Collections.newSetFromMap(new WeakHashMap<>());
    private Bundle settings = Bundle.EMPTY;
    private boolean broken;

    private Class<?> launcher;
    private Method isBlurred;
    private Method redraw;
    private Method list;
    private Field owner;
    private Field sheet;
    private Field search;
    private Field header;

    void install(ClassLoader loader) {
        Class<?> drawer = XposedHelpers.findClass(DRAWER, loader);
        launcher = XposedHelpers.findClass("com.android.launcher3.Launcher", loader);
        isBlurred = XposedHelpers.findMethodExact(drawer, "isBackgroundBlurEnabled");
        redraw = XposedHelpers.findMethodExact(drawer, "invalidateHeader");
        list = XposedHelpers.findMethodExact(drawer, "getActiveRecyclerView");
        owner = XposedHelpers.findField(drawer, "mActivityContext");
        sheet = XposedHelpers.findField(drawer, "mBottomSheetBackground");
        search = XposedHelpers.findField(drawer, "mSearchContainer");
        header = XposedHelpers.findField(drawer, "mHeader");

        XposedHelpers.findAndHookMethod(drawer, "onFinishInflate", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                guard(() -> {
                    ViewGroup view = (ViewGroup) param.thisObject;
                    // La barra de tareas tiene el suyo.
                    if (!launcher.isInstance(owner.get(view))) return;
                    drawers.add(view);
                    if (isOn()) dress(view);
                });
            }
        });
        XposedHelpers.findAndHookMethod(drawer, "drawOnScrimWithScaleAndBottomOffset",
                Canvas.class, float.class, int.class, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        if (broken || !(((View) param.thisObject).getTag(KEY) instanceof Mine mine)) {
                            return;
                        }
                        guard(() -> {
                            mine.draw((Canvas) param.args[0], (float) param.args[1],
                                    (int) param.args[2]);
                            param.setResult(null);
                        });
                    }
                });
        // El launcher repone el fondo del buscador cada vez que se desplaza la lista.
        XposedHelpers.findAndHookMethod(drawer, "updateHeaderScroll", int.class, new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                if (broken || !(((View) param.thisObject).getTag(KEY) instanceof Mine mine)) return;
                guard(mine::keepField);
            }
        });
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
            Main.log("the app drawer has failed and is Android's again", t);
            try {
                apply();
            } catch (Throwable ignored) {
                // Ya se ha registrado el fallo original.
            }
        }
    }

    private boolean isOn() {
        return !broken && Prefs.DRAWER_ENABLED.get(settings);
    }

    private void apply() throws ReflectiveOperationException {
        settings = Main.prefs();
        for (View drawer : List.copyOf(drawers)) {
            if (isOn()) {
                dress((ViewGroup) drawer);
            } else if (drawer.getTag(KEY) instanceof Mine mine) {
                drawer.setTag(KEY, null);
                mine.undress();
            }
            redraw.invoke(drawer);
        }
    }

    private void dress(ViewGroup drawer) throws ReflectiveOperationException {
        Mine mine = (Mine) drawer.getTag(KEY);
        if (mine == null) {
            mine = new Mine(drawer);
            drawer.setTag(KEY, mine);
        }
        mine.dress();
    }

    /** Lo que se le pone al de Android, y cómo se le quita. */
    private final class Mine implements ViewTreeObserver.OnPreDrawListener {
        private final ViewGroup drawer;
        private final View back;
        private final DrawerSheet card;
        /** Null si otro módulo ha puesto algo que no se escribe. */
        private final TextView field;
        private final SearchField around;
        private final Wake wake;
        /** Lo que está fuera de su sitio ahora mismo. */
        private final Set<View> carried = new HashSet<>();
        private final List<Runnable> undo = new ArrayList<>();
        /** Lo que quedó puesto: otro módulo puede envolver el nuestro en uno suyo. */
        private Drawable kept;

        Mine(ViewGroup drawer) throws ReflectiveOperationException {
            this.drawer = drawer;
            back = (View) sheet.get(drawer);
            card = new DrawerSheet(drawer);
            field = search.get(drawer) instanceof TextView text ? text : null;
            around = field == null ? null : new SearchField(field);
            wake = new Wake(drawer, 1f, () -> guard(() -> redraw.invoke(drawer)));
        }

        void dress() {
            card.dress(settings);
            wake.dress(settings, 1f);
            if (undo.isEmpty()) {
                remember();
                wake.place(((View) back.getParent()).getTranslationY());
                drawer.getViewTreeObserver().addOnPreDrawListener(this);
                undo.add(() -> drawer.getViewTreeObserver().removeOnPreDrawListener(this));
            }
            if (back instanceof ViewGroup group) {
                // De ahí se tira; es lo único que se ve en ella.
                for (int i = 0; i < group.getChildCount(); i++) {
                    View handle = group.getChildAt(i);
                    if (handle.getBackground() == null) continue;
                    handle.setBackgroundTintList(ColorStateList.valueOf(card.handle()));
                }
            }
            if (field == null) return;
            around.dress(settings, card.look());
            keepField();
        }

        private void remember() {
            if (back instanceof ViewGroup group) {
                for (int i = 0; i < group.getChildCount(); i++) {
                    View handle = group.getChildAt(i);
                    ColorStateList tint = handle.getBackgroundTintList();
                    undo.add(() -> handle.setBackgroundTintList(tint));
                }
            }
            if (field == null) return;
            Drawable stock = field.getBackground();
            ColorStateList text = field.getTextColors();
            ColorStateList hint = field.getHintTextColors();
            ColorStateList icon = field.getCompoundDrawableTintList();
            undo.add(() -> {
                field.setBackground(stock);
                field.setTextColor(text);
                field.setHintTextColor(hint);
                field.setCompoundDrawableTintList(icon);
            });
        }

        /** En cada desplazamiento de la lista: tiene que costar poco. */
        void keepField() {
            if (field == null || kept != null && field.getBackground() == kept) return;
            int stock = resource(field);
            field.setBackground(around);
            kept = field.getBackground();
            // Android no pone otra vez el que cree que ya está: así deja de rehacerlo cada vez.
            if (stock != 0) setResource(field, stock);
        }

        void draw(Canvas canvas, float scale, int below) throws ReflectiveOperationException {
            // Las mismas cuentas que él: al volver atrás, encoge hacia el centro.
            float less = 1f - scale;
            float side = less * back.getWidth() / 2f;
            float left = drawer.getLeft() + back.getLeft();
            float top = back.getTop() + ((View) back.getParent()).getTranslationY()
                    + less * (back.getHeight() - drawer.getHeight() / 2);
            card.draw(canvas, left + side, top, left + back.getWidth() - side, back.getBottom() + below,
                    wake.bend(), (boolean) isBlurred.invoke(drawer));
        }

        @Override
        public boolean onPreDraw() {
            guard(this::follow);
            return true;
        }

        /** En cada fotograma del launcher: si el cajón no se mueve, no hace nada. */
        private void follow() throws ReflectiveOperationException {
            float y = ((View) back.getParent()).getTranslationY();
            if (y != wake.at()) {
                // Fuera de la pantalla no hay nada que ver, y de golpe es que no lo ha movido nadie.
                boolean unseen = drawer.getTop() + back.getTop() + y >= drawer.getRootView().getHeight() - 2;
                if (unseen || Math.abs(y - wake.at()) > drawer.getHeight() / 2f) wake.place(y);
                else wake.follow(y);
            }
            if (!wake.isStill()) carry();
            else if (!carried.isEmpty()) release();
        }

        private void carry() throws ReflectiveOperationException {
            if (back instanceof ViewGroup group) {
                for (int i = 0; i < group.getChildCount(); i++) {
                    View handle = group.getChildAt(i);
                    if (handle.getBackground() == null) continue;
                    wake.carryHandle(handle);
                    carried.add(handle);
                }
            }
            carry(field, 0, 1f);
            carry((View) header.get(drawer), 0, 1f);
            if (!(list.invoke(drawer) instanceof ViewGroup apps)) return;
            int above = 0;
            for (View v = apps; v != drawer && v.getParent() instanceof View parent; v = parent) {
                above += v.getTop();
            }
            float top = 1f;
            for (int i = 0; i < apps.getChildCount(); i++) {
                top = Math.min(top, depth(apps.getChildAt(i), above));
            }
            for (int i = 0; i < apps.getChildCount(); i++) carry(apps.getChildAt(i), above, top);
        }

        private float depth(View view, int above) {
            return (above + view.getTop() + view.getHeight() / 2f) / drawer.getHeight();
        }

        /**
         * @param above lo que empieza por debajo del cajón aquello en lo que está
         * @param top la altura a partir de la cual puede subir
         */
        private void carry(View view, int above, float top) {
            if (view == null || view.getVisibility() != View.VISIBLE) return;
            float side = view.getWidth() > drawer.getWidth() / 2 ? 0f
                    : 2f * (view.getLeft() + view.getWidth() / 2f) / drawer.getWidth() - 1f;
            wake.carry(view, depth(view, above), top, side);
            carried.add(view);
        }

        private void release() {
            for (View view : carried) view.setAnimationMatrix(null);
            carried.clear();
        }

        void undress() {
            wake.place(wake.at());
            release();
            undo.forEach(Runnable::run);
            undo.clear();
            kept = null;
        }
    }

    private static int resource(View view) {
        try {
            return XposedHelpers.getIntField(view, "mBackgroundResource");
        } catch (Throwable e) {
            return 0; // Solo es más lento.
        }
    }

    private static void setResource(View view, int id) {
        try {
            XposedHelpers.setIntField(view, "mBackgroundResource", id);
        } catch (Throwable ignored) {
            // Solo es más lento.
        }
    }
}
