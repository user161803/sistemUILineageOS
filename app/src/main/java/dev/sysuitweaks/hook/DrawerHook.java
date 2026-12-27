package dev.sysuitweaks.hook;

import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedHelpers;
import dev.sysuitweaks.Prefs;
import dev.sysuitweaks.pill.DrawerSheet;
import dev.sysuitweaks.pill.SearchField;

/**
 * El cajón de apps y su buscador. Lo que hay dentro, cómo se abre y lo que se desenfoca detrás es del
 * launcher: aquí se pinta el fondo que sube y el campo donde se escribe.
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
    private Field owner;
    private Field sheet;
    private Field search;

    void install(ClassLoader loader) {
        Class<?> drawer = XposedHelpers.findClass(DRAWER, loader);
        launcher = XposedHelpers.findClass("com.android.launcher3.Launcher", loader);
        isBlurred = XposedHelpers.findMethodExact(drawer, "isBackgroundBlurEnabled");
        redraw = XposedHelpers.findMethodExact(drawer, "invalidateHeader");
        owner = XposedHelpers.findField(drawer, "mActivityContext");
        sheet = XposedHelpers.findField(drawer, "mBottomSheetBackground");
        search = XposedHelpers.findField(drawer, "mSearchContainer");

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
    private final class Mine {
        private final ViewGroup drawer;
        private final View back;
        private final DrawerSheet card;
        /** Null si otro módulo ha puesto algo que no se escribe. */
        private final TextView field;
        private final SearchField around;
        private final List<Runnable> undo = new ArrayList<>();
        /** Lo que quedó puesto: otro módulo puede envolver el nuestro en uno suyo. */
        private Drawable kept;

        Mine(ViewGroup drawer) throws ReflectiveOperationException {
            this.drawer = drawer;
            back = (View) sheet.get(drawer);
            card = new DrawerSheet(drawer);
            field = search.get(drawer) instanceof TextView text ? text : null;
            around = field == null ? null : new SearchField(field);
        }

        void dress() {
            card.dress(settings);
            if (undo.isEmpty()) remember();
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
                    (boolean) isBlurred.invoke(drawer));
        }

        void undress() {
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
