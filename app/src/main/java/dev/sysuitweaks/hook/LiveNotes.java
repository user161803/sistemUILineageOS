package dev.sysuitweaks.hook;

import android.app.Notification;
import android.app.PendingIntent;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.Icon;
import android.os.Bundle;
import android.os.SystemClock;
import android.service.notification.StatusBarNotification;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Chronometer;
import android.widget.FrameLayout;
import android.widget.RemoteViews;

import java.util.ArrayList;
import java.util.List;

import de.robv.android.xposed.XposedHelpers;
import dev.sysuitweaks.pill.Happening;
import dev.sysuitweaks.pill.Happening.Clock;
import dev.sysuitweaks.pill.Happening.Deed;
import dev.sysuitweaks.pill.Happening.Kind;

/** Reconoce las notificaciones de algo en curso: llamadas, temporizadores, grabaciones y descargas. */
final class LiveNotes {
    private static final String SYSTEMUI = "com.android.systemui";
    private static final String RECORDER_CHANNEL = "screen_record";
    /** Ocultas para las apps; ver Notification.CallStyle. */
    private static final String CALL_TYPE = "android.callType";
    private static final String HANG_UP = "android.hangUpIntent";
    private static final int CALL_ONGOING = 2;
    private static final int MOST_DEEDS = 3;

    private LiveNotes() {}

    /** @return null si no es algo en curso, o si no se sabe enseñar */
    static Happening read(Context context, StatusBarNotification sbn) {
        Notification note = sbn.getNotification();
        Bundle extras = note.extras;
        boolean ongoing = (note.flags & Notification.FLAG_ONGOING_EVENT) != 0;
        if (extras == null || !ongoing || (note.flags & Notification.FLAG_GROUP_SUMMARY) != 0
                || extras.containsKey(Notification.EXTRA_MEDIA_SESSION)) {
            return null;
        }
        Clock clock = clock(context, note);
        Kind kind = kind(sbn, clock);
        if (kind == null) return null;
        int most = extras.getInt(Notification.EXTRA_PROGRESS_MAX);
        float progress = kind == Kind.PROGRESS
                ? (float) extras.getInt(Notification.EXTRA_PROGRESS) / most : -1f;
        String app = sbn.getPackageName();
        String title = words(extras, Notification.EXTRA_TITLE);
        return new Happening(kind, sbn.getKey(), app, title.isEmpty() ? name(context, app) : title,
                words(extras, Notification.EXTRA_TEXT), icon(context, sbn, kind),
                kind == Kind.PROGRESS ? null : clock, progress, note.contentIntent,
                deeds(note), null);
    }

    private static Kind kind(StatusBarNotification sbn, Clock clock) {
        Notification note = sbn.getNotification();
        // Las que aún suenan las enseña Android en grande.
        int call = note.extras.getInt(CALL_TYPE, -1);
        boolean calling = call == CALL_ONGOING
                || call == -1 && Notification.CATEGORY_CALL.equals(note.category);
        if (calling && clock != null) return Kind.CALL;
        if (call != -1) return null;
        if (clock != null) {
            boolean records = SYSTEMUI.equals(sbn.getPackageName())
                    && RECORDER_CHANNEL.equals(note.getChannelId());
            return records ? Kind.RECORDING : Kind.TIMER;
        }
        // Sin saber cuánto falta no hay nada que contar: suelen ser sincronizaciones.
        int most = note.extras.getInt(Notification.EXTRA_PROGRESS_MAX);
        int done = note.extras.getInt(Notification.EXTRA_PROGRESS);
        boolean known = most > 0 && !note.extras.getBoolean(
                Notification.EXTRA_PROGRESS_INDETERMINATE);
        return known && done < most ? Kind.PROGRESS : null;
    }

    private static Clock clock(Context context, Notification note) {
        if (note.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER) && note.when > 0) {
            long base = note.when - System.currentTimeMillis() + SystemClock.elapsedRealtime();
            return new Clock(base,
                    note.extras.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN), null);
        }
        // Muchas apps de reloj dibujan la suya, con el cronómetro dentro.
        boolean timer = Notification.CATEGORY_ALARM.equals(note.category)
                || Notification.CATEGORY_STOPWATCH.equals(note.category);
        RemoteViews drawn = note.contentView != null ? note.contentView : note.bigContentView;
        if (!timer || drawn == null) return null;
        Chronometer found = chronometer(drawn.apply(context, new FrameLayout(context)));
        if (found == null) return null;
        boolean runs = true;
        try {
            runs = XposedHelpers.getBooleanField(found, "mStarted");
        } catch (Throwable ignored) {
            // Sin saberlo, lo normal es que ande.
        }
        return new Clock(found.getBase(), found.isCountDown(),
                runs ? null : found.getText().toString());
    }

    private static Chronometer chronometer(View view) {
        if (view instanceof Chronometer found) return found;
        if (!(view instanceof ViewGroup group)) return null;
        for (int i = 0; i < group.getChildCount(); i++) {
            Chronometer found = chronometer(group.getChildAt(i));
            if (found != null && found.getVisibility() == View.VISIBLE) return found;
        }
        return null;
    }

    private static List<Deed> deeds(Notification note) {
        List<Deed> deeds = new ArrayList<>();
        PendingIntent hangUp = note.extras.getParcelable(HANG_UP, PendingIntent.class);
        if (hangUp != null) deeds.add(new Deed("Colgar", hangUp, true));
        if (note.actions == null) return deeds;
        for (Notification.Action action : note.actions) {
            // Las que piden escribir algo no caben aquí.
            if (action.actionIntent == null || action.actionIntent.equals(hangUp)
                    || action.title == null || action.getRemoteInputs() != null) continue;
            if (deeds.size() == MOST_DEEDS) break;
            deeds.add(new Deed(action.title.toString(), action.actionIntent, false));
        }
        return deeds;
    }

    private static String words(Bundle extras, String key) {
        CharSequence value = extras.getCharSequence(key);
        return value == null ? "" : value.toString().trim();
    }

    private static String name(Context context, String app) {
        PackageManager packages = context.getPackageManager();
        try {
            return packages.getApplicationLabel(packages.getApplicationInfo(app, 0)).toString();
        } catch (PackageManager.NameNotFoundException e) {
            return app;
        }
    }

    private static Drawable icon(Context context, StatusBarNotification sbn, Kind kind) {
        Icon small = sbn.getNotification().getSmallIcon();
        if (kind == Kind.PROGRESS) {
            try {
                return context.getPackageManager().getApplicationIcon(sbn.getPackageName())
                        .mutate();
            } catch (PackageManager.NameNotFoundException e) {
                // P. ej. una app que solo está en el perfil de trabajo: su silueta.
            }
        }
        Drawable loaded = small == null ? null : small.loadDrawable(context);
        return loaded == null ? null : loaded.mutate();
    }
}
