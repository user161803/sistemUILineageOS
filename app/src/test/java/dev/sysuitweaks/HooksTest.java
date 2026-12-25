package dev.sysuitweaks;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.view.View;
import android.widget.FrameLayout;

import com.android.keyguard.KeyguardPatternViewController;
import com.android.keyguard.KeyguardPinViewController;
import com.android.systemui.biometrics.AuthRippleView;
import com.android.systemui.keyguard.KeyguardUnlockAnimationController;
import com.android.systemui.shade.NotificationPanelViewController;
import com.android.systemui.shade.NotificationShadeWindowView;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowChoreographer;
import org.robolectric.shadows.ShadowProcess;
import org.robolectric.Shadows;

import java.time.Duration;
import java.util.List;

import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.callbacks.XC_LoadPackage;
import dev.sysuitweaks.hook.Main;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class HooksTest {
    private static final List<String> IDS = List.of("", "keyguard_root_view",
            "shared_notification_container", "notification_stack_scroller");

    private Activity activity;
    private NotificationShadeWindowView window;
    private View clock;
    private View clockChild;
    private View container;
    private View stack;
    private KeyguardUnlockAnimationController controller;
    private NotificationPanelViewController panel;

    @Before
    public void setUp() {
        // Sin esto cada fotograma adelanta el reloj y la animación acaba al instante.
        ShadowChoreographer.setPaused(true);
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16));
        XposedBridge.reset();
        XC_LoadPackage.LoadPackageParam lpp = new XC_LoadPackage.LoadPackageParam();
        lpp.packageName = lpp.processName = "com.android.systemui";
        lpp.classLoader = getClass().getClassLoader();
        new Main().handleLoadPackage(lpp);
        assertEquals("los cuatro hooks deben instalarse", 4,
                XposedBridge.LOG.stream().filter(l -> l.contains(": activo: ")).count());
        awaitSettings("ZOOM, RINGS, CASCADE");

        activity = Robolectric.buildActivity(Activity.class).setup().get();
        Context context = new SystemUiContext(activity);
        window = new NotificationShadeWindowView(context);
        FrameLayout root = new FrameLayout(context);
        root.setId(1);
        clockChild = new View(context);
        root.addView(clockChild);
        clock = root;
        FrameLayout shared = new FrameLayout(context);
        shared.setId(2);
        stack = new View(context);
        stack.setId(3);
        shared.addView(stack);
        container = shared;
        window.addView(clock);
        window.addView(container);
        activity.setContentView(window);
        idle(50);
        controller = new KeyguardUnlockAnimationController();
        panel = new NotificationPanelViewController();
    }

    @Test
    public void restart_onlyOnNewRequestFromTheApp() {
        int pid = android.os.Process.myPid();
        ShadowProcess.clearKilledProcesses();
        set(Prefs.RIPPLE_STYLE.key(), "GLOW");
        assertFalse(ShadowProcess.wasKilled(pid));

        set(SettingsProvider.RESTART_REQUEST, "uno", "GLOW");
        idle(50);
        awaitLog("reiniciando SystemUI");
        assertTrue(ShadowProcess.wasKilled(pid));

        // Un SystemUI recién arrancado encuentra la petición ya hecha: no debe entrar en bucle.
        ShadowProcess.clearKilledProcesses();
        XposedBridge.LOG.clear();
        XC_LoadPackage.LoadPackageParam lpp = new XC_LoadPackage.LoadPackageParam();
        lpp.packageName = lpp.processName = "com.android.systemui";
        lpp.classLoader = getClass().getClassLoader();
        new Main().handleLoadPackage(lpp);
        awaitSettings("GLOW");
        set(Prefs.RIPPLE_STYLE.key(), "WAVE");
        assertFalse(ShadowProcess.wasKilled(pid));
    }

    @Test
    public void plainUnlock_animatesAndHandsEverythingBack() {
        ValueAnimator animator = controller.surfaceBehindEntryAnimator;
        controller.setGoingAway(true);

        assertFalse("no debe usar la animación del launcher",
                controller.willUnlockWithInWindowLauncherAnimations);
        assertEquals("launcher", controller.launcherUnlockController);
        assertEquals(400, animator.getDuration());
        assertEquals(0, animator.getStartDelay());

        // SystemUI lo desvanece todo antes de que arranque la animación.
        clock.setAlpha(0f);
        clockChild.setAlpha(0f);
        stack.setAlpha(0f);
        draw();
        assertEquals(1f, clock.getAlpha(), 0f);
        assertEquals(1f, clockChild.getAlpha(), 0f);
        assertEquals(1f, stack.getAlpha(), 0f);

        animator.start();
        panel.instantCollapse();
        idle(200);
        draw();
        assertEquals("el panel no se recoge a la vista", 0, panel.collapses);
        assertTrue(clock.getAlpha() > 0.1f && clock.getAlpha() < 0.9f);
        assertTrue(clock.getScaleX() > 1f);
        assertEquals(clock.getScaleX(), container.getScaleX(), 0f);

        idle(300);
        draw();
        assertFalse(animator.isRunning());
        assertEquals(0f, clock.getAlpha(), 0f);
        assertEquals(1, panel.collapses);

        stack.setAlpha(0.7f); // Lo que SystemUI quiera al final debe respetarse.
        controller.setGoingAway(false);
        assertEquals(0f, clock.getAlpha(), 0f);
        assertEquals(0f, clockChild.getAlpha(), 0f);
        assertEquals(0.7f, stack.getAlpha(), 0f);
        assertEquals(1f, clock.getScaleX(), 0f);
        assertEquals(1f, container.getScaleX(), 0f);
        assertEquals(300, animator.getDuration());
        assertEquals(67, animator.getStartDelay());
        assertNoErrors();
    }

    @Test
    public void everyExitStyle_finishesInvisibleAndRestores() {
        for (var style : dev.sysuitweaks.anim.ExitEffect.values()) {
            if (style == dev.sysuitweaks.anim.ExitEffect.STOCK) continue;
            set(Prefs.EXIT_STYLE.key(), style.name());
            clock.setAlpha(1f);
            controller.setGoingAway(true);
            controller.surfaceBehindEntryAnimator.start();
            idle(500);
            draw();
            assertEquals(style.name(), 0f, clock.getAlpha(), 0f);
            controller.setGoingAway(false);
            assertEquals(style.name(), 1f, clock.getAlpha(), 0f);
            for (View view : new View[] {clock, container}) {
                assertEquals(style.name(), 1f, view.getScaleX(), 0f);
                assertEquals(style.name(), 0f, view.getTranslationX(), 0f);
                assertEquals(style.name(), 0f, view.getTranslationY(), 0f);
                assertEquals(style.name(), 0f, view.getRotation(), 0f);
                assertEquals(style.name(), 0f, view.getRotationX(), 0f);
                assertEquals(style.name(), 0f, view.getRotationY(), 0f);
            }
        }
        assertNoErrors();
    }

    @Test
    public void otherUnlocks_stayStock() {
        Runnable[] setups = {
                () -> controller.statusBarStateController.dozing = true,
                () -> controller.statusBarStateController.state = 2,
                () -> controller.statusBarStateController.mLeaveOpenOnKeyguardHide = true,
                () -> controller.keyguardStateController.mDismissingFromTouch = true,
                () -> controller.keyguardStateController.mFlingingToDismissKeyguard = true,
                () -> controller.notificationShadeWindowController.mCurrentState
                        .launchingActivityFromNotification = true,
                () -> clock.setAlpha(0f),
                () -> {
                    clock.setAlpha(1f);
                    set(Prefs.EXIT_STYLE.key(), "STOCK");
                },
        };
        for (int i = 0; i < setups.length; i++) {
            controller = new KeyguardUnlockAnimationController();
            setups[i].run();
            controller.setGoingAway(true);
            assertTrue("caso " + i, controller.willUnlockWithInWindowLauncherAnimations);
            assertEquals("caso " + i, 300, controller.surfaceBehindEntryAnimator.getDuration());
            controller.setGoingAway(false);
        }
        assertNoErrors();
    }

    @Test
    public void unlockThatNeverStarts_isReleasedByTimeout() {
        controller.setGoingAway(true);
        clock.setAlpha(0.4f);
        draw();
        assertEquals(1f, clock.getAlpha(), 0f);
        panel.instantCollapse();
        idle(3000);
        assertEquals(0.4f, clock.getAlpha(), 0f);
        assertEquals(1, panel.collapses);
    }

    @Test
    public void bouncer_alwaysUnlocksOnceAndRestoresView() {
        for (var style : dev.sysuitweaks.anim.BouncerEffect.values()) {
            set(Prefs.BOUNCER_STYLE.key(), style.name());
            FrameLayout pad = new FrameLayout(activity);
            for (int i = 0; i < 12; i++) {
                View key = new View(activity);
                key.setClickable(true);
                pad.addView(key);
            }
            window.addView(pad);
            idle(50);
            int[] finished = {0};
            KeyguardPinViewController pin = new KeyguardPinViewController(pad);
            assertTrue(pin.startDisappearAnimation(() -> finished[0]++));
            if (style == dev.sysuitweaks.anim.BouncerEffect.STOCK) {
                assertEquals(1, pin.stockAnimations);
                continue;
            }
            assertEquals(0, pin.stockAnimations);
            idle(300);
            assertEquals(style.name(), 1, finished[0]);
            assertEquals(style.name(), 0f, pad.getAlpha(), 0f);
            idle(700);
            assertEquals(style.name(), 1f, pad.getAlpha(), 0f);
            assertEquals(style.name(), 1f, pad.getChildAt(11).getAlpha(), 0f);
            assertEquals(style.name(), 0f, pad.getChildAt(11).getTranslationY(), 0f);
        }
        assertNoErrors();
    }

    @Test
    public void patternUsesTheSameHook() {
        KeyguardPatternViewController pattern = new KeyguardPatternViewController(clock);
        int[] finished = {0};
        pattern.startDisappearAnimation(() -> finished[0]++);
        idle(300);
        assertEquals(0, pattern.stockAnimations);
        assertEquals(1, finished[0]);
    }

    @Test
    public void ripple_replacesStockDrawing() {
        AuthRippleView view = new AuthRippleView(activity);
        view.layout(0, 0, 400, 800);
        Bitmap bitmap = Bitmap.createBitmap(400, 800, Bitmap.Config.ARGB_8888);
        view.drawRipple = true;
        view.unlockedRippleAnimator = ValueAnimator.ofFloat(0f, 1f);
        view.onDraw(new Canvas(bitmap));
        idle(200);
        view.onDraw(new Canvas(bitmap));
        assertEquals(0, view.stockRipples);
        assertTrue("SystemUI debe seguir viendo su estado", view.drawRipple);
        assertNotEquals("debe haber dibujado algo", 0, paintedPixels(bitmap));

        set(Prefs.RIPPLE_STYLE.key(), "STOCK");
        view.unlockedRippleAnimator = ValueAnimator.ofFloat(0f, 1f);
        view.onDraw(new Canvas(bitmap));
        assertEquals(1, view.stockRipples);

        view.drawRipple = false;
        view.drawDwell = true;
        view.onDraw(new Canvas(bitmap));
        assertEquals(1, view.stockDwells);
        SettingsProvider.prefs(activity).edit()
                .putInt(Prefs.RIPPLE_HIDE_DWELL.key(), 1).apply();
        set(Prefs.RIPPLE_STYLE.key(), "RINGS");
        view.onDraw(new Canvas(bitmap));
        assertEquals(1, view.stockDwells);
        assertTrue(view.drawDwell);
        assertNoErrors();
    }

    private static int paintedPixels(Bitmap bitmap) {
        int count = 0;
        for (int y = 0; y < bitmap.getHeight(); y += 2) {
            for (int x = 0; x < bitmap.getWidth(); x += 2) {
                if (bitmap.getPixel(x, y) != 0) count++;
            }
        }
        return count;
    }

    /** Cambia un ajuste como lo hace la app y espera a que llegue a los hooks. */
    private void set(String key, String style) {
        set(key, style, style);
    }

    private void set(String key, String style, String expected) {
        XposedBridge.LOG.removeIf(l -> l.contains("ajustes leídos"));
        SettingsProvider.prefs(activity).edit().putString(key, style).apply();
        SettingsProvider.notifyChanged(activity);
        awaitSettings(expected);
    }

    /** Los ajustes se leen en otro hilo, como en SystemUI. */
    private static void awaitSettings(String expected) {
        awaitLog("ajustes leídos", expected);
    }

    private static void awaitLog(String... parts) {
        for (int i = 0; i < 200; i++) {
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            if (XposedBridge.LOG.stream().anyMatch(
                    l -> List.of(parts).stream().allMatch(l::contains))) return;
            try {
                Thread.sleep(10);
            } catch (InterruptedException e) {
                throw new AssertionError(e);
            }
        }
        throw new AssertionError("no llegó " + List.of(parts) + ": " + XposedBridge.LOG);
    }

    private void draw() {
        window.getViewTreeObserver().dispatchOnPreDraw();
    }

    private static void idle(long millis) {
        // Fotograma a fotograma, como una pantalla real.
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
                    return Math.max(0, IDS.indexOf(name));
                }
            };
        }

        @Override
        public Resources getResources() {
            return resources;
        }
    }
}
