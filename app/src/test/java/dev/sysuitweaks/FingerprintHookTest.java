package dev.sysuitweaks;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.WallpaperManager;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.HardwareRenderer;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RenderNode;
import android.graphics.Shader;
import android.media.Image;
import android.media.ImageReader;
import android.os.Bundle;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;

import com.android.keyguard.KeyguardUpdateMonitor;
import com.android.systemui.biometrics.AuthRippleController$keyguardUpdateMonitorCallback$1;
import com.android.systemui.biometrics.AuthRippleController$keyguardUpdateMonitorCallback$1.BiometricSourceType;
import com.android.systemui.biometrics.UdfpsController;
import com.android.systemui.keyguard.ui.view.DeviceEntryIconView;
import com.android.systemui.keyguard.ui.view.DeviceEntryIconView.IconType;
import com.android.systemui.shade.NotificationShadeWindowView;
import com.android.systemui.statusbar.StatusBarStateControllerImpl;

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

import java.io.File;
import java.io.FileOutputStream;
import java.time.Duration;
import java.util.Map;
import java.util.function.Consumer;

import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;
import dev.sysuitweaks.hook.Main;
import dev.sysuitweaks.pill.MainColor;
import dev.sysuitweaks.pill.PrintStyle;
import dev.sysuitweaks.pill.PrintView;

