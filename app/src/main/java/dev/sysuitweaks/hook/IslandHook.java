package dev.sysuitweaks.hook;

import android.app.ActivityOptions;
import android.app.AndroidAppHelper;
import android.app.KeyguardManager;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.RemoteInput;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Region;
import android.media.projection.MediaProjectionManager;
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
import android.view.accessibility.AccessibilityManager;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import dev.sysuitweaks.AppRule;
import dev.sysuitweaks.Prefs;
import dev.sysuitweaks.pill.Happening;
import dev.sysuitweaks.pill.IslandView;
import dev.sysuitweaks.pill.PillView;
import dev.sysuitweaks.pill.Track;

/**
 * Pone una isla alrededor de la cámara. Con el móvil desbloqueado va en una ventana propia, por encima de
 * la barra de estado y por debajo del panel de notificaciones; como es de SystemUI, no necesita ni
 * permisos ni un servicio en marcha. De la del bloqueo se encarga {@link LockIsland}.
 */
final class IslandHook implements ViewTreeObserver.OnPreDrawListener {
    private static final String STATUS_BAR = "com.android.systemui.statusbar.";
    private static final String CHIPS = STATUS_BAR + "pipeline.shared.ui.model.ChipsVisibilityModel";
    private static final String RECORDING_CHIP = "ScreenRecord";
    /** WindowManager.LayoutParams.TYPE_STATUS_BAR_ADDITIONAL, oculto para las apps. */
    private static final int ABOVE_STATUS_BAR = 2041;
    private static final String COORDINATOR =
            STATUS_BAR + "notification.collection.coordinator.HeadsUpCoordinator";
    private static final long CHARGING_MS = 3500;
    private static final long NOTICE_MS = 2600;
    /** Si justo entonces la está tocando, se vuelve a mirar. */
    private static final long BUSY_MS = 1500;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable charged = () -> guard(() -> {
        charging = null;
        show();
    });
    private final Runnable noticed = () -> guard(() -> {
        notice = null;
        show();
    });
    private final Runnable noted = () -> guard(this::noteOver);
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

    /** En qué orden ha aparecido cada cosa de las que se enseñan. */
    private final Map<String, Integer> appeared = new HashMap<>();
    private int appearances;

