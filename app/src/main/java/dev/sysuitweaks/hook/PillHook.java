package dev.sysuitweaks.hook;

import android.graphics.Matrix;
import android.graphics.Rect;
import android.os.Build;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.Set;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import dev.sysuitweaks.AppRule;
import dev.sysuitweaks.Prefs;
import dev.sysuitweaks.anim.Motion;
import dev.sysuitweaks.pill.BubbleView;
import dev.sysuitweaks.pill.Glide;
import dev.sysuitweaks.pill.Linger;
import dev.sysuitweaks.pill.PillView;
import dev.sysuitweaks.pill.PlayerCard;
import dev.sysuitweaks.pill.PlayerSheet;
import dev.sysuitweaks.pill.Scenery;
import dev.sysuitweaks.pill.Track;

/**
 * Pone una píldora con lo que suena entre los dos accesos rápidos del bloqueo, y con ella la burbuja
 * de notificaciones, que comparte la fila.
 *
 * Es una vista más de keyguard_root_view, así que SystemUI la desvanece y mueve con el resto. Ese
 * hueco lo comparte con el texto de indicaciones ("Cargando…"), que se oculta mientras se ve.
 */
final class PillHook implements ViewTreeObserver.OnPreDrawListener {
    private static final String WINDOW = "com.android.systemui.shade.NotificationShadeWindowView";
    private static final String MEDIA = "com.android.systemui.media.controls.ui.controller.";
    /** Los sitios del reproductor, según MediaHierarchyManager. */
    private static final int PLAYER_IN_QUICK_SETTINGS = 0;
    private static final int PLAYER_IN_COLLAPSED_SETTINGS = 1;
    private static final int PLAYER_ON_LOCKSCREEN = 2;
    private static final String PANEL =
            "com.android.systemui.shade.NotificationPanelViewController";
    private static final String INDICATIONS =
            "com.android.systemui.keyguard.KeyguardIndicationRotateTextViewController";
    private static final int STATE_KEYGUARD = 1;
    private static final int FADE_MS = 250;
    /** Al irse primero se recoge, y eso tiene que verse. */
    private static final int LEAVE_MS = 300;
    private static final float LEAVES_LATE = 1.6f;
    /** El plasma no se desvanece, se hunde: solo se quita lo que quede al final. */
    private static final float SINKS_LATE = 8f;
    private static final int LIFT_MS = 460;
    private static final float LIFT_BOUNCE = 0.74f;
    /** Lo que encoge el bloqueo al quedarse detrás del reproductor. */
    private static final float RECEDES = 0.06f;
    private static final int GAP_DP = 8;
    /** ConstraintLayout.LayoutParams.PARENT_ID */
    private static final int PARENT_ID = 0;
    private static final Rect NOTHING = new Rect();
    /**
     * Tipos de indicación que no conviene tapar: carga mal alineada, respuestas pasajeras, usuario
     * bloqueado, mensajes de huella o rostro (y su continuación) y avisos de seguridad.
     */
    private static final Set<Integer> IMPORTANT = Set.of(4, 5, 8, 11, 12, 14, 15, 16);

    private final int pillId = View.generateViewId();
    private ViewGroup root;
    private View start;
    private View end;
    private View indicationArea;
    private PillView pill;
    private PlayerSheet sheet;
    private LyricsFinder lyrics;
    private WallpaperReader wallpaper;
    /** Lo que hay detrás de todo, o null si no se sabe. */
    private Scenery scenery;
    private final BubbleHook notifications = new BubbleHook();
    private BubbleView bubble;
    private View shared;
    private View fingerprint;
    private NowPlaying nowPlaying;
    private Track track;
    private Bundle settings = Bundle.EMPTY;
    private Object indications;
    private Object statusBar;
    private boolean wanted;
    /** Si está fuera, y no recogida a la espera de que se encienda la pantalla. */
    private boolean out;
    private final Matrix matrix = new Matrix();
    private float depth;
    /** Lo que baja el plasma respecto al sitio de la píldora. */
    private float sunk;
    /** 0..1: aparición y desaparición propias. */
    private final Glide shown = Glide.fraction(() -> {
        if (pill == null) return;
        if (!wanted && shown().get() == 0f) pill.setVisibility(View.GONE);
        root.invalidate();
    });
    private boolean fast;
    /** Alfa que SystemUI da a los accesos rápidos. */
    private float follow = 1f;
    /** Lo que deja ver del bloqueo el reproductor abierto. */
    private float behind = 1f;
    private boolean broken;
    /** Si SystemUI recortaba lo que se sale de cada vista. */
    private boolean clipped;

