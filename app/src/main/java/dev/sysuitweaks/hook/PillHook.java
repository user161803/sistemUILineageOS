package dev.sysuitweaks.hook;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.graphics.Rect;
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
import dev.sysuitweaks.Prefs;
import dev.sysuitweaks.pill.PillView;
import dev.sysuitweaks.pill.PlayerCard;
import dev.sysuitweaks.pill.PlayerSheet;
import dev.sysuitweaks.pill.Track;

/**
 * Pone una píldora con lo que suena entre los dos accesos rápidos del bloqueo.
 *
 * Es una vista más de keyguard_root_view, así que SystemUI la desvanece y mueve con el resto. Ese
 * hueco lo comparte con el texto de indicaciones ("Cargando…"), que se oculta mientras se ve.
 */
final class PillHook implements ViewTreeObserver.OnPreDrawListener {
    private static final String WINDOW = "com.android.systemui.shade.NotificationShadeWindowView";
    private static final String MEDIA = "com.android.systemui.media.controls.ui.controller.";
    private static final String PANEL =
            "com.android.systemui.shade.NotificationPanelViewController";
    private static final String INDICATIONS =
            "com.android.systemui.keyguard.KeyguardIndicationRotateTextViewController";
    private static final int STATE_KEYGUARD = 1;
    private static final int FADE_MS = 250;
    private static final int GAP_DP = 8;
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
    private View fingerprint;
    private NowPlaying nowPlaying;
    private Track track;
    private Bundle settings = Bundle.EMPTY;
    private Object indications;
    private Object statusBar;
    private ValueAnimator fade;
    private boolean wanted;
    /** 0..1: aparición y desaparición propias. */
    private float shown;
    /** Alfa que SystemUI da a los accesos rápidos. */
    private float follow = 1f;
    private boolean broken;