    private Bundle settings = Bundle.EMPTY;
    private volatile boolean hidesChips;
    private ViewGroup statusBar;
    private Context context;
    private IslandView island;
    private NowPlaying nowPlaying;
    private Track track;
    private Happening charging;
    private Happening notice;
    private Happening lit;
    /** La llamada que suena, la notificación recién llegada y la que espera su turno. */
    private Happening ringing;
    private Happening arrived;
    private Happening waiting;
    /** Cómo va el reconocimiento facial, o null. */
    private Happening face;
    private Torch torch;
    private Notices notices;
    private final FaceUnlock faces = new FaceUnlock(handler, this::onMain, next -> {
        face = next;
        show();
    }, () -> this.lock.isThere());
    private final LockIsland lock = new LockIsland(new LockIsland.Listener() {
        @Override
        public void onDeed(Happening what, Happening.Deed deed) {
            guard(() -> perform(what, deed));
        }

        @Override
        public void onLevel(float level) {
            guard(() -> light(level));
        }
    });
    /** La app que tiene el usuario delante. */
    private String front = "";
    private boolean barVisible = true;
    private boolean locked;
    private boolean asleep;
    private Region touchable = new Region();
    private final Gap gap = new Gap(() -> statusBar);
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
                    if (!showing) faces.leave();
                    show();
                });
            }
        });
        Main.onSettingsChanged(() -> guard(this::apply));
        Main.onCoverChanged(() -> guard(() -> {
            if (island != null) island.recolor();
            lock.recolor();
        }));

        // Sin lo que sigue funciona, pero con menos cosas que enseñar.
        optional("calls, timers and downloads", () -> {
            readNotifications(loader);
            // Sin lo anterior no se sabría cuándo se han ido.
            optional("notifications dropping from the island", () -> catchBanners(loader));
        });
        optional("remove repeated chips", () -> dropChips(loader));
        optional("the lock screen", () -> {
            lock.install(loader);
            optional("face recognition", () -> {
                faces.install(loader);
                optional("Android's face scanning ring out of its way", () -> faces.hideRing(loader));
            });
        });
    }

    private static void optional(String name, Runnable hook) {
        try {
            hook.run();
        } catch (Throwable t) {
            Main.log("island without: " + name, t);
        }
    }

    /** Por el número de parámetros: sus tipos son internos de Android. */
    static void hook(ClassLoader loader, String type, String method, int parameters,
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
                onMain(() -> {
                    if (forget(key) | note(key, null)) show();
                });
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
        RecentApps.saw(sbn);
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
                    Main.log("island: can't read the notification from " + sbn.getPackageName(), t);
                }
            }
            if (note(sbn.getKey(), found) | refresh(reader, sbn)) show();
        });
    }

    private static boolean isMinimal(StatusBarNotification sbn, RankingMap ranks) {
        Ranking rank = new Ranking();
        return ranks != null && ranks.getRanking(sbn.getKey(), rank)
                && rank.getImportance() <= NotificationManager.IMPORTANCE_MIN;
    }

    /** @return si hay algo que cambiar en la isla */
    private boolean note(String key, Happening found) {
        if (found == null && !notes.containsKey(key)) return false;
        if (found == null) notes.remove(key); else notes.put(key, found);
        if (found == null) noteKeys.remove(key); else noteKeys.add(key);
        if (found != null && found.kind() == Happening.Kind.RECORDING) recordings.add(key);
        else recordings.remove(key);
        return true;
    }

    /** Android ha decidido enseñar un aviso: si la isla puede, lo enseña ella. */
    private void catchBanners(ClassLoader loader) {
        XC_MethodHook hook = new XC_MethodHook() {
            private boolean works = true;

            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                if (!works) return;
                try {
                    if (takes(param.thisObject, param.args[0])) param.setResult(null);
                } catch (Throwable t) {
                    works = false;
                    Main.log("island: banners go back to Android", t);
                }
            }
        };
        hook(loader, COORDINATOR, "bindForAsyncHeadsUp", 1, hook);
    }

    /** Ante la duda, false: así no se pierde ninguno. */
    private boolean takes(Object coordinator, Object posted) {
        // Lo ha pedido el usuario tocando el aviso de la barra de estado.
        if (locked || asleep || XposedHelpers.getBooleanField(posted, "isFromUserAction")) return false;
        Object entry = XposedHelpers.getObjectField(posted, "entry");
        StatusBarNotification sbn = (StatusBarNotification) XposedHelpers.getObjectField(entry, "mSbn");
        // De esta app no quiere que le interrumpan: ni la isla ni Android. En el panel está igual.
        if (!isWanted(sbn.getPackageName()) && !LiveNotes.insists(sbn.getNotification())) return true;
        if (broken || island == null || !Looper.getMainLooper().isCurrentThread()
                || !Prefs.ISLAND_BANNERS.get(settings)
                || camera(statusBar.getDisplay()).isEmpty()) return false;
        // Con el panel abierto ya se ve en la lista.
        Object banners = XposedHelpers.getObjectField(coordinator, "mHeadsUpManager");
        if (XposedHelpers.getBooleanField(banners, "mIsShadeOrQsExpanded")) return false;
        // Android tapa en los suyos lo que no se debe ver al compartir pantalla.
        if (isSharing()) return false;
        Happening found;
        try {
            found = LiveNotes.arriving(context, sbn);
        } catch (Throwable t) {
            Main.log("island: can't read the banner from " + sbn.getPackageName(), t);
            return false;
        }
        if (found == null) return false;
        guard(() -> arrive(found));
        return !broken;
    }

    /** Si esa app puede salir con el móvil en uso. */
    private boolean isWanted(String app) {
        return AppRule.of(settings, app).where().unlocked();
    }

    private boolean isSharing() {
        return XposedHelpers.callMethod(context.getSystemService(MediaProjectionManager.class),
                "getActiveProjectionInfo") != null;
    }

    private void arrive(Happening found) {
        if (found.kind() == Happening.Kind.RINGING) {
            ringing = found;
        } else if (!isSame(arrived, found.key()) && (ringing != null || island.isWriting())) {
            waiting = found;
        } else {
            arrived = found;
            handler.removeCallbacks(noted);
            handler.postDelayed(noted, context.getSystemService(AccessibilityManager.class)
                    .getRecommendedTimeoutMillis(1000 * Prefs.ISLAND_SECONDS.get(settings),
                            AccessibilityManager.FLAG_CONTENT_TEXT
                                    | AccessibilityManager.FLAG_CONTENT_CONTROLS));
        }
        show();
    }

    private void noteOver() {
        if (island != null && island.isBusy()) {
            handler.postDelayed(noted, BUSY_MS);
            return;
        }
        arrived = null;
        show();
    }

    private static boolean isSame(Happening one, String key) {
        return one != null && one.key().equals(key);
    }

    private boolean isArrival(String key) {
        return isSame(ringing, key) || isSame(arrived, key) || isSame(waiting, key);
    }

    /** Ya no está, o el usuario ha hecho algo con ella. */
    private boolean forget(String key) {
        if (!isArrival(key)) return false;
        if (isSame(ringing, key)) ringing = null;
        if (isSame(waiting, key)) waiting = null;
        if (isSame(arrived, key)) {
            arrived = null;
            handler.removeCallbacks(noted);
        }
        return true;
    }

    /** Ha cambiado mientras se enseña: otro mensaje, o la llamada que por fin se contesta. */
    private boolean refresh(Context reader, StatusBarNotification sbn) {
        String key = sbn.getKey();
        if (!isArrival(key)) return false;
        Happening now;
        try {
            now = LiveNotes.arriving(reader, sbn);
        } catch (Throwable t) {
            now = null;
        }
        if (now == null || (now.kind() == Happening.Kind.RINGING) != isSame(ringing, key)) {
            forget(key);
        } else if (isSame(ringing, key)) {
            ringing = now;
        } else if (isSame(arrived, key)) {
            arrived = now;
        } else {
            waiting = now;
        }
        return true;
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
                    Main.log("island: can't remove repeated chips", t);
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
            Main.log("the island has failed and is now off", t);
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
        locked = context.getSystemService(KeyguardManager.class).isKeyguardLocked();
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
        boolean there = Prefs.ISLAND_LOCKED.get(settings);
        lock.setSettings(settings, there);
        faces.setWanted(there && Prefs.ISLAND_FACE.get(settings));
        watch();
        nowPlaying.setLinger(Prefs.ISLAND_LINGER.get(settings));
        show();
    }

    private void add() {
        island = new IslandView(context, new IslandView.Listener() {
            @Override
            public void onOpen(Happening what) {
                guard(() -> open(what));
            }

            @Override
            public void onDeed(Happening what, Happening.Deed deed) {
                guard(() -> perform(what, deed));
            }

            @Override
            public void onReply(Happening what, Happening.Deed deed, String text) {
                guard(() -> reply(what, deed, text));
            }

            @Override
            public void onWriting(boolean writing) {
                guard(() -> focus(writing));
            }

            @Override
            public void onLevel(float level) {
                guard(() -> light(level));
            }

            @Override
            public void onDismiss(Happening what) {
                guard(() -> {
                    forget(what.key());
                    show();
                });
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
            public void onGrow(int beyond) {
                Main.islandMoved(beyond);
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
        nowPlaying = new NowPlaying(context, Prefs.ISLAND_LINGER.get(settings), this::isWanted,
                next -> guard(() -> {
            track = next;
            show();
        }));
        nowPlaying.start();
    }

    private void light(float level) {
        if (torch != null) torch.setLevel(level);
    }

    /** Escucha solo lo que se vaya a enseñar. */
    private void watch() {
        boolean lights = Prefs.ISLAND_TORCH.get(settings);
        if (lights && torch == null) {
            torch = new Torch(context, next -> onMain(() -> {
                lit = next;
                show();
            }));
            Torch started = torch;
            optional("flashlight", () -> started.start(handler));
        } else if (!lights && torch != null) {
            unlight();
        }
        boolean tells = Prefs.ISLAND_NOTICES.get(settings);
        if (tells && notices == null) {
            notices = new Notices(context, next -> guard(() -> {
                notice = next;
                handler.removeCallbacks(noticed);
                handler.postDelayed(noticed, NOTICE_MS);
                show();
            }));
            optional("change notices", notices::start);
        } else if (!tells && notices != null) {
            quiet();
        }
        if (Prefs.ISLAND_BANNERS.get(settings)) return;
        ringing = arrived = waiting = null;
        handler.removeCallbacks(noted);
    }

    private void unlight() {
        Torch old = torch;
        torch = null;
        lit = null;
        if (old != null) old.stop();
    }

    private void quiet() {
        Notices old = notices;
        notices = null;
        notice = null;
        handler.removeCallbacks(noticed);
        if (old != null) old.stop();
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
        // El teclado queda muy por debajo: nada que apartar.
        params.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING;
        params.setFitInsetsTypes(0);
        params.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        return params;
    }

    /** Solo mientras se escribe: con el foco aquí, a la app de debajo no le llegan las teclas. */
    private void focus(boolean wanted) {
        if (island == null || !island.isAttachedToWindow()) return;
        WindowManager.LayoutParams params = (WindowManager.LayoutParams) island.getLayoutParams();
        if (wanted) params.flags &= ~WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
        else params.flags |= WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
        context.getSystemService(WindowManager.class).updateViewLayout(island, params);
        // Lo que estuviera esperando a que acabara.
        if (!wanted && waiting != null) handler.post(() -> guard(this::show));
    }

    private void remove() {
        handler.removeCallbacks(charged);
        handler.removeCallbacks(noted);
        charging = null;
        ringing = arrived = waiting = null;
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
        lock.setSettings(settings, false);
        faces.setWanted(false);
        gap.set(0);
        Main.islandMoved(0);
        context.unregisterReceiver(events);
        unlight();
        quiet();
    }

    /** Decide qué enseña la isla ahora mismo. */
    private void show() {
        if (island == null) return;
        if (waiting != null && ringing == null && arrived == null && !island.isWriting()) {
            Happening next = waiting;
            waiting = null;
            arrive(next);
            return;
        }
        List<Happening> items = new ArrayList<>();
        for (Happening one : new Happening[] {ringing, arrived, charging, notice, lit}) {
            if (one != null) items.add(one);
        }
        if (track != null && Prefs.ISLAND_MUSIC.get(settings) && !nowPlaying.app().equals(front)) {
            items.add(Happening.music(nowPlaying.app(), track, nowPlaying.opens()));
        }
        if (Prefs.ISLAND_NOTES.get(settings)) {
            for (Happening note : notes.values()) {
                // Lo que ya se tiene delante no hace falta contarlo.
                if (note.app().equals(front)) continue;
                if (note.kind() == Happening.Kind.CALL || isWanted(note.app())) items.add(note);
            }
        }
        items.sort(order(items));
        RectF camera = camera(statusBar.getDisplay());
        if (!camera.isEmpty()) island.setHole(camera);
        // Con el móvil tumbado no hay isla: que los enseñe Android.
        hidesChips = !camera.isEmpty() && Prefs.ISLAND_NOTES.get(settings)
                && Prefs.ISLAND_CHIPS.get(settings);
        // Los avisos también salen a pantalla completa, como los de Android.
        boolean calls = ringing != null || arrived != null;
        island.setTucked(locked || asleep || !barVisible && !calls || camera.isEmpty());
        island.setItems(items);
        lock.show(Stream.of(face, notice, lit).filter(Objects::nonNull).toList());
    }

    /** De más a menos importante, según lo elegido. Lo pasajero y las llamadas van siempre delante. */
    private Comparator<Happening> order(List<Happening> items) {
        appeared.keySet().retainAll(items.stream().map(Happening::key).toList());
        for (Happening item : items) appeared.computeIfAbsent(item.key(), key -> ++appearances);
        Comparator<Happening> usual = Comparator.comparing(Happening::kind);
        Comparator<Happening> chosen = switch (Prefs.ISLAND_FIRST.get(settings)) {
            case AUTO -> usual;
            case MUSIC -> Comparator.comparing(item -> item.kind() != Happening.Kind.MUSIC);
            case NEWEST -> Comparator.comparing(item -> -appeared.get(item.key()));
        };
        return (one, other) -> {
            boolean waits = one.kind().compareTo(Happening.Kind.CALL) > 0
                    && other.kind().compareTo(Happening.Kind.CALL) > 0;
            return waits ? chosen.thenComparing(usual).compare(one, other) : usual.compare(one, other);
        };
    }

    /** @return el agujero de la cámara, o vacío si no está arriba, p. ej. con el móvil tumbado */
    static RectF camera(Display display) {
        RectF found = new RectF();
        DisplayCutout cutout = display == null ? null : display.getCutout();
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
        gap.set(width);
    }

    /** Fuera de la isla los toques son de lo que haya debajo. */
    private void touch() {
        AttachedSurfaceControl surface = island == null ? null : island.getRootSurfaceControl();
        if (surface != null) surface.setTouchableRegion(touchable);
    }

    @Override
    public boolean onPreDraw() {
        guard(gap::keep);
        return true;
    }

    private void perform(Happening what, Happening.Deed deed) {
        if (deed.action() != null) deed.action().run(); else send(deed.intent(), null);
        forget(what.key());
        show();
    }

    private void reply(Happening what, Happening.Deed deed, String text) {
        Bundle words = new Bundle();
        for (RemoteInput input : deed.reply()) {
            if (input.getAllowFreeFormInput()) words.putCharSequence(input.getResultKey(), text);
        }
        Intent filled = new Intent().addFlags(Intent.FLAG_RECEIVER_FOREGROUND);
        RemoteInput.addResultsToIntent(deed.reply(), filled, words);
        RemoteInput.setResultsSource(filled, RemoteInput.SOURCE_FREE_FORM_INPUT);
        send(deed.intent(), filled);
        forget(what.key());
        show();
    }

    /** Como si se hubiera tocado en la lista: Android quita las que se quitan al abrirlas. */
    private static void clicked(String key) {
        try {
            Class<?> services = XposedHelpers.findClass("android.os.ServiceManager", null);
            Object binder = XposedHelpers.callStaticMethod(services, "getService", "statusbar");
            Object service = XposedHelpers.callStaticMethod(XposedHelpers.findClass(
                    "com.android.internal.statusbar.IStatusBarService$Stub", null),
                    "asInterface", binder);
            Object seen = XposedHelpers.callStaticMethod(XposedHelpers.findClass(
                    "com.android.internal.statusbar.NotificationVisibility", null),
                    "obtain", key, 0, 1, true);
            XposedHelpers.callMethod(service, "onNotificationClick", key, seen);
        } catch (Throwable t) {
            // La app se abre igual; solo se queda en la lista.
            Main.log("island: can't clear the opened notification", t);
        }
    }

    private void open(Happening what) {
        if (what.kind() == Happening.Kind.NOTE) {
            clicked(what.key());
            forget(what.key());
            show();
        }
        PendingIntent intent = what.open();
        if (intent != null) {
            send(intent, null);
            return;
        }
        Intent launch = what.app().isEmpty() ? null
                : context.getPackageManager().getLaunchIntentForPackage(what.app());
        if (launch != null) context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    /** @param filled lo que se le añade, o null */
    private void send(PendingIntent intent, Intent filled) {
        try {
            Bundle options = ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(
                    ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED).toBundle();
            intent.send(context, 0, filled, null, null, null, options);
        } catch (PendingIntent.CanceledException e) {
            Main.log("island: the app no longer responds: " + e);
        }
    }

    private void onEvent(Intent intent) {
        switch (String.valueOf(intent.getAction())) {
            case Intent.ACTION_SCREEN_OFF -> {
                asleep = true;
                arrived = waiting = null;
                handler.removeCallbacks(noted);
            }
            case Intent.ACTION_SCREEN_ON -> asleep = false;
            case Intent.ACTION_POWER_CONNECTED -> {
                if (!Prefs.ISLAND_CHARGING.get(settings)) return;
                int level = context.getSystemService(BatteryManager.class)
                        .getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
                charging = Happening.charging(level / 100f, "Battery at " + level + "%");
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
