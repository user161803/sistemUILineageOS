package dev.sysuitweaks;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.Icon;
import android.os.Bundle;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;

import androidx.compose.foundation.BorderKt;
import androidx.compose.material3.SliderKt;
import androidx.compose.ui.Modifier;
import androidx.compose.ui.graphics.Shape;

import com.android.systemui.brightness.ui.compose.BrightnessSliderKt;
import com.android.systemui.media.controls.shared.model.MediaData;
import com.android.systemui.media.controls.ui.animation.AnimatingColorTransition;
import com.android.systemui.media.controls.ui.animation.ColorSchemeTransition;
import com.android.systemui.media.controls.ui.controller.MediaControlPanel;
import com.android.systemui.media.controls.ui.view.MediaViewHolder;
import com.android.systemui.qs.panels.ui.compose.infinitegrid.TileColors;
import com.android.systemui.qs.panels.ui.compose.infinitegrid.TileKt;
import com.android.systemui.qs.panels.ui.viewmodel.TileUiState;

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
import org.robolectric.util.ReflectionHelpers;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;
import dev.sysuitweaks.hook.Main;
import dev.sysuitweaks.pill.LightBar;
import dev.sysuitweaks.pill.MainColor;
import dev.sysuitweaks.pill.SongBack;
import dev.sysuitweaks.pill.SongLine;
import dev.sysuitweaks.pill.TileLook;
import kotlin.Unit;
import kotlin.ranges.IntRange;

