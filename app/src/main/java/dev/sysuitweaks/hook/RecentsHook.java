package dev.sysuitweaks.hook;

import android.animation.Animator;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.animation.TimeInterpolator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.ViewTreeObserver;
import android.widget.ImageView;
import android.widget.TextView;

import java.lang.reflect.Field;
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
import dev.sysuitweaks.pill.CardLine;
import dev.sysuitweaks.pill.Glide;
import dev.sysuitweaks.pill.MenuCard;
import dev.sysuitweaks.pill.Slab;

/**
 * Las apps recientes. Dónde va cada tarjeta, cómo se mueve y qué botones hay es del launcher, o de otro
 * módulo que lo cambie: aquí solo se viste lo que haya en cada momento, sin mover ninguna tarjeta.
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
    /** Los de Android se quedan quietos en su final, o en su principio: mueve la tarjeta. */
    private static final TimeInterpolator DONE = at -> 1f;
    private static final TimeInterpolator STILL = at -> 0f;

    /** Si falla una, las otras siguen. */
    private enum Part {
        CORNERS("the corners of the cards"), LINE("the outline of the cards"),
        BUTTONS("the buttons and the app names"), MENU("the menu of an app");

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
            }
        });
        // Por separado: si una versión del launcher cambia una, las demás siguen.
        find(Part.CORNERS, () -> findCorners(loader));
        find(Part.LINE, () -> findCards(loader));
        find(Part.BUTTONS, () -> findChips(loader));
        find(Part.MENU, () -> findMenu(loader));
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
            case LINE -> Prefs.OUTLINE.get(settings) && Prefs.RECENTS_LINE.get(settings);
            case BUTTONS, MENU -> Prefs.RECENTS_BUTTONS.get(settings);
        };
    }

    private void apply() {
        settings = Main.prefs();
        if (broken.contains(Part.CORNERS)) corner = 0f;
        else guard(Part.CORNERS, this::choose);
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
                    if (isOn(Part.LINE)) {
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
                guard(Part.CORNERS, this::corners);
                if (isOn(Part.LINE)) guard(Part.LINE, this::lines);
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
                float shown = (1f - fullscreen.getFloat(view)) * middle(view);
                for (App app : apps(view)) {
                    if (app.thumb != null) line(app, shown);
                }
            }
        }

        /** 1 en la tarjeta de en medio, y menos en las otras. */
        private float middle(View view) {
            if (view.getWidth() == 0 || view.getHeight() == 0) return 0f;
            float x = view.getLeft() + view.getTranslationX() + view.getWidth() / 2f - recents.getScrollX();
            float y = view.getTop() + view.getTranslationY() + view.getHeight() / 2f - recents.getScrollY();
            float away = Math.max(Math.abs(x - recents.getWidth() / 2f) / view.getWidth(),
                    Math.abs(y - recents.getHeight() / 2f) / view.getHeight());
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

        private void line(App app, float shown) throws ReflectiveOperationException {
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
                    bounds == null ? app.thumb.getHeight() : bounds.bottom, round, shown);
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
                dressed.put(button, new Stock(slab, () -> {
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
