package dev.sysuitweaks.hook;

import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.TextView;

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
import dev.sysuitweaks.pill.FolderCard;
import dev.sysuitweaks.pill.FolderTile;

/**
 * Las carpetas del escritorio, con el material de la píldora. Qué hay dentro, dónde van y cómo se tocan es
 * del launcher, y también los muelles que las abren: aquí se cambia lo que se pinta debajo de los iconos y
 * el carácter de esos muelles.
 */
final class FolderHook {
    private static final String LAUNCHER = "com.android.launcher3.";
    /** Donde se guarda lo nuestro en cada vista; ninguno del launcher empieza así. */
    private static final int KEY = 0x5E000001;
    /** Un muelle que rebota menos que esto es un fundido. */
    private static final float BOUNCES = 0.85f;

    /** Las que dibujan una carpeta cerrada, y las abiertas. */
    private final Set<View> tiles = Collections.newSetFromMap(new WeakHashMap<>());
    private final Set<View> folders = Collections.newSetFromMap(new WeakHashMap<>());
    /** Los nombres que se han cambiado de color, con el que tenían: Android los usa en otras carpetas. */
    private final Map<View, Integer> labels = new WeakHashMap<>();
    private final HomeBlur blur = new HomeBlur();
    private final int[] spot = new int[2];
    private final RectF bounds = new RectF();
    private Bundle settings = Bundle.EMPTY;
    private boolean broken;
    /** Si otro módulo vuelve a enseñar el fondo de Android. */
    private boolean contested;
    /** Si la última cerrada la hemos pintado aquí. */
    private boolean done;
    /** Si se están creando los muelles de una carpeta, y cuáles. */
    private boolean tuning;
    private boolean opening;

    private Class<?> pages;
    private Class<?> label;
    private Method scrollForPage;
    private Method shapeNow;
    private Field iconView;
    private Field cellView;
    private Field shapePath;
    private Field shapeBounds;
    private Field shapeCorner;
    private Field back;
    private Field clip;
    private Field content;

