package dev.sysuitweaks;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Notification;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Resources;
import android.graphics.Insets;
import android.graphics.Rect;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSession;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Bundle;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;
import android.service.notification.StatusBarNotification;
import android.view.DisplayCutout;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.Space;

import com.android.systemui.statusbar.CommandQueue;
import com.android.systemui.statusbar.NotificationListener;
import com.android.systemui.statusbar.chips.ui.model.MultipleOngoingActivityChipsModel;
import com.android.systemui.statusbar.chips.ui.model.MultipleOngoingActivityChipsModel.Chip;
import com.android.systemui.statusbar.pipeline.shared.ui.model.ChipsVisibilityModel;
import com.android.systemui.statusbar.policy.KeyguardStateControllerImpl;
import com.android.systemui.statusbar.window.StatusBarWindowView;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowChoreographer;
import org.robolectric.shadows.ShadowContentProvider;
import org.robolectric.shadows.ShadowDisplay;
import org.robolectric.util.ReflectionHelpers;
import org.robolectric.util.ReflectionHelpers.ClassParameter;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;
import dev.sysuitweaks.hook.Main;
import dev.sysuitweaks.pill.IslandView;

/** La isla dentro de SystemUI: cuándo sale, qué cuenta y qué cambia en la barra de estado. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "w411dp-h891dp-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class IslandHookTest {
    private static final int BAR = 0x7f000001;
    private static final int SPACE = 0x7f000002;
    private static final Map<String, Integer> IDS =
            Map.of("status_bar", BAR, "cutout_space_view", SPACE);
    /** El contorno que declara un Pixel 9a. */
    private static final String CAMERA =
            "M 581.5,86 a 41.5,41.5 0 1 0 -83,0 a 41.5,41.5 0 1 0 83,0 Z";
    private static final int OWN_SPACE = 112;

    private Activity activity;
    private Space space;
    private final CommandQueue queue = new CommandQueue();
    private final KeyguardStateControllerImpl keyguard = new KeyguardStateControllerImpl();
    private NotificationListener listener;

    @Before
    public void setUp() {
        ShadowChoreographer.setPaused(true);
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16));
        XposedBridge.reset();
        XC_LoadPackage.LoadPackageParam lpp = new XC_LoadPackage.LoadPackageParam();
        lpp.packageName = lpp.processName = "com.android.systemui";
        lpp.classLoader = getClass().getClassLoader();
        new Main().handleLoadPackage(lpp);

        activity = Robolectric.buildActivity(Activity.class).setup().get();
        ShadowContentProvider app = Shadow.extract(activity.getContentResolver()
                .acquireContentProviderClient(SettingsProvider.URI).getLocalContentProvider());
        app.setCallingPackage(lpp.packageName);
        Shadows.shadowOf(ShadowDisplay.getDefaultDisplay()).setDisplayCutout(
                ReflectionHelpers.callStaticMethod(DisplayCutout.class, "fromSpec",
                        ClassParameter.from(String.class, CAMERA + " @left"),
                        ClassParameter.from(int.class, 1080), ClassParameter.from(int.class, 2424),
                        ClassParameter.from(float.class, 2.625f),
                        ClassParameter.from(Insets.class, Insets.NONE),
                        ClassParameter.from(int[].class, null)));
        Context context = new SystemUiContext(activity);
        StatusBarWindowView window = new StatusBarWindowView(context);
        LinearLayout bar = new LinearLayout(context);
        bar.setId(BAR);
        space = new Space(context);
        space.setId(SPACE);
        bar.addView(space, new LinearLayout.LayoutParams(OWN_SPACE, 152));
        window.addView(bar, new FrameLayout.LayoutParams(1080, 152));
        activity.setContentView(window);
        listener = Robolectric.buildService(NotificationListener.class).get();
        idle(50);
    }

    private void enable() {
        set(e -> e.putInt(Prefs.ISLAND_ENABLED.key(), 1));
        idle(50);
    }

    @Test
    public void offByDefault() {
        play();
        idle(400);
        assertNull(island());
        assertEquals(OWN_SPACE, width());
        assertNoErrors();
    }

    @Test
    public void showsMusic_exceptWhereItWouldBeInTheWay() {
        enable();
        assertNotNull("su ventana se puede poner: " + XposedBridge.LOG, island());
        WindowManager.LayoutParams params =
                (WindowManager.LayoutParams) island().getLayoutParams();
        assertEquals("encima de la barra y debajo del panel", 2041, params.type);
        assertShown(false);

        play();
        idle(1500);
        assertShown(true);
        assertEquals("Canción, Artista", island().getContentDescription());
        int wide = width();
        assertTrue("la barra le hace sitio: " + wide, wide > 200);
        assertEquals("en el centro de la cámara", 540f, ReflectionHelpers.<android.graphics.RectF>
                getField(island(), "hole").centerX(), 0.5f);

        // SystemUI vuelve a medir su hueco.
        space.getLayoutParams().width = OWN_SPACE;
        space.getViewTreeObserver().dispatchOnPreDraw();
        assertEquals(wide, width());

        front("musica", true);
        assertShown(false);
        assertEquals("todo vuelve a su sitio", OWN_SPACE, width());
        front("otra", true);
        assertShown(true);
        front("otra", false);
        assertShown(false);
        front("otra", true);
        keyguard.notifyKeyguardState(true, false);
        idle(1500);
        assertShown(false);
        keyguard.notifyKeyguardState(false, false);
        idle(1500);
        assertShown(true);
        send(Intent.ACTION_SCREEN_OFF);
        assertShown(false);
        send(Intent.ACTION_SCREEN_ON);
        assertShown(true);

        set(e -> e.putInt(Prefs.ISLAND_MUSIC.key(), 0));
        idle(1500);
        assertShown(false);
        set(e -> e.putInt(Prefs.ISLAND_MUSIC.key(), 1).putInt(Prefs.ISLAND_ENABLED.key(), 0));
        idle(100);
        assertNull("apagada no deja ni la ventana", island());
        assertEquals(OWN_SPACE, width());
        assertNoErrors();
    }

    @Test
    public void readsWhatIsGoingOn() {
        enable();
        StatusBarNotification timer = post("reloj", 1, builder("Pasta").setUsesChronometer(true)
                .setChronometerCountDown(true).setWhen(System.currentTimeMillis() + 90_500));
        assertShown(true);
        assertEquals("se redondea hacia arriba", "Pasta, 01:31", described());

        StatusBarNotification call = post("telefono", 2, builder("Ana")
                .setCategory(Notification.CATEGORY_CALL).setUsesChronometer(true)
                .setWhen(System.currentTimeMillis() - 5_000));
        assertTrue("las llamadas van delante", described().startsWith("Ana"));
        listener.onNotificationRemoved(call, null, 1);
        idle(1500);
        assertTrue(described().startsWith("Pasta"));
        listener.onNotificationRemoved(timer, null, 1);
        idle(1500);
        assertShown(false);

        StatusBarNotification download = post("tienda", 3, builder("Mapas").setProgress(100, 40, false));
        assertTrue(described().startsWith("Mapas"));
        post("tienda", 3, builder("Mapas").setProgress(100, 100, false));
        assertShown(false);
        listener.onNotificationRemoved(download, null, 1);

        // Nada de esto es algo que seguir.
        post("a", 4, builder("Sincronizando").setProgress(0, 0, true));
        post("b", 5, builder("Mensaje").setOngoing(false).setUsesChronometer(true));
        post("c", 6, builder("Grupo").setUsesChronometer(true).setGroup("g").setGroupSummary(true));
        post("d", 7, builder("Servicio en marcha"));
        assertShown(false);
        assertNoErrors();
    }

    @Test
    public void chargingPassesByItself() {
        enable();
        send(Intent.ACTION_POWER_CONNECTED);
        assertShown(true);
        assertTrue(described(), described().startsWith("Cargando"));
        idle(4000);
        assertShown(false);
        set(e -> e.putInt(Prefs.ISLAND_CHARGING.key(), 0));
        send(Intent.ACTION_POWER_CONNECTED);
        assertShown(false);
        assertNoErrors();
    }

    @Test
    public void repeatedChipsLeaveTheStatusBar() {
        StatusBarNotification timer = post("reloj", 1, builder("Pasta").setUsesChronometer(true)
                .setWhen(System.currentTimeMillis()));
        Chip repeated = new Chip("reloj", timer.getKey());
        Chip sharing = new Chip("ShareToApp", null);
        Chip recording = new Chip("ScreenRecord", null);
        var original = new MultipleOngoingActivityChipsModel(
                List.of(repeated, sharing, recording), List.of("x"), List.of("y"));
        assertSame("sin la isla no se toca", original,
                new ChipsVisibilityModel(original, true).chips);

        enable();
        var shown = new ChipsVisibilityModel(original, true).chips;
        assertNoErrors();
        assertEquals("los de privacidad se quedan", List.of(sharing, recording), shown.active);
        assertEquals(List.of("x"), shown.overflow);
        assertEquals(List.of("y"), shown.inactive);
        assertEquals("el original no cambia", 3, original.active.size());

        listener.onNotificationRemoved(timer, null, 1);
        idle(50);
        assertSame(original, new ChipsVisibilityModel(original, true).chips);
        assertNoErrors();
    }

    /** Tumbado, la cámara queda a un lado: ni isla ni hueco, y los avisos vuelven a Android. */
    @Test
    public void sidewaysAndroidTakesOver() {
        enable();
        StatusBarNotification timer = post("reloj", 1, builder("Pasta").setUsesChronometer(true)
                .setWhen(System.currentTimeMillis()));
        var original = new MultipleOngoingActivityChipsModel(
                List.of(new Chip("reloj", timer.getKey())), List.of(), List.of());
        assertShown(true);
        assertTrue(new ChipsVisibilityModel(original, true).chips.active.isEmpty());
        Shadows.shadowOf(ShadowDisplay.getDefaultDisplay()).setDisplayCutout(
                new DisplayCutout(Insets.of(152, 0, 0, 0), new Rect(0, 484, 152, 596),
                        null, null, null));
        front("otra", true);
        assertShown(false);
        assertEquals(OWN_SPACE, width());
        assertSame(original, new ChipsVisibilityModel(original, true).chips);
        assertNoErrors();
    }

    /** Si algo falla, desaparece ella sola y SystemUI sigue como si nada. */
    @Test
    public void aFailureTakesItAway() {
        enable();
        play();
        idle(1500);
        assertShown(true);
        // Una versión de SystemUI con la barra de estado de otra forma.
        ViewGroup.LayoutParams own = space.getLayoutParams();
        ReflectionHelpers.setField(View.class, space, "mLayoutParams", null);
        space.getViewTreeObserver().dispatchOnPreDraw();
        ReflectionHelpers.setField(View.class, space, "mLayoutParams", own);
        assertNull("aunque también falle al recoger", island());
        assertTrue(XposedBridge.LOG.toString(), XposedBridge.LOG.stream()
                .anyMatch(l -> l.contains("la isla ha fallado")));
        front("otra", true);
        play();
        idle(1500);
        assertNull(island());
    }

    private static Notification.Builder builder(String title) {
        Context context = org.robolectric.RuntimeEnvironment.getApplication();
        return new Notification.Builder(context, "canal").setContentTitle(title).setOngoing(true)
                .setSmallIcon(android.R.drawable.ic_media_play);
    }

    private StatusBarNotification post(String app, int id, Notification.Builder builder) {
        StatusBarNotification sbn = new StatusBarNotification(app, app, id, null, 10_000 + id, 1, 0,
                builder.build(), Process.myUserHandle(), System.currentTimeMillis());
        listener.onNotificationPosted(sbn, null);
        idle(1500);
        return sbn;
    }

    private void front(String app, boolean barVisible) {
        queue.onSystemBarAttributesChanged(0, 0, null, false, 0,
                barVisible ? WindowInsets.Type.statusBars() : 0, app, null);
        idle(1500);
    }

    private void send(String action) {
        // Los de verdad los manda el sistema; aquí basta con que lleguen.
        for (var receiver : Shadows.shadowOf(activity.getApplication()).getRegisteredReceivers()) {
            if (receiver.intentFilter.hasAction(action)
                    && receiver.broadcastReceiver.getClass().getName().contains("IslandHook")) {
                receiver.broadcastReceiver.onReceive(activity, new Intent(action));
            }
        }
        idle(1500);
    }

    private void play() {
        MediaController player = new MediaSession(activity, "Canción").getController();
        Shadows.shadowOf(player).setPackageName("musica");
        Shadows.shadowOf(player).setMetadata(new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, "Canción")
                .putString(MediaMetadata.METADATA_KEY_ARTIST, "Artista")
                .putLong(MediaMetadata.METADATA_KEY_DURATION, 200_000).build());
        Shadows.shadowOf(player).setPlaybackState(new PlaybackState.Builder()
                .setState(PlaybackState.STATE_PLAYING, 80_000, 1f, SystemClock.elapsedRealtime())
                .build());
        Shadows.shadowOf(activity.getSystemService(MediaSessionManager.class))
                .addController(player);
    }

    private int width() {
        return space.getLayoutParams().width;
    }

    private String described() {
        return String.valueOf(island().getContentDescription());
    }

    private void assertShown(boolean shown) {
        assertEquals(XposedBridge.LOG.toString(), shown ? View.VISIBLE : View.GONE,
                island().getVisibility());
    }

    /** Está en su propia ventana. */
    private static IslandView island() {
        try {
            Class<?> type = Class.forName("android.view.WindowManagerGlobal");
            Object global = ReflectionHelpers.callStaticMethod(type, "getInstance");
            for (View view : ReflectionHelpers.<List<View>>getField(global, "mViews")) {
                if (view instanceof IslandView island) return island;
            }
            return null;
        } catch (ClassNotFoundException e) {
            throw new AssertionError(e);
        }
    }

    /** Cambia ajustes y espera a que SystemUI tenga justo esos, no una lectura anterior. */
    private void set(Consumer<SharedPreferences.Editor> change) {
        SharedPreferences prefs = SettingsProvider.prefs(activity);
        int serial = prefs.getInt("serial", 0) + 1;
        SharedPreferences.Editor edit = prefs.edit().putInt("serial", serial);
        change.accept(edit);
        edit.apply();
        SettingsProvider.notifyChanged(activity);
        for (int i = 0; i < 200; i++) {
            boolean loaded = loadedSerial() == serial;
            await();
            if (loaded) return;
        }
        throw new AssertionError("no llegaron los ajustes: " + XposedBridge.LOG);
    }

    private static int loadedSerial() {
        Object settings = ReflectionHelpers.getStaticField(Main.class, "settings");
        return ((Bundle) XposedHelpers.getObjectField(settings, "current")).getInt("serial");
    }

    private static void await() {
        try {
            Thread.sleep(20);
        } catch (InterruptedException e) {
            throw new AssertionError(e);
        }
        idle(32);
    }

    private static void idle(long millis) {
        for (long t = 0; t < millis; t += 16) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16));
        }
    }

    private static void assertNoErrors() {
        assertTrue(XposedBridge.LOG.toString(), XposedBridge.LOG.stream().allMatch(
                l -> l.contains(": activo: ") || l.contains("ajustes leídos")));
    }

    /** Resuelve los ids de SystemUI, que no existen en los recursos del módulo. */
    private static final class SystemUiContext extends ContextWrapper {
        private final Resources resources;

        @SuppressWarnings("deprecation")
        SystemUiContext(Context base) {
            super(base);
            Resources r = base.getResources();
            resources = new Resources(r.getAssets(), r.getDisplayMetrics(), r.getConfiguration()) {
                @Override
                public int getIdentifier(String name, String type, String pkg) {
                    return IDS.getOrDefault(name, 0);
                }
            };
        }

        @Override
        public Resources getResources() {
            return resources;
        }
    }
}
