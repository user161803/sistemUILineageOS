package dev.sysuitweaks.hook;

import android.app.AndroidAppHelper;
import android.app.Notification;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Matrix;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.os.AsyncTask;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.service.notification.StatusBarNotification;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;

import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import dev.sysuitweaks.AppRule;
import dev.sysuitweaks.Prefs;
import dev.sysuitweaks.anim.Motion;
import dev.sysuitweaks.pill.Glide;
import dev.sysuitweaks.pill.Material;
import dev.sysuitweaks.pill.NoteCard;
import dev.sysuitweaks.pill.Scenery;

/**
 * Viste las notificaciones del panel, y las de la lista del bloqueo, como la tarjeta que cae de la
 * isla. Solo cambia su fondo, sus esquinas, su separación y cómo se mueven: lo de dentro, los grupos
 * y los gestos son los de Android. El desenfoque del panel también es suyo, uno para todo.
 */
final class PanelHook implements ViewTreeObserver.OnPreDrawListener {
    private static final String NOTIFICATION = "com.android.systemui.statusbar.notification.";
    private static final String CARD = NOTIFICATION + "row.ActivatableNotificationView";
    private static final String ROW = NOTIFICATION + "row.ExpandableNotificationRow";
    private static final String STACK = NOTIFICATION + "stack.NotificationStackScrollLayout";
    private static final String SIZES = NOTIFICATION + "stack.NotificationStackSizeCalculator";
    private static final String SOURCE = NOTIFICATION + "SourceType$Companion$from$1";
    private static final String ROUNDABLE = NOTIFICATION + "Roundable";
    private static final String SPRINGS = NOTIFICATION + "PhysicsPropertyAnimator$Companion";
    private static final String SPRING_DATA = NOTIFICATION + "PhysicsPropertyAnimatorKt";
    private static final int STATE_KEYGUARD = 1;
    /** Los de Android. */
    private static final float STIFFNESS = 380f;
    private static final float DAMPING = 0.68f;
    private static final int SPACE_DP = 8;
    private static final int PRESS_MS = 160;
    private static final int RELEASE_MS = 420;
    private static final float BOUNCE = 0.55f;

    /** Lo que le hace falta a cada tarjeta mientras se mueve. No la retiene: Android las tira. */
    private final class Card {
        final WeakReference<View> view;
        final Glide press = Glide.fraction(this::redraw);
        final Matrix matrix = new Matrix();
        final OpenGroup group;
        boolean posed;

        Card(View view) {
            this.view = new WeakReference<>(view);
            group = new OpenGroup(view, () -> guard(this::fade));
        }

        private void fade() {
            group.show();
        }

        private void redraw() {
            View shown = view.get();
            if (shown != null) guard(() -> pose(shown, this, opened, index(shown)));
        }
    }

    /** Todas las que hay: filas, las de dentro de los grupos y donde se recogen las que no caben. */
    private final Map<View, Card> cards = new WeakHashMap<>();
    /** El de cada app que no pone color a sus notificaciones; 0 mientras se busca. */
    private final Map<String, Integer> icons = new HashMap<>();
    private final Handler main = new Handler(Looper.getMainLooper());
    private Bundle settings = Bundle.EMPTY;
    private ViewGroup stack;
    private Object sizes;
    /** La separación que pone Android. */
    private int usualSpace;
    /** Con qué se piden las esquinas de arriba y las de abajo, y en nombre de quién. */
    private final Method[] rounds = new Method[2];
    private Object source;
    private WallpaperReader wallpaper;
    private Scenery scenery;
    private boolean on;
    private boolean onKeyguard;
    private float opened;
    private boolean broken;