/** Los ajustes rápidos, con la ropa del módulo o con la de Android. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "w411dp-h923dp-night-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ControlsHookTest {
    private static final Shape SHAPE = new Shape() { };
    private static final int GRAY = 0xFF808080;

    private final TileUiState off = new TileUiState(1, false);
    private final TileUiState on = new TileUiState(2, false);
    private final TileUiState split = new TileUiState(2, true);
    private final TileUiState useless = new TileUiState(0, false);
    private final List<Integer> asked = new ArrayList<>();
    private final List<Integer> done = new ArrayList<>();
    private Activity activity;
    private FakeCompose screen;
    private int brightness = 100;
    private boolean auto;
    private boolean allowed = true;

    @Before
    public void setUp() {
        ShadowChoreographer.setPaused(true);
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16));
        XposedBridge.reset();
        MainColor.setCover(null);
        XC_LoadPackage.LoadPackageParam lpp = new XC_LoadPackage.LoadPackageParam();
        lpp.packageName = lpp.processName = "com.android.systemui";
        lpp.classLoader = getClass().getClassLoader();
        new Main().handleLoadPackage(lpp);
        activity = Robolectric.buildActivity(Activity.class).setup().get();
        ShadowContentProvider app = Shadow.extract(activity.getContentResolver()
                .acquireContentProviderClient(SettingsProvider.URI).getLocalContentProvider());
        app.setCallingPackage(lpp.packageName);
        screen = new FakeCompose(activity, composer -> {
            for (TileUiState tile : List.of(off, on, split, useless)) {
                TileKt.Tile(tile, false, SHAPE, composer, 0);
            }
            BrightnessSliderKt.BrightnessSlider(brightness, new IntRange(0, 1000), auto, null, null,
                    null, null, level -> {
                        asked.add(level);
                        return Unit.INSTANCE;
                    }, level -> {
                        done.add(level);
                        return Unit.INSTANCE;
                    }, null, false, Modifier.Companion, allowed, null, null, null, composer, 0, 0, 0);
        });
        activity.setContentView(screen, new FrameLayout.LayoutParams(800, 136));
        screen.compose();
        idle(64);
    }

    @Test
    public void offByDefault() {
        MediaControlPanel panel = player(art(Color.RED, Color.BLUE), true);
        assertAsInAndroid();
        assertUndressed(panel);
        assertEquals(List.of("active: quick settings"), XposedBridge.LOG.stream()
                .filter(l -> l.endsWith("quick settings")).map(l -> l.substring(13)).toList());
        assertNoErrors();
    }

    @Test
    public void itDressesWhatWasAlreadyThere_andUndressesIt() {
        MediaControlPanel panel = player(art(Color.RED, Color.BLUE), true);
        enable();
        assertTrue("se vuelve a componer solo", light() instanceof LightBar);
        assertNotEquals(1L, colors(off).background);
        assertDressed(panel);

        set(e -> e.putInt(Prefs.CONTROLS_ENABLED.key(), 0));
        assertAsInAndroid();
        assertUndressed(panel);
        enable();
        assertTrue(light() instanceof LightBar);
        assertDressed(panel);
        assertNoErrors();
    }

    @Test
    public void eachPartHasItsSwitch() {
        MediaControlPanel panel = player(art(Color.RED, Color.BLUE), true);
        enable();
        set(e -> e.putInt(Prefs.CONTROLS_TILES.key(), 0));
        assertEquals(1L, colors(off).background);
        assertEquals(24f, TileKt.drawn.get(on).corner(), 0f);
        assertTrue(light() instanceof LightBar);
        assertDressed(panel);

        set(e -> e.putInt(Prefs.CONTROLS_TILES.key(), 1).putInt(Prefs.CONTROLS_LIGHT.key(), 0));
        assertNotEquals(1L, colors(off).background);
        assertEquals(SliderKt.TAG, light().getTag());
        assertEquals(List.of(BrightnessSliderKt.BACK, BrightnessSliderKt.ICON),
                BrightnessSliderKt.autoColors);
        assertDressed(panel);

        set(e -> e.putInt(Prefs.CONTROLS_LIGHT.key(), 1).putInt(Prefs.CONTROLS_SONG.key(), 0));
        assertTrue(light() instanceof LightBar);
        assertUndressed(panel);
        assertNoErrors();
    }

    @Test
    public void theTilesAreMadeOfTheSameAsTheCards() {
        enable();
        set(e -> e.putString(Prefs.CONTROLS_COLOR.key(), MainColor.Use.MAIN.name())
                .putString(Prefs.MAIN_COLOR.key(), MainColor.From.CUSTOM.name())
                .putInt(Prefs.MAIN_HUE.key(), 120).putInt(Prefs.PANEL_OPACITY.key(), 60)
                .putInt(Prefs.PILL_CORNERS.key(), 50));
        int back = argb(colors(off).background);
        assertEquals("negro, y deja ver lo de detrás", 0, back & 0xFFFFFF);
        assertEquals(0.6f, Color.alpha(back) / 255f, 0.01f);
        assertEquals("el icono, sin sitio propio", 0, argb(colors(off).iconBackground));
        int lit = argb(colors(on).background);
        assertTrue("verde", Color.green(lit) > Color.red(lit) && Color.green(lit) > Color.blue(lit));
        assertReadable(argb(colors(on).label), lit);
        assertReadable(argb(colors(on).icon), lit);
        assertReadable(argb(colors(off).label), Color.BLACK);
        assertEquals("solo se enciende el icono", back, argb(colors(split).background));
        assertEquals(lit, argb(colors(split).iconBackground));
        assertReadable(argb(colors(split).icon), lit);
        assertReadable(argb(colors(split).label), Color.BLACK);
        assertTrue("más apagado", Color.alpha(argb(colors(useless).background)) < Color.alpha(back));

        TileKt.Drawn drawn = TileKt.drawn.get(off);
        assertEquals(18f, drawn.corner(), 0.01f);
        assertEquals(14f, drawn.badge(), 0.01f);
        assertEquals(14f, drawn.otherBadge(), 0.01f);
        BorderKt.Border line = (BorderKt.Border) drawn.modifier();
        assertSame("sigue la forma del botón", SHAPE, line.shape());
        assertEquals(0.1f, Color.alpha(argb(line.color())) / 255f, 0.01f);

        set(e -> e.putInt(Prefs.OUTLINE.key(), 1));
        int outline = argb(((BorderKt.Border) TileKt.drawn.get(off).modifier()).color());
        assertEquals(255, Color.alpha(outline));
        assertTrue(Color.green(outline) > Color.red(outline));
        assertNoErrors();
    }

    @Test
    public void theLevelGoesBothWays() {
        enable();
        LightBar bar = (LightBar) light();
        assertEquals(0.1f, level(bar), 0.001f);
        brightness = 700;
        screen.compose();
        assertSame("la misma vista", bar, light());
        idle(800);
        assertEquals(0.7f, level(bar), 0.001f);

        long at = SystemClock.uptimeMillis();
        touch(bar, at, MotionEvent.ACTION_DOWN, 510);
        touch(bar, at, MotionEvent.ACTION_MOVE, 480);
        assertTrue(asked.isEmpty());
        touch(bar, at, MotionEvent.ACTION_MOVE, 400);
        assertEquals("un 10 % de lo que mide", 600, asked.get(asked.size() - 1), 15);
        brightness = 650; // Lo que va diciendo Android mientras tanto no mueve la barra.
        screen.compose();
        assertEquals(0.6f, level(bar), 0.015f);
        assertTrue(done.isEmpty());
        touch(bar, at, MotionEvent.ACTION_UP, 400);
        assertEquals(asked.get(asked.size() - 1), done.get(0));
        idle(1200);
        assertEquals("al soltar, lo que diga Android", 0.65f, level(bar), 0.001f);
        assertNoErrors();
    }

    @Test
    public void withoutPermissionAndroidExplainsWhy() {
        allowed = false;
        screen.compose();
        enable();
        LightBar bar = (LightBar) light();
        assertFalse(touch(bar, SystemClock.uptimeMillis(), MotionEvent.ACTION_DOWN, 400));
        assertTrue(asked.isEmpty());
        assertNoErrors();
    }

    @Test
    public void theAutoButtonMatches() {
        enable();
        TileLook look = TileLook.of(activity, bundle(), true);
        assertEquals(List.of(look.off(), look.ink()), autoColors());
        auto = true;
        screen.compose();
        assertEquals(List.of(look.on(), look.onInk()), autoColors());
        assertNoErrors();
    }

    @Test
    public void thePlayerKeepsItsColorsWhenTheSongChanges() {
        MediaControlPanel panel = player(art(Color.RED, Color.BLUE), true);
        enable();
        SongBack back = (SongBack) panel.mMediaViewHolder.albumView.getForeground();
        waitFor(() -> middle(back) != 0xFF1C1C1E);
        int before = middle(back);
        panel.bindPlayer(new MediaData(art(Color.GREEN, Color.CYAN), true), "app");
        ((AnimatingColorTransition) panel.mColorSchemeTransition.primaryColor$delegate.getValue())
                .onAnimationUpdate(null);
        assertDressed(panel);
        waitFor(() -> middle(back) != before);
        idle(1200);
        int after = middle(back);
        assertTrue("de los de la nueva", Color.green(after) > Color.red(after));
        panel.bindPlayer(new MediaData(null, false), "app");
        idle(2000);
        assertTrue("sin carátula y en pausa, gris oscuro", Color.luminance(middle(back)) < 0.02f);
        panel.onDestroy();
        set(e -> e.putInt(Prefs.CONTROLS_ENABLED.key(), 0));
        assertNoErrors();
    }

    @Test
    public void ifOnePartFails_theOthersGoOn() {
        MediaControlPanel panel = player(art(Color.RED, Color.BLUE), true);
        enable();
        TileKt.Tile(null, false, SHAPE, screen, 0);
        assertEquals("como en Android", 1L, TileKt.drawn.get(null).colors().background);
        assertEquals(1, XposedBridge.LOG.stream().filter(l -> l.contains("the tiles failed")).count());
        idle(32);
        assertEquals(1L, colors(off).background);
        assertTrue(light() instanceof LightBar);
        assertDressed(panel);
    }

    private void assertAsInAndroid() {
        for (TileUiState tile : List.of(off, on, split, useless)) {
            assertEquals(1L, colors(tile).background);
            assertEquals(5L, colors(tile).icon);
            TileKt.Drawn drawn = TileKt.drawn.get(tile);
            assertEquals(24f, drawn.corner(), 0f);
            assertEquals(16f, drawn.badge(), 0f);
            assertEquals(50f, drawn.otherBadge(), 0f);
            assertSame(Modifier.Companion, drawn.modifier());
        }
        assertEquals(1, screen.getChildCount());
        assertEquals(SliderKt.TAG, light().getTag());
        assertEquals(List.of(BrightnessSliderKt.BACK, BrightnessSliderKt.ICON),
                BrightnessSliderKt.autoColors);
    }

    private static void assertDressed(MediaControlPanel panel) {
        MediaViewHolder holder = panel.mMediaViewHolder;
        assertTrue(holder.albumView.getForeground() instanceof SongBack);
        assertEquals("la de Android no asoma por debajo", 0, holder.albumView.getImageAlpha());
        assertTrue(holder.seekBar.getProgressDrawable() instanceof SongLine);
        assertEquals("sigue por donde iba", 4000, holder.seekBar.getProgressDrawable().getLevel());
        assertNotSame(ViewOutlineProvider.BACKGROUND, holder.player.getOutlineProvider());
        assertEquals(Color.WHITE, holder.actionPlayPause.getImageTintList().getDefaultColor());
        assertEquals(Color.WHITE, holder.seamlessText.getCurrentTextColor());
        assertNotEquals(ColorSchemeTransition.PRIMARY,
                holder.seamlessButton.getBackgroundTintList().getDefaultColor());
    }

    private static void assertUndressed(MediaControlPanel panel) {
        MediaViewHolder holder = panel.mMediaViewHolder;
        assertNull(holder.albumView.getForeground());
        assertEquals(255, holder.albumView.getImageAlpha());
        assertFalse(holder.seekBar.getProgressDrawable() instanceof SongLine);
        assertSame(ViewOutlineProvider.BACKGROUND, holder.player.getOutlineProvider());
        assertEquals(ColorSchemeTransition.PRIMARY,
                holder.actionPlayPause.getBackgroundTintList().getDefaultColor());
        assertEquals(ColorSchemeTransition.PRIMARY,
                holder.seamlessButton.getBackgroundTintList().getDefaultColor());
        assertEquals(ColorSchemeTransition.ON_PRIMARY,
                holder.actionPlayPause.getImageTintList().getDefaultColor());
        assertEquals(ColorSchemeTransition.ON_PRIMARY, holder.seamlessText.getCurrentTextColor());
    }

    private static void assertReadable(int text, int back) {
        double a = Color.luminance(text) + 0.05;
        double b = Color.luminance(back) + 0.05;
        assertTrue(Math.max(a, b) / Math.min(a, b) >= 4.5);
    }

    private static void assertNoErrors() {
        assertEquals(List.of(), XposedBridge.LOG.stream().filter(l -> l.contains("failed")
                || l.contains("without") || l.contains("Exception") || l.contains("Error")).toList());
    }

    private MediaControlPanel player(Icon art, boolean playing) {
        MediaControlPanel panel = new MediaControlPanel(activity);
        activity.addContentView(panel.mMediaViewHolder.player, new FrameLayout.LayoutParams(900, 420));
        panel.bindPlayer(new MediaData(art, playing), "app");
        idle(64);
        return panel;
    }

    private static Icon art(int one, int other) {
        Bitmap art = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
        Paint paint = new Paint();
        paint.setShader(new LinearGradient(0, 0, 64, 64, one, other, Shader.TileMode.CLAMP));
        new Canvas(art).drawPaint(paint);
        return Icon.createWithBitmap(art);
    }

    private static int middle(Drawable drawable) {
        Bitmap seen = Bitmap.createBitmap(900, 420, Bitmap.Config.ARGB_8888);
        seen.eraseColor(GRAY);
        drawable.setBounds(0, 0, 900, 420);
        drawable.draw(new Canvas(seen));
        return seen.getPixel(450, 60);
    }

    private static TileColors colors(TileUiState tile) {
        return TileKt.drawn.get(tile).colors();
    }

    private static List<Integer> autoColors() {
        return BrightnessSliderKt.autoColors.stream().map(ControlsHookTest::argb).toList();
    }

    private static int argb(long color) {
        assertEquals("de los de Android", 0L, color & 0xFFFFFFFFL);
        return (int) (color >>> 32);
    }

    private View light() {
        return screen.getChildAt(0);
    }

    private static float level(View bar) {
        return bar.createAccessibilityNodeInfo().getRangeInfo().getCurrent() / 100f;
    }

    private static boolean touch(View view, long start, int action, float x) {
        MotionEvent event = MotionEvent.obtain(start, SystemClock.uptimeMillis(), action, x, 60, 0);
        boolean taken = view.dispatchTouchEvent(event);
        event.recycle();
        return taken;
    }

    private void enable() {
        set(e -> e.putInt(Prefs.CONTROLS_ENABLED.key(), 1));
        idle(64);
    }

    private Bundle bundle() {
        return Prefs.toBundle(SettingsProvider.prefs(activity));
    }

    private void set(Consumer<SharedPreferences.Editor> change) {
        SharedPreferences prefs = SettingsProvider.prefs(activity);
        int serial = prefs.getInt("serial", 0) + 1;
        SharedPreferences.Editor edit = prefs.edit().putInt("serial", serial);
        change.accept(edit);
        edit.apply();
        SettingsProvider.notifyChanged(activity);
        waitFor(() -> loadedSerial() == serial);
    }

    private static void waitFor(java.util.function.BooleanSupplier ready) {
        for (int i = 0; i < 200; i++) {
            boolean now = ready.getAsBoolean();
            try {
                Thread.sleep(20);
            } catch (InterruptedException e) {
                throw new AssertionError(e);
            }
            idle(32);
            if (now) return;
        }
        throw new AssertionError("no llega: " + XposedBridge.LOG);
    }

    private static int loadedSerial() {
        Object settings = ReflectionHelpers.getStaticField(Main.class, "settings");
        return ((Bundle) XposedHelpers.getObjectField(settings, "current")).getInt("serial");
    }

    private static void idle(long millis) {
        for (long t = 0; t < millis; t += 16) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16));
        }
    }
}
