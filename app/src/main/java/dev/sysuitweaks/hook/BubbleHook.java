package dev.sysuitweaks.hook;

import android.app.Notification;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.Icon;
import android.os.Bundle;
import android.os.SystemClock;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import dev.sysuitweaks.AppRule;
import dev.sysuitweaks.Prefs;
import dev.sysuitweaks.pill.BubbleView;
import dev.sysuitweaks.pill.Glide;
import dev.sysuitweaks.pill.PillView;
import dev.sysuitweaks.pill.Pulse;

/**
 * Recoge las notificaciones del bloqueo en una burbuja. Al tocarla o subirla, la lista sale de detrás
 * como una cortina: un solo recorrido que la lleva hasta el reloj y sigue con las que no caben.
 *
 * La lista es la de SystemUI: aquí solo se esconde y se desplaza. Así conserva los gestos, los grupos y
 * lo que el usuario haya decidido ocultar en el bloqueo.
 */
final class BubbleHook {
    private static final String STACK =
            "com.android.systemui.statusbar.notification.stack.NotificationStackScrollLayout";
    private static final String PANEL =
            "com.android.systemui.shade.NotificationPanelViewController";
    private static final String FINGERPRINT =
            "com.android.systemui.biometrics.domain.interactor.UdfpsOverlayInteractor";
    static final int STATE_KEYGUARD = 1;
    /** ANIMATION_TYPE_GO_TO_FULL_SHADE */
    private static final int TO_FULL_SHADE = 7;
    private static final int GAP_DP = 8;
    private static final int FADE_MS = 250;
    /** Desde aquí la lista recibe toques. */
    private static final float TOUCHABLE = 0.95f;
    /** Con el dedo, el reloj se encoge al pasar de la segunda y no vuelve a crecer hasta la primera. */
    private static final float CLOCK_LARGE = 0.1f;
    private static final float CLOCK_SMALL = 0.2f;
    /** Lo que tarda SystemUI en terminar de recolocar el bloqueo tras cambiar el reloj. */
    private static final int CLOCK_MS = 900;
    /** Lo que deja SystemUI a cada lado de una notificación. */
    private static final int ROW_MARGIN_DP = 16;
    /** Lo que encoge una notificación al irse por abajo. */
    private static final float SINK = 0.08f;
    private static final int NONE = Integer.MIN_VALUE;

    /**
     * Cómo está el bloqueo en este fotograma.
     *
     * @param sunk lo que baja la píldora respecto a su sitio, que es el de la burbuja si no hay música
     */
    record Frame(float follow, float doze, PillView pill, float sunk, float pillShown,
            boolean warning, View start, View end, View fingerprint, float behind) {}

    private final Runnable invalidate = this::invalidate;
    /** Lo que ha subido la primera notificación desde el borde de abajo, en píxeles. */
    private final Glide list = new Glide(() -> {
        move();
        invalidate();
    }, 1f);
    private final Glide shown = Glide.fraction(invalidate);
    /** Si está fuera, y no recogida. */
    private boolean out;
    /** 0 en el hueco de la píldora, 1 encima. */
    private final Glide lift = Glide.fraction(invalidate);
    private final Matrix matrix = new Matrix();
    private final Rect clip = new Rect();
    /** Las notificaciones que están cruzando un borde, y cuánto se ve de cada una. */
    private final Map<View, Float> crossing = new HashMap<>();
    private final Map<String, Drawable> icons = new HashMap<>();
    /** Clave y hora de cada notificación, para saber cuáles son nuevas. */
    private Map<String, Long> known = new HashMap<>();
    private int count;
    private Class<?> rowType;
    private Object panel;
    private Object udfps;
    private ClockSwitch clock;
    private ViewGroup root;
    private ViewGroup stack;
    private View placeholder;
    private View ambientIcons;
    private BubbleView bubble;
    private Pulse pulse;
    private Bundle settings = Bundle.EMPTY;
    private boolean onKeyguard;
    private boolean blocksFingerprint;
    private boolean clockLarge;
    private long clockChanged;
    /** Dónde empieza la lista abierta: debajo del reloj pequeño. */
    private float top;
    /** Dónde se esconde: encima de la fila de abajo. */
    private float bottom;
    /** Lo que ocupan todas las notificaciones. */
    private float content;
    private float shade;
    /** El margen que se le está imponiendo a SystemUI, y el que querría él. */
    private int held = NONE;
    private int wanted;
    /** Lo mismo con cuántas notificaciones enseña. */
    private int heldMax = NONE;
    private int wantedMax;
    private VelocityTracker velocity;
    private float downX;
    private float downY;
    private float dragFrom;
    private float drawn;
    /** Lo que se está dibujando la lista por debajo de donde está. */
    private float lowered;
    private boolean watching;
    private boolean dragging;

