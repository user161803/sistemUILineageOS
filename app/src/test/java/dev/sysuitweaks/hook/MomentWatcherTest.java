package dev.sysuitweaks.hook;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.AlarmManager;
import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Looper;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import de.robv.android.xposed.XposedBridge;
import dev.sysuitweaks.Moments;
import dev.sysuitweaks.Prefs;
import dev.sysuitweaks.SettingsProvider;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class MomentWatcherTest {
    /** Lo que se usa de ZenModeConfig y sus reglas, con los nombres del móvil. */
    public static final class FakeConfig {
        public final Map<String, FakeRule> automaticRules = new LinkedHashMap<>();
        boolean manual;

        public boolean isManualActive() {
            return manual;
        }
    }

    public static final class FakeRule {
        public final String name;
        public final boolean enabled;
        private final boolean active;

        FakeRule(String name, boolean enabled, boolean active) {
            this.name = name;
            this.enabled = enabled;
            this.active = active;
        }

        public boolean isActive() {
            return active;
        }
    }

    private Application context;
    private SharedPreferences prefs;

    @Before
    public void setUp() {
        XposedBridge.reset();
        context = RuntimeEnvironment.getApplication();
        prefs = context.createDeviceProtectedStorageContext()
                .getSharedPreferences("settings", Context.MODE_PRIVATE);
    }

    @Test
    public void readsTheModesOfThePhone() {
        assertEquals(List.of(), MomentWatcher.read(null));
        FakeConfig config = new FakeConfig();
        config.automaticRules.put("b", new FakeRule("sleeping", true, true));
        config.automaticRules.put("a", new FakeRule("Driving", true, false));
        config.automaticRules.put("off", new FakeRule("Apagado", false, true));
        config.automaticRules.put("nameless", new FakeRule(null, true, true));
        config.manual = true;
        assertEquals(List.of(new Moments.Mode("a", "Driving", false),
                new Moments.Mode("b", "sleeping", true),
                new Moments.Mode("MANUAL_RULE", "Do Not Disturb", true)), MomentWatcher.read(config));
    }

    @Test
    public void theNextChangeIsAlwaysAhead() {
        ZonedDateTime time = ZonedDateTime.of(2026, 12, 27, 22, 0, 0, 0, ZoneId.of("Europe/Madrid"));
        assertEquals("justo a la hora, mañana", time.plusDays(1).toInstant().toEpochMilli(),
                MomentWatcher.next(time, 22 * 60));
        assertEquals(time.plusHours(9).toInstant().toEpochMilli(), MomentWatcher.next(time, 7 * 60));
        // La noche del cambio de hora, las 7 llegan una hora antes.
        ZonedDateTime spring = time.withMonth(3).withDayOfMonth(28).withYear(2026);
        assertEquals(spring.plusHours(8).toInstant().toEpochMilli(),
                MomentWatcher.next(spring, 7 * 60));
    }

    /** De noche se pone el estilo, y al cambiar las horas vuelve el del usuario. */
    @Test
    public void theNightReachesSystemUi() throws Exception {
        int minute = LocalTime.now().toSecondOfDay() / 60;
        prefs.edit().putInt(Prefs.PILL_OPACITY.key(), 80).putString("auto:night", "look:glass")
                .putInt(Moments.NIGHT_FROM.key(), (minute + 1430) % 1440)
                .putInt(Moments.NIGHT_TO.key(), (minute + 60) % 1440).commit();
        RemoteSettings settings = new SystemUiSettings(null);
        int[] told = new int[1];
        settings.listeners.add(() -> told[0]++);
        settings.start();
        await("with the style for night");
        Bundle glass = settings.get();
        assertTrue(Prefs.LOOKS.get(1).key().equals("glass") && isOn(glass, "glass"));
        assertTrue(told[0] > 0);
        AlarmManager alarms = context.getSystemService(AlarmManager.class);
        var next = Shadows.shadowOf(alarms).peekNextScheduledAlarm();
        assertEquals("no despierta al móvil", AlarmManager.RTC, next.getType());
        assertEquals(1, Shadows.shadowOf(alarms).getScheduledAlarms().size());

        XposedBridge.LOG.clear();
        prefs.edit().putInt(Moments.NIGHT_TO.key(), (minute + 1435) % 1440).commit();
        context.getContentResolver().notifyChange(SettingsProvider.URI, null);
        await("settings read");
        assertEquals(80, (int) Prefs.PILL_OPACITY.get(settings.get()));

        prefs.edit().remove("auto:night").commit();
        XposedBridge.LOG.clear();
        context.getContentResolver().notifyChange(SettingsProvider.URI, null);
        await("settings read");
        assertNull("sin estilo de noche no hay a qué esperar",
                Shadows.shadowOf(alarms).peekNextScheduledAlarm());
        assertTrue(XposedBridge.LOG.toString(),
                XposedBridge.LOG.stream().noneMatch(l -> l.contains("without")));
    }

    private static boolean isOn(Bundle settings, String look) {
        return Prefs.LOOKS.stream().filter(one -> one.key().equals(look)).findFirst().orElseThrow()
                .isOn(settings);
    }

    private static void await(String part) throws InterruptedException {
        for (int i = 0; i < 300; i++) {
            Shadows.shadowOf(Looper.getMainLooper()).idle();
            if (XposedBridge.LOG.stream().anyMatch(l -> l.contains(part))) return;
            Thread.sleep(10);
        }
        throw new AssertionError(part + ": " + XposedBridge.LOG);
    }
}
