package dev.sysuitweaks.hook;

import android.app.AlarmManager;
import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.ComponentCallbacks;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.Configuration;
import android.database.ContentObserver;
import android.os.Bundle;
import android.os.Handler;
import android.provider.Settings;

import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import de.robv.android.xposed.XposedHelpers;
import dev.sysuitweaks.Moments;

/**
 * Sabe si es de noche y qué modos de Android están puestos, y avisa cuando puede haber cambiado. Todo
 * en el hilo que se le da.
 */
final class MomentWatcher {
    /** Los que lee también SystemUI para saber cuándo cambian los modos. */
    private static final List<String> MODES_CHANGED = List.of("zen_mode", "zen_mode_config_etag");
    private static final String DND = "MANUAL_RULE";

    private final Context context;
    private final Handler worker;
    private final Runnable onChange;
    private final AlarmManager.OnAlarmListener alarm = this::changed;
    private Bundle settings = Bundle.EMPTY;
    private List<Moments.Mode> modes = List.of();
    private List<String> now = List.of();
    private boolean readsModes = true;

    MomentWatcher(Context context, Handler worker, Runnable onChange) {
        this.context = context;
        this.worker = worker;
        this.onChange = onChange;
    }

    void start() {
        ContentObserver observer = new ContentObserver(worker) {
            @Override
            public void onChange(boolean selfChange) {
                changed();
            }
        };
        for (String name : MODES_CHANGED) {
            context.getContentResolver().registerContentObserver(
                    Settings.Global.getUriFor(name), false, observer);
        }
        context.registerComponentCallbacks(new ComponentCallbacks() {
            @Override
            public void onConfigurationChanged(Configuration next) {
                worker.post(MomentWatcher.this::changed);
            }

            @Override
            public void onLowMemory() {}
        });
        IntentFilter filter = new IntentFilter(Intent.ACTION_TIME_CHANGED);
        filter.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        context.registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context ignored, Intent intent) {
                changed();
            }
        }, filter, null, worker, Context.RECEIVER_NOT_EXPORTED);
    }

    private void changed() {
        look();
        onChange.run();
    }

    void setSettings(Bundle settings) {
        this.settings = settings;
        look();
    }

    /** @return los que hay, en el orden en que mandan */
    List<Moments.Mode> modes() {
        return modes;
    }

    /** @return el momento que manda, o null */
    String ruling() {
        return Moments.ruling(settings, now);
    }

    private void look() {
        try {
            if (readsModes) modes = read(XposedHelpers.callMethod(
                    context.getSystemService(NotificationManager.class), "getZenModeConfig"));
        } catch (Throwable t) {
            // Sin ellos sigue estando la noche.
            readsModes = false;
            modes = List.of();
            Main.log("automatic styles without Android's modes", t);
        }
        now = Moments.now(settings, modes, context);
        waitForNight(ZonedDateTime.now());
    }

    /** @param config los modos del móvil, como los guarda Android */
    static List<Moments.Mode> read(Object config) {
        if (config == null) return List.of();
        List<Moments.Mode> found = new ArrayList<>();
        Map<?, ?> rules = (Map<?, ?>) XposedHelpers.getObjectField(config, "automaticRules");
        rules.forEach((id, rule) -> {
            String name = (String) XposedHelpers.getObjectField(rule, "name");
            if (name == null || name.isBlank() || !XposedHelpers.getBooleanField(rule, "enabled")) return;
            found.add(new Moments.Mode((String) id, name,
                    (boolean) XposedHelpers.callMethod(rule, "isActive")));
        });
        found.sort(Comparator.comparing(Moments.Mode::name, String.CASE_INSENSITIVE_ORDER));
        // El más general, el último.
        found.add(new Moments.Mode(DND, "Do Not Disturb",
                (boolean) XposedHelpers.callMethod(config, "isManualActive")));
        return List.copyOf(found);
    }

    /** Sin despertar al móvil: si duerme, se entera al despertar. */
    private void waitForNight(ZonedDateTime time) {
        AlarmManager alarms = context.getSystemService(AlarmManager.class);
        alarms.cancel(alarm);
        if (Moments.NIGHT_BY.get(settings) != Moments.NightBy.HOURS
                || !Moments.hasStyle(settings, Moments.NIGHT)) return;
        long next = Math.min(next(time, Moments.NIGHT_FROM.get(settings)),
                next(time, Moments.NIGHT_TO.get(settings)));
        alarms.setExact(AlarmManager.RTC, next, "SysuiTweaks:night", alarm, worker);
    }

    static long next(ZonedDateTime time, int minute) {
        ZonedDateTime then = time.toLocalDate().atTime(minute / 60, minute % 60)
                .atZone(time.getZone());
        if (!then.isAfter(time)) {
            then = time.toLocalDate().plusDays(1).atTime(minute / 60, minute % 60)
                    .atZone(time.getZone());
        }
        return then.toInstant().toEpochMilli();
    }
}