    void install(ClassLoader loader) {
        Class<?> card = XposedHelpers.findClass(CARD, loader);
        Class<?> row = XposedHelpers.findClass(ROW, loader);
        Class<?> list = XposedHelpers.findClass(STACK, loader);
        XposedHelpers.findField(card, "mBackgroundNormal");
        XposedHelpers.findField(card, "mRoundableState");
        Class<?> asker = XposedHelpers.findClass(SOURCE, loader);
        source = XposedHelpers.callStaticMethod(asker, "from", "SysuiTweaks");
        Class<?> roundable = XposedHelpers.findClass(ROUNDABLE, loader);
        rounds[0] = XposedHelpers.findMethodExact(
                roundable, "requestTopRoundness", float.class, asker, boolean.class);
        rounds[1] = XposedHelpers.findMethodExact(
                roundable, "requestBottomRoundness", float.class, asker, boolean.class);

        hook(card, "onFinishInflate", this::dress);
        // Cuando ya se sabe de qué app es, y cuando entra o sale de un grupo o del bloqueo.
        hook(row, "initialize", this::dress);
        hook(row, "updateBackgroundForGroupState", this::dress);
        hook(list, "initView", view -> {
            if (stack != view) {
                stack = (ViewGroup) view;
                stack.getViewTreeObserver().addOnPreDrawListener(this);
            }
            usualSpace = XposedHelpers.getIntField(stack, "mPaddingBetweenElements");
            space(); // La lista aún se está creando: ya se colocará.
        });
        if (XposedBridge.hookAllMethods(card, "calculateMaxRadius", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                if (!on || broken) return;
                param.setResult(corner());
            }
        }).isEmpty()) {
            throw new NoSuchMethodError(CARD + ".calculateMaxRadius");
        }
        Main.onSettingsChanged(() -> guard(this::apply));
        Main.onCoverChanged(() -> guard(() -> {
            for (View view : cards.keySet()) {
                NoteCard dressed = card(view);
                if (dressed != null) dressed.recolor();
                NoteCard head = cards.get(view).group.head();
                if (head != null) head.recolor();
            }
        }));

        optional("the space on the lock screen", () -> XposedBridge.hookAllMethods(
                XposedHelpers.findClass(SIZES, loader), "updateResources", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                sizes = param.thisObject;
                guard(PanelHook.this::space);
            }
        }));
        optional("sink when pressed", () -> XposedBridge.hookAllMethods(
                card, "dispatchTouchEvent", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                if (on) guard(() -> touch((View) param.thisObject, (MotionEvent) param.args[0],
                        Boolean.TRUE.equals(param.getResult())));
            }
        }));
        optional("the motion of the style", () -> springs(loader));
    }

    private interface Step {
        void run(View view);
    }

    private void hook(Class<?> type, String method, Step step) {
        if (XposedBridge.hookAllMethods(type, method, new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                // Android crea algunas en otro hilo; a esas les llega luego, con "initialize".
                if (Looper.myLooper() != main.getLooper()) return;
                guard(() -> step.run((View) param.thisObject));
            }
        }).isEmpty()) {
            throw new NoSuchMethodError(type.getName() + "." + method);
        }
    }

    /** Android ya las mueve con muelles, siempre iguales: les da el carácter del estilo. */
    private void springs(ClassLoader loader) {
        Class<?> data = XposedHelpers.findClass(SPRING_DATA, loader);
        XposedBridge.hookAllMethods(XposedHelpers.findClass(SPRINGS, loader), "setProperty",
                new XC_MethodHook() {
            private boolean works = true;

            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                Motion motion = Prefs.MOTION.get(settings);
                if (!on || broken || !works || motion == Motion.NATURAL
                        || !Boolean.TRUE.equals(param.args[4])) return;
                try {
                    Object spring = XposedHelpers.getObjectField(XposedHelpers.callStaticMethod(
                            data, "obtainPropertyData", param.args[0], param.args[1]), "animator");
                    if (spring == null) return;
                    Object force = XposedHelpers.callMethod(spring, "getSpring");
                    XposedHelpers.callMethod(force, "setStiffness",
                            STIFFNESS / (motion.pace() * motion.pace()));
                    XposedHelpers.callMethod(force, "setDampingRatio", motion.damping(DAMPING));
                } catch (Throwable t) {
                    works = false;
                    Main.log("panel: the cards move as in Android", t);
                }
            }
        });
    }

    private void apply() {
        settings = Main.prefs();
        on = Prefs.PANEL_ENABLED.get(settings);
        boolean behind = on && Prefs.PANEL_LOCKED.get(settings)
                && Prefs.PILL_MATERIAL.get(settings) != Material.PLAIN;
        if (behind && wallpaper == null) {
            wallpaper = new WallpaperReader(AndroidAppHelper.currentApplication(),
                    next -> guard(() -> {
                scenery = next;
                dressAll();
            }));
        } else if (!behind && wallpaper != null) {
            wallpaper.stop();
            wallpaper = null;
            scenery = null;
        }
        if (space()) {
            XposedHelpers.callMethod(stack, "updateContentHeight");
            XposedHelpers.callMethod(stack, "requestChildrenUpdate");
        }
        dressAll();
    }

    private void dressAll() {
        for (View view : new ArrayList<>(cards.keySet())) dress(view);
    }

    private boolean isDressed(View view) {
        return on && (Prefs.PANEL_LOCKED.get(settings) || !isOnKeyguard(view));
    }

    private static boolean isOnKeyguard(View view) {
        return XposedHelpers.getBooleanField(view, "mOnKeyguard");
    }

    private void dress(View view) {
        Card moving = cards.get(view);
        if (moving == null) cards.put(view, moving = new Card(view));
        if (!on && moving.posed) {
            moving.posed = false;
            view.setAnimationMatrix(null);
        }
        View background = (View) XposedHelpers.getObjectField(view, "mBackgroundNormal");
        if (background == null) return;
        LayerDrawable layers =
                (LayerDrawable) XposedHelpers.getObjectField(background, "mBackground");
        if (layers == null) return;
        NoteCard card = layers.getDrawable(0) instanceof NoteCard found ? found : null;
        if (!isDressed(view)) {
            if (card == null) return;
            if (isRow(view)) moving.group.undo(view);
            layers.setDrawable(0, card.original);
            repaint(background);
            round(view, false);
            return;
        }
        boolean isNew = card == null;
        if (isNew) {
            card = new NoteCard(background, layers.getDrawable(0));
            layers.setDrawable(0, card);
        }
        StatusBarNotification sbn = notification(view);
        card.setLined(sbn != null);
        if (sbn != null) {
            int chosen = AppRule.of(settings, sbn.getPackageName()).color();
            int own = sbn.getNotification().color;
            card.setApp(chosen != 0 ? chosen : own != Notification.COLOR_DEFAULT ? own | 0xFF000000
                    : iconColor(sbn.getPackageName()), chosen != 0,
                    XposedHelpers.getIntField(view, "mBgTint") != 0);
        }
        card.setScenery(isOnKeyguard(view) ? scenery : null);
        // Al desbloquear con la pantalla aún a oscuras, nadie más avisaría de que ya se ha encendido.
        if (!isOnKeyguard(view)) card.setAwake(1f);
        card.setSettings(settings);
        if (isNew) repaint(background);
        round(view, true);
        if (isRow(view)) {
            moving.group.update(view, card, Prefs.PANEL_SPLIT.get(settings), corner(),
                    Prefs.MOTION.get(settings).pace());
            // Las de dentro no deciden: van con su grupo.
            View parent = OpenGroup.of(view);
            Card group = parent == null ? null : cards.get(parent);
            if (group != null && group.group.isDressed()) group.group.show();
            else if (!moving.group.isDressed()) OpenGroup.restore(view);
        }
    }

    /** Que Android vuelva a darle su color y su forma a lo que haya ahora. */
    private static void repaint(View background) {
        XposedHelpers.callMethod(background, "setTint",
                XposedHelpers.getIntField(background, "mTintColor"));
        XposedHelpers.callMethod(background, "updateBackgroundRadii");
    }

    /** Las esquinas se piden como las piden las partes de SystemUI: así también recortan lo de dentro. */
    private void round(View view, boolean dressed) {
        Object state = XposedHelpers.getObjectField(view, "mRoundableState");
        float radius = (float) XposedHelpers.callMethod(view, "calculateMaxRadius");
        if (XposedHelpers.getFloatField(state, "maxRadius") != radius) {
            XposedHelpers.setFloatField(state, "maxRadius", radius);
            XposedHelpers.callMethod(view, "applyRoundnessAndInvalidate");
        }
        boolean alone = dressed && Prefs.PANEL_SPLIT.get(settings) && !isInBundle(view)
                && notification(view) != null;
        try {
            for (Method round : rounds) round.invoke(view, alone ? 1f : 0f, source, false);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private float corner() {
        return NoteCard.corner(settings, AndroidAppHelper.currentApplication().getResources()
                .getDisplayMetrics().density);
    }

    /** En los montones que hace Android con las de poca importancia, que siguen juntas. */
    private static boolean isInBundle(View view) {
        if (!isRow(view) || !(boolean) XposedHelpers.callMethod(view, "isChildInGroup")) return false;
        Object parent = XposedHelpers.getObjectField(view, "mNotificationParent");
        return parent != null && XposedHelpers.getBooleanField(parent, "mIsBundle");
    }

    private static boolean isRow(View view) {
        return view.getClass().getName().equals(ROW);
    }

    private static StatusBarNotification notification(View view) {
        Object entry = isRow(view) ? XposedHelpers.getObjectField(view, "mEntryAdapter") : null;
        return entry == null ? null
                : (StatusBarNotification) XposedHelpers.callMethod(entry, "getSbn");
    }

    /** Mirar un icono tarda más que un fotograma: la primera vez se hace aparte. */
    private int iconColor(String app) {
        Integer known = icons.get(app);
        if (known != null) return known;
        icons.put(app, 0);
        Context context = AndroidAppHelper.currentApplication();
        AsyncTask.THREAD_POOL_EXECUTOR.execute(() -> {
            try {
                Drawable icon = context.getPackageManager().getApplicationIcon(app).mutate();
                int color = NoteCard.colorOf(icon);
                main.post(() -> guard(() -> {
                    icons.put(app, color);
                    dressAll();
                }));
            } catch (PackageManager.NameNotFoundException | RuntimeException e) {
                // P. ej. una app que solo está en el perfil de trabajo: se queda sin color.
            }
        });
        return 0;
    }

    /**
     * SystemUI guarda la separación en cuatro sitios, y todos tienen que decir lo mismo.
     *
     * @return si ha cambiado
     */
    private boolean space() {
        if (stack == null) return false;
        int space = usualSpace;
        if (on && Prefs.PANEL_SPLIT.get(settings)) {
            space = Math.round(SPACE_DP * stack.getResources().getDisplayMetrics().density);
        }
        boolean changes = XposedHelpers.getIntField(stack, "mPaddingBetweenElements") != space;
        XposedHelpers.setIntField(stack, "mPaddingBetweenElements", space);
        XposedHelpers.setFloatField(XposedHelpers.getObjectField(stack, "mStackScrollAlgorithm"),
                "mPaddingBetweenElements", space);
        Object shelf = XposedHelpers.getObjectField(stack, "mShelf");
        if (shelf != null) XposedHelpers.setIntField(shelf, "mPaddingBetweenElements", space);
        if (sizes != null) {
            XposedHelpers.setObjectField(XposedHelpers.getObjectField(
                    sizes, "dividerHeight$delegate"), "value", (float) space);
        }
        return changes;
    }

    @Override
    public boolean onPreDraw() {
        if (on && !broken) guard(this::follow);
        return true;
    }

    private void follow() {
        Object ambient = XposedHelpers.getObjectField(stack, "mAmbientState");
        onKeyguard = XposedHelpers.getIntField(stack, "mStatusBarState") == STATE_KEYGUARD;
        float now = onKeyguard ? 1f : XposedHelpers.getFloatField(ambient, "mExpansionFraction");
        if (opened == 0f && now > 0f) {
            // Han podido cambiar de color, o crearse el resto de la lista, mientras tanto.
            space();
            dressAll();
        }
        boolean arrived = now != opened && (now == 0f || now == 1f);
        opened = now;
        if (now > 0f && now < 1f) {
            // También las que no se ven: Android las puede enseñar en este mismo fotograma, después de esto.
            int index = 0;
            for (int i = 0; i < stack.getChildCount(); i++) {
                View view = stack.getChildAt(i);
                Card card = cards.get(view);
                if (card == null) continue;
                pose(view, card, now, index);
                if (view.getVisibility() == View.VISIBLE) index++;
            }
        } else if (arrived) {
            // Todas, estén donde estén: a la que se quede a medias no la vuelve a mover nadie.
            cards.forEach((view, card) -> {
                if (card.posed) pose(view, card, now, 0);
            });
        }
        for (int i = 0; i < stack.getChildCount(); i++) {
            Card card = cards.get(stack.getChildAt(i));
            if (card != null) card.group.follow();
        }
        if (onKeyguard) {
            float awake = 1f - XposedHelpers.getFloatField(ambient, "mDozeAmount");
            cards.forEach((view, moving) -> {
                if (!view.isShown()) return;
                settle(card(view), awake);
                settle(moving.group.head(), awake);
            });
        }
    }

    /** En el bloqueo enseñan el fondo de pantalla que tienen detrás: si se mueven, cambia. */
    private static void settle(NoteCard card, float awake) {
        if (card == null) return;
        card.setAwake(awake);
        if (card.hasMoved()) card.view.invalidate();
    }

    /** @return la que se le ha puesto, o null si lleva la de Android */
    static NoteCard card(View view) {
        Object background = XposedHelpers.getObjectField(view, "mBackgroundNormal");
        return background != null
                && XposedHelpers.getObjectField(background, "mBackground") instanceof LayerDrawable all
                && all.getDrawable(0) instanceof NoteCard card ? card : null;
    }

    private int index(View view) {
        int index = 0;
        for (int i = 0; i < stack.getChildCount() && stack.getChildAt(i) != view; i++) {
            if (stack.getChildAt(i).getVisibility() == View.VISIBLE
                    && cards.containsKey(stack.getChildAt(i))) index++;
        }
        return index;
    }

    private void pose(View view, Card card, float opened, int index) {
        // Los avisos de Android salen con el panel cerrado: esos no llegan con él.
        boolean arrives = opened > 0f && view.getParent() == stack && !isPinned(view);
        boolean moves = NoteCard.pose(
                card.matrix, view, arrives ? opened : 1f, index, card.press.get());
        if (!moves && !card.posed) return;
        card.posed = moves;
        view.setAnimationMatrix(moves ? card.matrix : null);
    }

    private static boolean isPinned(View view) {
        return isRow(view) && (boolean) XposedHelpers.callMethod(view, "isPinned");
    }

    /** @param taken si lo ha querido ella o algo de dentro; si no, no se le dirá cuándo se levanta el dedo */
    private void touch(View view, MotionEvent event, boolean taken) {
        Card card = cards.get(view);
        if (card == null) return;
        Motion motion = Prefs.MOTION.get(settings);
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> {
                // En un grupo abierto se pulsa la de dentro, no el grupo entero.
                if (!taken || !isDressed(view) || isRow(view)
                        && (boolean) XposedHelpers.callMethod(view, "isSummaryWithChildren")
                        && (boolean) XposedHelpers.callMethod(view, "isGroupExpanded")) return;
                card.press.springTo(1f, PRESS_MS * motion.pace());
            }
            case MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (card.press.target() != 0f) {
                    card.press.bounceTo(0f, RELEASE_MS * motion.pace(), motion.damping(BOUNCE));
                }
            }
            default -> { }
        }
    }

    private static void optional(String what, Runnable step) {
        try {
            step.run();
        } catch (Throwable t) {
            Main.log("panel: without " + what, t);
        }
    }

    /** Si algo falla, todo vuelve a ser como en Android. */
    private void guard(Runnable step) {
        if (broken) return;
        try {
            step.run();
        } catch (Throwable t) {
            broken = true;
            on = false;
            Main.log("panel failed, leaving the notifications as in Android", t);
            for (View view : new ArrayList<>(cards.keySet())) {
                try {
                    dress(view);
                } catch (Throwable ignored) {
                    // Lo que no se pueda deshacer se queda como está.
                }
            }
            try {
                space();
            } catch (Throwable ignored) {
                // Lo mismo.
            }
        }
    }
}
