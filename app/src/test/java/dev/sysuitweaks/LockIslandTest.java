package dev.sysuitweaks;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Resources;
import android.graphics.Insets;
import android.hardware.camera2.CameraManager;
import android.media.AudioManager;
import android.os.Bundle;
import android.os.Looper;
import android.os.SystemClock;
import android.view.DisplayCutout;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.Space;

import com.android.systemui.FaceScanningOverlay;
import com.android.systemui.deviceentry.data.repository.DeviceEntryFaceAuthRepositoryImpl;
import com.android.systemui.deviceentry.data.repository.DeviceEntryFaceAuthRepositoryImpl.Event;
import com.android.systemui.shade.NotificationShadeWindowView;
import com.android.systemui.shade.QuickSettingsControllerImpl;
import com.android.systemui.statusbar.StatusBarStateControllerImpl;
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
import org.robolectric.shadows.ShadowCameraCharacteristics;
import org.robolectric.shadows.ShadowChoreographer;
import org.robolectric.shadows.ShadowContentProvider;
import org.robolectric.shadows.ShadowDisplay;
import org.robolectric.util.ReflectionHelpers;
import org.robolectric.util.ReflectionHelpers.ClassParameter;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;
import dev.sysuitweaks.hook.Main;
import dev.sysuitweaks.pill.IslandView;

