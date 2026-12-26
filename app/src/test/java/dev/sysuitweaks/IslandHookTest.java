package dev.sysuitweaks;

import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.robolectric.annotation.Implements;
import org.robolectric.annotation.Implementation;
import android.media.projection.MediaProjectionManager;
import org.robolectric.annotation.ClassName;
import android.app.PendingIntent;
import android.app.Person;
import android.app.RemoteInput;
import android.bluetooth.BluetoothA2dp;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothProfile;
import android.hardware.camera2.CameraManager;
import android.media.AudioManager;
import android.widget.EditText;
import com.android.systemui.statusbar.notification.collection.NotificationEntry;
import com.android.systemui.statusbar.notification.collection.coordinator.HeadsUpCoordinator;
import java.util.ArrayList;
import org.robolectric.shadows.ShadowCameraCharacteristics;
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
import com.android.systemui.statusbar.notification.interruption.KeyguardNotificationVisibilityProviderImpl;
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
@Config(sdk = 35, qualifiers = "w411dp-h891dp-420dpi",
        shadows = IslandHookTest.Projections.class)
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
    private final HeadsUpCoordinator coordinator = new HeadsUpCoordinator();

    @Before
    public void setUp() {
        ShadowChoreographer.setPaused(true);
        Projections.active = null;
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
        assertEquals("Canción, Artista", handle().getContentDescription());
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

    /** Quién se queda la isla se puede elegir, pero una llamada va siempre delante. */
    @Test
    public void whatGoesFirstCanBeChosen() {
        enable();
        play();
        post("reloj", 1, builder("Pasta").setUsesChronometer(true)
                .setWhen(System.currentTimeMillis()));
        assertTrue(described(), described().startsWith("Pasta"));
        first(IslandView.First.MUSIC);
        assertTrue(described(), described().startsWith("Canción"));
        first(IslandView.First.NEWEST);
        assertTrue(described(), described().startsWith("Pasta"));
        StatusBarNotification download =
                post("tienda", 3, builder("Mapas").setProgress(100, 40, false));
        assertTrue("lo último: " + described(), described().startsWith("Mapas"));
        post("reloj", 1, builder("Pasta").setUsesChronometer(true)
                .setWhen(System.currentTimeMillis()));
        assertTrue("ponerse al día no es llegar", described().startsWith("Mapas"));
        for (IslandView.First one : IslandView.First.values()) {
            first(one);
            StatusBarNotification call = post("telefono", 2, builder("Ana")
                    .setCategory(Notification.CATEGORY_CALL).setUsesChronometer(true)
                    .setWhen(System.currentTimeMillis()));
            assertTrue(one + ": " + described(), described().startsWith("Ana"));
            listener.onNotificationRemoved(call, null, 1);
            idle(1500);
        }
        listener.onNotificationRemoved(download, null, 1);
        idle(1500);
        assertTrue(described(), described().startsWith("Pasta"));
        assertNoErrors();
    }

    private void first(IslandView.First first) {
        set(e -> e.putString(Prefs.ISLAND_FIRST.key(), first.name()));
        idle(1500);
    }

    @Test
    public void notificationsStayAsLongAsChosen() {
        enable();
        set(e -> e.putInt(Prefs.ISLAND_SECONDS.key(), 9));
        idle(50);
        assertFalse(bannerFor(message("a", 21, "Hola")));
        idle(7000); // Más el segundo que ya ha esperado.
        assertTrue(island().isOpen());
        idle(2500);
        assertFalse(island().isOpen());
        assertNoErrors();
    }

    @Test
    public void chargingPassesByItself() {
        enable();
        send(Intent.ACTION_POWER_CONNECTED);
        assertShown(true);
        assertTrue(described(), described().startsWith("Charging"));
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

    @Test
    public void notificationsFallInsteadOfTheBanner() {
        assertTrue("sin la isla los enseña Android", bannerFor(message("a", 20, "Hola")));
        enable();
        play();
        idle(1500);
        StatusBarNotification first = message("a", 21, "Hola");
        assertFalse("la isla se lo queda: " + XposedBridge.LOG, bannerFor(first));
        assertTrue(island().isOpen());
        assertEquals("Ana, Hola", described());
        idle(5200);
        assertFalse("se recoge sola", island().isOpen());
        assertTrue(described().startsWith("Canción"));

        assertFalse(bannerFor(first));
        listener.onNotificationPosted(message("a", 21, "¿Estás?"), null);
        idle(100);
        assertEquals("se pone al día", "Ana, ¿Estás?", described());
        listener.onNotificationRemoved(first, null, 1);
        idle(1500);
        assertFalse("si ya no está, tampoco aquí", island().isOpen());

        assertFalse(bannerFor(first));
        assertFalse(bannerFor(message("b", 22, "La nueva")));
        assertEquals("manda la última", "Ana, La nueva", described());
        send(Intent.ACTION_SCREEN_OFF);
        send(Intent.ACTION_SCREEN_ON);
        assertFalse(island().isOpen());
        assertNoErrors();
    }

    /** Una app a la que se le ha dicho que no interrumpa: ni la isla ni Android. */
    @Test
    public void anAppCanBeKeptOutOfTheIsland() {
        rule("a", AppRule.Where.LOCKED);
        assertFalse("aunque no haya isla", bannerFor(message("a", 20, "Hola")));
        assertTrue("las demás, igual", bannerFor(message("b", 21, "Hola")));
        enable();
        assertFalse(bannerFor(message("a", 20, "Hola")));
        assertShown(false);
        assertTrue("lo ha pedido el usuario", banner(message("a", 20, "Hola"), true));
        keyguard.notifyKeyguardState(true, false);
        assertTrue("en el bloqueo sí puede", bannerFor(message("a", 20, "Hola")));
        keyguard.notifyKeyguardState(false, false);

        assertTrue("una alarma", bannerFor(sbn("a", 22, builder("Alarma").setOngoing(false)
                .setFullScreenIntent(intent("alarma"), true))));
        assertTrue("una alarma que no puede ocupar la pantalla", bannerFor(sbn("a", 23,
                builder(null).setOngoing(false).setCategory(Notification.CATEGORY_ALARM))));

        StatusBarNotification download = post("a", 1, builder("Mapas").setProgress(100, 40, false));
        assertShown(false);
        StatusBarNotification call = post("a", 2, builder("Ana")
                .setCategory(Notification.CATEGORY_CALL).setUsesChronometer(true)
                .setWhen(System.currentTimeMillis()));
        assertTrue("una llamada pasa siempre", described().startsWith("Ana"));
        listener.onNotificationRemoved(call, null, 1);
        idle(1500);
        assertShown(false);
        rule("a", AppRule.Where.UNLOCKED);
        assertTrue("se nota al momento: " + described(), described().startsWith("Mapas"));
        assertFalse(bannerFor(message("a", 20, "Hola")));
        assertEquals("cae de la isla", "Ana, Hola", described());
        listener.onNotificationRemoved(download, null, 1);

        idle(7000);
        play();
        idle(1500);
        assertTrue(described(), described().startsWith("Canción"));
        rule("musica", AppRule.Where.LOCKED);
        assertShown(false);
        assertNoErrors();
    }

    private void rule(String app, AppRule.Where where) {
        set(e -> new AppRule(where, 0).put(e, app));
        idle(1500);
    }

    /** En el bloqueo lo decide SystemUI; solo se le añade a lo que ya escondía. */
    @Test
    public void anAppCanBeKeptOffTheLockScreen() {
        KeyguardNotificationVisibilityProviderImpl visibility =
                new KeyguardNotificationVisibilityProviderImpl();
        NotificationEntry note = new NotificationEntry(message("a", 20, "Hola"));
        visibility.locked = true;
        assertFalse(visibility.shouldHideNotification(note));
        for (AppRule.Where where : AppRule.Where.values()) {
            rule("a", where);
            visibility.locked = true;
            assertEquals(where.name(), where == AppRule.Where.UNLOCKED || where == AppRule.Where.PANEL,
                    visibility.shouldHideNotification(note));
            assertFalse("las demás, igual", visibility.shouldHideNotification(
                    new NotificationEntry(message("b", 21, "Hola"))));
            visibility.hides = true;
            assertTrue("lo que Android esconde sigue escondido",
                    visibility.shouldHideNotification(note));
            visibility.hides = false;
            for (String insists : List.of(Notification.CATEGORY_CALL, Notification.CATEGORY_ALARM)) {
                assertFalse(insists, visibility.shouldHideNotification(new NotificationEntry(
                        sbn("a", 22, builder("Ana").setCategory(insists)))));
            }
            visibility.locked = false;
            assertFalse("en el panel está siempre", visibility.shouldHideNotification(note));
        }
        assertNoErrors();

        visibility.locked = true;
        assertFalse("si algo no cuadra, se ve", visibility.shouldHideNotification(null));
        assertTrue(XposedBridge.LOG.toString(), XposedBridge.LOG.stream()
                .anyMatch(l -> l.contains("Android decides again")));
    }

    /** La app enseña primero las que acaban de avisar. */
    @Test
    public void theAppLearnsWhichOnesNotifiedLast() {
        long now = System.currentTimeMillis();
        for (String app : List.of("vieja", "nueva")) {
            listener.onNotificationPosted(new StatusBarNotification(app, app, 1, null, 10_001, 1, 0,
                    builder("Hola").build(), Process.myUserHandle(),
                    now + (app.equals("nueva") ? 60_000 : 30_000)), null);
        }
        set(e -> { });
        assertEquals(List.of("nueva", "vieja"), SettingsProvider.recentApps.subList(0, 2));
        assertNoErrors();
    }

    @Test
    public void tappingANotificationOpensItsApp() {
        enable();
        assertFalse(bannerFor(sbn("a", 50, builder("Ana").setOngoing(false).setContentText("Hola")
                .setContentIntent(intent("chat")))));
        handle().performAccessibilityAction(
                android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK, null);
        idle(1500);
        assertEquals("chat", Shadows.shadowOf(activity.getApplication())
                .getNextStartedActivity().getAction());
        assertFalse(island().isOpen());
        assertShown(false);
        assertNotNull("aunque aquí no haya a quién avisar", island());
    }

    @Test
    public void whenInDoubtAndroidShowsTheBanner() {
        enable();
        StatusBarNotification note = message("a", 21, "Hola");
        assertTrue("lo ha pedido el usuario", banner(note, true));
        coordinator.mHeadsUpManager.mIsShadeOrQsExpanded = true;
        assertTrue("con el panel abierto", bannerFor(note));
        coordinator.mHeadsUpManager.mIsShadeOrQsExpanded = false;
        keyguard.notifyKeyguardState(true, false);
        assertTrue("bloqueado", bannerFor(note));
        keyguard.notifyKeyguardState(false, false);
        assertTrue("sin nada que leer", bannerFor(sbn("a", 23, builder(null).setOngoing(false))));
        assertTrue("una alarma", bannerFor(sbn("reloj", 24, builder("Alarma")
                .setFullScreenIntent(intent("alarma"), true))));
        Projections.active = Shadow.newInstanceOf(Projections.INFO);
        assertTrue("al compartir pantalla", bannerFor(note));
        Projections.active = null;
        set(e -> e.putInt(Prefs.ISLAND_BANNERS.key(), 0));
        assertTrue("desactivado", bannerFor(note));
        set(e -> e.putInt(Prefs.ISLAND_BANNERS.key(), 1));

        front("otra", false);
        assertFalse("a pantalla completa también cae", bannerFor(note));
        assertShown(true);
        idle(7000);
        assertShown(false);
        assertNoErrors();

        // Una versión de SystemUI que lo guarda de otra forma.
        ReflectionHelpers.setField(coordinator, "mHeadsUpManager", null);
        assertTrue("si algo no cuadra, tampoco se pierde", bannerFor(note));
        assertTrue(XposedBridge.LOG.toString(), XposedBridge.LOG.stream()
                .anyMatch(l -> l.contains("banners go back to Android")));
        assertNotNull("y la isla sigue", island());
    }

    @Test
    public void anIncomingCallWaitsForAnAnswer() {
        enable();
        Notification.Builder call = builder(null).setFullScreenIntent(intent("suena"), true)
                .setStyle(Notification.CallStyle.forIncomingCall(
                        new Person.Builder().setName("Luis").build(), intent("no"), intent("si")));
        StatusBarNotification ringing = sbn("telefono", 30, call);
        assertFalse("la enseña la isla: " + XposedBridge.LOG, bannerFor(ringing));
        assertTrue(island().isOpen());
        assertTrue(described(), described().contains("Incoming call"));
        idle(20_000);
        assertTrue("no se cansa de esperar", island().isOpen());
        assertFalse(bannerFor(message("a", 31, "Hola")));
        assertTrue("un mensaje no la tapa", described().contains("Incoming call"));

        ArrayList<View> found = new ArrayList<>();
        island().findViewsWithText(found, "Answer", View.FIND_VIEWS_WITH_TEXT);
        found.get(0).performClick();
        idle(500);
        assertEquals("si", Shadows.shadowOf(activity.getApplication())
                .getNextStartedActivity().getAction());
        assertEquals("y ahora el mensaje", "Ana, Hola", described());
        assertNoErrors();
    }

    @Test
    public void repliesGoToTheApp() {
        enable();
        RemoteInput input = new RemoteInput.Builder("texto").setLabel("Mensaje").build();
        PendingIntent target = PendingIntent.getActivity(activity, 9, new Intent("responder"),
                PendingIntent.FLAG_MUTABLE);
        StatusBarNotification note = sbn("a", 40, builder("Ana").setOngoing(false)
                .setContentText("¿Vienes?").addAction(new Notification.Action.Builder(
                        null, "Responder", target).addRemoteInput(input).build()));
        assertFalse(bannerFor(note));
        ArrayList<View> found = new ArrayList<>();
        island().findViewsWithText(found, "Responder", View.FIND_VIEWS_WITH_TEXT);
        found.get(0).performClick();
        assertEquals("el teclado necesita el foco", 0, flags()
                & WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
        idle(9000);
        assertTrue("no se va mientras se escribe", island().isOpen());
        ReflectionHelpers.<EditText>getField(island(), "field").setText("Ya voy");
        ReflectionHelpers.<View>getField(island(), "sender").performClick();
        Intent sent = Shadows.shadowOf(activity.getApplication()).getNextStartedActivity();
        assertEquals("responder", sent.getAction());
        assertEquals("Ya voy", String.valueOf(
                RemoteInput.getResultsFromIntent(sent).getCharSequence("texto")));
        idle(1500);
        assertFalse(island().isOpen());
        assertNotEquals("lo devuelve", 0, flags()
                & WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
        assertNoErrors();
    }

    @Test
    public void changesAreToldForAMoment() {
        enable();
        tell(new Intent(AudioManager.RINGER_MODE_CHANGED_ACTION)
                .putExtra(AudioManager.EXTRA_RINGER_MODE, AudioManager.RINGER_MODE_VIBRATE));
        assertShown(true);
        assertEquals("Ringer, Vibrate", described());
        tell(new Intent(Intent.ACTION_AIRPLANE_MODE_CHANGED).putExtra("state", true));
        assertEquals("Airplane mode, On", described());
        idle(4000);
        assertShown(false);
        tell(new Intent(AudioManager.RINGER_MODE_CHANGED_ACTION)
                .putExtra(AudioManager.EXTRA_RINGER_MODE, AudioManager.RINGER_MODE_VIBRATE));
        assertShown(false);

        BluetoothDevice device = BluetoothAdapter.getDefaultAdapter()
                .getRemoteDevice("00:11:22:33:44:55");
        Shadows.shadowOf(device).setAlias("Cascos");
        Intent link = new Intent(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED)
                .putExtra(BluetoothDevice.EXTRA_DEVICE, device);
        tell(new Intent(link).putExtra(BluetoothProfile.EXTRA_STATE, BluetoothProfile.STATE_CONNECTING));
        assertShown(false);
        tell(new Intent(link).putExtra(BluetoothProfile.EXTRA_STATE, BluetoothProfile.STATE_CONNECTED));
        assertEquals("Cascos, Connected", described());
        idle(4000);
        set(e -> e.putInt(Prefs.ISLAND_NOTICES.key(), 0));
        assertFalse("desactivado ni escucha", tell(
                new Intent(Intent.ACTION_AIRPLANE_MODE_CHANGED).putExtra("state", false)));
        assertShown(false);
        assertNoErrors();
    }

    @Test
    public void torchStaysWhileItShines() throws Exception {
        CameraManager cameras = activity.getSystemService(CameraManager.class);
        Shadows.shadowOf(cameras).addCamera("0", ShadowCameraCharacteristics.newCameraCharacteristics());
        enable();
        assertShown(false);
        cameras.setTorchMode("0", true);
        idle(5000);
        assertShown(true);
        assertEquals("Flashlight, On", described());
        handle().performAccessibilityAction(
                android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK, null);
        idle(1000);
        ArrayList<View> found = new ArrayList<>();
        island().findViewsWithText(found, "Turn off", View.FIND_VIEWS_WITH_TEXT);
        found.get(0).performClick();
        for (int i = 0; i < 100 && Shadows.shadowOf(cameras).getTorchMode("0"); i++) await();
        assertFalse(Shadows.shadowOf(cameras).getTorchMode("0"));
        idle(1500);
        assertShown(false);
        assertNoErrors();
    }

    /** Robolectric no trae el servicio de compartir pantalla. */
    @Implements(MediaProjectionManager.class)
    public static final class Projections {
        static final String INFO = "android.media.projection.MediaProjectionInfo";
        static Object active;

        @Implementation
        protected @ClassName(INFO) Object getActiveProjectionInfo() {
            return active;
        }
    }

    private int flags() {
        return ((WindowManager.LayoutParams) island().getLayoutParams()).flags;
    }

    private PendingIntent intent(String action) {
        return PendingIntent.getActivity(activity, action.hashCode(), new Intent(action),
                PendingIntent.FLAG_IMMUTABLE);
    }

    private static StatusBarNotification sbn(String app, int id, Notification.Builder builder) {
        return new StatusBarNotification(app, app, id, null, 10_000 + id, 1, 0, builder.build(),
                Process.myUserHandle(), System.currentTimeMillis());
    }

    private static StatusBarNotification message(String app, int id, String text) {
        return sbn(app, id, builder("Ana: Ana").setOngoing(false).setContentText(text));
    }

    /** @return si lo ha acabado enseñando Android */
    private boolean bannerFor(StatusBarNotification sbn) {
        return banner(sbn, false);
    }

    private boolean banner(StatusBarNotification sbn, boolean asked) {
        coordinator.shown.clear();
        coordinator.bindForAsyncHeadsUp(new HeadsUpCoordinator.PostedEntry(
                new NotificationEntry(sbn), asked));
        idle(1000);
        return !coordinator.shown.isEmpty();
    }

    /** @return si alguien lo escuchaba */
    private boolean tell(Intent intent) {
        boolean heard = false;
        for (var receiver : Shadows.shadowOf(activity.getApplication()).getRegisteredReceivers()) {
            if (!receiver.broadcastReceiver.getClass().getName().endsWith("Notices")
                    || !receiver.intentFilter.hasAction(intent.getAction())) continue;
            receiver.broadcastReceiver.onReceive(activity, intent);
            heard = true;
        }
        idle(1000);
        return heard;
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
                .anyMatch(l -> l.contains("the island has failed")));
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
        return String.valueOf(handle().getContentDescription());
    }

    private void assertShown(boolean shown) {
        assertEquals(XposedBridge.LOG.toString(), shown ? View.VISIBLE : View.GONE,
                island().getVisibility());
    }

    /** Está en su propia ventana. */
    private View handle() {
        return ReflectionHelpers.getField(island(), "handle");
    }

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
                l -> l.contains(": active: ") || l.contains("settings read")));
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
