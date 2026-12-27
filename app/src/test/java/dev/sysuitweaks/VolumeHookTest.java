package dev.sysuitweaks;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.Insets;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.Looper;
import android.view.DisplayCutout;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityManager;

import com.android.systemui.volume.VolumeDialogControllerImpl;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowChoreographer;
import org.robolectric.shadows.ShadowContentProvider;
import org.robolectric.shadows.ShadowDisplay;
import org.robolectric.util.ReflectionHelpers;

import java.time.Duration;
import java.util.List;
import java.util.function.Consumer;

import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;
import dev.sysuitweaks.hook.Main;
import dev.sysuitweaks.pill.Loudness;
import dev.sysuitweaks.pill.VolumeView;

/** Quién enseña el volumen: el módulo o Android. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "w411dp-h923dp-420dpi")
public class VolumeHookTest {
    private Activity activity;
    private VolumeDialogControllerImpl android;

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
        android = new VolumeDialogControllerImpl();
        // Lo que hace que lea los ajustes por primera vez.
        ReflectionHelpers.callStaticMethod(Main.class, "prefs");
        idle(50);
    }

    @Test
    public void offByDefault() {
        android.press(3, 11, false);
        idle(50);
        assertEquals(1, android.panels);
        assertNull(volume());
        assertNoErrors();
    }

    /** Sale en su sitio, por encima de todo, y el panel de Android no. */
    @Test
    public void itTakesThePlaceOfThePanel() {
        enable();
        assertNotNull(XposedBridge.LOG.toString(), volume());
        android.press(3, 12, false);
        idle(900);
        assertEquals(0, android.panels);
        assertTrue(volume().isOut());
        WindowManager.LayoutParams params = params();
        assertEquals("por encima del bloqueo y del panel", 2020, params.type);
        assertTrue((params.flags & WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED) != 0);
        assertTrue((params.flags & WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) != 0);
        assertEquals(Gravity.TOP | Gravity.RIGHT, params.gravity);
        int usual = params.y;
        assertTrue("" + usual, usual > 500 && usual < 1100);
        assertEquals(List.of("visible true"), android.calls);
        idle(4000);
        assertFalse(volume().isOut());
        assertEquals(View.GONE, volume().getVisibility());
        assertEquals(List.of("visible true", "visible false"), android.calls);

        set(e -> e.putString(Prefs.VOLUME_SIDE.key(), "LEFT").putInt(Prefs.VOLUME_HEIGHT.key(), 60));
        android.press(3, 13, false);
        idle(100);
        assertEquals(Gravity.TOP | Gravity.LEFT, params().gravity);
        assertTrue(params().y > usual + 200);

        set(e -> e.putInt(Prefs.VOLUME_ENABLED.key(), 0));
        assertNull("sin usarlo no queda ni la ventana", volume());
        android.press(3, 14, false);
        assertEquals(1, android.panels);
        assertNoErrors();
    }

    @Test
    public void onTheLockScreen() {
        enable();
        android.press(3, 12, true);
        idle(500);
        assertTrue("igual que desbloqueado", volume().isOut());
        android.mCallbacks.onScreenOff();
        idle(16);
        assertEquals("se apaga la pantalla", View.GONE, volume().getVisibility());

        set(e -> e.putInt(Prefs.VOLUME_LOCKED.key(), 0));
        android.press(3, 14, true);
        assertEquals("si no se quiere allí, el de Android", 1, android.panels);
        android.press(3, 15, false);
        idle(100);
        assertEquals(1, android.panels);
        android.mCallbacks.onDismissRequested(1);
        idle(2000);
        assertFalse(volume().isOut());
        assertNoErrors();
    }

    @Test
    public void theFingerTellsAndroid() {
        enable();
        android.press(3, 10, false);
        idle(900);
        volume().setOpen(true);
        idle(900);
        VolumeView.Listener asks = ReflectionHelpers.getField(volume(), "listener");
        assertEquals(List.of("Media", "Ring", "Notifications", "Alarms"),
                mix().all().stream().map(Loudness::name).toList());
        android.calls.clear();
        asks.onLevel(mix().all().get(3), 2);
        asks.onRinger(1);
        asks.onTouch();
        assertEquals(List.of("volume 4 2", "ringer 1 false", "touch"), android.calls);
        idle(100);
        assertEquals(2, mix().all().get(3).level());

        // Al volver a sonar, que se oiga algo.
        android.calls.clear();
        android.mState.states.get(2).level = 0;
        asks.onRinger(2);
        assertEquals(List.of("ringer 2 false", "volume 2 1"), android.calls);

        // En una llamada, la suya también está. Lo que está callado se ve a cero.
        android.mState.states.get(2).muted = true;
        android.press(0, 3, false);
        idle(100);
        assertEquals("Call", mix().main().name());
        assertEquals(5, mix().all().size());
        assertEquals(0, mix().all().get(2).level());
        assertEquals(0, android.panels);
        assertNoErrors();
    }

    /** Tumbado los botones ya no están ahí: al centro, y del lado que no tiene la cámara. */
    @Test
    @Config(qualifiers = "w923dp-h411dp-land-420dpi")
    public void sidewaysItKeepsAwayFromTheCamera() {
        enable();
        android.press(3, 11, false);
        idle(100);
        assertEquals(0, android.panels);
        assertEquals(Gravity.TOP | Gravity.RIGHT, params().gravity);
        assertTrue(params().y + " " + params().height, params().y >= 0
                && params().y + params().height <= 1080);
        Shadows.shadowOf(ShadowDisplay.getDefaultDisplay()).setDisplayCutout(
                new DisplayCutout(Insets.of(0, 0, 152, 0), null, null,
                        new Rect(2272, 484, 2424, 596), null));
        android.press(3, 12, false);
        idle(100);
        assertEquals(Gravity.TOP | Gravity.LEFT, params().gravity);
        assertNoErrors();
    }

    /** Lo que no puede enseñar bien se lo deja a Android. */
    @Test
    public void whenInDoubtAndroidShowsIt() {
        enable();
        var access = Shadows.shadowOf(RuntimeEnvironment.getApplication()
                .getSystemService(AccessibilityManager.class));
        access.setTouchExplorationEnabled(true);
        android.press(3, 11, false);
        assertEquals("con TalkBack", 1, android.panels);
        access.setTouchExplorationEnabled(false);
        android.mCallbacks.onShowRequested(1, false, 1);
        assertEquals("con una app fijada", 2, android.panels);
        assertNoErrors();

        // Si algo falla, el panel vuelve en esa misma pulsación y ya no se toca más.
        ReflectionHelpers.setField(android, "mState", null);
        android.mCallbacks.onShowRequested(1, false, 0);
        assertEquals(3, android.panels);
        idle(50);
        assertNull(volume());
        android.mCallbacks.onShowRequested(1, false, 0);
        assertEquals(4, android.panels);
        assertEquals("se dice una vez", 1, XposedBridge.LOG.stream()
                .filter(l -> l.contains("the volume goes back to Android")).count());
    }

    private void enable() {
        set(e -> e.putInt(Prefs.VOLUME_ENABLED.key(), 1));
        idle(50);
    }

    private static WindowManager.LayoutParams params() {
        return (WindowManager.LayoutParams) volume().getLayoutParams();
    }

    private static Loudness.Mix mix() {
        return ReflectionHelpers.getField(volume(), "mix");
    }

    private static VolumeView volume() {
        try {
            Class<?> type = Class.forName("android.view.WindowManagerGlobal");
            Object global = ReflectionHelpers.callStaticMethod(type, "getInstance");
            for (View view : ReflectionHelpers.<List<View>>getField(global, "mViews")) {
                if (view instanceof VolumeView volume) return volume;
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
}
