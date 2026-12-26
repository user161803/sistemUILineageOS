package dev.sysuitweaks.hook;

import android.app.ActivityOptions;
import android.app.AndroidAppHelper;
import android.app.KeyguardManager;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Region;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.service.notification.NotificationListenerService;
import android.service.notification.NotificationListenerService.Ranking;
import android.service.notification.NotificationListenerService.RankingMap;
import android.service.notification.StatusBarNotification;
import android.view.AttachedSurfaceControl;
import android.view.Display;
import android.view.DisplayCutout;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.WindowInsets;
import android.view.WindowManager;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import dev.sysuitweaks.Prefs;
import dev.sysuitweaks.pill.Happening;
import dev.sysuitweaks.pill.IslandView;
import dev.sysuitweaks.pill.PillView;
import dev.sysuitweaks.pill.Track;

/**
 * Pone una isla alrededor de la cámara con el móvil desbloqueado. Va en una ventana propia, por encima
 * de la barra de estado y por debajo del panel de notificaciones; como es de SystemUI, no necesita ni
 * permisos ni un servicio en marcha.
 */
final class IslandHook implements ViewTreeObserver.OnPreDrawListener {
    private static final String STATUS_BAR = "com.android.systemui.statusbar.";
    private static final String CHIPS = STATUS_BAR + "pipeline.shared.ui.model.ChipsVisibilityModel";
    private static final String RECORDING_CHIP = "ScreenRecord";
    /** WindowManager.LayoutParams.TYPE_STATUS_BAR_ADDITIONAL, oculto para las apps. */
    private static final int ABOVE_STATUS_BAR = 2041;
    private static final long CHARGING_MS = 3500;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable charged = () -> guard(() -> {
        charging = null;
        show();
    });
    private final BroadcastReceiver events = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            guard(() -> onEvent(intent));
        }
    };
    /** Las notificaciones de algo en curso, por orden de llegada. */
    private final Map<String, Happening> notes = new LinkedHashMap<>();
    /** Lo mismo, para mirarlo desde otros hilos. */
    private final Set<String> noteKeys = ConcurrentHashMap.newKeySet();
    private final Set<String> recordings = ConcurrentHashMap.newKeySet();

    private Bundle settings = Bundle.EMPTY;
    private volatile boolean hidesChips;
    private ViewGroup statusBar;
    private Context context;
    private IslandView island;
    private NowPlaying nowPlaying;
    private Track track;
    private Happening charging;
    /** La app que tiene el usuario delante. */
    private String front = "";
    private boolean barVisible = true;
    private boolean locked;
    private boolean asleep;
    private Region touchable = new Region();
    private View spacer;
    /** Lo que ocupa la isla en la barra de estado. */
    private int width;
    /** Lo que mide el hueco de la cámara sin la isla, y lo último que le puso ella. */
    private int ownWidth;
    private int setWidth = -1;
    private boolean broken;

    void install(ClassLoader loader) {
        XposedHelpers.findAndHookMethod(STATUS_BAR + "window.StatusBarWindowView", loader,
                "onAttachedToWindow", new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                ViewGroup window = (ViewGroup) param.thisObject;
                window.post(() -> guard(() -> attach(window)));
            }
        });
        hook(loader, STATUS_BAR + "CommandQueue", "onSystemBarAttributesChanged", 8,
                new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                if ((int) param.args[0] != Display.DEFAULT_DISPLAY) return;
                boolean visible = ((int) param.args[5] & WindowInsets.Type.statusBars()) != 0;
                String app = param.args[6] == null ? "" : (String) param.args[6];
                onMain(() -> {
                    barVisible = visible;
                    front = app;
                    show();
                });
            }
        });
        hook(loader, STATUS_BAR + "policy.KeyguardStateControllerImpl", "notifyKeyguardState", 2,
                new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                boolean showing = XposedHelpers.getBooleanField(param.thisObject, "mShowing");
                onMain(() -> {
                    locked = showing;
                    show();
                });
            }
        });
        Main.onSettingsChanged(() -> guard(this::apply));

        // Sin lo que sigue funciona, pero con menos cosas que enseñar.
        optional("llamadas, temporizadores y descargas", () -> readNotifications(loader));
        optional("quitar los avisos repetidos", () -> dropChips(loader));
    }

    private static void optional(String name, Runnable hook) {
        try {
            hook.run();
        } catch (Throwable t) {
            Main.log("isla sin: " + name, t);
        }
    }

    /** Por el número de parámetros: sus tipos son internos de Android. */
    private static void hook(ClassLoader loader, String type, String method, int parameters,
            XC_MethodHook hook) {
        for (Method found : XposedHelpers.findClass(type, loader).getDeclaredMethods()) {
            if (!found.getName().equals(method) || found.getParameterCount() != parameters) continue;
            XposedBridge.hookMethod(found, hook);
            return;
        }
        throw new NoSuchMethodError(type + "." + method);
    }

    /** Los avisos de SystemUI pueden llegar en cualquier hilo; los del principal, sin esperar. */
    private void onMain(Runnable action) {
        if (Looper.getMainLooper().isCurrentThread()) guard(action);
        else handler.post(() -> guard(action));
    }

    private void readNotifications(ClassLoader loader) {
        String type = STATUS_BAR + "NotificationListener";
        hook(loader, type, "onNotificationPosted", 2, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                read((StatusBarNotification) param.args[0], (RankingMap) param.args[1]);
            }
        });
        hook(loader, type, "onNotificationRemoved", 3, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                String key = ((StatusBarNotification) param.args[0]).getKey();
                onMain(() -> note(key, null));
            }
        });
        hook(loader, type, "onListenerConnected", 0, new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                NotificationListenerService service = (NotificationListenerService) param.thisObject;
                StatusBarNotification[] all = service.getActiveNotifications();
                if (all == null) return;
                for (StatusBarNotification sbn : all) read(sbn, service.getCurrentRanking());
            }
        });
    }

    private void read(StatusBarNotification sbn, RankingMap ranks) {
        onMain(() -> {
            Context reader = context;
            if (reader == null) reader = AndroidAppHelper.currentApplication();
            Happening found = null;
            // Las que el usuario ha escondido del todo tampoco salen aquí.
            if (!isMinimal(sbn, ranks)) {
                try {
                    found = LiveNotes.read(reader, sbn);
                } catch (Throwable t) {
                    // Una notificación rara no debe llevarse por delante la isla.
                    Main.log("isla: no se entiende la notificación de " + sbn.getPackageName(), t);
                }
            }
            note(sbn.getKey(), found);
        });
    }

    private static boolean isMinimal(StatusBarNotification sbn, RankingMap ranks) {
        Ranking rank = new Ranking();
        return ranks != null && ranks.getRanking(sbn.getKey(), rank)
                && rank.getImportance() <= NotificationManager.IMPORTANCE_MIN;
    }

    private void note(String key, Happening found) {
        if (found == null && !notes.containsKey(key)) return;
        if (found == null) notes.remove(key); else notes.put(key, found);
        if (found == null) noteKeys.remove(key); else noteKeys.add(key);
        if (found != null && found.kind() == Happening.Kind.RECORDING) recordings.add(key);
        else recordings.remove(key);
        show();
    }

    /** Android pone los suyos junto al reloj: con la isla estarían dos veces. */
    private void dropChips(ClassLoader loader) {
        Class<?> model = XposedHelpers.findClass(CHIPS, loader);
        Class<?> chips = XposedHelpers.findField(model, "chips").getType();
        for (String list : new String[] {"active", "overflow", "inactive"}) {
            XposedHelpers.findField(chips, list);
        }
        XposedBridge.hookAllConstructors(model, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                if (!hidesChips || param.args.length == 0 || !chips.isInstance(param.args[0])) return;
                try {
                    param.args[0] = withoutRepeated(chips, param.args[0]);
                } catch (Throwable t) {
                    hidesChips = false;
                    Main.log("isla: no se pueden quitar los avisos repetidos", t);
                }
            }
        });
    }

    private Object withoutRepeated(Class<?> type, Object chips) {
        List<Object> kept = new ArrayList<>();
        List<?> active = (List<?>) XposedHelpers.getObjectField(chips, "active");
        for (Object chip : active) if (!isRepeated(chip)) kept.add(chip);
        if (kept.size() == active.size()) return chips;
        // El original lo comparten otras partes de SystemUI: no se toca.
        Object copy = XposedHelpers.newInstance(type);
        XposedHelpers.setObjectField(copy, "active", kept);
        for (String list : new String[] {"overflow", "inactive"}) {
            XposedHelpers.setObjectField(copy, list, XposedHelpers.getObjectField(chips, list));
        }
        return copy;
    }

    private boolean isRepeated(Object chip) {
        Object note = XposedHelpers.getObjectField(chip, "notificationKey");
        if (note != null) return noteKeys.contains(note);
        return !recordings.isEmpty()
                && RECORDING_CHIP.equals(XposedHelpers.getObjectField(chip, "key"));
    }

    /** Un fallo aquí quita la isla; nunca debe tumbar SystemUI. */
    private void guard(Runnable action) {
        if (broken) return;
        try {
            action.run();
        } catch (Throwable t) {
            broken = true;
            hidesChips = false;
            Main.log("la isla ha fallado y se desactiva", t);
            try {
                remove();
            } catch (Throwable ignored) {
                // Ya se ha registrado el fallo original.
            }
        }
    }

    private void attach(ViewGroup window) {
        Display display = window.getDisplay();
        if (window == statusBar || display == null
                || display.getDisplayId() != Display.DEFAULT_DISPLAY) return;
        remove();
        statusBar = window;
        context = window.getContext();
        apply();
    }

    private void apply() {
        settings = Main.prefs();
        if (statusBar == null) return;
        boolean enabled = Prefs.ISLAND_ENABLED.get(settings);
        if (!enabled) {
            remove();
            return;
        }
        if (island == null) add();
        island.setSettings(settings);
        nowPlaying.setLinger(Prefs.ISLAND_LINGER.get(settings));
        show();
    }

    private void add() {
        locked = context.getSystemService(KeyguardManager.class).isKeyguardLocked();
        island = new IslandView(context, new IslandView.Listener() {
            @Override
            public void onOpen(Happening what) {
                guard(() -> open(what));
            }

            @Override
            public void onDeed(PendingIntent intent) {
                send(intent);
            }

            @Override
            public void onAction(PillView.Action action) {
                guard(() -> nowPlaying.perform(action));
            }

            @Override
            public void onSeek(long position) {
                guard(() -> nowPlaying.seekTo(position));
            }

            @Override
            public void onPull(MotionEvent event) {
                guard(() -> {
                    View bar = statusBar.findViewById(PillHook.id(statusBar, "status_bar"));
                    if (bar != null) bar.dispatchTouchEvent(event);
                });
            }

            @Override
            public void onSpace(Region region, int width) {
                guard(() -> claim(region, width));
            }

            @Override
            public void onScreenChange() {
                guard(IslandHook.this::show);
            }
        });
        context.getSystemService(WindowManager.class).addView(island, params());
        statusBar.getViewTreeObserver().addOnPreDrawListener(this);

        IntentFilter filter = new IntentFilter(Intent.ACTION_POWER_CONNECTED);
        filter.addAction(Intent.ACTION_POWER_DISCONNECTED);
        filter.addAction(Intent.ACTION_SCREEN_OFF);
        filter.addAction(Intent.ACTION_SCREEN_ON);
        context.registerReceiver(events, filter, Context.RECEIVER_NOT_EXPORTED);
        nowPlaying = new NowPlaying(context, Prefs.ISLAND_LINGER.get(settings),
                next -> guard(() -> {
            track = next;
            show();
        }));
        nowPlaying.start();
    }

    private WindowManager.LayoutParams params() {
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                Math.round(IslandView.HEIGHT_DP * context.getResources().getDisplayMetrics().density),
                ABOVE_STATUS_BAR,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP;
        params.setTitle("SysuiTweaksIsland");
        params.setFitInsetsTypes(0);
        params.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        return params;
    }

    private void remove() {
        handler.removeCallbacks(charged);
        charging = null;
        if (nowPlaying != null) nowPlaying.stop(); // Avisa una última vez.
        nowPlaying = null;
        track = null;
        if (island == null) return;
        IslandView old = island;
        island = null;
        hidesChips = false;
        // Lo primero la ventana: si algo de lo demás falla, que no se quede puesta.
        context.getSystemService(WindowManager.class).removeViewImmediate(old);
        statusBar.getViewTreeObserver().removeOnPreDrawListener(this);
        width = 0;
        space();
        spacer = null;
        context.unregisterReceiver(events);
    }

    /** Decide qué enseña la isla ahora mismo. */
    private void show() {
        if (island == null) return;
        List<Happening> items = new ArrayList<>();
        if (charging != null) items.add(charging);
        if (track != null && Prefs.ISLAND_MUSIC.get(settings) && !nowPlaying.app().equals(front)) {
            items.add(Happening.music(nowPlaying.app(), track, nowPlaying.opens()));
        }
        if (Prefs.ISLAND_NOTES.get(settings)) {
            // Lo que ya se tiene delante no hace falta contarlo.
            for (Happening note : notes.values()) if (!note.app().equals(front)) items.add(note);
        }
        items.sort(Comparator.comparing(Happening::kind));
        RectF camera = camera();
        if (!camera.isEmpty()) island.setHole(camera);
        // Con el móvil tumbado no hay isla: que los enseñe Android.
        hidesChips = !camera.isEmpty() && Prefs.ISLAND_NOTES.get(settings)
                && Prefs.ISLAND_CHIPS.get(settings);
        island.setTucked(locked || asleep || !barVisible || camera.isEmpty());
        island.setItems(items);
    }

    /** @return el agujero de la cámara, o vacío si no está arriba, p. ej. con el móvil tumbado */
    private RectF camera() {
        RectF found = new RectF();
        DisplayCutout cutout = statusBar.getDisplay() == null ? null
                : statusBar.getDisplay().getCutout();
        if (cutout == null) return found;
        Rect top = cutout.getBoundingRectTop();
        if (top.isEmpty()) return found;
        Path outline = cutout.getCutoutPath();
        // El rectángulo llega hasta el borde de la pantalla; el contorno es el agujero de verdad.
        if (outline != null) outline.computeBounds(found, true);
        if (found.isEmpty() || !RectF.intersects(found, new RectF(top))) found.set(top);
        return found;
    }

    private void claim(Region region, int width) {
        touchable = region;
        touch();
        this.width = width;
        space();
    }

    /** Fuera de la isla los toques son de lo que haya debajo. */
    private void touch() {
        AttachedSurfaceControl surface = island == null ? null : island.getRootSurfaceControl();
        if (surface != null) surface.setTouchableRegion(touchable);
    }

    @Override
    public boolean onPreDraw() {
        guard(this::space);
        return true;
    }

    /**
     * Agranda el hueco que la barra de estado deja para la cámara, y así el reloj y los iconos se
     * apartan solos. SystemUI lo vuelve a medir de vez en cuando, así que hay que repetirlo.
     */
    private void space() {
        if (spacer == null || !spacer.isAttachedToWindow()) {
            spacer = statusBar.findViewById(PillHook.id(statusBar, "cutout_space_view"));
            setWidth = -1;
        }
        if (spacer == null) return;
        ViewGroup.LayoutParams params = spacer.getLayoutParams();
        if (params.width != setWidth) ownWidth = params.width;
        setWidth = Math.max(ownWidth, width);
        if (params.width == setWidth) return;
        params.width = setWidth;
        spacer.setLayoutParams(params);
    }

    private void open(Happening what) {
        PendingIntent intent = what.open();
        if (intent != null) {
            send(intent);
            return;
        }
        Intent launch = what.app().isEmpty() ? null
                : context.getPackageManager().getLaunchIntentForPackage(what.app());
        if (launch != null) context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    private void send(PendingIntent intent) {
        try {
            Bundle options = ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(
                    ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED).toBundle();
            intent.send(context, 0, null, null, null, null, options);
        } catch (PendingIntent.CanceledException e) {
            Main.log("isla: la app ya no atiende: " + e);
        }
    }

    private void onEvent(Intent intent) {
        switch (String.valueOf(intent.getAction())) {
            case Intent.ACTION_SCREEN_OFF -> asleep = true;
            case Intent.ACTION_SCREEN_ON -> asleep = false;
            case Intent.ACTION_POWER_CONNECTED -> {
                if (!Prefs.ISLAND_CHARGING.get(settings)) return;
                int level = context.getSystemService(BatteryManager.class)
                        .getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
                charging = Happening.charging(level / 100f, "Batería al " + level + " %");
                handler.removeCallbacks(charged);
                handler.postDelayed(charged, CHARGING_MS);
            }
            case Intent.ACTION_POWER_DISCONNECTED -> {
                handler.removeCallbacks(charged);
                charging = null;
            }
            default -> { }
        }
        show();
    }
}