    /** Lanza un error si falta algo sin lo que la lista quedaría escondida sin remedio. */
    void install(ClassLoader loader) {
        Class<?> type = XposedHelpers.findClass(STACK, loader);
        XposedHelpers.findField(type, "mMaxDisplayedNotifications");
        XposedHelpers.findField(type, "mStatusBarState");
        rowType = XposedHelpers.findClass("com.android.systemui.statusbar.notification.row"
                + ".ExpandableNotificationRow", loader);
        XposedHelpers.findField(rowType, "mEntryAdapter");
        XposedHelpers.findAndHookMethod(type, "dispatchTouchEvent", MotionEvent.class,
                new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                if (param.thisObject == stack && isHiding()
                        && progress() < TOUCHABLE && shadeFraction() < TOUCHABLE) {
                    param.setResult(false);
                }
            }
        });
        XC_MethodHook limit = new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                if (param.thisObject != stack || !isHolding()) return;
                // Todas seguidas, sin mandar las que no caben a la barra de iconos.
                if (max() != heldMax) wantedMax = max();
                heldMax = stack.getChildCount();
                setMax(heldMax);
                // Mientras cambia el reloj, SystemUI la pasea de arriba abajo.
                int asked = padding();
                if (asked != held) wanted = asked;
                setPadding(held);
            }
        };
        for (String method : new String[] {
                "updateContentHeight", "updateStackEndHeightAndStackHeight"}) {
            if (XposedBridge.hookAllMethods(type, method, limit).isEmpty()) {
                throw new NoSuchMethodError(STACK + "." + method);
            }
        }
        PillHook.optional("keep the large clock with notifications", () ->
                XposedBridge.hookAllConstructors(XposedHelpers.findClass(PANEL, loader),
                        new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                panel = param.thisObject;
            }
        }));
        PillHook.optional("move the list to the panel in one piece", () -> moveTogether(loader));
        PillHook.optional("fingerprint with the list open", () ->
                XposedBridge.hookAllConstructors(XposedHelpers.findClass(FINGERPRINT, loader),
                        new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                udfps = param.thisObject;
            }
        }));
    }

    /**
     * Del bloqueo al panel, SystemUI mueve cada notificación un poco más tarde que la anterior. Está
     * pensado para las dos o tres que suele enseñar: con todas, unas pasan por encima de otras.
     */
    private void moveTogether(ClassLoader loader) {
        Object filter = ((Object[]) XposedHelpers.getStaticObjectField(XposedHelpers.findClass(
                STACK + "$AnimationEvent", loader), "FILTERS"))[TO_FULL_SHADE];
        XposedHelpers.findField(filter.getClass(), "hasDelays");
        if (XposedBridge.hookAllMethods(filter.getClass(), "combineFilter", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                if (bubble != null && param.args[0] == filter) {
                    XposedHelpers.setBooleanField(param.thisObject, "hasDelays", false);
                }
            }
        }).isEmpty()) {
            throw new NoSuchMethodError("AnimationFilter.combineFilter");
        }
    }

    private int max() {
        return XposedHelpers.getIntField(stack, "mMaxDisplayedNotifications");
    }

    private void setMax(int value) {
        XposedHelpers.setIntField(stack, "mMaxDisplayedNotifications", value);
    }

    private boolean isHiding() {
        return bubble != null && onKeyguard;
    }

    /** -1 es sin límite: el panel desplegado, donde no hay que tocar nada. */
    private boolean isHolding() {
        return isHiding() && held != NONE && isLocked() && max() != -1 && shadeFraction() == 0f;
    }

    private boolean isLocked() {
        return XposedHelpers.getIntField(stack, "mStatusBarState") == STATE_KEYGUARD;
    }

    private int padding() {
        return XposedHelpers.getIntField(
                XposedHelpers.getObjectField(stack, "mAmbientState"), "mTopPadding");
    }

    private void setPadding(int value) {
        XposedHelpers.setIntField(
                XposedHelpers.getObjectField(stack, "mAmbientState"), "mTopPadding", value);
    }

    /** @return la burbuja, para que la coloque quien lleva la fila de abajo, o null */
    BubbleView add(ViewGroup root) {
        ViewGroup found = root.getRootView().findViewById(PillHook.id(
                root, "notification_stack_scroller"));
        if (rowType == null || found == null) return null;
        this.root = root;
        stack = found;
        bubble = new BubbleView(root.getContext(), new BubbleView.Listener() {
            @Override
            public void onTap() {
                setOpen(true);
            }

            @Override
            public void onDrag(float up) {
                if (!dragging) pulse.start(false);
                dragging = true;
                list.set(stretch(up));
                pulse.at(isPastHalf());
            }

            @Override
            public void onRelease(float velocity) {
                letGo(velocity);
            }
        });
        pulse = new Pulse(bubble);
        bubble.setId(View.generateViewId());
        bubble.setVisibility(View.GONE);
        bubble.appear(false, true);
        out = false;
        root.addView(bubble);
        if (clock == null && panel != null) {
            PillHook.optional("keep the large clock with notifications", () -> {
                try {
                    clock = new ClockSwitch(panel);
                } catch (ReflectiveOperationException e) {
                    throw new IllegalStateException(e);
                }
            });
        }
        return bubble;
    }

    /** SystemUI crea estas vistas después que la burbuja, y las cambia si cambia el diseño. */
    private void findNeighbours() {
        placeholder = find(placeholder, "nssl_placeholder");
        ambientIcons = find(ambientIcons, "aod_notification_icon_container");
    }

    private View find(View current, String name) {
        if (current != null && current.isAttachedToWindow()) return current;
        int id = PillHook.id(root, name);
        return id == 0 ? null : root.findViewById(id);
    }

    void setSettings(Bundle settings) {
        this.settings = settings;
        if (bubble != null) bubble.setSettings(settings);
    }

    /** Deja las notificaciones como si la burbuja no existiera. */
    void remove() {
        if (bubble == null) return;
        BubbleView old = bubble;
        bubble = null;
        root.removeView(old);
        list.set(0f);
        shown.set(0f);
        release();
        if (clock != null) clock.setLarge(false);
        clockLarge = false;
        onKeyguard = false;
        known = new HashMap<>();
        count = 0;
        // Que vuelva a calcular cuántas caben.
        XposedHelpers.callMethod(stack, "updateContentHeight");
    }

    /** Suelta todo lo de SystemUI que se estaba cambiando. */
    private void release() {
        settleRows();
        letPaddingGo();
        dragging = false;
        stack.setTransitionAlpha(1f);
        lower(0f);
        stack.setClipBounds(null);
        if (ambientIcons != null) ambientIcons.setTransitionAlpha(1f);
        blockFingerprint(false);
    }

    /** Devuelve la lista a donde la habría puesto SystemUI. */
    private void letPaddingGo() {
        if (held == NONE) return;
        if (padding() == held) {
            setPadding(isLocked() && placeholder != null ? placeholder.getTop() : wanted);
        }
        if (max() == heldMax) setMax(wantedMax);
        held = heldMax = NONE;
        layOut();
    }

    private void layOut() {
        XposedHelpers.callMethod(stack, "updateContentHeight");
        XposedHelpers.callMethod(stack, "requestChildrenUpdate");
    }

    void setOpen(boolean value) {
        dragging = false;
        boolean opens = value && !known.isEmpty();
        // Al bajar no puede pasarse: no hay nada más abajo.
        list.bounceTo(opens ? travel() : 0f, Prefs.BUBBLE_DURATION.get(settings),
                opens ? Prefs.MOTION.get(settings).settling() : 1f);
    }

    /** Lo que sube la lista hasta quedar debajo del reloj. */
    private float travel() {
        return Math.max(1f, bottom - top);
    }

    /** Lo que sube hasta que se ve la última notificación. */
    private float end() {
        return Math.max(travel(), content);
    }

    private float progress() {
        return Math.min(1f, list.get() / travel());
    }

    /** Si ocupa el sitio del texto de indicaciones. */
    boolean coversIndication() {
        return bubble != null && shown.target() > 0f && lift.target() == 0f && progress() < 0.5f;
    }

    /** Lo que queda del icono de la huella: la lista abierta pasa por encima. */
    float fingerprintAlpha() {
        return bubble == null ? 1f : Math.max(0f, 1f - 2f * progress());
    }

    void follow(Frame frame) {
        if (bubble == null) return;
        findNeighbours();
        boolean now = isLocked();
        if (now != onKeyguard) {
            onKeyguard = now;
            list.set(0f);
            if (!now) release();
            // Con el panel delante no se ve cambiar, y así ya está grande al volver.
            steerClock();
        }
        List<View> rows = rows();
        update(rows, frame);
        if (!onKeyguard) {
            bubble.setTransitionAlpha(0f);
            return;
        }
        // Al bajar el panel desde el bloqueo manda SystemUI, que ya lleva la lista a su sitio. Si no
        // se llega a bajar del todo, aquí sigue como estaba.
        shade = shadeFraction();
        if (frame.doze() > 0f || frame.behind() < 0.5f || rows.isEmpty()) {
            dragging = false;
            list.set(0f);
        }
        measure(frame);
        steerClock();
        blockFingerprint(progress() > 0.5f);
        move();
        place(frame);
        fadeEdges();
        if (list.get() != drawn) {
            // SystemUI coloca las filas después de esto: hace falta otra pasada con las definitivas.
            drawn = list.get();
            root.postInvalidateOnAnimation();
        }
        stack.setTransitionAlpha(list.get() > 0f ? 1f : Math.min(1f, 2f * shade));
        if (ambientIcons != null) {
            ambientIcons.setTransitionAlpha(Prefs.BUBBLE_AOD.get(settings) ? 0f : 1f);
        }
    }

    private void steerClock() {
        if (clock == null) return;
        boolean large = dragging
                ? progress() < (clockLarge ? CLOCK_SMALL : CLOCK_LARGE) : list.target() <= 0f;
        if (large != clockLarge) {
            clockLarge = large;
            clockChanged = SystemClock.uptimeMillis();
            root.postDelayed(invalidate, CLOCK_MS + 50);
        }
        clock.setLarge(large);
    }

    /** Coloca la cortina. Hasta el reloj sube toda la lista de una pieza; después, se desplaza. */
    private void move() {
        if (!isHiding()) return;
        if (shade > 0f) {
            letPaddingGo();
            lower(0f);
            stack.setClipBounds(null);
            return;
        }
        float below = Math.max(0f, travel() - list.get());
        int padding = Math.round(top - Math.max(0f, list.get() - travel()));
        if (padding != held || padding() != held) {
            if (held == NONE) wanted = padding();
            held = padding;
            if (isHolding()) layOut();
        }
        lower(below);
        if (list.get() > 0f) {
            clip.set(0, Math.round(top - below), stack.getWidth(), Math.round(bottom - below));
            stack.setClipBounds(clip);
        } else {
            stack.setClipBounds(null);
        }
    }

    /**
     * Baja la lista entera sin que SystemUI tenga que recolocarla. Su translación la usa SystemUI, y en
     * su contenedor también está la barra de estado. Los toques no lo siguen, pero entonces no recibe.
     */
    private void lower(float by) {
        if (by == lowered) return;
        lowered = by;
        matrix.setTranslate(0f, by);
        stack.setAnimationMatrix(by == 0f ? null : matrix);
    }

    private void place(Frame frame) {
        boolean visible = !known.isEmpty()
                && (frame.doze() < 0.5f || Prefs.BUBBLE_AOD.get(settings));
        if (visible) bubble.setVisibility(View.VISIBLE);
        boolean asleep = frame.doze() == 1f;
        PillHook.fade(shown, visible ? 1f : 0f, asleep);
        if (visible != out) {
            out = visible;
            bubble.appear(visible, asleep);
        }
        if (shown.get() == 0f && !visible) bubble.setVisibility(View.GONE);
        // La primera vez aparece ya en su sitio.
        float target = frame.pillShown() > 0f && frame.pill().getVisibility() == View.VISIBLE
                || frame.warning() ? 1f : 0f;
        PillHook.lift(lift, target, Prefs.MOTION.get(settings), asleep || shown.get() == 0f);

        PillView pill = frame.pill();
        float above = pill.heightPx() / 2f + dp(GAP_DP) + bubble.heightPx() / 2f;
        bubble.setTranslationX(pill.getTranslationX());
        // Va pegada a la primera notificación, y se ensancha hasta convertirse en ella.
        float fade = 1.5f * bubble.heightPx();
        float up = Math.min(fade, list.get());
        float merged = up / fade;
        bubble.setMerge(merged * merged * (3f - 2f * merged), root.getWidth() - 2 * dp(ROW_MARGIN_DP));
        bubble.setTranslationY(pill.getTranslationY() - frame.sunk() * (1f - lift.get())
                - lift.get() * (above + pill.bump()) - up);
        float ambient = Prefs.BUBBLE_AOD.get(settings) ? frame.doze() : 0f;
        bubble.setAmbient(ambient);
        bubble.setArtColor(frame.pillShown() > 0f ? pill.artColor() : Color.BLACK);
        bubble.look();
        bubble.setTransitionAlpha(Math.min(1f, 1.6f * shown.get())
                * Math.max(frame.follow(), ambient) * Math.min(1f, 1.8f * (1f - merged)) * Math.max(0f, 1f - 3f * shade)
                * frame.behind());
        float wide = root.getWidth() - 4 * dp(GAP_DP);
        View start = frame.start();
        View end = frame.end();
        float room = start == null || end == null || end.getLeft() <= start.getRight() ? wide
                : end.getLeft() - start.getRight() - 2 * dp(GAP_DP);
        bubble.setMaxWidth(room + (wide - room) * Math.min(1f, lift.get()));
    }

    /** Mide el hueco de la lista sin que se mueva lo que ya se ve. */
    private void measure(Frame frame) {
        RectF pill = frame.pill().boundsInParent();
        float edge = (frame.pillShown() > 0f ? pill.top
                : frame.start() == null ? root.getHeight() : frame.start().getTop()) - dp(GAP_DP);
        if (edge != bottom) {
            if (list.get() > 0f) list.shift(edge - bottom);
            bottom = edge;
        }
        if (top == 0f) top = root.getHeight() / 4f; // Hasta que se vea dónde acaba el reloj.
        boolean settled = shade == 0f && !clockLarge && list.target() > 0f && placeholder != null
                && SystemClock.uptimeMillis() - clockChanged > CLOCK_MS;
        if (settled && !dragging && !list.isMoving() && placeholder.getTop() != top) {
            boolean resting = list.get() == travel();
            top = placeholder.getTop();
            if (resting) setOpen(true);
        }
        content = XposedHelpers.getFloatField(stack, "mIntrinsicContentHeight") + dp(GAP_DP);
        // P. ej. al descartar la última.
        if (!dragging && !list.isMoving() && list.get() > end()) setOpenAt(end());
    }

    private void setOpenAt(float position) {
        list.springTo(position, Prefs.BUBBLE_DURATION.get(settings));
    }

    /** Cuánto ha bajado el panel, o los ajustes rápidos: esos se abren sin salir del bloqueo. */
    private float shadeFraction() {
        Object sizes = XposedHelpers.getObjectField(stack, "mNotificationStackSizeCalculator");
        Object transition = XposedHelpers.getObjectField(
                sizes, "lockscreenShadeTransitionController");
        return Math.max(0f, Math.min(1f, Math.max(
                XposedHelpers.getFloatField(transition, "fractionToShade"),
                XposedHelpers.getFloatField(stack, "mQsExpansionFraction"))));
    }

    /** Las que cruzan un borde se desvanecen, y por abajo además se hunden un poco. */
    private void fadeEdges() {
        if (list.get() <= 0f) {
            settleRows();
            return;
        }
        crossing.keySet().removeIf(child -> {
            if (child.getParent() == stack) return false;
            settle(child);
            return true;
        });
        float offset = lowered + stack.getY();
        for (int i = 0; i < stack.getChildCount(); i++) {
            View child = stack.getChildAt(i);
            float height = height(child);
            if (child.getVisibility() != View.VISIBLE || height <= 0f) continue;
            float y = child.getY() + offset;
            float low = Math.max(0f, Math.min(1f, (bottom - y) / height));
            float high = Math.max(0f, Math.min(1f, (y + height - top) / height));
            float visible = Math.min(low, high);
            Float before = crossing.get(child);
            if (visible == (before == null ? 1f : before)) continue;
            if (visible == 1f) {
                crossing.remove(child);
                settle(child);
                continue;
            }
            crossing.put(child, visible);
            float scale = 1f - SINK * (1f - low);
            // La matriz se aplica desde la esquina de la vista, antes que su propia translación.
            matrix.setScale(scale, scale, child.getTranslationX() + child.getWidth() / 2f,
                    child.getTranslationY());
            child.setAnimationMatrix(matrix);
            child.setTransitionAlpha(visible * visible * (3f - 2f * visible));
        }
    }

    private void settleRows() {
        crossing.keySet().forEach(BubbleHook::settle);
        crossing.clear();
    }

    private static void settle(View child) {
        child.setAnimationMatrix(null);
        child.setTransitionAlpha(1f);
    }

    /** La vista puede ser más alta que lo que enseña. */
    private static float height(View child) {
        try {
            return XposedHelpers.getIntField(child, "mActualHeight");
        } catch (NoSuchFieldError e) {
            return child.getHeight();
        }
    }

    /** El sensor está por delante de todo y se quedaría con los toques a las notificaciones. */
    private void blockFingerprint(boolean block) {
        if (udfps == null || blocksFingerprint == block) return;
        blocksFingerprint = block;
        XposedHelpers.callMethod(udfps, "setHandleTouches", !block);
    }

    private List<View> rows() {
        List<View> rows = new ArrayList<>();
        for (int i = 0; i < stack.getChildCount(); i++) {
            View child = stack.getChildAt(i);
            if (rowType.isInstance(child) && child.getVisibility() != View.GONE) rows.add(child);
        }
        return rows;
    }

    /** Pone al día la burbuja y anuncia lo que haya llegado desde el último fotograma. */
    private void update(List<View> rows, Frame frame) {
        Map<String, Long> next = new LinkedHashMap<>();
        Map<String, View> byKey = new HashMap<>();
        Map<String, StatusBarNotification> all = new LinkedHashMap<>();
        int total = 0;
        for (View row : rows) {
            total += size(row);
            StatusBarNotification sbn = notification(row);
            if (sbn == null) continue;
            next.put(sbn.getKey(), sbn.getPostTime());
            byKey.put(sbn.getKey(), row);
            all.put(sbn.getKey(), sbn);
        }
        if (next.equals(known) && total == count) return;
        count = total;
        Map<String, Long> before = known;
        known = next;
        Map<String, Drawable> apps = new LinkedHashMap<>();
        for (StatusBarNotification sbn : all.values()) {
            apps.computeIfAbsent(sbn.getPackageName(), k -> icon(sbn));
        }
        bubble.setContent(new ArrayList<>(apps.values()), total,
                all.isEmpty() ? 0 : color(all.values().iterator().next()));

        // Sin nada antes es que se acaba de llegar al bloqueo, no que hayan llegado todas ahora.
        if (!onKeyguard || list.target() > 0f || frame.follow() == 0f && frame.doze() == 0f) return;
        for (StatusBarNotification sbn : all.values()) {
            Long old = before.get(sbn.getKey());
            boolean quiet = old != null
                    && (sbn.getNotification().flags & Notification.FLAG_ONLY_ALERT_ONCE) != 0;
            boolean recent = System.currentTimeMillis() - sbn.getPostTime() < 5000;
            if (!recent || quiet || old != null && old == sbn.getPostTime()) continue;
            View row = byKey.get(sbn.getKey());
            if (!alerts(row)) continue;
            bubble.announce(new BubbleView.Item(appName(sbn), summary(row, sbn), icon(sbn),
                    AppRule.of(settings, sbn.getPackageName()).color(), color(sbn)));
            return;
        }
    }

    /** El elegido para su app o, si no, el que lleve la notificación; 0 si ninguno. */
    private int color(StatusBarNotification sbn) {
        int chosen = AppRule.of(settings, sbn.getPackageName()).color();
        int own = sbn.getNotification().color;
        return chosen != 0 ? chosen : own == Notification.COLOR_DEFAULT ? 0 : own | 0xFF000000;
    }

    /** Un grupo es una sola fila, pero cuenta por todas las que lleva dentro. */
    private static int size(View row) {
        if (!XposedHelpers.getBooleanField(row, "mIsSummaryWithChildren")) return 1;
        Object children = XposedHelpers.getObjectField(row, "mChildrenContainer");
        return Math.max(1, ((List<?>) XposedHelpers.getObjectField(
                children, "mAttachedChildren")).size());
    }

    private static StatusBarNotification notification(View row) {
        Object entry = XposedHelpers.getObjectField(row, "mEntryAdapter");
        return entry == null ? null
                : (StatusBarNotification) XposedHelpers.callMethod(entry, "getSbn");
    }

    /** Las silenciosas (descargas, reproductores…) solo suman su icono. */
    private static boolean alerts(View row) {
        Object ranking = XposedHelpers.callMethod(
                XposedHelpers.getObjectField(row, "mEntryAdapter"), "getRanking");
        return ranking instanceof NotificationListenerService.Ranking r
                && r.getImportance() >= android.app.NotificationManager.IMPORTANCE_DEFAULT;
    }

    /** Lo que se puede leer sin desbloquear: si es privada, solo la versión pública de la app. */
    private static String summary(View row, StatusBarNotification sbn) {
        boolean secret;
        try {
            secret = XposedHelpers.getBooleanField(row, "mSensitive");
        } catch (Throwable t) {
            secret = true; // Ante la duda, no se enseña.
        }
        Notification visible = secret
                ? sbn.getNotification().publicVersion : sbn.getNotification();
        String fallback = "New notification";
        if (visible == null || visible.extras == null) return fallback;
        for (String key : new String[] {Notification.EXTRA_TITLE, Notification.EXTRA_TEXT}) {
            CharSequence value = visible.extras.getCharSequence(key);
            boolean repeated = value != null
                    && value.toString().contentEquals(appNameOrEmpty(visible));
            if (value != null && !value.toString().isBlank() && !repeated) {
                return value.toString().trim();
            }
        }
        return fallback;
    }

    /** El nombre que se dio la app en la notificación; su versión pública suele titularse así. */
    private static String appNameOrEmpty(Notification notification) {
        Object info = notification.extras.getParcelable("android.appInfo", ApplicationInfo.class);
        return info instanceof ApplicationInfo app && app.nonLocalizedLabel != null
                ? app.nonLocalizedLabel.toString() : "";
    }

    private String appName(StatusBarNotification sbn) {
        PackageManager packages = root.getContext().getPackageManager();
        try {
            return packages.getApplicationLabel(
                    packages.getApplicationInfo(sbn.getPackageName(), 0)).toString();
        } catch (PackageManager.NameNotFoundException e) {
            return sbn.getPackageName();
        }
    }

    private Drawable icon(StatusBarNotification sbn) {
        return icons.computeIfAbsent(sbn.getPackageName(), name -> {
            Context context = root.getContext();
            try {
                return context.getPackageManager().getApplicationIcon(name).mutate();
            } catch (PackageManager.NameNotFoundException e) {
                // P. ej. una app que solo está en el perfil de trabajo.
                Icon small = sbn.getNotification().getSmallIcon();
                Drawable loaded = small == null ? null : small.loadDrawable(context);
                return loaded != null ? loaded
                        : context.getPackageManager().getDefaultActivityIcon();
            }
        });
    }

    /**
     * Con la lista abierta, arrastrar en vertical la desplaza y tocar fuera la cierra. Lo demás (tocar
     * una notificación, apartarla, mantenerla pulsada…) sigue siendo cosa de SystemUI.
     *
     * @return si el toque se queda aquí
     */
    boolean onWindowTouch(MotionEvent event) {
        if (bubble == null) return false;
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            downX = event.getX();
            downY = event.getY();
            // Desde el borde de arriba se baja el panel, y desde la fila de abajo se desbloquea.
            watching = isHiding() && shade == 0f && list.get() > 0f
                    && downY > top / 4f && downY < bottom;
            if (!watching) return false;
            velocity = VelocityTracker.obtain();
            velocity.addMovement(event);
            // Si se estaba moviendo, el dedo la para y no toca nada más.
            if (list.isMoving()) grab(event);
            return dragging;
        }
        if (!watching) return false;
        velocity.addMovement(event);
        float right = Math.abs(event.getX() - downX);
        float down = Math.abs(event.getY() - downY);
        int slop = ViewConfiguration.get(root.getContext()).getScaledTouchSlop();
        switch (action) {
            case MotionEvent.ACTION_MOVE -> {
                if (dragging) {
                    list.set(stretch(dragFrom + downY - event.getY()));
                    pulse.at(isPastHalf());
                } else if (down > slop && down > right) {
                    grab(event);
                    // Lo que estaba debajo del dedo tiene que olvidarse de él.
                    event.setAction(MotionEvent.ACTION_CANCEL);
                    return false;
                } else if (right > slop || list.get() <= 0f) {
                    stopWatching();
                }
            }
            case MotionEvent.ACTION_UP -> {
                if (dragging) {
                    velocity.computeCurrentVelocity(1000);
                    float speed = -velocity.getYVelocity();
                    stopWatching();
                    letGo(speed);
                    return true;
                }
                stopWatching();
                float first = bottom - list.get();
                boolean onList = downY >= Math.max(top, first) && downY <= first + content;
                if (!onList && Math.max(right, down) <= slop) setOpen(false);
            }
            case MotionEvent.ACTION_CANCEL -> {
                stopWatching();
                if (dragging) letGo(0f);
            }
            default -> { }
        }
        return dragging;
    }

    private void grab(MotionEvent event) {
        list.stop();
        dragging = true;
        dragFrom = list.get();
        downY = event.getY();
        pulse.start(isPastHalf());
    }

    /** Si se quedaría abierta al soltarla despacio. */
    private boolean isPastHalf() {
        return list.get() > travel() / 2f;
    }

    private void stopWatching() {
        watching = false;
        velocity.recycle();
        velocity = null;
    }

    /** Pasado el final cede cada vez menos, como una goma. */
    private float stretch(float position) {
        float over = position - end();
        if (over <= 0f) return Math.max(0f, position);
        float room = travel();
        return end() + room * (1f - 1f / (over * 0.55f / room + 1f));
    }

    /** @param speed hacia arriba, en píxeles por segundo */
    private void letGo(float speed) {
        dragging = false;
        float landing = Glide.landing(list.get(), speed);
        float travel = travel();
        if (list.get() < travel && landing < travel) {
            list.springTo(landing > travel / 2f ? travel : 0f, speed,
                    Prefs.BUBBLE_DURATION.get(settings));
        } else {
            list.fling(speed, travel, end());
        }
        invalidate();
    }

    boolean isMoving() {
        return dragging || list.isMoving() || shown.isMoving() || lift.isMoving()
                || bubble != null && bubble.isMoving();
    }

    private void invalidate() {
        if (root != null) root.invalidate();
    }

    private int dp(int value) {
        return Math.round(value * root.getResources().getDisplayMetrics().density);
    }
}