/** El icono de la huella, con lo que SystemUI le hace imitado aquí. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "w411dp-h891dp-night-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class FingerprintHookTest {
    private static final int ROOT = 0x7f000001;
    private static final int ICON = 0x7f000002;
    private static final Map<String, Integer> IDS = Map.of(
            "keyguard_root_view", ROOT, "device_entry_icon_view", ICON);
    /** Lo que mide en un Pixel 9a, en px. */
    private static final int SIZE = 226;
    private static final int PADDING = 48;

    private Activity activity;
    private Context context;
    private NotificationShadeWindowView window;
    private FrameLayout root;
    private DeviceEntryIconView view;
    private StatusBarStateControllerImpl statusBar;
    private final UdfpsController sensor = new UdfpsController();
    private final KeyguardUpdateMonitor monitor = new KeyguardUpdateMonitor();
    private final AuthRippleController$keyguardUpdateMonitorCallback$1 failures =
            new AuthRippleController$keyguardUpdateMonitorCallback$1();

    @Before
    public void setUp() throws Exception {
        ShadowChoreographer.setPaused(true);
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16));
        XposedBridge.reset();
        activity = Robolectric.buildActivity(Activity.class).setup().get();
        WallpaperManager.getInstance(activity).setBitmap(wallpaper(1080, 2340));
        XC_LoadPackage.LoadPackageParam lpp = new XC_LoadPackage.LoadPackageParam();
        lpp.packageName = lpp.processName = "com.android.systemui";
        lpp.classLoader = getClass().getClassLoader();
        new Main().handleLoadPackage(lpp);
        ShadowContentProvider app = Shadow.extract(activity.getContentResolver()
                .acquireContentProviderClient(SettingsProvider.URI).getLocalContentProvider());
        app.setCallingPackage(lpp.packageName);
        context = new SystemUiContext(activity);
        statusBar = new StatusBarStateControllerImpl();
        window = new NotificationShadeWindowView(context);
        window.setBackground(new android.graphics.drawable.BitmapDrawable(
                activity.getResources(), wallpaper(1080, 2340)));
        root = new FrameLayout(context);
        root.setId(ROOT);
        window.addView(root);
        view = icon(ICON);
        activity.setContentView(window);
        idle(50);
    }

    @Test
    public void offByDefault_andGivesItBack() throws Exception {
        assertNull(print(view));
        assertEquals(1f, view.iconView.getTransitionAlpha(), 0f);
        save("print_android");
        for (int i = 0; i < 3; i++) {
            on();
            assertNotNull(print(view));
            assertEquals("el de Android no se dibuja", 0f, view.iconView.getTransitionAlpha(), 0f);
            assertEquals("los toques siguen siendo de Android",
                    view.touchHandlingView, view.getChildAt(view.getChildCount() - 1));
            assertFalse("lo que rodea al dedo se sale", root.getClipChildren());
            set(e -> e.putInt(Prefs.PRINT_ENABLED.key(), 0));
            idle(100);
            assertNull(print(view));
            assertEquals(3, view.getChildCount());
            assertEquals(1f, view.iconView.getTransitionAlpha(), 0f);
            assertEquals(1f, view.bgView.getTransitionAlpha(), 0f);
            assertTrue(root.getClipChildren());
            assertTrue(view.getClipChildren());
        }
        assertNoErrors();
    }

    @Test
    public void itDrawsItselfWhenItShows() throws Exception {
        view.setAlpha(0f);
        on();
        view.setAlpha(1f);
        idle(16);
        float before = print(view).printed();
        assertTrue("" + before, before < 0.2f);
        for (int i = 0; i < 6; i++) {
            idle(80);
            save("print_draws_" + i);
            assertTrue("va a más", print(view).printed() > before);
            before = print(view).printed();
        }
        idle(900);
        assertEquals(1f, print(view).printed(), 0.01f);

        set(e -> e.putInt(Prefs.PRINT_ENTRANCE.key(), 0));
        view.setAlpha(0f);
        idle(50);
        view.setAlpha(1f);
        idle(16);
        assertEquals("sin eso, ya está", 1f, print(view).printed(), 0.01f);
        assertNoErrors();
    }

    @Test
    public void theLineClosesWhileItReads_andShakesIfItIsNot() throws Exception {
        on();
        idle(900);
        down();
        float before = 0f;
        for (int i = 0; i < 5; i++) {
            idle(80);
            assertTrue(print(view).reading() > before);
            assertEquals("debajo del dedo no se mueve nada", 1f, print(view).printed(), 0.01f);
            before = print(view).reading();
            save("print_reads_" + i);
        }
        failures.onBiometricAuthFailed(BiometricSourceType.FINGERPRINT);
        idle(120);
        assertTrue(print(view).wrong() > 0.5f);
        save("print_wrong");
        up();
        idle(1500);
        assertEquals(0f, print(view).reading(), 0.01f);
        assertEquals(0f, print(view).wrong(), 0.01f);
        assertFalse(print(view).isMoving());
        assertEquals("Android se ha enterado igual", 1, failures.retracted);
        assertNoErrors();
    }

    @Test
    public void aFaceThatFailsIsNotItsBusiness() {
        on();
        failures.onBiometricAuthFailed(BiometricSourceType.FACE);
        idle(120);
        assertEquals(0f, print(view).wrong(), 0f);
        assertNoErrors();
    }

    @Test
    public void whenItMatchesItGoes_andComesBackIfStillThere() throws Exception {
        on();
        idle(900);
        down();
        idle(300);
        monitor.onFingerprintAuthenticated(0, true);
        for (int i = 0; i < 4; i++) {
            idle(64);
            save("print_match_" + i);
        }
        up();
        idle(200);
        assertTrue(print(view).printed() < 0.1f);
        assertEquals(1, monitor.authenticated);
        idle(2500);
        assertEquals("hay que deslizar para entrar", 1f, print(view).printed(), 0.01f);
        assertFalse(print(view).isMoving());
        assertNoErrors();
    }

    @Test
    public void thePadlockTakesItsPlace() throws Exception {
        on();
        idle(900);
        state(IconType.LOCK, false);
        idle(100);
        save("print_to_lock");
        idle(1000);
        assertEquals(0f, print(view).printed(), 0.01f);
        assertEquals(1f, print(view).locked(), 0.01f);
        save("print_lock");
        state(IconType.UNLOCK, false);
        idle(1200);
        save("print_unlock");
        state(IconType.NONE, false);
        idle(900);
        assertEquals(0f, print(view).locked(), 0.01f);
        state(IconType.FINGERPRINT, false);
        idle(1200);
        assertEquals(1f, print(view).printed(), 0.01f);
        assertNoErrors();
    }

    @Test
    public void asleepItIsThinner_orAndroids() throws Exception {
        on();
        idle(900);
        window.setBackgroundColor(Color.BLACK);
        statusBar.mDozeAmount = 1f;
        state(IconType.FINGERPRINT, true);
        idle(100);
        save("print_aod");
        assertEquals(1f, print(view).printed(), 0.01f);
        assertEquals(0f, view.iconView.getTransitionAlpha(), 0f);
        down();
        idle(300);
        assertTrue("también se lee con la pantalla dormida", print(view).reading() > 0.5f);
        up();
        idle(900);

        set(e -> e.putInt(Prefs.PRINT_AOD.key(), 0));
        idle(50);
        assertEquals(1f, view.iconView.getTransitionAlpha(), 0f);
        assertEquals(0f, print(view).getAlpha(), 0f);
        statusBar.mDozeAmount = 0f;
        state(IconType.FINGERPRINT, false);
        idle(1200);
        assertEquals(1f, print(view).getAlpha(), 0f);
        assertEquals(1f, print(view).printed(), 0.01f);
        assertNoErrors();
    }

    /** El que sale encima de una app: SystemUI lo crea y lo quita cada vez. */
    @Test
    public void theOneOverAnAppIsDressedToo() {
        on();
        DeviceEntryIconView other = icon(0x7f000009);
        idle(900);
        assertNotNull(print(other));
        assertNull("detrás no tiene el fondo de pantalla", scenery(other));
        root.removeView(other);
        idle(50);
        assertNull(print(other));
        assertEquals(3, other.getChildCount());
        assertNotNull(print(view));
        assertNoErrors();
    }

    @Test
    public void quietItDoesNotAskForFrames() {
        on();
        idle(1500);
        window.invalidations = 0;
        idle(1000);
        assertEquals(0, window.invalidations);
        statusBar.mDozeAmount = 1f;
        state(IconType.FINGERPRINT, true);
        idle(500);
        window.invalidations = 0;
        idle(1000);
        assertEquals("y dormido tampoco", 0, window.invalidations);
        assertNoErrors();
    }

    @Test
    public void aFailureGivesAndroidsBack() {
        on();
        // Android cambia la clase por otra que ya no lo tiene.
        XposedHelpers.setObjectField(statusBar, "mState", 1);
        view.iconView.setImageTintList(new ColorStateList(new int[][] {{}}, new int[] {0}) {
            @Override
            public int getDefaultColor() {
                throw new IllegalStateException("a propósito");
            }
        });
        idle(50);
        assertNull(print(view));
        assertEquals(1f, view.iconView.getTransitionAlpha(), 0f);
        assertEquals(1f, view.bgView.getTransitionAlpha(), 0f);
        assertTrue(XposedBridge.LOG.toString(), XposedBridge.LOG.stream().anyMatch(
                l -> l.contains("the fingerprint icon has failed")));
        down();
        idle(200);
        assertTrue("el sensor sigue con lo suyo", sensor.mOnFingerDown);
    }

    @Test
    public void eachDrawing() throws Exception {
        on();
        for (PrintStyle style : PrintStyle.values()) {
            set(e -> e.putString(Prefs.PRINT_STYLE.key(), style.name()));
            idle(900);
            save("print_" + style.name().toLowerCase(java.util.Locale.ROOT));
        }
        set(e -> e.putString(Prefs.PRINT_STYLE.key(), PrintStyle.LINES.name())
                .putInt(Prefs.PRINT_SIZE.key(), 125).putInt(Prefs.PRINT_DROP.key(), 0));
        idle(300);
        save("print_bare");
        set(e -> e.putInt(Prefs.PRINT_SIZE.key(), 100).putInt(Prefs.PRINT_DROP.key(), 1)
                .putInt(Prefs.OUTLINE.key(), 1).putInt(Prefs.PILL_CORNERS.key(), 50)
                .putString(Prefs.PILL_BACKGROUND.key(), "LIGHT").putInt(Prefs.PILL_OPACITY.key(), 80)
                .putString(Prefs.PRINT_COLOR.key(), MainColor.Use.ANDROID.name()));
        idle(300);
        save("print_light");
        assertNoErrors();
    }

    /** Sobre una gota de color, ni claro ni oscuro del todo. */
    @Test
    public void itStandsOutFromWhatIsBehind() throws Exception {
        on();
        for (String back : new String[] {"DARK", "LIGHT", "ACCENT"}) {
            for (MainColor.Use use : MainColor.Use.values()) {
                set(e -> e.putString(Prefs.PILL_BACKGROUND.key(), back)
                        .putInt(Prefs.PILL_OPACITY.key(), 100)
                        .putString(Prefs.PRINT_COLOR.key(), use.name()));
                idle(300);
                int behind = switch (back) {
                    case "DARK" -> Color.BLACK;
                    case "LIGHT" -> Color.WHITE;
                    default -> context.getColor(android.R.color.system_accent1_200);
                };
                double one = Color.luminance(behind) + 0.05;
                double other = Color.luminance(print(view).color()) + 0.05;
                double contrast = Math.max(one, other) / Math.min(one, other);
                assertTrue(back + " " + use + ": " + contrast, contrast > 3.5);
                save("print_on_" + back.toLowerCase(java.util.Locale.ROOT) + "_" + use.ordinal());
            }
        }
        assertNoErrors();
    }

    private void on() {
        set(e -> e.putInt(Prefs.PRINT_ENABLED.key(), 1));
        idle(200);
        // El fondo lo lee otro hilo.
        for (int i = 0; i < 100 && scenery(view) == null; i++) await();
        idle(50);
    }

    private static Object scenery(DeviceEntryIconView view) {
        return XposedHelpers.getObjectField(
                XposedHelpers.getObjectField(print(view), "surface"), "scenery");
    }

    private static PrintView print(DeviceEntryIconView view) {
        for (int i = 0; i < view.getChildCount(); i++) {
            if (view.getChildAt(i) instanceof PrintView print) return print;
        }
        return null;
    }

    private DeviceEntryIconView icon(int id) {
        DeviceEntryIconView icon = new DeviceEntryIconView(context, null);
        icon.setId(id);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                SIZE, SIZE, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        params.bottomMargin = dp(90);
        root.addView(icon, params);
        view = view == null ? icon : view;
        state(icon, IconType.FINGERPRINT, false);
        return icon;
    }

    private void state(IconType type, boolean aod) {
        state(view, type, aod);
    }

    /** Lo que hace DeviceEntryIconViewBinder con cada cambio. */
    private static void state(DeviceEntryIconView view, IconType type, boolean aod) {
        view.iconView.setImageTintList(ColorStateList.valueOf(0xFFDCE1FF));
        view.iconView.setPadding(PADDING, PADDING, PADDING, PADDING);
        view.iconView.setImageState(DeviceEntryIconView.getIconState(type, aod), false);
        view.iconView.invalidate();
    }

    private void down() {
        sensor.onFingerDown(1L, 0, 540f, 1900f, 90f, 100f, 0f, 0L, 0L, false);
    }

    private void up() {
        sensor.onFingerUp(1L, view, 0, 540f, 1900f, 90f, 100f, 0f, 0L, 0L, false);
    }

    private static Bitmap wallpaper(int width, int height) {
        Bitmap image = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(image);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setShader(new LinearGradient(0, 0, width, height, 0xFF14304F, 0xFF7A3B52, Shader.TileMode.CLAMP));
        canvas.drawPaint(paint);
        paint.setShader(null);
        paint.setColor(0xFFE0A060);
        canvas.drawCircle(0.2f * width, 0.95f * height, 0.16f * width, paint);
        paint.setColor(0xFF3FA7A0);
        canvas.drawCircle(0.95f * width, 0.9f * height, 0.14f * width, paint);
        return image;
    }

    /** Con la GPU, que es donde se ven la escala y el cristal. */
    private void save(String name) throws Exception {
        window.getViewTreeObserver().dispatchOnPreDraw();
        int width = window.getWidth();
        int height = dp(260);
        RenderNode node = new RenderNode("prueba");
        node.setPosition(0, 0, width, height);
        Canvas canvas = node.beginRecording();
        canvas.translate(0, height - window.getHeight());
        window.draw(canvas);
        node.endRecording();
        Bitmap image;
        try (ImageReader reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 1)) {
            HardwareRenderer renderer = new HardwareRenderer();
            renderer.setSurface(reader.getSurface());
            renderer.setContentRoot(node);
            renderer.createRenderRequest().syncAndDraw();
            try (Image shot = reader.acquireNextImage()) {
                Image.Plane plane = shot.getPlanes()[0];
                Bitmap wide = Bitmap.createBitmap(plane.getRowStride() / 4, height, Bitmap.Config.ARGB_8888);
                wide.copyPixelsFromBuffer(plane.getBuffer());
                image = Bitmap.createBitmap(wide, 0, 0, width, height);
            } finally {
                renderer.destroy();
            }
        }
        File dir = new File("build/previews");
        dir.mkdirs();
        try (FileOutputStream out = new FileOutputStream(new File(dir, name + ".png"))) {
            image.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
    }

    private void set(Consumer<SharedPreferences.Editor> change) {
        SharedPreferences prefs = SettingsProvider.prefs(activity);
        int serial = prefs.getInt("serial", 0) + 1;
        SharedPreferences.Editor edit = prefs.edit().putInt("serial", serial);
        change.accept(edit);
        edit.apply();
        SettingsProvider.notifyChanged(activity);
        for (int i = 0; i < 200; i++) {
            Object settings = XposedHelpers.getStaticObjectField(Main.class, "settings");
            boolean there = ((Bundle) XposedHelpers.getObjectField(settings, "current"))
                    .getInt("serial") == serial;
            await();
            if (there) return;
        }
        throw new AssertionError("no llegaron los ajustes: " + XposedBridge.LOG);
    }

    private void await() {
        try {
            Thread.sleep(20);
        } catch (InterruptedException e) {
            throw new AssertionError(e);
        }
        idle(32);
    }

    /** Robolectric no llega a dibujar la ventana: se avisa a mano antes de cada fotograma. */
    private void idle(long millis) {
        for (long t = 0; t < millis; t += 16) {
            window.getViewTreeObserver().dispatchOnPreDraw();
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16));
        }
    }

    private int dp(int value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }

    private static void assertNoErrors() {
        assertTrue(XposedBridge.LOG.toString(), XposedBridge.LOG.stream().allMatch(
                l -> l.contains(": active: ") || l.contains("settings read")));
    }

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
