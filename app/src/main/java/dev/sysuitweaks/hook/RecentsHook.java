package dev.sysuitweaks.hook;

import android.animation.Animator;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.animation.TimeInterpolator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.ViewTreeObserver;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.lang.reflect.Field;
import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import dev.sysuitweaks.Prefs;
import dev.sysuitweaks.anim.Motion;
import dev.sysuitweaks.pill.CardLayout;
import dev.sysuitweaks.pill.CardLine;
import dev.sysuitweaks.pill.Glide;
import dev.sysuitweaks.pill.MenuCard;
import dev.sysuitweaks.pill.Slab;

/**
 * Las apps recientes. Se viste lo que haya en cada momento, sea del launcher o de otro módulo. Las tarjetas
 * solo se recolocan si se pide, y entonces lo nuestro se suma a lo que el launcher haya puesto: la de en
 * medio no se mueve de su sitio, que es de donde salen y a donde vuelven las apps.
 */
final class RecentsHook {
    private static final String QUICKSTEP = "com.android.quickstep.";
    /** Donde se guarda lo nuestro en cada vista; ninguno del launcher empieza así. */
    private static final int KEY = 0x5E000004;

    private static final float CORNER_DP = 38f;
    private static final float LEAST_CORNER_DP = 8f;
    /** Lo que se ve la línea de una tarjeta que no está en medio. */
    private static final float ASIDE = 0.45f;
    /** Lo que puede estar apartada sin que se note; la de en medio no está justo en el centro. */
    private static final float NEAR = 0.12f;
    /** Lo que espera cada botón al anterior. */
    private static final int EACH_MS = 45;
    private static final float CHIP_BOUNCE = 0.7f;
    /** Qué parte de lo que tarda Android en abrir el marcador tarda su muelle. */
    private static final float CHIP_PACE = 0.62f;
    private static final float DROP_DP = 40f;
    /** Lo que tardan en irse a su sitio cuando se levanta el dedo. */
    private static final int SETTLE_MS = 460;
    private static final float SETTLE_BOUNCE = 0.78f;
    /** Lo que tarda en ponerse en medio la que se ha tocado, y cuándo se da por perdida. */
    private static final int CENTER_MS = 240;
    private static final int GIVE_UP_MS = 900;
    /** Lo que hay de una tarjeta a otra. */
    private static final float STEP_DP = 16f;
    private static final float ASIDE_FROM = 0.3f;
    private static final float THERE = 0.02f;
    private static final float ORDER_PX = 0.5f;
    /** Pasar de una app a otra deslizando por abajo: aún casi enteras y ya apartadas. */
    private static final float SWITCH_FULL = 0.6f;
    private static final float SWITCH_DONE = 0.35f;
    private static final float SWITCH_ASIDE = 0.02f;
    /** Cuando el launcher las tiene apartadas del todo. */
    private static final float AWAY = 0.98f;
    private static final float CLOSE_PX = 1.5f;
    /** Los de Android se quedan quietos en su final, o en su principio: mueve la tarjeta. */
    private static final TimeInterpolator DONE = at -> 1f;
    private static final TimeInterpolator STILL = at -> 0f;

    /** Si falla una, las otras siguen. */
    private enum Part {
        CORNERS("the corners of the cards"), LINE("the outline of the cards"),
        BUTTONS("the buttons and the app names"), MENU("the menu of an app"),
        LAYOUT("where the cards go"), SIZE("the size of the cards"),
        EXTRAS("the buttons to choose and the free memory"), END("the button at the end of the list"),
        BACK("the background");

        final String name;

        Part(String name) {
            this.name = name;
        }
    }

    private final Set<Part> broken = EnumSet.noneOf(Part.class);
    private final Set<Mine> all = Collections.newSetFromMap(new WeakHashMap<>());
    private final Outline outline = new Outline();
    private Bundle settings = Bundle.EMPTY;
    /** Las de las tarjetas, en px; 0 si las de Android. Y las últimas que no eran las suyas. */
    private float corner;
    private float lastCorner;

    private Class<?> card;
    private Class<?> desktop;
    private Class<?> thumbnail;
    private Class<?> chip;
    private Field actions;
    private Field fullscreen;
    private Field cardCorners;
    private Field cardCorner;
    private Method refreshCorners;
    private Method refreshCard;
    private Field thumbBounds;
    private Field thumbCorner;
    private Field thumbScaleX;
    private Field iconView;
    private Field chipTitle;
    private Field chipArrow;
    private Field chipMoves;
    private Method iconDrawable;
    private Field menuMoves;
    private Method menuChip;
    private Method menuOptions;

    private Field gesture;
    private Field live;
    private Field modal;
    private Method running;
    private Method handles;
    private Method redraw;
    private Method splitting;
    private Method grid;
    private Method orientation;
    private Method upright;
    private Method snap;
    private Method tap;
    private Method fit;
    private Method simulator;
    private Method transform;
    private Field place;
    private Method resize;
    private Field insets;
    private Method clearAll;
    private Field endButton;
    private Field endsBefore;
    private Method endBefore;
    /** Cuánto las aparta el launcher para que lleguen o se vayan: a todas, y lo que ha movido cada una. */
    private Field gone;
    private Field slid;
    /** La que ya está en medio y se abre de verdad. */
    private View opening;
    /** Lo último que se le ha pedido al launcher; 1 si como viene. */
    private float size = 1f;

