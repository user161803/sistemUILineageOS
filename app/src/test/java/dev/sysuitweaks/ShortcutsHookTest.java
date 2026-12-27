package dev.sysuitweaks;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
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
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RenderNode;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.media.Image;
import android.media.ImageReader;
import android.os.Bundle;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;
import android.widget.ImageView;

import com.android.systemui.keyguard.ui.binder.KeyguardQuickAffordanceOnTouchListener;
import com.android.systemui.shade.NotificationShadeWindowView;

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
import dev.sysuitweaks.pill.Shortcut;

/** Los accesos directos del bloqueo, con lo que SystemUI les hace imitado aquí. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "w411dp-h891dp-night-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ShortcutsHookTest {
    private static final int ROOT = 0x7f000001;
    private static final int START = 0x7f000002;
    private static final int END = 0x7f000003;
    private static final Map<String, Integer> IDS = Map.of(
            "keyguard_root_view", ROOT, "start_button", START, "end_button", END);

    private Activity activity;
    private Context context;
    private NotificationShadeWindowView window;
    private FrameLayout root;
    private ImageView start;
    private ImageView end;
    private Drawable stock;
    private int triggered;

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
        window = new NotificationShadeWindowView(context);
        window.setBackground(new android.graphics.drawable.BitmapDrawable(
                activity.getResources(), wallpaper(1080, 2340)));
        root = new FrameLayout(context);
        root.setId(ROOT);
        start = shortcut(START, android.view.Gravity.LEFT, R.drawable.ic_sample_torch);
        end = shortcut(END, android.view.Gravity.RIGHT, R.drawable.ic_sample_camera);
        stock = start.getBackground();
        window.addView(root);
        activity.setContentView(window);
        idle(50);
    }

    @Test
    public void offByDefault_andGivesThemBack() throws Exception {
        assertSame(stock, start.getBackground());
        save("shortcuts_android");
        for (int i = 0; i < 3; i++) {
            on();
            assertNotSame(stock, start.getBackground());
            assertTrue(isOurs(end));
            assertNotSame(stock, end.getBackground());
            assertEquals("el icono no se mueve de sitio", dp(12), start.getPaddingLeft());
            assertFalse("la sombra se sale", root.getClipChildren());
            set(e -> e.putInt(Prefs.SHORTCUTS_ENABLED.key(), 0));
            idle(100);
            assertSame(stock, start.getBackground());
            assertNull(start.getColorFilter());
            assertNull(start.getAnimationMatrix());
            assertTrue(root.getClipChildren());
        }
        assertNoErrors();
    }

    @Test
    public void theySproutWhenTheyShow() {
        start.setAlpha(0f);
        on();
        assertEquals("aún no se ve", 0.4f, scale(start), 0.01f);
        idle(900);
        assertNull("este ya está", end.getAnimationMatrix());
        assertEquals("y este sigue esperando", 0.4f, scale(start), 0.01f);
        start.setAlpha(0.3f);
        idle(64);
        assertTrue("" + scale(start), scale(start) > 0.41f && scale(start) < 1f);
        idle(900);
        assertNull(start.getAnimationMatrix());
        assertNoErrors();
    }

    @Test
    public void holdingClosesTheLine_andLightsIt() throws Exception {
        on();
        idle(900);
        int off = tint(start);
        assertEquals("sobre algo oscuro, blanco", Color.WHITE, off);
        long down = SystemClock.uptimeMillis();
        touch(start, down, MotionEvent.ACTION_DOWN);
        float before = 0f;
        for (int i = 0; i < 4; i++) {
            idle(64);
            assertTrue("crece poco a poco", scale(start) > before);
            before = scale(start);
            assertEquals("Android ya no lo agranda", 1f, start.getScaleX(), 0f);
            save("shortcuts_hold_" + i);
        }
        assertTrue("y no se echa encima de la píldora: " + before, before < 1.13f);
        for (int i = 0; i < 40 && triggered == 0; i++) idle(16);
        assertEquals("lo suyo lo hace Android", 1, triggered);
        assertTrue(start.isActivated());
        for (int i = 0; i < 8; i++) {
            save("shortcuts_lit_" + i);
            idle(32);
        }
        touch(start, down, MotionEvent.ACTION_UP);
        idle(1000);
        save("shortcuts_on");
        assertNotEquals("se lee sobre su color", off, tint(start));
        assertNull(start.getAnimationMatrix());

        // Android lo actualiza cada poco: le vuelve a poner sus colores.
        update(start, true);
        idle(50);
        assertEquals(Color.BLACK, tint(start));
        update(start, false);
        idle(800);
        assertEquals(off, tint(start));
        assertNoErrors();
    }

    @Test
    public void lettingGoEarlyDoesNothing() {
        on();
        idle(900);
        long down = SystemClock.uptimeMillis();
        touch(start, down, MotionEvent.ACTION_DOWN);
        idle(150);
        touch(start, down, MotionEvent.ACTION_UP);
        idle(1200);
        assertEquals(0, triggered);
        assertNull(start.getAnimationMatrix());
        assertEquals(1f, start.getScaleX(), 0f);
        assertNoErrors();
    }

    /** La píldora los aleja al abrir el reproductor: se suma a lo que se estén moviendo. */
    @Test
    public void recedingAddsToTheirOwnMovement() {
        on();
        idle(900);
        Matrix far = new Matrix();
        far.setScale(0.9f, 0.9f, 300f, -500f);
        Shortcut.recede(start, far);
        assertEquals(0.9f, scale(start), 0.001f);
        long down = SystemClock.uptimeMillis();
        touch(start, down, MotionEvent.ACTION_DOWN);
        idle(200);
        float held = scale(start) / 0.9f;
        assertTrue("" + held, held > 1.01f && held < 1.2f);
        touch(start, down, MotionEvent.ACTION_UP);
        idle(1200);
        assertEquals("sigue lejos", far, start.getAnimationMatrix());
        set(e -> e.putInt(Prefs.SHORTCUTS_ENABLED.key(), 0));
        idle(50);
        assertEquals("también el de Android", far, start.getAnimationMatrix());
        Shortcut.recede(start, null);
        assertNull(start.getAnimationMatrix());
        assertNoErrors();
    }

    @Test
    public void quietItDoesNotAskForFrames() {
        on();
        idle(1500);
        window.invalidations = 0;
        idle(1000);
        assertEquals(0, window.invalidations);
        assertNoErrors();
    }

    /** Al abrir una app desde él, como hace GhostedViewTransitionAnimatorController. */
    @Test
    public void androidCanBorrowTheBackground() {
        on();
        idle(900);
        GradientDrawable back = (GradientDrawable) start.getBackground();
        assertNull(back.getCornerRadii());
        assertEquals(dp(24), back.getCornerRadius(), 1f);
        android.graphics.Rect mine = back.copyBounds();
        Bitmap seen = Bitmap.createBitmap(600, 900, Bitmap.Config.ARGB_8888);
        for (int i = 0; i < 3; i++) {
            back.setAlpha(255);
            back.setBounds(0, 0, 600, 900);
            float usual = back.getCornerRadius();
            back.setCornerRadii(all(60f));
            back.draw(new Canvas(seen));
            back.setAlpha(0);
            back.setBounds(mine);
            back.setCornerRadii(all(usual));
        }
        assertTrue("esquinas redondas", Color.alpha(seen.getPixel(3, 3)) < 40);
        assertTrue("lo llena: " + Integer.toHexString(seen.getPixel(300, 20)) + XposedBridge.LOG,
                Color.alpha(seen.getPixel(300, 20)) > 200);
        back.setAlpha(255);
        assertEquals(255, back.getAlpha());
        assertEquals("como antes", dp(24), back.getCornerRadii()[0], 1f);
        set(e -> e.putInt(Prefs.PILL_CORNERS.key(), 40));
        idle(50);
        assertNull("y siguen a los ajustes", back.getCornerRadii());
        assertEquals(0.4f * dp(24), back.getCornerRadius(), 1f);
        assertNoErrors();
    }

    @Test
    public void newOnesAreDressedToo() {
        on();
        root.removeView(start);
        assertTrue(isOurs(end));
        ImageView other = shortcut(START, android.view.Gravity.LEFT, R.drawable.ic_sample_torch);
        idle(100);
        assertTrue(isOurs(other));
        assertSame("al que se va se le devuelve", stock, start.getBackground());
        assertNoErrors();
    }

    @Test
    public void aFailureGivesThemBack() {
        on();
        Drawable ours = start.getBackground();
        assertNotSame(stock, ours);
        root.removeView(start);
        ImageView bad = new ImageView(context) {
            @Override
            public void setBackground(Drawable background) {
                if (background != null) throw new IllegalStateException("a propósito");
            }
        };
        bad.setId(START);
        root.addView(bad);
        idle(100);
        assertNotSame(ours, end.getBackground());
        assertFalse(isOurs(end));
        assertNull(end.getColorFilter());
        assertTrue(XposedBridge.LOG.toString(), XposedBridge.LOG.stream().anyMatch(
                l -> l.contains("the shortcuts have failed")));
        idle(200);
    }

    @Test
    public void eachStyle() throws Exception {
        update(start, true);
        on();
        for (Prefs.Look look : Prefs.LOOKS) {
            set(e -> look.put(e));
            idle(900);
            save("shortcuts_" + look.key());
        }
        set(e -> {
            Prefs.LOOKS.get(0).put(e);
            e.putString(Prefs.PILL_BACKGROUND.key(), "LIGHT").putInt(Prefs.PILL_OPACITY.key(), 80)
                    .putInt(Prefs.PILL_CORNERS.key(), 45).putInt(Prefs.OUTLINE.key(), 1)
                    .putString(Prefs.CONTROLS_COLOR.key(), MainColor.Use.MAIN.name());
        });
        idle(900);
        save("shortcuts_light");
        assertNoErrors();
    }

    private void on() {
        set(e -> e.putInt(Prefs.SHORTCUTS_ENABLED.key(), 1));
        idle(200);
        // El fondo lo lee otro hilo.
        for (int i = 0; i < 500 && scenery(end) == null; i++) await();
        idle(50);
    }

    private static Object scenery(View view) {
        Object shortcut = XposedHelpers.getObjectField(view.getBackground(), "this$0");
        return XposedHelpers.getObjectField(XposedHelpers.getObjectField(shortcut, "surface"), "scenery");
    }

    private ImageView shortcut(int id, int side, int icon) {
        ImageView view = new ImageView(context);
        view.setId(id);
        view.setScaleType(ImageView.ScaleType.FIT_CENTER);
        GradientDrawable back = new GradientDrawable();
        back.setColor(0xFF444444);
        back.setCornerRadius(dp(24));
        view.setBackground(back);
        view.setPadding(dp(12), dp(12), dp(12), dp(12));
        view.setImageDrawable(activity.getDrawable(icon).mutate());
        KeyguardQuickAffordanceOnTouchListener touch = new KeyguardQuickAffordanceOnTouchListener();
        touch.view = view;
        view.setOnTouchListener(touch);
        view.setOnClickListener(v -> { });
        view.setOnLongClickListener(v -> {
            triggered++;
            touch.cancel();
            update(view, !view.isActivated());
            return true;
        });
        update(view, false);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                dp(48), dp(48), android.view.Gravity.BOTTOM | side);
        params.setMargins(dp(16), 0, dp(16), dp(32));
        root.addView(view, params);
        return view;
    }

    /** Lo que hace KeyguardQuickAffordanceViewBinder con cada cambio. */
    private static void update(ImageView view, boolean activated) {
        view.setActivated(activated);
        view.getDrawable().setTint(activated ? 0xFF002E69 : 0xFFE3E2E6);
        view.setBackgroundTintList(ColorStateList.valueOf(activated ? 0xFFB1C5FF : 0xFF444444));
        view.animate().scaleX(1f).scaleY(1f).start();
        view.setClickable(true);
    }

    private void touch(View view, long down, int action) {
        MotionEvent event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action,
                view.getWidth() / 2f, view.getHeight() / 2f, 0);
        view.dispatchTouchEvent(event);
        event.recycle();
        idle(16);
    }

    /** El de Android y el nuestro son de la misma clase; al nuestro no le vale cualquier color. */
    private static boolean isOurs(View view) {
        return view.getBackground().getClass() != GradientDrawable.class;
    }

    private static float scale(View view) {
        Matrix matrix = view.getAnimationMatrix();
        if (matrix == null) return 1f;
        float[] values = new float[9];
        matrix.getValues(values);
        return values[Matrix.MSCALE_X];
    }

    /** El color con el que se ve el icono. */
    private static int tint(ImageView view) {
        Bitmap one = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888);
        Drawable icon = view.getDrawable();
        icon.draw(new Canvas(one));
        for (int y = 0; y < 100; y++) {
            for (int x = 0; x < 100; x++) {
                if (Color.alpha(one.getPixel(x, y)) == 255) return one.getPixel(x, y);
            }
        }
        throw new AssertionError("no se ve");
    }

    private static float[] all(float radius) {
        float[] radii = new float[8];
        java.util.Arrays.fill(radii, radius);
        return radii;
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
        int height = dp(120);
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