    void install(ClassLoader loader) {
        XposedHelpers.findAndHookMethod(WINDOW, loader, "onAttachedToWindow", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                View window = (View) param.thisObject;
                window.post(() -> guard(() -> attach(window)));
            }
        });
        optional("notification bubble", () -> notifications.install(loader));
        optional("close the list when tapping outside", () -> XposedHelpers.findAndHookMethod(
                WINDOW, loader, "dispatchTouchEvent", MotionEvent.class, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                if (bubble == null) return;
                guard(() -> {
                    if (notifications.onWindowTouch((MotionEvent) param.args[0])) {
                        param.setResult(true);
                    }
                });
            }
        }));
        Main.onSettingsChanged(() -> guard(this::apply));
        Main.onCoverChanged(() -> guard(() -> {
            if (pill != null) pill.recolor();
            if (bubble != null) bubble.invalidate();
        }));

        // Lo que sigue es prescindible: sin ello la píldora funciona, pero con menos opciones.
        optional("hide the player", () -> {
            hidePlayer(loader);
            keepPlayerInQuickSettings(loader);
        });
        optional("move the player out of sight", () -> movePlayerAtOnce(loader));
        optional("keep the large clock", () -> keepLargeClock(loader));
        optional("make way for messages", () -> hookAll(loader, INDICATIONS, "updateIndication",
                new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                indications = param.thisObject;
            }
        }));
    }

    static void optional(String name, Runnable hook) {
        try {
            hook.run();
        } catch (Throwable t) {
            Main.log("pill without: " + name, t);
        }
    }

    private static void hookAll(ClassLoader loader, String type, String method,
            XC_MethodHook hook) {
        if (XposedBridge.hookAllMethods(
                XposedHelpers.findClass(type, loader), method, hook).isEmpty()) {
            throw new NoSuchMethodError(type + "." + method);
        }
    }

    /**
     * Hace creer a SystemUI que el usuario ha desactivado el reproductor del bloqueo en los
     * ajustes de Android. No se toca el ajuste de verdad, que sobreviviría al módulo.
     */
    private void hidePlayer(ClassLoader loader) {
        String type = MEDIA + "KeyguardMediaController";
        String allowed = "allowMediaPlayerOnLockScreen";
        XposedHelpers.findField(XposedHelpers.findClass(type, loader), allowed);
        hookAll(loader, type, "refreshMediaPosition", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                statusBar = Main.fieldOrNull(param.thisObject, "statusBarStateController");
                if (!hidesPlayer()
                        || !XposedHelpers.getBooleanField(param.thisObject, allowed)) return;
                XposedHelpers.setBooleanField(param.thisObject, allowed, false);
                param.setObjectExtra("hidden", true);
            }

            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                if (param.getObjectExtra("hidden") != null) {
                    XposedHelpers.setBooleanField(param.thisObject, allowed, true);
                }
            }
        });
    }

    /**
     * El reproductor es una sola vista que viaja entre el bloqueo y los ajustes rápidos. Sin sitio en
     * el bloqueo, espera en los ajustes plegados, que es de donde viene al bloquear, y pasa a los
     * desplegados en cuanto empiezan a bajar.
     */
    private void keepPlayerInQuickSettings(ClassLoader loader) {
        hookAll(loader, MEDIA + "MediaHierarchyManager", "calculateLocation",
                new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                if (hidesPlayer() && Integer.valueOf(PLAYER_ON_LOCKSCREEN).equals(
                        param.getResult())) {
                    param.setResult(XposedHelpers.getFloatField(param.thisObject, "qsExpansion") > 0f
                            ? PLAYER_IN_QUICK_SETTINGS : PLAYER_IN_COLLAPSED_SETTINGS);
                }
            }
        });
    }

    /** Si se animaran, esas mudanzas cruzarían la pantalla de bloqueo por encima de todo. */
    private void movePlayerAtOnce(ClassLoader loader) {
        String type = MEDIA + "MediaHierarchyManager";
        String state = "statusbarState";
        XposedHelpers.findField(XposedHelpers.findClass(type, loader), state);
        hookAll(loader, type, "shouldAnimateTransition", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                if (hidesPlayer() && XposedHelpers.getIntField(param.thisObject, state)
                        == BubbleHook.STATE_KEYGUARD) {
                    param.setResult(false);
                }
            }
        });
    }

    private boolean hidesPlayer() {
        return pill != null && Prefs.PILL_ENABLED.get(settings)
                && Prefs.PILL_HIDE_PLAYER.get(settings);
    }

    /**
     * El panel encoge el reloj si hay música, aunque el reproductor esté oculto. Solo usa
     * mMediaDataManager para eso, así que se le da uno que dice que no hay; el resto de SystemUI
     * (p. ej. los ajustes rápidos) conserva el original.
     */
    private void keepLargeClock(ClassLoader loader) {
        Class<?> panel = XposedHelpers.findClass(PANEL, loader);
        Class<?> type = XposedHelpers.findField(panel, "mMediaDataManager").getType();
        XposedHelpers.findMethodExact(type, "hasActiveMedia");
        XposedBridge.hookAllConstructors(panel, new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                Object original = XposedHelpers.getObjectField(
                        param.thisObject, "mMediaDataManager");
                Object proxy = Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type},
                        (self, method, args) -> {
                    if (method.getName().equals("hasActiveMedia") && hidesPlayer()) return false;
                    try {
                        return method.invoke(original, args);
                    } catch (InvocationTargetException e) {
                        throw e.getCause();
                    }
                });
                XposedHelpers.setObjectField(param.thisObject, "mMediaDataManager", proxy);
            }
        });
    }

    /** Un fallo aquí quita la píldora; nunca debe tumbar SystemUI. */
    private void guard(Runnable action) {
        if (broken) return;
        try {
            action.run();
        } catch (Throwable t) {
            broken = true;
            Main.log("the pill has failed and is now off", t);
            try {
                remove();
            } catch (Throwable ignored) {
                // Ya se ha registrado el fallo original.
            }
        }
    }

    private void attach(View window) {
        ViewGroup found = window.findViewById(id(window, "keyguard_root_view"));
        if (found == null) throw new IllegalStateException("keyguard_root_view is missing");
        if (found == root) return;
        remove();
        root = found;
        apply();
    }

    private void apply() {
        settings = Main.prefs();
        if (root == null) return;
        boolean collects = Prefs.BUBBLE_ENABLED.get(settings);
        if (!Prefs.PILL_ENABLED.get(settings) && !collects) {
            remove();
            return;
        }
        if (pill == null) add();
        if (collects && bubble == null) {
            bubble = notifications.add(root);
            if (bubble != null) bubble.setScenery(scenery);
        } else if (!collects && bubble != null) {
            notifications.remove();
            bubble = null;
        }
        notifications.setSettings(settings);
        pill.setSettings(settings);
        sheet.setSettings(settings);
        nowPlaying.setLinger(Prefs.PILL_LINGER.get(settings));
        anchorAll();
        root.invalidate();
    }

    private void add() {
        pill = new PillView(root.getContext());
        pill.appear(false, true);
        pill.setId(pillId); // ConstraintLayout exige que todos sus hijos tengan id.
        pill.setVisibility(View.GONE);
        pill.setOnClickListener(v -> perform(Prefs.PILL_TAP.get(settings)));
        pill.setOnLongClickListener(v -> {
            perform(Prefs.PILL_LONG_PRESS.get(settings));
            return true;
        });
        pill.setPull(new PillView.Pull() {
            @Override
            public boolean isAllowed() {
                return Prefs.PILL_SWIPE.get(settings);
            }

            @Override
            public void onGrab() {
                guard(() -> {
                    notifications.setOpen(false);
                    sheet.grab();
                });
            }

            @Override
            public void onPull(float down) {
                guard(() -> sheet.drag(down));
            }

            @Override
            public void onRelease(float velocity) {
                guard(() -> sheet.release(velocity));
            }
        });
        // El plasma y las sombras se salen de su vista.
        clipped = root.getClipChildren();
        root.setClipChildren(false);
        root.addView(pill, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        shared = root.getRootView().findViewById(id(root, "shared_notification_container"));
        sheet = new PlayerSheet(root, shared, new PlayerCard.Listener() {
            @Override
            public void onAction(PillView.Action action) {
                perform(action);
            }

            @Override
            public void onSeek(long position) {
                guard(() -> nowPlaying.seekTo(position));
            }

            @Override
            public void onClose() {
                guard(() -> sheet.setOpen(false));
            }
        });

        sheet.setSpokenTitle("Player");
        root.getViewTreeObserver().addOnPreDrawListener(this);
        Linger linger = Prefs.PILL_LINGER.get(settings);
        nowPlaying = new NowPlaying(root.getContext(), linger,
                app -> AppRule.of(settings, app).where().locked(), next -> guard(() -> {
            track = next;
            if (pill == null) return;
            pill.setTrack(next);
            sheet.setTrack(next);
            root.invalidate();
            fadeTo(isWanted());
        }));
        nowPlaying.start();
        wallpaper = new WallpaperReader(root.getContext(), next -> guard(() -> {
            scenery = next;
            if (pill != null) showScenery();
        }));
        lyrics = new LyricsFinder(root.getContext(), next -> guard(() -> {
            if (sheet != null) sheet.setLyrics(next);
        }));
    }

    private void showScenery() {
        pill.setScenery(scenery);
        sheet.setScenery(scenery);
        if (bubble != null) bubble.setScenery(scenery);
        root.invalidate();
    }

    private boolean anchorAll() {
        boolean moved = anchor(pill, ViewGroup.LayoutParams.WRAP_CONTENT, pill.heightPx());
        if (bubble != null) moved |= anchor(bubble, root.getWidth(), bubble.heightPx());
        return moved;
    }

    /**
     * Sujeta la vista entre los atajos. Hay que repetirlo: cuando SystemUI recoloca el bloqueo
     * (KeyguardBlueprintViewBinder) borra el sitio de todas las vistas y solo repone las suyas.
     *
     * @return si ha hecho falta cambiar algo
     */
    private boolean anchor(View view, int width, int height) {
        // ConstraintLayout es el de SystemUI: el módulo no puede usar la clase directamente.
        ViewGroup.MarginLayoutParams params =
                (ViewGroup.MarginLayoutParams) view.getLayoutParams();
        int startId = id(root, "start_button");
        int endId = id(root, "end_button");
        // La burbuja puede ser más ancha que el hueco: va centrada en la pantalla.
        boolean fits = view == pill;
        int gap = fits ? dp(GAP_DP) : 0;
        String left = fits ? "leftToRight" : "leftToLeft";
        String right = fits ? "rightToLeft" : "rightToRight";
        int leftId = fits ? startId : PARENT_ID;
        int rightId = fits ? endId : PARENT_ID;
        if (params.width == width && params.height == height
                && params.leftMargin == gap && params.rightMargin == gap
                && XposedHelpers.getIntField(params, left) == leftId
                && XposedHelpers.getIntField(params, right) == rightId
                && XposedHelpers.getIntField(params, "topToTop") == startId
                && XposedHelpers.getIntField(params, "bottomToBottom") == startId
                && XposedHelpers.getBooleanField(params, "constrainedWidth")) {
            return false;
        }
        params.width = width;
        params.height = height;
        params.leftMargin = params.rightMargin = gap;
        XposedHelpers.setIntField(params, left, leftId);
        XposedHelpers.setIntField(params, right, rightId);
        XposedHelpers.setIntField(params, "topToTop", startId);
        XposedHelpers.setIntField(params, "bottomToBottom", startId);
        XposedHelpers.setBooleanField(params, "constrainedWidth", true);
        view.setLayoutParams(params);
        return true;
    }

    private void perform(PillView.Action action) {
        guard(() -> {
            if (action != PillView.Action.EXPAND) {
                nowPlaying.perform(action);
                return;
            }
            notifications.setOpen(false);
            sheet.setOpen(true);
        });
    }

    private void remove() {
        if (nowPlaying != null) nowPlaying.stop(); // Avisa una última vez.
        if (lyrics != null) lyrics.stop();
        lyrics = null;
        if (wallpaper != null) wallpaper.stop();
        wallpaper = null;
        scenery = null;
        if (sheet != null) sheet.remove();
        sheet = null;
        notifications.remove();
        bubble = null;
        behind(1f, 0f);
        if (fingerprint != null) fingerprint.setTransitionAlpha(1f);
        if (indicationArea != null) indicationArea.setClipBounds(null);
        if (pill != null) {
            root.getViewTreeObserver().removeOnPreDrawListener(this);
            root.removeView(pill);
            root.setClipChildren(clipped);
        }
        nowPlaying = null;
        pill = null;
        track = null;
        start = end = indicationArea = fingerprint = shared = null;
        wanted = out = false;
        shown.set(0f);
    }

    @Override
    public boolean onPreDraw() {
        guard(this::follow);
        return true;
    }

    /** Se ajusta a lo que SystemUI haya hecho en este fotograma. */
    private void follow() {
        if (pill == null) return;
        if (anchorAll()) {
            // Hasta el próximo fotograma no estarán en su sitio.
            pill.setTransitionAlpha(0f);
            if (bubble != null) bubble.setTransitionAlpha(0f);
            return;
        }
        nowPlaying.checkExpired();
        findNeighbours();
        fadeTo(isWanted());

        // Durante nuestra salida del bloqueo ya se mueve todo el conjunto.
        if (!ExitSession.isRunning() && start != null && end != null) {
            follow = Math.max(start.getAlpha(), end.getAlpha());
        }
        float doze = dozeAmount();
        float ambient = Prefs.PILL_AOD.get(settings) ? doze : 0f;
        pill.setAmbient(ambient, doze == 1f);
        shiftWithIndication();
        boolean shows = wanted && (doze < 0.5f || Prefs.PILL_AOD.get(settings));
        if (shows != out) {
            out = shows;
            pill.appear(shows, doze == 1f);
        }
        pill.setEdge(root.getHeight() - pill.getY());
        pill.look();
        // Solo con el reproductor abierto: buscarla es contarle a alguien lo que suena.
        lyrics.follow(sheet.isOpen() && Prefs.PLAYER_LYRICS.get(settings) ? track : null);
        sheet.follow(doze > 0f ? 0f : follow * root.getAlpha(), pill, fingerprint);
        pill.setTransitionAlpha(Math.min(1f, (pill.flows() ? SINKS_LATE : LEAVES_LATE) * shown.get())
                * Math.max(follow, ambient) * sheet.pillAlpha());
        pill.setVeil(1f - sheet.pillAlpha());
        pill.setScaleX(sheet.pillScale());
        pill.setScaleY(sheet.pillScale());
        hurry(sheet.isMoving() || notifications.isMoving() || shown.isMoving() || pill.isMoving());
        behind(sheet.behindAlpha(), sheet.depth());
        notifications.follow(new BubbleHook.Frame(follow, doze, pill, sunk, wanted ? 1f : 0f,
                hasWarning(), start, end, fingerprint, behind));
        if (bubble != null && fingerprint != null) {
            fingerprint.setTransitionAlpha(notifications.fingerprintAlpha());
        }

        View area = indicationArea;
        if (area != null) {
            boolean covered = wanted && (doze < 0.5f || ambient > 0f)
                    || notifications.coversIndication();
            area.setClipBounds(covered ? NOTHING : null);
        }
        if (start != null && end != null && end.getLeft() > start.getRight()) {
            int room = end.getLeft() - start.getRight() - 2 * dp(GAP_DP);
            pill.setMaxWidth(Math.round(room * Prefs.PILL_WIDTH.percent(settings)));
        }
    }

    /** El texto de indicaciones se mueve unos píxeles en AOD para no quemar la pantalla. */
    private void shiftWithIndication() {
        View area = indicationArea;
        pill.setTranslationX(area == null ? 0f : area.getTranslationX());
        sunk = pill.getHeight() == 0 ? 0f : pill.sinks(root.getHeight() - pill.getBottom());
        pill.setTranslationY((area == null ? 0f : area.getTranslationY())
                - dp(Prefs.PILL_OFFSET.get(settings)) + sunk);
    }

    /**
     * Desvanece y aleja el bloqueo detrás del reproductor, salvo la huella. Se usan "transitionAlpha" y
     * "animationMatrix" porque lo demás es de SystemUI, y "alpha" dice si se ve el bloqueo.
     *
     * @param depth 0..1, lo lejos que está
     */
    private void behind(float alpha, float depth) {
        if (behind == alpha && this.depth == depth) return;
        behind = alpha;
        this.depth = depth;
        for (int i = 0; i < root.getChildCount(); i++) {
            View child = root.getChildAt(i);
            if (child != pill && child != bubble && child != fingerprint) recede(child);
        }
        if (shared != null) recede(shared);
    }

    private void recede(View view) {
        view.setTransitionAlpha(behind);
        float scale = 1f - RECEDES * depth;
        // Se aplica desde la esquina de la vista: todo se aleja hacia el centro de la pantalla.
        matrix.setScale(scale, scale, root.getWidth() / 2f - view.getLeft(),
                root.getHeight() / 2f - view.getTop());
        view.setAnimationMatrix(depth == 0f ? null : matrix);
    }

    private void findNeighbours() {
        // SystemUI puede rehacer estas vistas, p. ej. al girar o plegar.
        if (start == null || start.getParent() != root) start = find("start_button");
        if (end == null || end.getParent() != root) end = find("end_button");
        if (indicationArea == null || indicationArea.getParent() != root) {
            indicationArea = find("keyguard_indication_area");
        }
        if (fingerprint == null || fingerprint.getParent() != root) {
            fingerprint = find("device_entry_icon_view");
        }
    }

    private boolean isWanted() {
        return track != null && Prefs.PILL_ENABLED.get(settings) && !hasWarning();
    }

    /** Si hay que dejar paso a un aviso importante en el texto de indicaciones. */
    private boolean hasWarning() {
        return Prefs.PILL_YIELD.get(settings) && indications != null && dozeAmount() <= 0.5f
                && IMPORTANT.contains(
                        XposedHelpers.getIntField(indications, "mCurrIndicationType"));
    }

    /** 0 despierto, 1 en AOD; siempre 0 si no se está en el bloqueo. */
    private float dozeAmount() {
        if (statusBar == null || XposedHelpers.getIntField(statusBar, "mState") != STATE_KEYGUARD) {
            return 0f;
        }
        return XposedHelpers.getFloatField(statusBar, "mDozeAmount");
    }

    private void fadeTo(boolean visible) {
        if (visible == wanted) return;
        wanted = visible;
        if (visible) pill.setVisibility(View.VISIBLE);
        fade(shown, visible ? 1f : 0f, dozeAmount() == 1f);
        root.invalidate();
    }

    /** @param atOnce p. ej. con la pantalla siempre activa: el móvil se duerme y se quedaría a medias */
    static void fade(Glide glide, float target, boolean atOnce) {
        if (atOnce) glide.set(target); else glide.springTo(target, target == 0f ? LEAVE_MS : FADE_MS);
    }

    /** Lo mismo con un rebote, para lo que se mueve de sitio. */
    static void lift(Glide glide, float target, Motion motion, boolean atOnce) {
        if (atOnce) glide.set(target);
        else glide.bounceTo(target, LIFT_MS * motion.pace(), motion.damping(LIFT_BOUNCE));
    }

    private Glide shown() {
        return shown;
    }

    /** La pantalla va a su frecuencia más alta solo mientras se mueve algo nuestro. */
    private void hurry(boolean fast) {
        if (this.fast == fast || Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return;
        this.fast = fast;
        root.setRequestedFrameRate(fast ? View.REQUESTED_FRAME_RATE_CATEGORY_HIGH
                : View.REQUESTED_FRAME_RATE_CATEGORY_DEFAULT);
    }

    private View find(String name) {
        return root.findViewById(id(root, name));
    }

    static int id(View view, String name) {
        return view.getResources().getIdentifier(name, "id", "com.android.systemui");
    }

    private int dp(int value) {
        return Math.round(value * root.getResources().getDisplayMetrics().density);
    }
}