    void install(ClassLoader loader) {
        XposedHelpers.findAndHookMethod(WINDOW, loader, "onAttachedToWindow", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                View window = (View) param.thisObject;
                window.post(() -> guard(() -> attach(window)));
            }
        });
        optional("cerrar los controles al tocar fuera", () -> XposedHelpers.findAndHookMethod(
                WINDOW, loader, "dispatchTouchEvent", MotionEvent.class, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                if (sheet == null) return;
                guard(() -> sheet.onWindowTouch((MotionEvent) param.args[0]));
            }
        }));
        Main.onSettingsChanged(() -> guard(this::apply));

        // Lo que sigue es prescindible: sin ello la píldora funciona, pero con menos opciones.
        optional("ocultar el reproductor", () -> {
            hideFrom(loader, "KeyguardMediaController", "refreshMediaPosition");
            hideFrom(loader, "MediaHierarchyManager", "calculateLocation");
        });
        optional("mantener el reloj grande", () -> keepLargeClock(loader));
        optional("dejar paso a los avisos", () -> hookAll(loader, INDICATIONS, "updateIndication",
                new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                indications = param.thisObject;
            }
        }));
    }

    private static void optional(String name, Runnable hook) {
        try {
            hook.run();
        } catch (Throwable t) {
            Main.log("píldora sin: " + name, t);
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
     * Hace creer a ese método que el usuario ha desactivado el reproductor del bloqueo en los
     * ajustes de Android. No se toca el ajuste de verdad, que sobreviviría al módulo.
     */
    private void hideFrom(ClassLoader loader, String type, String method) {
        String allowed = "allowMediaPlayerOnLockScreen";
        XposedHelpers.findField(XposedHelpers.findClass(MEDIA + type, loader), allowed);
        hookAll(loader, MEDIA + type, method, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                if (type.equals("KeyguardMediaController")) {
                    statusBar = Main.fieldOrNull(param.thisObject, "statusBarStateController");
                }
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

    private boolean hidesPlayer() {
        return pill != null && Prefs.PILL_HIDE_PLAYER.get(settings);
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
            Main.log("la píldora ha fallado y se desactiva", t);
            try {
                remove();
            } catch (Throwable ignored) {
                // Ya se ha registrado el fallo original.
            }
        }
    }

    private void attach(View window) {
        ViewGroup found = window.findViewById(id(window, "keyguard_root_view"));
        if (found == null) throw new IllegalStateException("no está keyguard_root_view");
        if (found == root) return;
        remove();
        root = found;
        apply();
    }

    private void apply() {
        settings = Main.prefs();
        if (root == null) return;
        if (!Prefs.PILL_ENABLED.get(settings)) {
            remove();
            return;
        }
        if (pill == null) add();
        pill.setSettings(settings);
        sheet.setSettings(settings);
        nowPlaying.setLinger(Prefs.PILL_LINGER.get(settings));
        boolean expands = Prefs.PILL_EXPAND.get(settings);
        pill.setListeners(() -> perform(Prefs.PILL_TAP.get(settings)),
                expands ? () -> perform(PillView.Action.EXPAND) : null);
        anchor();
        root.invalidate();
    }

    private void add() {
        pill = new PillView(root.getContext());
        pill.setId(pillId); // ConstraintLayout exige que todos sus hijos tengan id.
        pill.setVisibility(View.GONE);
        pill.setOnLongClickListener(v -> {
            perform(Prefs.PILL_LONG_PRESS.get(settings));
            return true;
        });
        root.addView(pill, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        sheet = new PlayerSheet(root, root.getRootView().findViewById(
                id(root, "shared_notification_container")), new PlayerCard.Listener() {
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

        root.getViewTreeObserver().addOnPreDrawListener(this);
        nowPlaying = new NowPlaying(root.getContext(), Prefs.PILL_LINGER.get(settings), next -> guard(() -> {
            track = next;
            if (pill == null) return;
            pill.setTrack(next);
            sheet.setTrack(next);
            root.invalidate();
            fadeTo(isWanted());
        }));
        nowPlaying.start();
    }

    /**
     * Sujeta la píldora entre los atajos. Hay que repetirlo: cuando SystemUI recoloca el bloqueo
     * (KeyguardBlueprintViewBinder) borra el sitio de todas las vistas y solo repone las suyas.
     *
     * @return si ha hecho falta cambiar algo
     */
    private boolean anchor() {
        // ConstraintLayout es el de SystemUI: el módulo no puede usar la clase directamente.
        ViewGroup.MarginLayoutParams params =
                (ViewGroup.MarginLayoutParams) pill.getLayoutParams();
        int startId = id(root, "start_button");
        int endId = id(root, "end_button");
        int gap = dp(GAP_DP);
        if (params.width == ViewGroup.LayoutParams.WRAP_CONTENT
                && params.height == pill.heightPx()
                && params.leftMargin == gap && params.rightMargin == gap
                && XposedHelpers.getIntField(params, "leftToRight") == startId
                && XposedHelpers.getIntField(params, "rightToLeft") == endId
                && XposedHelpers.getIntField(params, "topToTop") == startId
                && XposedHelpers.getIntField(params, "bottomToBottom") == startId
                && XposedHelpers.getBooleanField(params, "constrainedWidth")) {
            return false;
        }
        params.width = ViewGroup.LayoutParams.WRAP_CONTENT;
        params.height = pill.heightPx();
        params.leftMargin = params.rightMargin = gap;
        XposedHelpers.setIntField(params, "leftToRight", startId);
        XposedHelpers.setIntField(params, "rightToLeft", endId);
        XposedHelpers.setIntField(params, "topToTop", startId);
        XposedHelpers.setIntField(params, "bottomToBottom", startId);
        XposedHelpers.setBooleanField(params, "constrainedWidth", true);
        pill.setLayoutParams(params);
        return true;
    }

    private void perform(PillView.Action action) {
        guard(() -> {
            if (action == PillView.Action.EXPAND) sheet.setOpen(true);
            else nowPlaying.perform(action);
        });
    }

    private void remove() {
        if (fade != null) fade.cancel();
        if (nowPlaying != null) nowPlaying.stop(); // Avisa una última vez.
        if (sheet != null) sheet.remove();
        sheet = null;
        shortcutsAlpha(1f);
        if (indicationArea != null) indicationArea.setClipBounds(null);
        if (pill != null) {
            root.getViewTreeObserver().removeOnPreDrawListener(this);
            root.removeView(pill);
        }
        nowPlaying = null;
        pill = null;
        track = null;
        start = end = indicationArea = fingerprint = null;
        wanted = false;
        shown = 0f;
    }

    @Override
    public boolean onPreDraw() {
        guard(this::follow);
        return true;
    }

    /** Se ajusta a lo que SystemUI haya hecho en este fotograma. */
    private void follow() {
        if (pill == null) return;
        if (anchor()) {
            // Hasta el próximo fotograma no estará en su sitio.
            pill.setTransitionAlpha(0f);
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
        pill.setAmbient(ambient);
        shiftWithIndication();
        sheet.follow(doze > 0f ? 0f : follow * root.getAlpha(), pill, fingerprint, start);
        pill.setTransitionAlpha(shown * Math.max(follow, ambient) * sheet.pillAlpha());
        shortcutsAlpha(sheet.shortcutsAlpha());

        View area = indicationArea;
        if (area != null) {
            boolean covered = wanted && (doze < 0.5f || ambient > 0f);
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
        pill.setTranslationY((area == null ? 0f : area.getTranslationY())
                - dp(Prefs.PILL_OFFSET.get(settings)));
    }

    /** Aparte de "alpha", que es de SystemUI y dice si se ve el bloqueo. */
    private void shortcutsAlpha(float alpha) {
        if (start != null) start.setTransitionAlpha(alpha);
        if (end != null) end.setTransitionAlpha(alpha);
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
        if (track == null) return false;
        if (!Prefs.PILL_YIELD.get(settings) || indications == null || dozeAmount() > 0.5f) {
            return true;
        }
        return !IMPORTANT.contains(XposedHelpers.getIntField(indications, "mCurrIndicationType"));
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
        if (fade != null) fade.cancel();
        if (visible) pill.setVisibility(View.VISIBLE);
        ValueAnimator animator = ValueAnimator.ofFloat(shown, visible ? 1f : 0f);
        animator.setDuration(FADE_MS);
        animator.addUpdateListener(a -> {
            shown = (float) a.getAnimatedValue();
            root.invalidate();
        });
        animator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (animation == fade && !wanted && pill != null) pill.setVisibility(View.GONE);
            }
        });
        fade = animator;
        animator.start();
    }

    private View find(String name) {
        return root.findViewById(id(root, name));
    }

    private static int id(View view, String name) {
        return view.getResources().getIdentifier(name, "id", "com.android.systemui");
    }

    private int dp(int value) {
        return Math.round(value * root.getResources().getDisplayMetrics().density);
    }
}