/** La isla en el bloqueo: solo con lo que allí no se ve, y sin estorbar. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "w411dp-h891dp-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class LockIslandTest {
    private static final int BAR = 0x7f000001;
    private static final int SPACE = 0x7f000002;
    private static final int HEADER = 0x7f000003;
    private static final int LOCKSCREEN = 0x7f000004;
    private static final Map<String, Integer> IDS = Map.of("status_bar", BAR,
            "cutout_space_view", SPACE, "keyguard_header", HEADER, "keyguard_root_view", LOCKSCREEN);
    /** El contorno que declara un Pixel 9a. */
    private static final String CAMERA =
            "M 581.5,86 a 41.5,41.5 0 1 0 -83,0 a 41.5,41.5 0 1 0 83,0 Z";
    private static final int OWN_SPACE = 112;
    private static final int KEYGUARD = 1;
    private static final int SHADE = 0;
    private static final int TIMEOUT = 3;
    private static final int CANCELED = 5;
    private static final int LOCKED_OUT = 7;

    private Activity activity;
    private NotificationShadeWindowView window;
    private Space space;
    private StatusBarStateControllerImpl state;
    private QuickSettingsControllerImpl quickSettings;
    private CameraManager cameras;
    private final KeyguardStateControllerImpl keyguard = new KeyguardStateControllerImpl();
    private final DeviceEntryFaceAuthRepositoryImpl face = new DeviceEntryFaceAuthRepositoryImpl();
    /** Los toques que le llegan al bloqueo. */
    private int below;

    @Before
    public void setUp() throws Exception {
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
        cameras = activity.getSystemService(CameraManager.class);
        Shadows.shadowOf(cameras).addCamera("0",
                ShadowCameraCharacteristics.newCameraCharacteristics());
        state = new StatusBarStateControllerImpl();
        quickSettings = new QuickSettingsControllerImpl();

        Context context = new SystemUiContext(activity);
        StatusBarWindowView bar = new StatusBarWindowView(context);
        window = new NotificationShadeWindowView(context);
        View lockscreen = new FrameLayout(context);
        lockscreen.setId(LOCKSCREEN);
        lockscreen.setOnTouchListener((v, event) -> {
            below++;
            return true;
        });
        window.addView(lockscreen);
        FrameLayout header = new FrameLayout(context);
        header.setId(HEADER);
        space = new Space(context);
        space.setId(SPACE);
        header.addView(space, new FrameLayout.LayoutParams(OWN_SPACE, 152));
        window.addView(header);
        FrameLayout both = new FrameLayout(activity);
        both.addView(bar, new FrameLayout.LayoutParams(1080, 152));
        both.addView(window, new FrameLayout.LayoutParams(1080, 2424));
        activity.setContentView(both);
        idle(50);
        lock(true);
    }

    private void enable() {
        set(e -> e.putInt(Prefs.ISLAND_ENABLED.key(), 1));
        idle(50);
    }

    @Test
    public void offWithTheIsland_andOnItsOwn() throws Exception {
        assertNull(island());
        enable();
        cameras.setTorchMode("0", true);
        idle(1500);
        assertShown(true);
        set(e -> e.putInt(Prefs.ISLAND_LOCKED.key(), 0));
        idle(1500);
        assertNull("no deja nada en el bloqueo", island());
        assertEquals(OWN_SPACE, space.getLayoutParams().width);
        assertNoErrors();
    }

    @Test
    public void theFlashlight_canBeTurnedOffFromTheLockScreen() throws Exception {
        enable();
        assertShown(false);
        cameras.setTorchMode("0", true);
        idle(1500);
        assertShown(true);
        assertEquals("Flashlight, On", described());
        assertTrue("el nombre de la operadora se aparta", space.getLayoutParams().width > 200);

        tap(540, 86);
        assertTrue(island().isOpen());
        assertEquals("no llega al bloqueo", 0, below);
        ArrayList<View> found = new ArrayList<>();
        island().findViewsWithText(found, "Turn off", View.FIND_VIEWS_WITH_TEXT);
        found.get(0).performClick();
        for (int i = 0; i < 100 && Shadows.shadowOf(cameras).getTorchMode("0"); i++) await();
        assertFalse(Shadows.shadowOf(cameras).getTorchMode("0"));
        idle(1500);
        assertShown(false);
        assertEquals(OWN_SPACE, space.getLayoutParams().width);
        assertNoErrors();
    }

    @Test
    public void touchesOutsideTheIsland_areForTheLockScreen() throws Exception {
        enable();
        tap(540, 86);
        assertTrue("sin isla, todo es del bloqueo", below > 0);
        cameras.setTorchMode("0", true);
        idle(1500);
        below = 0;
        tap(540, 500);
        assertTrue("debajo de la isla también", below > 0);
        tap(540, 86);
        assertTrue(island().isOpen());
        below = 0;
        tap(540, 1500);
        assertFalse("tocar fuera la recoge", island().isOpen());
        assertTrue(below > 0);
        assertNoErrors();
    }

    @Test
    public void whatTheLockScreenAlreadyShows_isNotRepeated() {
        enable();
        for (var receiver : Shadows.shadowOf(activity.getApplication()).getRegisteredReceivers()) {
            if (receiver.intentFilter.hasAction(Intent.ACTION_POWER_CONNECTED)) {
                receiver.broadcastReceiver.onReceive(activity,
                        new Intent(Intent.ACTION_POWER_CONNECTED));
            }
        }
        idle(1000);
        assertShown(false);
        assertNoErrors();
    }

    @Test
    public void changesAreToldForAMoment() {
        enable();
        for (var receiver : Shadows.shadowOf(activity.getApplication()).getRegisteredReceivers()) {
            if (receiver.intentFilter.hasAction(AudioManager.RINGER_MODE_CHANGED_ACTION)) {
                receiver.broadcastReceiver.onReceive(activity,
                        new Intent(AudioManager.RINGER_MODE_CHANGED_ACTION).putExtra(
                                AudioManager.EXTRA_RINGER_MODE, AudioManager.RINGER_MODE_VIBRATE));
            }
        }
        idle(1000);
        assertShown(true);
        assertEquals("Ringer, Vibrate", described());
        idle(4000);
        assertShown(false);
        assertNoErrors();
    }

    @Test
    public void itHidesWhereItWouldBeInTheWay() throws Exception {
        enable();
        cameras.setTorchMode("0", true);
        idle(1500);
        assertShown(true);

        state.mDozeAmountTarget = 1f; // Nada más empezar a dormirse.
        frame();
        assertShown(false);
        state.mDozeAmount = 1f;
        frame();
        assertShown(false);
        state.mDozeAmountTarget = 0f;
        frame();
        assertShown(false);
        state.mDozeAmount = 0.4f;
        frame();
        assertShown(true);
        state.mDozeAmount = 0f;

        quickSettings.mExpansionHeight = 30f;
        frame();
        assertShown(false);
        quickSettings.mExpansionHeight = 0f;
        frame();
        assertShown(true);
        quickSettings.mTransitioningToFullShadeProgress = 0.1f;
        frame();
        assertShown(false);
        quickSettings.mTransitioningToFullShadeProgress = 0f;
        frame();
        assertShown(true);
        assertNoErrors();
    }

    /** El relevo con la isla de siempre: esta aguanta hasta que se va el bloqueo, y entonces de golpe. */
    @Test
    public void unlocking_handsOverToTheOtherIsland() throws Exception {
        enable();
        cameras.setTorchMode("0", true);
        idle(1500);
        IslandView usual = usual();
        assertEquals(View.GONE, usual.getVisibility());
        lock(false);
        idle(400);
        assertEquals("la de debajo ya está", View.VISIBLE, usual.getVisibility());
        assertShown(true);
        assertEquals(1f, alpha(), 0f);
        state.mState = SHADE;
        window.getViewTreeObserver().dispatchOnPreDraw();
        assertEquals("sin fundido", 0f, alpha(), 0f);
        idle(1500);
        assertShown(false);
        assertEquals(View.VISIBLE, usual.getVisibility());

        state.mState = KEYGUARD;
        lock(true);
        frame();
        assertShown(true);
        assertEquals(1f, alpha(), 0f);
        assertEquals(View.GONE, usual.getVisibility());
        assertNoErrors();
    }

    @Test
    public void theFace_isLookedForAndRecognized() {
        enable();
        face.requestAuthenticate(Event.FACE_AUTH_UPDATED_KEYGUARD_VISIBILITY_CHANGED, true);
        idle(100);
        assertShown(false);
        idle(500);
        assertShown(true);
        assertEquals("Face Unlock, Looking for you", described());
        assertFalse("no hay nada que abrir", handle().createAccessibilityNodeInfo().isClickable());
        tap(540, 86);
        assertFalse(island().isOpen());
        face.callback.onAuthenticationSucceeded(null);
        idle(100);
        assertEquals("Face Unlock, Recognized", described());
        idle(1200);
        assertShown(true);
        idle(1500);
        assertShown(false);
        assertNoErrors();
    }

    @Test
    public void aFaceItDoesNotKnow_isToldBriefly() {
        enable();
        look();
        face.callback.onAuthenticationFailed();
        idle(100);
        assertEquals("Face Unlock, Not recognized", described());
        idle(2200);
        assertShown(false);
        look();
        face.callback.onAuthenticationError(LOCKED_OUT, "Demasiados intentos");
        idle(100);
        assertEquals("Face Unlock, Not recognized", described());
        idle(2200);
        assertShown(false);
        assertNoErrors();
    }

    /** Sin nadie delante no ha pasado nada: ni señal roja ni meneo. */
    @Test
    public void nobodyThere_itJustGoesAway() {
        enable();
        look();
        face.callback.onAuthenticationError(TIMEOUT, "Prueba otra vez");
        idle(100);
        assertEquals("Face Unlock, Looking for you", described());
        idle(1000);
        assertShown(false);
        look();
        idle(8000);
        assertShown(false); // Si Android no llegara a avisar.
        assertNoErrors();
    }

    /** Al poner el dedo Android también busca la cara: lo normal es que lo haga la huella. */
    @Test
    public void unlockingWithTheFinger_doesNotFlicker() {
        enable();
        face.requestAuthenticate(Event.FACE_AUTH_TRIGGERED_UDFPS_POINTER_DOWN, false);
        for (int i = 0; i < 20; i++) {
            idle(32);
            assertShown(false);
        }
        lock(false);
        face.callback.onAuthenticationError(CANCELED, "Cancelado");
        idle(1500);
        assertShown(false);
        lock(true);
        face.requestAuthenticate(Event.FACE_AUTH_TRIGGERED_UDFPS_POINTER_DOWN, false);
        idle(300);
        face.callback.onAuthenticationFailed();
        idle(300);
        assertShown(false);
        assertNoErrors();
    }

    @Test
    public void unlockingRightAfterTheFace_doesNotLeaveItBehind() {
        enable();
        look();
        face.callback.onAuthenticationSucceeded(null);
        idle(200);
        lock(false);
        idle(1000);
        assertShown(false);
        assertNoErrors();
    }

    @Test
    public void theFaceGoesFirst_andCanBeTurnedOff() throws Exception {
        enable();
        cameras.setTorchMode("0", true);
        idle(1500);
        look();
        assertEquals("Face Unlock, Looking for you", described());
        face.callback.onAuthenticationSucceeded(null);
        idle(3000);
        assertEquals("Flashlight, On", described());
        set(e -> e.putInt(Prefs.ISLAND_FACE.key(), 0));
        look();
        assertEquals("Flashlight, On", described());
        assertNoErrors();
    }

    /** El aro de Android va por encima de todo: si sale, tapa la isla. */
    @Test
    public void androidsRing_staysOnlyWhereTheIslandDoesNotShowTheFace() throws Exception {
        FaceScanningOverlay ring = new FaceScanningOverlay();
        ring.enableShowProtection(true);
        assertTrue("sin la isla, como siempre", ring.showScanningAnim);
        ring.enableShowProtection(false);
        enable();
        ring.enableShowProtection(true);
        assertFalse(ring.showScanningAnim);

        ring.authController.showing = true;
        ring.enableShowProtection(true);
        assertTrue("al pedirla una app sigue saliendo", ring.showScanningAnim);
        ring.enableShowProtection(false);
        ring.authController.showing = false;
        for (String off : new String[] {Prefs.ISLAND_FACE.key(), Prefs.ISLAND_LOCKED.key()}) {
            set(e -> e.putInt(off, 0));
            ring.enableShowProtection(true);
            assertTrue("vuelve sin " + off, ring.showScanningAnim);
            ring.enableShowProtection(false);
            set(e -> e.putInt(off, 1));
        }
        assertNoErrors();
    }

    @Test
    public void aFailureTakesOnlyThisOneAway() throws Exception {
        enable();
        cameras.setTorchMode("0", true);
        idle(1500);
        assertShown(true);
        ViewGroup.LayoutParams own = space.getLayoutParams();
        ReflectionHelpers.setField(View.class, space, "mLayoutParams", null);
        window.getViewTreeObserver().dispatchOnPreDraw();
        ReflectionHelpers.setField(View.class, space, "mLayoutParams", own);
        assertNull(island());
        assertTrue(XposedBridge.LOG.toString(), XposedBridge.LOG.stream()
                .anyMatch(l -> l.contains("the island on the lock screen has failed")));
        lock(false);
        idle(1500);
        assertNotNull(usual());
        assertEquals(View.VISIBLE, usual().getVisibility());
    }

    private void look() {
        face.requestAuthenticate(Event.FACE_AUTH_UPDATED_KEYGUARD_VISIBILITY_CHANGED, true);
        idle(1000);
    }

    private void lock(boolean showing) {
        keyguard.notifyKeyguardState(showing, false);
        idle(50);
    }

    /** SystemUI pinta otro fotograma, y pasa el rato que tarde en moverse. */
    private void frame() {
        window.getViewTreeObserver().dispatchOnPreDraw();
        idle(1500);
    }

    private void tap(float x, float y) {
        touch(MotionEvent.ACTION_DOWN, x, y);
        idle(50);
        touch(MotionEvent.ACTION_UP, x, y);
        idle(1500);
    }

    private void touch(int action, float x, float y) {
        long now = SystemClock.uptimeMillis();
        MotionEvent event = MotionEvent.obtain(now, now, action, x, y, 0);
        window.dispatchTouchEvent(event);
        event.recycle();
    }

    private IslandView island() {
        View last = window.getChildAt(window.getChildCount() - 1);
        return last instanceof ViewGroup group && group.getChildAt(0) instanceof IslandView island
                ? island : null;
    }

    private float alpha() {
        return ((View) island().getParent()).getTransitionAlpha();
    }

    private View handle() {
        return ReflectionHelpers.getField(island(), "handle");
    }

    private String described() {
        return String.valueOf(handle().getContentDescription());
    }

    private void assertShown(boolean shown) {
        assertNotNull(XposedBridge.LOG.toString(), island());
        assertEquals(XposedBridge.LOG.toString(), shown ? View.VISIBLE : View.GONE,
                island().getVisibility());
    }

    /** La de siempre, en su propia ventana. */
    private static IslandView usual() throws ClassNotFoundException {
        Class<?> type = Class.forName("android.view.WindowManagerGlobal");
        Object global = ReflectionHelpers.callStaticMethod(type, "getInstance");
        for (View view : ReflectionHelpers.<List<View>>getField(global, "mViews")) {
            if (view instanceof IslandView island) return island;
        }
        return null;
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
            Object settings = ReflectionHelpers.getStaticField(Main.class, "settings");
            boolean loaded = ((Bundle) XposedHelpers.getObjectField(settings, "current"))
                    .getInt("serial") == serial;
            await();
            if (loaded) return;
        }
        throw new AssertionError("no llegaron los ajustes: " + XposedBridge.LOG);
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