    void install(ClassLoader loader) {
        Class<?> recents = XposedHelpers.findClass(QUICKSTEP + "views.RecentsView", loader);
        card = XposedHelpers.findClass(QUICKSTEP + "views.TaskView", loader);
        desktop = XposedHelpers.findClassIfExists(QUICKSTEP + "views.DesktopTaskView", loader);
        actions = XposedHelpers.findField(recents, "mActionsView");
        XposedHelpers.findAndHookMethod(recents, "onAttachedToWindow", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                ViewGroup view = (ViewGroup) param.thisObject;
                if (!(view.getTag(KEY) instanceof Mine)) {
                    Mine mine = new Mine(view);
                    view.setTag(KEY, mine);
                    all.add(mine);
                }
                ((Mine) view.getTag(KEY)).watch();
                guard(Part.CORNERS, RecentsHook.this::choose);
                // Se puede haber medido antes de que llegaran los ajustes; aún se está montando.
                view.post(() -> {
                    size = 1f;
                    guard(Part.SIZE, RecentsHook.this::resize);
                });
            }
        });
        // Por separado: si una versión del launcher cambia una, las demás siguen.
        find(Part.CORNERS, () -> findCorners(loader));
        find(Part.LINE, () -> findCards(loader));
        find(Part.BUTTONS, () -> findChips(loader));
        find(Part.MENU, () -> findMenu(loader));
        find(Part.LAYOUT, () -> findLayout(recents, loader));
        find(Part.SIZE, () -> findSize(recents, loader));
        find(Part.EXTRAS, () -> clearAll =
                XposedHelpers.findMethodExact(recents, "dismissAllTasks", View.class));
        find(Part.END, () -> {
            endButton = XposedHelpers.findField(recents, "mClearAllButton");
            endsBefore = XposedHelpers.findField(recents, "mDisallowScrollToClearAll");
            endBefore = XposedHelpers.findMethodExact(recents, "setDisallowScrollToClearAll", boolean.class);
        });
        find(Part.BACK, () -> findBack(loader));
        Main.onSettingsChanged(this::apply);
    }

    private interface Step {
        void run() throws ReflectiveOperationException;
    }

    private void find(Part part, Step step) {
        try {
            step.run();
        } catch (Throwable t) {
            broken.add(part);
            Main.log("recent apps without: " + part.name, t);
        }
    }

    /** Un fallo aquí devuelve lo de Android en esa parte; nunca debe tumbar el launcher. */
    private void guard(Part part, Step step) {
        if (broken.contains(part)) return;
        try {
            step.run();
        } catch (Throwable t) {
            broken.add(part);
            Main.log(part.name + " in recent apps have failed and are Android's again", t);
            try {
                apply();
            } catch (Throwable ignored) {
                // Ya se ha registrado el fallo original.
            }
        }
    }

    private boolean isOn(Part part) {
        if (broken.contains(part) || !Prefs.RECENTS_ENABLED.get(settings)) return false;
        return switch (part) {
            case CORNERS -> Prefs.RECENTS_CORNERS.get(settings);
            case LAYOUT -> Prefs.RECENTS_LAYOUT.get(settings) != CardLayout.STOCK;
            case SIZE, EXTRAS, BACK -> true;
            case END -> Prefs.RECENTS_CLEAR.get(settings);
            case LINE -> Prefs.OUTLINE.get(settings) && Prefs.RECENTS_LINE.get(settings);
            case BUTTONS, MENU -> Prefs.RECENTS_BUTTONS.get(settings);
        };
    }

    private void apply() {
        settings = Main.prefs();
        if (broken.contains(Part.CORNERS)) corner = 0f;
        else guard(Part.CORNERS, this::choose);
        guard(Part.SIZE, this::resize);
        for (Mine mine : List.copyOf(all)) mine.dress();
    }

    // --- esquinas ---

    private void findCorners(ClassLoader loader) {
        Class<?> params = XposedHelpers.findClass(QUICKSTEP + "FullscreenDrawParams", loader);
        cardCorners = XposedHelpers.findField(card, "thumbnailFullscreenParams");
        cardCorner = XposedHelpers.findField(params, "taskCornerRadius");
        refreshCorners = XposedHelpers.findMethodExact(params, "updateCornerRadius", Context.class);
        refreshCard = XposedHelpers.findMethodExact(card, "updateFullscreenParams");
        // De aquí las sacan también la animación de abrir y cerrar una app, y quien oscurece las de atrás.
        XposedHelpers.findAndHookMethod(QUICKSTEP + "util.TaskCornerRadius", loader, "get", Context.class,
                new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        if (corner > 0f) param.setResult(corner);
                    }
                });
    }

    private void choose() {
        corner = 0f;
        if (!isOn(Part.CORNERS)) return;
        for (Mine mine : all) {
            corner = lastCorner = mine.dp(
                    Math.max(LEAST_CORNER_DP, CORNER_DP * Prefs.PILL_CORNERS.percent(settings)));
        }
    }

    /** Cada tarjeta las pregunta una vez, y puede que los ajustes aún no hubieran llegado. */
    private void round(View view) throws ReflectiveOperationException {
        Object params = cardCorners.get(view);
        float now = cardCorner.getFloat(params);
        if (corner > 0f ? now == corner : lastCorner == 0f || now != lastCorner) return;
        refreshCorners.invoke(params, view.getContext());
        refreshCard.invoke(view);
    }

    // --- línea ---

    private void findCards(ClassLoader loader) {
        fullscreen = XposedHelpers.findField(card, "fullscreenProgress");
        thumbnail = XposedHelpers.findClass(QUICKSTEP + "task.thumbnail.TaskThumbnailView", loader);
        thumbBounds = XposedHelpers.findField(thumbnail, "outlineBounds");
        thumbCorner = XposedHelpers.findField(thumbnail, "cornerRadius");
        thumbScaleX = XposedHelpers.findField(thumbnail, "parentScaleX");
        findIcon(loader);
    }

    private void findIcon(ClassLoader loader) {
        chip = XposedHelpers.findClass(QUICKSTEP + "views.IconAppChipView", loader);
        iconView = XposedHelpers.findField(chip, "iconView");
        iconDrawable = XposedHelpers.findMethodExact(
                XposedHelpers.findClass(QUICKSTEP + "views.IconView", loader), "getDrawable");
    }

    /** Una app en su tarjeta; en la pantalla dividida hay dos. */
    private static final class App {
        final View thumb;
        final View chip;
        CardLine line;
        /** El icono del que ha salido el color, y el color; 0 si aún no se sabe. */
        Drawable icon;
        int color;

        App(View thumb, View chip) {
            this.thumb = thumb;
            this.chip = chip;
        }
    }

    // --- colocación ---

    private void findLayout(Class<?> recents, ClassLoader loader) {
        gesture = XposedHelpers.findField(recents, "mActiveGestureGroupedTaskInfo");
        live = XposedHelpers.findField(recents, "mEnableDrawingLiveTile");
        modal = XposedHelpers.findField(recents, "mTaskModalness");
        fullscreen = XposedHelpers.findField(card, "fullscreenProgress");
        gone = XposedHelpers.findField(recents, "mAdjacentPageHorizontalOffset");
        slid = XposedHelpers.findField(card, "taskOffsetTranslationX");
        running = XposedHelpers.findMethodExact(recents, "getRunningTaskView");
        handles = XposedHelpers.findMethodExact(recents, "getRemoteTargetHandles");
        redraw = XposedHelpers.findMethodExact(recents, "redrawLiveTile");
        splitting = XposedHelpers.findMethodExact(recents, "isSplitSelectionActive");
        grid = XposedHelpers.findMethodExact(recents, "showAsGrid");
        orientation = XposedHelpers.findMethodExact(recents, "getPagedOrientationHandler");
        upright = XposedHelpers.findMethodExact(orientation.getReturnType(), "isLayoutNaturalToLauncher");
        snap = XposedHelpers.findMethodExact(XposedHelpers.findClass("com.android.launcher3.PagedView", loader),
                "snapToPage", int.class, int.class);
        fit = XposedHelpers.findMethodExact(card, "updateFullscreenParams");
        Class<?> handle = XposedHelpers.findClass(
                QUICKSTEP + "RemoteTargetGluer$RemoteTargetHandle", loader);
        simulator = XposedHelpers.findMethodExact(handle, "getTaskViewSimulator");
        Class<?> simulates = XposedHelpers.findClass(QUICKSTEP + "util.TaskViewSimulator", loader);
        transform = XposedHelpers.findMethodExact(simulates, "setTaskRectTransform", Matrix.class);
        place = XposedHelpers.findField(simulates, "mFullTaskSize");
        tap = XposedHelpers.findMethodExact(card, "onClick");
        XposedBridge.hookMethod(tap, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                View view = (View) param.thisObject;
                if (view == opening || !isOn(Part.LAYOUT)) return;
                guard(Part.LAYOUT, () -> {
                    if (view.getParent() instanceof ViewGroup parent
                            && parent.getTag(KEY) instanceof Mine mine && mine.centers(view)) {
                        param.setResult(null);
                    }
                });
            }
        });
    }

    /** Lo que ha puesto el launcher en una tarjeta, y lo que hemos dejado nosotros. */
    private static final class Spot {
        final CardLayout.Place place = new CardLayout.Place();
        /** Lo del launcher. */
        float x;
        float y;
        float scale = 1f;
        /** Lo último que hemos escrito. Si ahora hay otra cosa, es que el launcher la ha movido. */
        float ownX = Float.NaN;
        float ownY = Float.NaN;
        float ownScale = Float.NaN;
        /** A cuántas tarjetas está de la de en medio. */
        float away;

        void read(View view) {
            if (view.getTranslationX() != ownX) x = view.getTranslationX();
            if (view.getTranslationY() != ownY) y = view.getTranslationY();
            if (view.getScaleX() != ownScale) scale = view.getScaleX();
        }

        /** @return si ha cambiado de tamaño */
        boolean write(View view) {
            // Desde el centro, aunque el launcher la encoja desde otro punto.
            float less = 1f - place.scale;
            float moveX = x + place.x + less * (view.getWidth() / 2f - view.getPivotX()) * scale;
            float moveY = y + place.y + less * (view.getHeight() / 2f - view.getPivotY()) * scale;
            float size = scale * place.scale;
            if (view.getTranslationX() != moveX) view.setTranslationX(moveX);
            if (view.getTranslationY() != moveY) view.setTranslationY(moveY);
            if (view.getRotation() != place.turn) view.setRotation(place.turn);
            float order = place.order * ORDER_PX;
            if (view.getTranslationZ() != order) view.setTranslationZ(order);
            if (view.getTransitionAlpha() != place.seen) view.setTransitionAlpha(place.seen);
            ownX = view.getTranslationX();
            ownY = view.getTranslationY();
            boolean resized = view.getScaleX() != size;
            if (resized) {
                view.setScaleX(size);
                view.setScaleY(size);
            }
            ownScale = view.getScaleX();
            return resized;
        }
    }

    // --- tamaño, fondo ---

    private void findSize(Class<?> recents, ClassLoader loader) {
        resize = XposedHelpers.findMethodExact(recents, "setInsets", Rect.class);
        insets = XposedHelpers.findField(recents, "mInsets");
        // De aquí lo saca todo el mundo: la tarjeta, los botones y la app que se encoge hasta ella.
        XposedBridge.hookAllMethods(XposedHelpers.findClass(QUICKSTEP + "BaseContainerInterface", loader),
                "calculateTaskSize", new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        guard(Part.SIZE, () -> {
                            float part = wantedSize();
                            if (part == 1f) return;
                            for (Object arg : param.args) {
                                if (!(arg instanceof Rect rect)) continue;
                                rect.inset(Math.round(rect.width() * (1f - part) / 2f),
                                        Math.round(rect.height() * (1f - part) / 2f));
                            }
                        });
                    }
                });
    }

    private float wantedSize() {
        return Prefs.RECENTS_ENABLED.get(settings) ? Prefs.RECENTS_SIZE.percent(settings) : 1f;
    }

    /** El launcher solo lo mide al montarse, o cuando cambian los bordes de la pantalla. */
    private void resize() throws ReflectiveOperationException {
        float now = wantedSize();
        if (now == size) return;
        size = now;
        for (Mine mine : List.copyOf(all)) {
            if (actions.get(mine.recents) == null) continue;
            resize.invoke(mine.recents, new Rect((Rect) insets.get(mine.recents)));
            mine.recents.requestLayout();
        }
    }

    private void findBack(ClassLoader loader) {
        Class<?> state = XposedHelpers.findClass("com.android.launcher3.uioverrides.states.OverviewState", loader);
        // Es tan corto que quien lo llama puede llevar dentro una copia, que no se enteraría.
        unfold(loader, "com.android.launcher3.WorkspaceStateTransitionAnimation", "setScrim");
        unfold(loader, QUICKSTEP + "LauncherActivityInterface", "getOverviewScrimColorForState");
        XposedBridge.hookAllMethods(state, "getWorkspaceScrimColor", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                guard(Part.BACK, () -> {
                    float part = Prefs.RECENTS_BACK.percent(settings);
                    if (part >= 1f || !Prefs.RECENTS_ENABLED.get(settings)) return;
                    Object colors = param.getResult();
                    int back = XposedHelpers.getIntField(colors, "backgroundColor");
                    int front = XposedHelpers.getIntField(colors, "foregroundColor");
                    param.setResult(XposedHelpers.newInstance(colors.getClass(),
                            Color.argb(Math.round(Color.alpha(back) * part), Color.red(back),
                                    Color.green(back), Color.blue(back)), front));
                });
            }
        });
    }

    private static void unfold(ClassLoader loader, String type, String name) {
        Class<?> where = XposedHelpers.findClassIfExists(type, loader);
        if (where == null) return;
        for (Method method : where.getDeclaredMethods()) {
            if (!method.getName().equals(name)) continue;
            try {
                // No está en la API de siempre, pero sí en los marcos de ahora.
                XposedBridge.class.getMethod("deoptimizeMethod", Member.class).invoke(null, method);
            } catch (ReflectiveOperationException e) {
                return; // Sin ella, como mucho el fondo sigue siendo el de Android.
            }
        }
    }

    // --- marcadores y botones ---

    private void findChips(ClassLoader loader) {
        findIcon(loader);
        chipTitle = XposedHelpers.findField(chip, "appTitle");
        chipArrow = XposedHelpers.findField(chip, "iconArrowView");
    }

    /** Lo que tenía una vista antes de vestirla. */
    private record Stock(Slab slab, Runnable back) {}

    /** Las esquinas del estilo donde Android dibuja las suyas, que se mueven al abrir el menú. */
    private final class Rounder extends ViewOutlineProvider {
        final ViewOutlineProvider stock;
        private final Rect rect = new Rect();

        Rounder(ViewOutlineProvider stock) {
            this.stock = stock;
        }

        @Override
        public void getOutline(View view, Outline outline) {
            stock.getOutline(view, outline);
            if (!outline.getRect(rect)) return;
            outline.setRoundRect(rect, Slab.corner(settings, rect.height()));
            // Debajo de algo translúcido la sombra se vería sucia.
            if (view.getBackground() instanceof Slab slab && !slab.covers()) outline.setAlpha(0f);
        }
    }

    /** Lo nuestro en unas recientes. */
    private final class Mine implements ViewTreeObserver.OnPreDrawListener {
        final ViewGroup recents;
        private final Map<View, List<App>> cards = new WeakHashMap<>();
        private final Map<View, Spot> spots = new WeakHashMap<>();
        /** Cuánto manda la colocación elegida; y en la tarjeta de la app que lleva el dedo, que va con él. */
        private final Glide force;
        private final Glide loose;
        private final Matrix matrix = new Matrix();
        private final Matrix lastMatrix = new Matrix();
        /** A quién se le ha dado la matriz. */
        private Object[] followed;
        private boolean settled;
        private boolean switching;
        /** Si el launcher ya no llega al botón del final. */
        private boolean shortened;
        /** La que se ha tocado y viene hacia el centro. */
        private View bringing;
        private long until;
        private Extras extras;
        /** Por orden, que aparecen uno detrás de otro. */
        private final Map<View, Stock> dressed = new LinkedHashMap<>();
        private final Rect rect = new Rect();
        private ViewTreeObserver watched;
        private boolean open;
        /** Cuántos botones han aparecido en este fotograma. */
        private int coming;
        /** Si ya se ha sacado el color de un icono en este fotograma. */
        private boolean looked;

        Mine(ViewGroup recents) {
            this.recents = recents;
            force = Glide.fraction(recents::invalidate);
            loose = Glide.fraction(recents::invalidate);
        }

        float dp(float value) {
            return value * recents.getResources().getDisplayMetrics().density;
        }

        void watch() {
            ViewTreeObserver now = recents.getViewTreeObserver();
            if (now == watched) return;
            if (watched != null && watched.isAlive()) watched.removeOnPreDrawListener(this);
            watched = now;
            now.addOnPreDrawListener(this);
        }

        /** Se han cambiado los ajustes, o ha fallado algo. */
        void dress() {
            for (List<App> apps : cards.values()) {
                for (App app : apps) {
                    if (app.line == null) continue;
                    if (isOn(Part.LINE) || shades()) {
                        app.line.dress(settings);
                    } else {
                        ((ViewGroup) app.thumb).getOverlay().remove(app.line);
                        app.line = null;
                    }
                }
            }
            for (Map.Entry<View, Stock> one : List.copyOf(dressed.entrySet())) {
                if (isOn(Part.BUTTONS)) one.getValue().slab.dress(settings, Main.scenery());
                else undress(one.getKey());
                one.getKey().invalidateOutline();
            }
            recents.invalidate();
        }

        @Override
        public boolean onPreDraw() {
            boolean now = recents.getVisibility() == View.VISIBLE && recents.isAttachedToWindow();
            if (now || open) {
                coming = 0;
                looked = false;
                if (!now) force.set(0f);
                if (isOn(Part.LAYOUT) || !spots.isEmpty()) {
                    if (broken.contains(Part.LAYOUT)) giveBack();
                    else guard(Part.LAYOUT, () -> layout(now));
                }
                guard(Part.CORNERS, this::corners);
                if (isOn(Part.LINE) || shades()) guard(Part.LINE, this::lines);
                if (isOn(Part.EXTRAS) || extras != null) {
                    guard(Part.EXTRAS, this::extras);
                    if (broken.contains(Part.EXTRAS)) dropExtras();
                }
                boolean ends = isOn(Part.END) && extras != null;
                if (ends || shortened) {
                    guard(Part.END, () -> end(ends));
                    if (broken.contains(Part.END) && shortened) lengthen();
                }
                if (isOn(Part.BUTTONS)) guard(Part.BUTTONS, this::buttons);
            }
            open = now;
            return true;
        }

        private List<App> apps(View view) {
            List<App> apps = cards.get(view);
            if (apps != null) return apps;
            List<View> thumbs = new ArrayList<>();
            List<View> chips = new ArrayList<>();
            gather((ViewGroup) view, thumbs, chips);
            apps = new ArrayList<>();
            for (int i = 0; i < Math.max(thumbs.size(), chips.size()); i++) {
                apps.add(new App(i < thumbs.size() ? thumbs.get(i) : null,
                        i < chips.size() ? chips.get(i) : null));
            }
            // Aún puede estar a medio montar.
            if (!apps.isEmpty()) cards.put(view, apps);
            return apps;
        }

        private void gather(ViewGroup group, List<View> thumbs, List<View> chips) {
            for (int i = 0; i < group.getChildCount(); i++) {
                View child = group.getChildAt(i);
                if (thumbnail != null && thumbnail.isInstance(child)) thumbs.add(child);
                else if (chip.isInstance(child)) chips.add(child);
                else if (child instanceof ViewGroup inner) gather(inner, thumbs, chips);
            }
        }

        /** En modo escritorio hay ventanas, que van y vienen: esa se queda como está. */
        private boolean isCard(View view) {
            return card.isInstance(view) && (desktop == null || !desktop.isInstance(view))
                    && view.getVisibility() == View.VISIBLE;
        }

        // --- dónde va cada una ---

        private void layout(boolean seen) throws ReflectiveOperationException {
            boolean on = isOn(Part.LAYOUT);
            // Desde el primer fotograma, para que no se vean ir a su sitio.
            boolean first = seen && !open;
            boolean carried = gesture.get(recents) != null;
            float out = gone.getFloat(recents);
            View app = (View) running.invoke(recents);
            boolean mirrored = recents.getResources().getConfiguration().getLayoutDirection()
                    == View.LAYOUT_DIRECTION_RTL;
            float middle = (recents.getPaddingLeft() + recents.getWidth() - recents.getPaddingRight()) / 2f
                    + recents.getScrollX();
            float aside = app == null || app.getWidth() == 0 ? 0f : Math.abs(app.getLeft()
                    + app.getWidth() / 2f - middle) / (app.getWidth() + dp(STEP_DP));
            float whole = app == null ? 0f : fullscreen.getFloat(app);
            // De una app a otra, una al lado de la otra: entonces lo que se ve es eso, no las recientes.
            // Subiendo el dedo no, aunque se tuerza.
            float up = 1f - whole;
            boolean switched = switching;
            if (carried && whole > SWITCH_FULL && aside > Math.max(SWITCH_ASIDE, up)) switching = true;
            else if (!seen || whole < SWITCH_DONE || up > 2f * aside) switching = false;
            boolean settle = on && seen && !switching
                    && !(boolean) splitting.invoke(recents) && !(boolean) grid.invoke(recents)
                    && (boolean) upright.invoke(orientation.invoke(recents));
            Motion motion = Prefs.MOTION.get(settings);
            if (first) {
                settled = settle;
                force.set(settle ? 1f : 0f);
                loose.set(carried ? 0f : 1f);
            } else if (settle != settled) {
                settled = settle;
                // Las tapa la app, o el launcher aún no las ha sacado.
                if (out > AWAY || switching && !switched) force.set(settle ? 1f : 0f);
                else if (settle) force.bounceTo(1f, SETTLE_MS * motion.pace(), motion.damping(SETTLE_BOUNCE));
                else force.springTo(0f, SETTLE_MS / 2f);
            }
            if (carried) loose.set(0f);
            else loose.bounceTo(1f, SETTLE_MS * motion.pace(), motion.damping(SETTLE_BOUNCE));
            CardLayout layout = Prefs.RECENTS_LAYOUT.get(settings);
            float amount = Prefs.RECENTS_AMOUNT.percent(settings);
            float part = force.get() * (1f - modal.getFloat(recents));
            for (int i = 0; i < recents.getChildCount(); i++) {
                View view = recents.getChildAt(i);
                if (!card.isInstance(view) || view.getWidth() == 0) continue;
                Spot spot = spots.computeIfAbsent(view, one -> new Spot());
                spot.read(view);
                float step = view.getWidth() + dp(STEP_DP);
                // Lo que la aparta al llegar o al irse no la cambia de sitio: se va entera, como esté.
                float slide = slid.getFloat(view);
                float x = view.getLeft() + spot.x - slide + view.getWidth() / 2f - middle;
                // Un redondeo no la mueve de en medio.
                spot.away = Math.abs(x) < CLOSE_PX ? 0f : (mirrored ? -x : x) / step;
                spot.place.gone = out;
                spot.place.slide = slide;
                spot.place.beside = carried && view != app;
                layout.place(spot.away, view.getWidth(), view.getHeight(), step, amount, mirrored ? 1 : -1,
                        view == app ? part * loose.get() : part, spot.place);
                if (spot.write(view)) fit.invoke(view);
            }
            follow();
            bring();
            // Con todo en su sitio y la opción apagada, no queda nada que hacer.
            if (!on && force.get() == 0f && !force.isMoving()) giveBack();
        }

        /** La app de la que se viene se ve de verdad, por debajo del launcher: que vaya con su tarjeta. */
        private void follow() throws ReflectiveOperationException {
            View view = live.getBoolean(recents) ? (View) running.invoke(recents) : null;
            Spot spot = view == null ? null : spots.get(view);
            // Mientras la lleva el dedo la coloca quien sigue al dedo.
            Object[] now = spot == null || gesture.get(recents) != null ? null
                    : (Object[]) handles.invoke(recents);
            if (now == null) {
                followed = null;
                return;
            }
            CardLayout.Place at = spot.place;
            matrix.reset();
            for (Object handle : now) {
                Object simulates = simulator.invoke(handle);
                Rect rect = (Rect) place.get(simulates);
                matrix.setScale(at.scale, at.scale, rect.exactCenterX(), rect.exactCenterY());
                matrix.postRotate(at.turn, rect.exactCenterX(), rect.exactCenterY());
                matrix.postTranslate(at.x, at.y);
            }
            if (now == followed && matrix.equals(lastMatrix)) return;
            // Una que acaba de llegar y no hay que mover se queda como está.
            if (now != followed && matrix.isIdentity()) return;
            followed = now;
            lastMatrix.set(matrix);
            for (Object handle : now) {
                transform.invoke(simulator.invoke(handle),
                        matrix.isIdentity() ? null : new Matrix(matrix));
            }
            redraw.invoke(recents);
        }

        /** Las apps se abren desde el centro: la de un lado va antes allí. */
        boolean centers(View view) throws ReflectiveOperationException {
            Spot spot = spots.get(view);
            if (spot == null || force.get() < 0.5f || Math.abs(spot.away) < ASIDE_FROM) return false;
            bringing = view;
            until = SystemClock.uptimeMillis() + GIVE_UP_MS;
            snap.invoke(recents, recents.indexOfChild(view), CENTER_MS);
            recents.invalidate();
            return true;
        }

        private void bring() throws ReflectiveOperationException {
            View view = bringing;
            if (view == null) return;
            Spot spot = spots.get(view);
            if (spot == null || view.getParent() != recents || SystemClock.uptimeMillis() > until) {
                bringing = null;
            } else if (Math.abs(spot.away) < THERE) {
                bringing = null;
                // Fuera de aquí, que abrirla cambia medio launcher.
                recents.post(() -> guard(Part.LAYOUT, () -> {
                    opening = view;
                    try {
                        tap.invoke(view);
                    } finally {
                        opening = null;
                    }
                }));
            } else {
                recents.postInvalidateOnAnimation();
            }
        }

        /** Cada tarjeta, a donde la tenía el launcher. */
        private void giveBack() {
            for (Map.Entry<View, Spot> one : spots.entrySet()) {
                Spot spot = one.getValue();
                View view = one.getKey();
                if (view == null) continue;
                spot.read(view);
                spot.place.gone = spot.place.slide = 0f;
                spot.place.beside = false;
                CardLayout.STOCK.place(0f, 1f, 1f, 1f, 0f, -1, 1f, spot.place);
                spot.write(view);
            }
            spots.clear();
            force.set(0f);
            settled = false;
            switching = false;
            bringing = null;
            if (followed == null) return;
            Object[] last = followed;
            followed = null;
            try {
                for (Object handle : last) transform.invoke(simulator.invoke(handle), (Object) null);
                redraw.invoke(recents);
            } catch (ReflectiveOperationException | RuntimeException e) {
                Main.log("the live card in recent apps couldn't go back", e);
            }
        }

        private void extras() throws ReflectiveOperationException {
            ViewGroup below = (ViewGroup) actions.get(recents);
            if (extras == null && below != null) extras = Extras.in(recents, below, clearAll);
            if (extras != null) extras.follow(settings);
        }

        /** Con el nuestro debajo, el del final sobra: la lista acaba en la última app. */
        private void end(boolean ends) throws ReflectiveOperationException {
            if (!ends) {
                lengthen();
                return;
            }
            shortened = true;
            // El launcher lo decide de nuevo cada vez que se abren.
            if (!endsBefore.getBoolean(recents)) endBefore.invoke(recents, true);
            View button = (View) endButton.get(recents);
            if (button.getVisibility() == View.VISIBLE) button.setVisibility(View.INVISIBLE);
        }

        private void lengthen() {
            shortened = false;
            try {
                ((View) endButton.get(recents)).setVisibility(View.VISIBLE);
                endBefore.invoke(recents, false);
            } catch (ReflectiveOperationException | RuntimeException e) {
                Main.log("the button at the end of the recent apps couldn't come back", e);
            }
        }

        /** Los botones, como los tenía el launcher. */
        private void dropExtras() {
            Extras last = extras;
            extras = null;
            if (last != null) last.follow(Bundle.EMPTY);
        }

        /** Si alguna tarjeta va más oscura. */
        private boolean shades() {
            return !broken.contains(Part.LINE) && Prefs.RECENTS_ENABLED.get(settings)
                    && (Prefs.RECENTS_DIM.get(settings) > 0 || isOn(Part.LAYOUT));
        }

        /** @param in cuánto se ha encogido ya */
        private float shade(View view, float in) {
            float away = in * Math.min(1f, (1f - middle(view)) / (1f - ASIDE));
            Spot spot = spots.get(view);
            // En el montón están debajo desde el principio, y también mientras se abre la de encima.
            float under = spot == null ? 0f : spot.place.shade;
            return 1f - (1f - under) * (1f - away * Prefs.RECENTS_DIM.percent(settings));
        }

        private void corners() throws ReflectiveOperationException {
            for (int i = 0; i < recents.getChildCount(); i++) {
                View view = recents.getChildAt(i);
                if (card.isInstance(view)) round(view);
            }
        }

        private void lines() throws ReflectiveOperationException {
            for (int i = 0; i < recents.getChildCount(); i++) {
                View view = recents.getChildAt(i);
                if (!isCard(view)) continue;
                float in = 1f - fullscreen.getFloat(view);
                float shown = isOn(Part.LINE) ? in * middle(view) : 0f;
                float shade = shades() ? shade(view, in) : 0f;
                for (App app : apps(view)) {
                    if (app.thumb != null) line(app, shown, shade);
                }
            }
        }

        /** 1 en la tarjeta de en medio, y menos en las otras. */
        private float middle(View view) {
            if (view.getWidth() == 0 || view.getHeight() == 0) return 0f;
            Spot spot = spots.get(view);
            if (spot != null) return near(Math.abs(spot.away));
            float x = view.getLeft() + view.getTranslationX() + view.getWidth() / 2f - recents.getScrollX();
            float y = view.getTop() + view.getTranslationY() + view.getHeight() / 2f - recents.getScrollY();
            float away = Math.max(Math.abs(x - recents.getWidth() / 2f) / view.getWidth(),
                    Math.abs(y - recents.getHeight() / 2f) / view.getHeight());
            return near(away);
        }

        private float near(float away) {
            float part = Math.max(0f, Math.min(1f, (away - NEAR) / (1f - NEAR)));
            return 1f - (1f - ASIDE) * part;
        }

        /** De qué color es la app. */
        private void look(App app) throws ReflectiveOperationException {
            Object view = app.chip == null ? null : iconView.get(app.chip);
            Drawable icon = view == null ? null : (Drawable) iconDrawable.invoke(view);
            if (icon == app.icon) return;
            if (icon == null) {
                app.icon = null;
                app.color = 0;
            } else if (looked) {
                // Uno en cada fotograma, que mirarlo cuesta.
                recents.postInvalidateOnAnimation();
            } else {
                looked = true;
                app.icon = icon;
                app.color = CardLine.colorOf(icon);
            }
        }

        private void line(App app, float shown, float shade) throws ReflectiveOperationException {
            if (app.line == null) {
                app.line = new CardLine(app.thumb);
                app.line.dress(settings);
                ((ViewGroup) app.thumb).getOverlay().add(app.line);
            }
            look(app);
            app.line.setColor(app.color == 0 ? Color.GRAY : app.color);
            // La misma forma con la que se recorta la captura, medida dentro de ella.
            Rect bounds = (Rect) thumbBounds.get(app.thumb);
            float round = thumbCorner.getFloat(app.thumb) / app.thumb.getScaleX()
                    / thumbScaleX.getFloat(app.thumb);
            app.line.follow(bounds == null ? 0f : bounds.left, bounds == null ? 0f : bounds.top,
                    bounds == null ? app.thumb.getWidth() : bounds.right,
                    bounds == null ? app.thumb.getHeight() : bounds.bottom, round, shown, shade);
        }

        private void buttons() throws ReflectiveOperationException {
            for (int i = 0; i < recents.getChildCount(); i++) {
                View view = recents.getChildAt(i);
                if (view instanceof TextView button) {
                    // El de cerrarlas todas, al final.
                    button(button, view.getVisibility() == View.VISIBLE ? view.getAlpha() : 0f);
                } else if (isCard(view)) {
                    for (App app : apps(view)) {
                        if (app.chip == null) continue;
                        if (Prefs.OUTLINE.get(settings)) look(app);
                        chip(app.chip, app.color);
                    }
                }
            }
            ViewGroup below = (ViewGroup) actions.get(recents);
            if (below != null) below(below, below.getVisibility() == View.VISIBLE ? below.getAlpha() : 0f);
        }

        /** Los de debajo, y lo que hayan añadido ahí otros módulos. */
        private void below(ViewGroup group, float shown) {
            for (int i = 0; i < group.getChildCount(); i++) {
                View child = group.getChildAt(i);
                float seen = child.getVisibility() == View.VISIBLE ? shown * child.getAlpha() : 0f;
                if (child instanceof TextView button) button(button, seen);
                else if (child instanceof ViewGroup inner) below(inner, seen);
            }
        }

        private void button(TextView button, float shown) {
            Drawable back = button.getBackground();
            // Sin fondo no es un botón: es un texto suelto.
            if (back == null) return;
            if (!(back instanceof Slab)) {
                Stock before = dressed.remove(button);
                if (before != null) before.slab.undress();
                ColorStateList text = button.getTextColors();
                ColorStateList icon = button.getCompoundDrawableTintList();
                Slab slab = new Slab(button);
                // Mientras aparece la fila, los que suben desde debajo de ella no se cortan.
                View row = button.getParent() instanceof LinearLayout parent ? parent : null;
                if (row != null) row.forceHasOverlappingRendering(false);
                dressed.put(button, new Stock(slab, () -> {
                    if (row != null) row.forceHasOverlappingRendering(true);
                    button.setBackground(back);
                    button.setTextColor(text);
                    button.setCompoundDrawableTintList(icon);
                }));
                slab.dress(settings, Main.scenery());
                button.setBackground(slab);
            }
            Slab slab = dressed.get(button).slab;
            arrive(slab, shown);
            if (shown <= 0f || !slab.follow()) return;
            button.setTextColor(slab.ink());
            button.setCompoundDrawableTintList(slab.ink());
        }

        private void arrive(Slab slab, float shown) {
            slab.show(shown > 0f, (long) coming * EACH_MS);
            if (shown > 0f && slab.isWaiting()) coming++;
        }

        private void chip(View view, int app) throws ReflectiveOperationException {
            TextView title = (TextView) chipTitle.get(view);
            ImageView arrow = (ImageView) chipArrow.get(view);
            if (!(view.getOutlineProvider() instanceof Rounder)) {
                // Android lo vuelve a poner cada vez que le cambia el sitio.
                view.setOutlineProvider(new Rounder(view.getOutlineProvider()));
            }
            Drawable back = view.getBackground();
            if (!(back instanceof Slab)) {
                Slab slab = new Slab(view);
                ColorStateList text = title.getTextColors();
                Drawable around = arrow.getBackground();
                ColorStateList tint = arrow.getImageTintList();
                dressed.put(view, new Stock(slab, () -> {
                    if (view.getOutlineProvider() instanceof Rounder mine) {
                        view.setOutlineProvider(mine.stock);
                    }
                    view.setBackground(back);
                    title.setTextColor(text);
                    arrow.setBackground(around);
                    arrow.setImageTintList(tint);
                }));
                slab.dress(settings, Main.scenery());
                view.setBackground(slab);
                arrow.setBackground(null);
            }
            Slab slab = dressed.get(view).slab;
            slab.setColor(app);
            float shown = view.getVisibility() == View.VISIBLE ? view.getAlpha() : 0f;
            view.getOutlineProvider().getOutline(view, outline);
            if (outline.getRect(rect)) slab.setShape(rect, outline.getRadius());
            slab.show(shown > 0f, 0);
            if (shown <= 0f || !slab.follow()) return;
            title.setTextColor(slab.ink());
            arrow.setImageTintList(ColorStateList.valueOf(slab.soft()));
        }

        private void undress(View view) {
            Stock stock = dressed.remove(view);
            stock.slab.undress();
            stock.back.run();
        }
    }

    // --- el menú de una app ---

    private void findMenu(ClassLoader loader) {
        Class<?> menu = XposedHelpers.findClass(QUICKSTEP + "views.TaskMenuView", loader);
        menuMoves = XposedHelpers.findField(menu, "openCloseAnimator");
        menuChip = XposedHelpers.findMethodExact(menu, "getIconView");
        menuOptions = XposedHelpers.findMethodExact(menu, "getOptionLayout");
        chipMoves = XposedHelpers.findField(
                XposedHelpers.findClass(QUICKSTEP + "views.IconAppChipView", loader), "animator");
        XposedHelpers.findAndHookMethod(menu, "animateOpenOrClosed", boolean.class, boolean.class,
                new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
                        param.setObjectExtra("before", menuMoves.get(param.thisObject));
                    }

                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        guard(Part.MENU, () -> {
                            Object moves = menuMoves.get(param.thisObject);
                            // Si la tarjeta ya no está, no hace nada.
                            if (moves == null || moves == param.getObjectExtra("before")) return;
                            moves((ViewGroup) param.thisObject, (AnimatorSet) moves,
                                    (boolean) param.args[0], (boolean) param.args[1]);
                        });
                    }
                });
    }

    private void moves(ViewGroup menu, AnimatorSet moves, boolean closing, boolean animated)
            throws ReflectiveOperationException {
        Menu mine = menu.getTag(KEY) instanceof Menu one ? one : null;
        if (mine == null) {
            if (closing || !isOn(Part.MENU)) return;
            mine = new Menu(menu, (View) menuChip.invoke(menu), (ViewGroup) menuOptions.invoke(menu));
            menu.setTag(KEY, mine);
            mine.dress();
        }
        if (!mine.dressed) return;
        // Cada uno sigue durando lo suyo: al acabar, Android quita el menú o lo da por abierto.
        for (Animator one : moves.getChildAnimations()) {
            if (one instanceof ObjectAnimator move
                    && (move.getTarget() == menu || move.getTarget() == mine.options)) {
                move.setInterpolator(closing ? STILL : DONE);
            }
        }
        if (!closing) spring((AnimatorSet) chipMoves.get(mine.chip));
        else if (animated) mine.close(moves.getDuration());
    }

    /** El marcador se ensancha con el mismo muelle que sale el menú. */
    private void spring(AnimatorSet moves) {
        if (moves == null) return;
        Motion motion = Prefs.MOTION.get(settings);
        float damping = motion.damping(CHIP_BOUNCE);
        for (Animator one : moves.getChildAnimations()) {
            if (!(one instanceof ValueAnimator move)) continue;
            float lasts = Math.max(1f, move.getDuration());
            move.setInterpolator(at -> at >= 1f ? 1f
                    : Glide.bounced(at * lasts, CHIP_PACE * lasts, damping));
        }
    }

    /** Lo que se le pone al de Android. Es otro cada vez que se abre: no hace falta quitárselo al cerrarse. */
    private final class Menu implements ViewTreeObserver.OnPreDrawListener, View.OnAttachStateChangeListener {
        final ViewGroup options;
        final View chip;
        boolean dressed;
        private final ViewGroup menu;
        private final MenuCard card;
        private final Path cover = new Path();
        private final RectF from = new RectF();
        private final Rect rect = new Rect();
        private final int[] at = new int[2];
        private final int[] own = new int[2];
        private final List<Runnable> undo = new ArrayList<>();
        private ViewTreeObserver watched;
        private Animator moving;
        private boolean laid;

        Menu(ViewGroup menu, View chip, ViewGroup options) {
            this.menu = menu;
            this.chip = chip;
            this.options = options;
            card = new MenuCard(menu);
        }

        void dress() {
            dressed = true;
            card.setSnug();
            if (chip.getBackground() instanceof Slab slab) card.setColor(slab.color());
            card.dress(settings, Main.scenery());
            Drawable back = menu.getBackground();
            Drawable inside = options.getBackground();
            float raised = menu.getElevation();
            undo.add(() -> {
                menu.setBackground(back);
                options.setBackground(inside);
                menu.setElevation(raised);
                menu.setClipToOutline(true);
            });
            // Con la sombra de lo que se pinta, y no la de Android.
            menu.setElevation(0f);
            menu.setBackground(card.back());
            options.setBackground(null);
            watched = menu.getViewTreeObserver();
            watched.addOnPreDrawListener(this);
            menu.addOnAttachStateChangeListener(this);
        }

        private void undress() {
            if (!dressed) return;
            dressed = false;
            stop();
            card.undress();
            Collections.reverse(undo);
            undo.forEach(Runnable::run);
            undo.clear();
            menu.setAlpha(1f);
        }

        private void stop() {
            if (watched != null && watched.isAlive()) watched.removeOnPreDrawListener(this);
            watched = null;
            menu.removeOnAttachStateChangeListener(this);
            if (moving != null) moving.cancel();
            moving = null;
        }

        @Override
        public boolean onPreDraw() {
            if (!dressed) return true;
            guard(Part.MENU, this::follow);
            if (!isOn(Part.MENU)) undress();
            return true;
        }

        private void follow() {
            // Hasta que sus animaciones no empiezan, no está en su sitio.
            if (!laid && (menu.getAlpha() < 1f || menu.getWidth() == 0)) return;
            // La recorta su animación, y al acabar la deja como estaba.
            if (menu.getClipToOutline()) menu.setClipToOutline(false);
            if (locate()) {
                float round = Slab.corner(settings, from.height());
                cover.rewind();
                cover.addRoundRect(from, round, round, Path.Direction.CW);
                card.comeFrom(cover);
            }
            if (laid) return;
            laid = true;
            List<View> rows = new ArrayList<>();
            for (int i = 0; i < options.getChildCount(); i++) {
                if (options.getChildAt(i).getVisibility() == View.VISIBLE) rows.add(options.getChildAt(i));
            }
            unclip();
            card.lay(from, rows, List.of());
            for (View row : rows) {
                Drawable back = row.getBackground();
                undo.add(() -> row.setBackground(back));
                row.setBackground(card.touch());
                paint((ViewGroup) row);
            }
            move(true, Long.MAX_VALUE);
        }

        /** @return si sale del marcador; girado no se sabe dónde cae, y sale de su esquina */
        private boolean locate() {
            chip.getOutlineProvider().getOutline(chip, outline);
            float scale = menu.getScaleX();
            if (menu.getRotation() != 0f || scale <= 0f || !outline.getRect(rect)) {
                float drop = DROP_DP * menu.getResources().getDisplayMetrics().density;
                from.set(0f, 0f, drop, drop);
                return false;
            }
            chip.getLocationOnScreen(at);
            menu.getLocationOnScreen(own);
            from.set(rect);
            from.offset((at[0] - own[0]) / scale, (at[1] - own[1]) / scale);
            return true;
        }

        /** Al rebotar, las opciones se salen un poco de su sitio; si hay que desplazarlas, no. */
        private void unclip() {
            for (View up = options; up instanceof ViewGroup group; up = (View) up.getParent()) {
                if (up.getHeight() > menu.getHeight()) return;
                boolean clips = group.getClipChildren();
                boolean clipsPadding = group.getClipToPadding();
                undo.add(() -> {
                    group.setClipChildren(clips);
                    group.setClipToPadding(clipsPadding);
                });
                group.setClipChildren(false);
                group.setClipToPadding(false);
                if (up == menu) return;
            }
        }

        private void paint(ViewGroup row) {
            ColorStateList ink = ColorStateList.valueOf(card.ink());
            for (int i = 0; i < row.getChildCount(); i++) {
                View child = row.getChildAt(i);
                if (child instanceof TextView text) {
                    ColorStateList color = text.getTextColors();
                    undo.add(() -> text.setTextColor(color));
                    text.setTextColor(ink);
                } else if (child.getBackgroundTintList() != null) {
                    ColorStateList tint = child.getBackgroundTintList();
                    undo.add(() -> child.setBackgroundTintList(tint));
                    child.setBackgroundTintList(ink);
                }
            }
        }

        /** @param most lo que tarda Android en quitarlo */
        void close(long most) {
            if (laid) move(false, most);
        }

        private void move(boolean opening, long most) {
            if (moving != null) moving.cancel();
            moving = card.animator(opening);
            if (moving.getDuration() > most && most > 0) moving.setDuration(most);
            moving.start();
        }

        @Override
        public void onViewAttachedToWindow(View view) {}

        @Override
        public void onViewDetachedFromWindow(View view) {
            stop();
        }
    }
}
