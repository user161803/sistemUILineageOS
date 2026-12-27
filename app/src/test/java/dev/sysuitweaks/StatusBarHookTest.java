package dev.sysuitweaks;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Resources;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Looper;
import android.text.Spanned;
import android.text.style.ReplacementSpan;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import com.android.systemui.shade.ShadeHeaderController;
import com.android.systemui.statusbar.phone.DarkIconDispatcherImpl;
import com.android.systemui.statusbar.phone.KeyguardStatusBarView;
import com.android.systemui.statusbar.phone.KeyguardStatusBarViewController;
import com.android.systemui.statusbar.phone.PhoneStatusBarView;
import com.android.systemui.statusbar.phone.StatusIconContainer;
import com.android.systemui.statusbar.policy.Clock;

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
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;
import dev.sysuitweaks.hook.Main;
import dev.sysuitweaks.pill.Cell;
import dev.sysuitweaks.pill.MainColor;
import dev.sysuitweaks.pill.Type;

/** La barra de estado, con la ropa del módulo o con la de Android. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "w411dp-h923dp-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class StatusBarHookTest {
    private static final int CLOCK = 1001;
    private static final int LEFT = 1002;
    private static final int SYSTEM = 1003;
    private static final int BATTERY = 1004;
    private static final int NOTES = 1005;
    private static final int HOVER = 1006;
    private static final Map<String, Integer> IDS = Map.of("clock", CLOCK,
            "status_bar_start_side_except_heads_up", LEFT, "system_icons", SYSTEM,
            "battery_composable_view", BATTERY, "notification_icon_area", NOTES,
            "hover_system_icons_container", HOVER);
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    private Activity activity;
    private Context context;
    private FrameLayout window;
    private DarkIconDispatcherImpl dispatcher;
    private PhoneStatusBarView bar;
    private Clock clock;
    private StatusIconContainer icons;
    private FrameLayout battery;
    private View inside;
    private Typeface face;

    @Before
    public void setUp() {
        ShadowChoreographer.setPaused(true);
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16));
        Clock.time = "9:41";
        XposedBridge.reset();
        XC_LoadPackage.LoadPackageParam lpp = new XC_LoadPackage.LoadPackageParam();
        lpp.packageName = lpp.processName = "com.android.systemui";
        lpp.classLoader = getClass().getClassLoader();
        new Main().handleLoadPackage(lpp);
        activity = Robolectric.buildActivity(Activity.class).setup().get();
        context = new SystemUiContext(activity);
        ShadowContentProvider app = Shadow.extract(activity.getContentResolver()
                .acquireContentProviderClient(SettingsProvider.URI).getLocalContentProvider());
        app.setCallingPackage(lpp.packageName);
        window = new FrameLayout(activity);
        activity.setContentView(window);
        charge(62, 0);

        dispatcher = new DarkIconDispatcherImpl();
        bar = new PhoneStatusBarView(context);
        clock = clock();
        LinearLayout left = new LinearLayout(context);
        left.setId(LEFT);
        left.addView(clock);
        View notes = new View(context);
        notes.setId(NOTES);
        left.addView(notes);
        icons = new StatusIconContainer(context);
        for (String slot : List.of("alarm_clock", "zen", "mobile", "wifi", "airplane")) {
            View icon = new View(context);
            icon.setTag(slot);
            icons.addView(icon);
        }
        battery = new FrameLayout(context);
        battery.setId(BATTERY);
        inside = new View(context);
        battery.addView(inside, 90, 34);
        LinearLayout right = new LinearLayout(context);
        right.setId(SYSTEM);
        right.addView(icons);
        right.addView(battery, new LinearLayout.LayoutParams(WRAP, WRAP));
        bar.addView(left, 500, 100);
        FrameLayout.LayoutParams place = new FrameLayout.LayoutParams(500, 100);
        place.leftMargin = 580;
        bar.addView(right, place);
        face = clock.getTypeface();
        window.addView(bar, 1080, 100);
        dispatcher.addDarkReceiver(clock);
        idle(64);
    }

    @Test
    public void offByDefault() {
        tick("9:42");
        islandMoves(700);
        assertAsInAndroid();
        assertEquals(0, rolling(clock));
        assertEquals(Set.of("alarm_clock", "zen", "mobile", "wifi", "airplane"), icons.placed);
        assertNoErrors();
    }

    @Test
    public void itDressesTheBarAndUndressesIt() {
        enable();
        assertNotNull(cell());
        assertEquals(0.62f, cell().charge().level(), 0.001f);
        assertEquals("la de Android sigue ahí sin verse", 0f, inside.getAlpha(), 0f);
        assertEquals(cell().getIntrinsicWidth(), battery.getWidth());
        assertEquals("Battery at 62%", battery.getContentDescription().toString());
        assertTrue(clock.getTypeface().getWeight() == 600);
        // Compose puede rehacer lo de dentro.
        View again = new View(context);
        battery.addView(again);
        assertEquals(0f, again.getAlpha(), 0f);

        set(e -> e.putString(Prefs.STATUS_CLOCK.key(), Type.Weight.BOLD.name())
                .putString(Prefs.STATUS_BATTERY.key(), Cell.Look.ANDROID.name()));
        assertEquals(700, clock.getTypeface().getWeight());
        assertNull(cell());
        assertEquals(1f, again.getAlpha(), 0f);

        set(e -> e.putString(Prefs.STATUS_BATTERY.key(), Cell.Look.PLAIN.name()));
        assertNotNull(cell());
        set(e -> e.putInt(Prefs.STATUS_ENABLED.key(), 0));
        assertAsInAndroid();
        assertNoErrors();
    }

    @Test
    public void theBatteryFollowsTheCharger() {
        enable();
        charge(63, BatteryManager.BATTERY_PLUGGED_USB);
        idle(32);
        assertTrue(cell().charge().plugged());
        assertEquals(0.63f, cell().charge().level(), 0.001f);
        assertEquals("Battery at 63%, charging", battery.getContentDescription().toString());
        set(e -> e.putInt(Prefs.STATUS_ENABLED.key(), 0));
        charge(64, 0);
        assertTrue("apagada, no escucha", XposedBridge.LOG.stream().noneMatch(
                l -> l.contains("failed")));
        enable();
        assertEquals("y al volver está al día", 0.64f, cell().charge().level(), 0.001f);
        assertNoErrors();
    }

    @Test
    public void theMainColorGoesThroughAndroid() {
        custom(120);
        idle(600);
        int pale = clock.getCurrentTextColor();
        assertGreen(pale);
        assertTrue("se lee sobre algo oscuro", Color.luminance(pale) >= 0.5f);
        assertEquals("la batería, igual", pale, tone(cell()));
        dispatcher.applyDarkIntensity(1f);
        int deep = clock.getCurrentTextColor();
        assertGreen(deep);
        assertTrue("se lee sobre algo claro", Color.luminance(deep) <= 0.1f);
        assertEquals(deep, tone(cell()));

        // Media pantalla clara: solo a la derecha.
        dispatcher.setIconsDarkArea(new ArrayList<>(List.of(new Rect(540, 0, 1080, 100))));
        assertEquals(Color.WHITE, clock.getCurrentTextColor());
        assertEquals(deep, tone(cell()));
        dispatcher.setIconsDarkArea(new ArrayList<>());

        set(e -> e.putString(Prefs.STATUS_COLOR.key(), MainColor.Use.ANDROID.name()));
        idle(600);
        assertEquals(DarkIconDispatcherImpl.DARK, clock.getCurrentTextColor());
        assertEquals(DarkIconDispatcherImpl.DARK, tone(cell()));
        dispatcher.applyDarkIntensity(0f);
        assertEquals(DarkIconDispatcherImpl.LIGHT, clock.getCurrentTextColor());
        assertNoErrors();
    }

    @Test
    public void theColorFadesIn() {
        enable();
        custom(120);
        set(e -> e.putInt(Prefs.MAIN_HUE.key(), 0));
        int[] seen = new int[12];
        for (int i = 0; i < seen.length; i++) {
            seen[i] = clock.getCurrentTextColor();
            idle(16);
        }
        idle(600);
        int last = clock.getCurrentTextColor();
        assertTrue(Color.red(last) > Color.green(last));
        assertTrue("pasa por colores intermedios",
                java.util.Arrays.stream(seen).distinct().count() > 4);
        assertNoErrors();
    }

    @Test
    public void androidsBatteryIsTintedToo() {
        custom(120);
        set(e -> e.putString(Prefs.STATUS_BATTERY.key(), Cell.Look.ANDROID.name()));
        assertNull(cell());
        assertEquals(View.LAYER_TYPE_HARDWARE, battery.getLayerType());
        set(e -> e.putString(Prefs.STATUS_COLOR.key(), MainColor.Use.ANDROID.name()));
        assertEquals(View.LAYER_TYPE_NONE, battery.getLayerType());
        assertNoErrors();
    }

    @Test
    public void theMinuteRolls() {
        enable();
        tick("9:42");
        assertEquals(1, rolling(clock));
        assertEquals("9:42", clock.getText().toString());
        idle(1500);
        clock.mShowSeconds = true;
        tick("9:42:01");
        assertEquals("con segundos no pararía", 0, rolling(clock));
        clock.mShowSeconds = false;
        set(e -> e.putInt(Prefs.STATUS_ROLL.key(), 0));
        tick("9:43");
        assertEquals(0, rolling(clock));
        assertNoErrors();
    }

    @Test
    public void iconsCanBeHidden() {
        enable();
        // El panel esconde alguno por su cuenta: no se le toca.
        icons.mIgnoredSlots.add("mobile");
        set(e -> e.putInt(Prefs.STATUS_SILENT.key(), 0).putInt(Prefs.STATUS_WIFI.key(), 0)
                .putInt(Prefs.STATUS_MOBILE.key(), 0).putInt(Prefs.STATUS_NOTES.key(), 0));
        idle(32);
        assertEquals(Set.of("alarm_clock", "airplane"), icons.placed);
        assertEquals(2 * StatusIconContainer.ICON, icons.getWidth());
        assertEquals(Set.of("mobile"), icons.mIgnoredSlots);
        assertEquals(View.GONE, bar.findViewById(NOTES).getVisibility());

        icons.mIgnoredSlots.clear();
        set(e -> e.putInt(Prefs.STATUS_ENABLED.key(), 0));
        idle(32);
        assertEquals(5, icons.placed.size());
        assertEquals(View.VISIBLE, bar.findViewById(NOTES).getVisibility());
        assertNoErrors();
    }

    @Test
    public void theSidesMakeRoomForTheIsland() {
        enable();
        islandMoves(100);
        float little = bar.findViewById(LEFT).getTranslationX();
        islandMoves(300);
        assertTrue(little < 0f && little > bar.findViewById(LEFT).getTranslationX());
        float left = bar.findViewById(LEFT).getTranslationX();
        float right = bar.findViewById(SYSTEM).getTranslationX();
        assertTrue(left < -5f && left > -20f);
        assertEquals(-left, right, 0f);
        islandMoves(0);
        assertEquals(0f, bar.findViewById(LEFT).getTranslationX(), 0f);
        assertNoErrors();
    }

    @Test
    public void theLockScreenBarToo() {
        custom(120);
        idle(600);
        KeyguardStatusBarView locked = new KeyguardStatusBarView(context);
        FrameLayout its = new FrameLayout(context);
        KeyguardStatusBarViewController controller =
                new KeyguardStatusBarViewController(locked, its);
        window.addView(locked);
        controller.onViewAttached();
        int color = locked.mCarrierLabel.getCurrentTextColor();
        assertGreen(color);
        assertEquals(color, controller.icons.mColor);
        assertEquals("el de lo que va encima, de Android", 0xFF000000,
                controller.icons.mForegroundColor);
        assertEquals(color, tone((Cell) its.getForeground()));

        locked.overDark = false;
        locked.onThemeChanged(controller.icons);
        assertTrue(Color.luminance(locked.mCarrierLabel.getCurrentTextColor()) <= 0.1f);
        set(e -> e.putInt(Prefs.STATUS_ENABLED.key(), 0));
        idle(600);
        assertEquals(0x99000000, locked.mCarrierLabel.getCurrentTextColor());
        assertEquals(0x99000000, controller.icons.mColor);
        assertNull(its.getForeground());
        assertNoErrors();
    }

    @Test
    public void andTheOneAboveThePanel() {
        enable();
        FrameLayout header = new FrameLayout(context);
        Clock its = clock();
        header.addView(its);
        LinearLayout hover = new LinearLayout(context);
        hover.setId(HOVER);
        header.addView(hover);
        FrameLayout compose = new FrameLayout(context);
        its.setTextColor(0xFFEEEEEE);
        ShadeHeaderController controller =
                new ShadeHeaderController(header, its, hover, compose);
        window.addView(header);
        controller.onInit();
        assertEquals(0xFFEEEEEE, tone((Cell) compose.getForeground()));
        assertEquals(600, its.getTypeface().getWeight());
        ShadeHeaderController.access$updateColors(controller);
        assertEquals("al cambiar de tema, el nuevo", 0xFF111111,
                tone((Cell) compose.getForeground()));
        assertEquals(600, its.getTypeface().getWeight());
        assertNoErrors();
    }

    @Test
    public void ifSomethingFailsItIsAndroids() {
        custom(120);
        set(e -> e.putInt(Prefs.STATUS_WIFI.key(), 0));
        idle(600);
        assertNotNull(cell());
        // Una barra del bloqueo a la que le falta la batería.
        KeyguardStatusBarView locked = new KeyguardStatusBarView(context);
        window.addView(locked);
        KeyguardStatusBarViewController controller =
                new KeyguardStatusBarViewController(locked, new FrameLayout(context));
        controller.mBatteryComposeView = null;
        controller.onViewAttached();
        idle(64);
        assertAsInAndroid();
        assertEquals(DarkIconDispatcherImpl.LIGHT, dispatcher.mLightModeIconColorSingleTone);
        assertEquals(5, icons.placed.size());
        assertEquals(1, XposedBridge.LOG.stream().filter(
                l -> l.contains("status bar failed")).count());
        tick("9:50");
        assertEquals("9:50", clock.getText().toString());
        assertEquals(0, rolling(clock));
    }

    private Clock clock() {
        Clock clock = new Clock(context);
        clock.setId(CLOCK);
        clock.setTextColor(DarkIconDispatcherImpl.LIGHT);
        clock.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return clock;
    }

    private void assertAsInAndroid() {
        assertNull(battery.getForeground());
        assertEquals(1f, inside.getAlpha(), 0f);
        assertEquals(WRAP, battery.getLayoutParams().width);
        assertEquals(WRAP, battery.getLayoutParams().height);
        assertNull(battery.getContentDescription());
        assertEquals(View.LAYER_TYPE_NONE, battery.getLayerType());
        assertSame(face, clock.getTypeface());
        assertEquals(DarkIconDispatcherImpl.LIGHT, clock.getCurrentTextColor());
        assertEquals(View.VISIBLE, bar.findViewById(NOTES).getVisibility());
        assertEquals(0f, bar.findViewById(LEFT).getTranslationX(), 0f);
        assertEquals(0f, bar.findViewById(SYSTEM).getTranslationX(), 0f);
    }

    private Cell cell() {
        return (Cell) battery.getForeground();
    }

    private static int tone(Cell cell) {
        return ReflectionHelpers.getField(cell, "tint");
    }

    private static void assertGreen(int color) {
        assertTrue(Integer.toHexString(color), Color.green(color) > Color.red(color)
                && Color.green(color) > Color.blue(color));
    }

    private static int rolling(Clock clock) {
        return clock.getText() instanceof Spanned text
                ? text.getSpans(0, text.length(), ReplacementSpan.class).length : 0;
    }

    private void tick(String time) {
        Clock.time = time;
        clock.updateClock(false);
    }

    private static void islandMoves(int beyond) {
        ReflectionHelpers.callStaticMethod(Main.class, "islandMoved",
                ReflectionHelpers.ClassParameter.from(int.class, beyond));
    }

    private void charge(int level, int plugged) {
        activity.getApplicationContext().sendStickyBroadcast(
                new Intent(Intent.ACTION_BATTERY_CHANGED)
                        .putExtra(BatteryManager.EXTRA_LEVEL, level)
                        .putExtra(BatteryManager.EXTRA_SCALE, 100)
                        .putExtra(BatteryManager.EXTRA_PLUGGED, plugged));
        idle(32);
    }

    private void enable() {
        set(e -> e.putInt(Prefs.STATUS_ENABLED.key(), 1));
        idle(32);
    }

    private void custom(int hue) {
        set(e -> e.putInt(Prefs.STATUS_ENABLED.key(), 1)
                .putString(Prefs.STATUS_COLOR.key(), MainColor.Use.MAIN.name())
                .putString(Prefs.MAIN_COLOR.key(), MainColor.From.CUSTOM.name())
                .putInt(Prefs.MAIN_HUE.key(), hue).putInt(Prefs.MAIN_SATURATION.key(), 80));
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
            try {
                Thread.sleep(20);
            } catch (InterruptedException e) {
                throw new AssertionError(e);
            }
            idle(32);
            if (loaded) return;
        }
        throw new AssertionError("no llegaron los ajustes: " + XposedBridge.LOG);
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