    void install(ClassLoader loader) {
        Class<?> closed = XposedHelpers.findClass(LAUNCHER + "folder.PreviewBackground", loader);
        Class<?> open = XposedHelpers.findClass(LAUNCHER + "folder.Folder", loader);
        Class<?> shape = XposedHelpers.findClass(LAUNCHER + "graphics.PathWrapper", loader);
        pages = XposedHelpers.findClass(LAUNCHER + "PagedView", loader);
        label = XposedHelpers.findClass(LAUNCHER + "BubbleTextView", loader);
        scrollForPage = XposedHelpers.findMethodExact(pages, "getScrollForPage", int.class);
        shapeNow = XposedHelpers.findMethodExact(closed, "getClipPath");
        iconView = XposedHelpers.findField(closed, "mInvalidateDelegate");
        cellView = XposedHelpers.findField(closed, "mDrawingDelegate");
        shapePath = XposedHelpers.findField(shape, "path");
        shapeBounds = XposedHelpers.findField(shape, "bounds");
        shapeCorner = XposedHelpers.findField(shape, "cornerRadius");
        back = XposedHelpers.findField(open, "mBackground");
        clip = XposedHelpers.findField(open, "mClipPath");
        content = XposedHelpers.findField(open, "mContent");

        XposedHelpers.findAndHookMethod(closed, "drawBackground", Canvas.class, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                // Para enseñar una muestra del escritorio dibuja otro hilo.
                if (broken || !Looper.getMainLooper().isCurrentThread()) return;
                if (guard(() -> drawTile(param.thisObject, (Canvas) param.args[0])) && done) {
                    param.setResult(null);
                }
            }
        });
        XposedHelpers.findAndHookMethod(open, "animateOpen", List.class, int.class,
                new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        guard(() -> dress((ViewGroup) param.thisObject));
                    }

                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        guard(() -> opens((ViewGroup) param.thisObject));
                    }
                });
        XposedHelpers.findAndHookMethod(open, "dispatchDraw", Canvas.class, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                if (broken || !(((View) param.thisObject).getTag(KEY) instanceof Open mine)) return;
                guard(() -> mine.draw((Canvas) param.args[0]));
            }
        });
        Main.onSettingsChanged(() -> guard(this::apply));
        try {
            tune(loader);
        } catch (Throwable t) {
            Main.log("folders without: their own motion", t);
        }
        try {
            paintNewLabels(loader);
        } catch (Throwable t) {
            Main.log("folders without: the color of what's added to an open one", t);
        }
    }

    /** Los muelles los crea Android todos a la vez, con unos valores fijos. */
    private void tune(ClassLoader loader) {
        Class<?> maker = XposedHelpers.findClass(
                LAUNCHER + "folder.FolderAnimationSpringBuilderManager", loader);
        Class<?> spring = XposedHelpers.findClass(LAUNCHER + "anim.SpringAnimationBuilder", loader);
        Field stiffness = XposedHelpers.findField(spring, "mStiffness");
        Field damping = XposedHelpers.findField(spring, "mDampingRatio");
        XposedHelpers.findAndHookMethod(maker, "createAnimatorSet", boolean.class, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                tuning = isOn();
                opening = (boolean) param.args[0];
            }

            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                tuning = false;
            }
        });
        XposedHelpers.findAndHookMethod(spring, "computeParams", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                if (!tuning) return;
                guard(() -> {
                    Motion motion = Prefs.MOTION.get(settings);
                    Object one = param.thisObject;
                    stiffness.setFloat(one,
                            stiffness.getFloat(one) / (motion.pace() * motion.pace()));
                    if (damping.getFloat(one) > BOUNCES) return;
                    damping.setFloat(one, FolderCard.damping(motion, opening));
                });
            }
        });
    }

    private void paintNewLabels(ClassLoader loader) {
        if (XposedBridge.hookAllMethods(XposedHelpers.findClass(
                LAUNCHER + "folder.FolderPagedView", loader), "createNewView", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                if (!(param.getResult() instanceof View made)) return;
                guard(() -> {
                    View folder = (View) XposedHelpers.getObjectField(param.thisObject, "mFolder");
                    if (folder.getTag(KEY) instanceof Open mine && mine.dressed) {
                        paint(made, mine.card.ink());
                    }
                });
            }
        }).isEmpty()) throw new NoSuchMethodError("createNewView");
    }

    private interface Step {
        void run() throws ReflectiveOperationException;
    }

    /** Un fallo aquí devuelve las de Android; nunca debe tumbar el launcher. */
    private boolean guard(Step step) {
        if (broken) return false;
        try {
            step.run();
            return true;
        } catch (Throwable t) {
            broken = true;
            Main.log("the folders have failed and are Android's again", t);
            try {
                apply();
            } catch (Throwable ignored) {
                // Ya se ha registrado el fallo original.
            }
            return false;
        }
    }

    private boolean isOn() {
        return !broken && Prefs.FOLDERS_ENABLED.get(settings);
    }

    private void apply() {
        settings = Main.prefs();
        for (View tile : List.copyOf(tiles)) {
            if (tile.getTag(KEY) instanceof FolderTile mine) mine.dress(settings, Main.scenery());
            tile.invalidate();
        }
        for (View folder : List.copyOf(folders)) {
            if (!(folder.getTag(KEY) instanceof Open mine)) continue;
            if (isOn()) mine.dress();
            else mine.undress();
        }
        if (!isOn()) {
            for (Map.Entry<View, Integer> one : Map.copyOf(labels).entrySet()) {
                ((TextView) one.getKey()).setTextColor(one.getValue());
            }
            labels.clear();
        }
    }

    // --- cerradas ---

    private void drawTile(Object closed, Canvas canvas) throws ReflectiveOperationException {
        done = false;
        // Al soltar una app encima de otra, la carpeta aún no existe: la dibuja la página.
        View icon = (View) iconView.get(closed);
        View owner = icon != null ? icon : (View) cellView.get(closed);
        if (owner == null) return;
        tiles.add(owner);
        if (!isOn()) return;
        FolderTile tile = (FolderTile) owner.getTag(KEY);
        if (tile == null) {
            tile = new FolderTile(owner);
            tile.dress(settings, Main.scenery());
            owner.setTag(KEY, tile);
        }
        rest(owner, spot);
        if (icon == null) {
            int[] cell = new int[2];
            XposedHelpers.callMethod(owner, "cellToPoint",
                    XposedHelpers.getIntField(closed, "mDelegateCellX"),
                    XposedHelpers.getIntField(closed, "mDelegateCellY"), cell);
            spot[0] += cell[0];
            spot[1] += cell[1];
        }
        Object shape = shapeNow.invoke(closed);
        float corner = shapeCorner.getFloat(shape);
        Path strange = corner > 0f ? null : (Path) shapePath.get(shape);
        if (strange == null) bounds.set((RectF) shapeBounds.get(shape));
        else strange.computeBounds(bounds, true);
        tile.draw(canvas, strange, bounds, corner, spot[0], spot[1]);
        done = true;
    }

    /** Dónde empieza en la pantalla cuando la página en la que está se queda quieta. */
    private void rest(View view, int[] out) throws ReflectiveOperationException {
        int x = 0;
        int y = 0;
        View one = view;
        while (one.getParent() instanceof ViewGroup parent) {
            x += one.getLeft() - (pages.isInstance(parent)
                    ? (int) scrollForPage.invoke(parent, parent.indexOfChild(one))
                    : parent.getScrollX());
            y += one.getTop() - parent.getScrollY();
            one = parent;
        }
        one.getLocationOnScreen(out);
        out[0] += x;
        out[1] += y;
    }

    // --- abiertas ---

    /** Antes de que Android prepare la animación, que mira qué esquinas tiene. */
    private void dress(ViewGroup folder) throws ReflectiveOperationException {
        if (!isOn()) return;
        Open mine = (Open) folder.getTag(KEY);
        if (mine == null) {
            mine = new Open(folder);
            folder.setTag(KEY, mine);
            folders.add(folder);
        }
        mine.dress();
    }

    private void opens(ViewGroup folder) throws ReflectiveOperationException {
        // Con una sola app dentro no se abre.
        if (folder.getTag(KEY) instanceof Open mine && mine.dressed && folder.getParent() != null) {
            mine.start();
        }
    }

    private void paint(View view, int color) {
        if (label.isInstance(view)) {
            if (!labels.containsKey(view)) labels.put(view, XposedHelpers.getIntField(view, "mTextColor"));
            ((TextView) view).setTextColor(color);
        } else if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) paint(group.getChildAt(i), color);
        }
    }

    /** Lo que se le pone a una de Android, y lo que tenía. */
    private final class Open implements ViewTreeObserver.OnPreDrawListener,
            View.OnAttachStateChangeListener {
        final FolderCard card;
        private final ViewGroup folder;
        private final GradientDrawable stock;
        private final float stockCorner;
        private final TextView name;
        private final ColorStateList nameColor;
        private final ColorStateList hintColor;
        private final Object dots;
        private final int dotsColor;
        private final View[] arrows;
        private final ColorStateList[] arrowColors = new ColorStateList[2];
        boolean dressed;
        private ViewTreeObserver watched;

        Open(ViewGroup folder) throws ReflectiveOperationException {
            this.folder = folder;
            card = new FolderCard(folder);
            stock = (GradientDrawable) back.get(folder);
            stockCorner = stock.getCornerRadius();
            name = (TextView) XposedHelpers.getObjectField(folder, "mFolderName");
            nameColor = name.getTextColors();
            hintColor = name.getHintTextColors();
            dots = XposedHelpers.getObjectField(folder, "mPageIndicator");
            dotsColor = ((Paint)
                    XposedHelpers.getObjectField(dots, "mPaginationPaint")).getColor();
            arrows = new View[] {(View) XposedHelpers.getObjectField(folder, "mLeftArrow"),
                    (View) XposedHelpers.getObjectField(folder, "mRightArrow")};
            for (int i = 0; i < 2; i++) arrowColors[i] = arrows[i].getForegroundTintList();
            folder.addOnAttachStateChangeListener(this);
        }

        void dress() {
            dressed = true;
            card.dress(settings, Main.scenery());
            // El suyo sigue ahí, con las esquinas que tocan, pero no se ve.
            hideStock();
            stock.setCornerRadius(card.corner());
            if (folder.getParent() == null) return;
            color(card.ink(), card.soft());
            folder.invalidate();
        }

        private void hideStock() {
            stock.setAlpha(0);
            folder.invalidateOutline(); // Su sombra tampoco.
        }

        void undress() {
            if (!dressed) return;
            dressed = false;
            blur.stop();
            stock.setAlpha(255);
            folder.invalidateOutline();
            stock.setCornerRadius(stockCorner);
            name.setTextColor(nameColor);
            name.setHintTextColor(hintColor);
            XposedHelpers.callMethod(dots, "setPaintColor", dotsColor);
            for (int i = 0; i < 2; i++) arrows[i].setForegroundTintList(arrowColors[i]);
            folder.invalidate();
        }

        /** Android ya ha decidido dónde va, y aún no se ha dibujado. */
        void start() throws ReflectiveOperationException {
            ViewGroup.LayoutParams params = folder.getLayoutParams();
            rest((View) folder.getParent(), spot);
            int x = spot[0] + XposedHelpers.getIntField(params, "x");
            int y = spot[1] + XposedHelpers.getIntField(params, "y");
            View icon = (View) XposedHelpers.getObjectField(folder, "mFolderIcon");
            Rect circle = new Rect();
            XposedHelpers.callMethod(
                    XposedHelpers.getObjectField(icon, "mBackground"), "getBounds", circle);
            rest(icon, spot);
            circle.offset(spot[0] - x, spot[1] - y);
            card.put(x, y, params.width, params.height, new RectF(circle));
            color(card.ink(), card.soft());
            if (Prefs.FOLDERS_BLUR.get(settings)) {
                blur.start(XposedHelpers.callMethod(
                        XposedHelpers.getObjectField(folder, "mLauncherDelegate"), "getLauncher"));
            }
            watch();
        }

        private void color(int ink, int soft) {
            paint((View) XposedHelpers.getObjectField(folder, "mContent"), ink);
            name.setTextColor(ink);
            name.setHintTextColor(soft);
            XposedHelpers.callMethod(dots, "setPaintColor", ink);
            for (View arrow : arrows) arrow.setForegroundTintList(ColorStateList.valueOf(ink));
        }

        void draw(Canvas canvas) {
            if (dressed) card.draw(canvas);
        }

        private void watch() {
            unwatch();
            watched = folder.getViewTreeObserver();
            watched.addOnPreDrawListener(this);
        }

        private void unwatch() {
            if (watched != null && watched.isAlive()) watched.removeOnPreDrawListener(this);
            watched = null;
        }

        @Override
        public boolean onPreDraw() {
            if (dressed) guard(this::follow);
            return true;
        }

        private void follow() throws ReflectiveOperationException {
            // Pixel Launcher Enhanced se la devuelve a cada una que se abre, y se verían las dos.
            if (stock.getAlpha() != 0) {
                hideStock();
                if (!contested) Main.log("folders: another module brings Android's back, hiding it");
                contested = true;
            }
            Object shape = clip.get(folder);
            if (shape == null) {
                card.follow(null, 0f, null, 1f);
            } else {
                float corner = shapeCorner.getFloat(shape);
                card.follow((RectF) shapeBounds.get(shape), corner,
                        corner > 0f ? null : (Path) shapePath.get(shape),
                        ((View) content.get(folder)).getScaleX());
            }
            blur.set(card.opened());
        }

        @Override
        public void onViewAttachedToWindow(View view) {}

        @Override
        public void onViewDetachedFromWindow(View view) {
            unwatch();
            guard(blur::stop);
        }
    }
}
