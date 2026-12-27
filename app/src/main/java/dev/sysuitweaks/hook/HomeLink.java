package dev.sysuitweaks.hook;

import android.app.AndroidAppHelper;
import android.app.WallpaperManager;
import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;

import java.util.Objects;

import dev.sysuitweaks.Prefs;
import dev.sysuitweaks.SettingsProvider;
import dev.sysuitweaks.pill.MainColor;
import dev.sysuitweaks.pill.Scenery;

/**
 * En SystemUI, para el launcher: qué estilo toca ahora, el color de lo que suena y cómo es el fondo de
 * inicio. Lo deja en la app, que se lo da con los ajustes, y solo si allí hay algo encendido.
 */
final class HomeLink {
    private static final long RETRY_MS = 5000;

    /** Lo que se ha dejado dicho. */
    private record Told(String moment, int cover, Scenery scenery) {}

    private final SystemUiSettings settings;
    private final Handler main = new Handler(Looper.getMainLooper());
    private Handler worker;
    private WallpaperReader wallpaper;
    private Scenery scenery;
    /** Hasta que no se sepa cómo es el fondo, no se dice nada. */
    private boolean known;
    /** Null si la app puede no tener nada. */
    private Told last;

    HomeLink(SystemUiSettings settings) {
        this.settings = settings;
    }

    void start() {
        Main.onSettingsChanged(this::update);
        Main.onCoverChanged(this::update);
    }

    private void update() {
        Context context = AndroidAppHelper.currentApplication();
        if (!Prefs.usesHome(Main.prefs())) {
            stop();
        } else if (wallpaper == null) {
            HandlerThread thread = new HandlerThread("SysuiTweaksHome");
            thread.start();
            worker = new Handler(thread.getLooper());
            wallpaper = new WallpaperReader(context, WallpaperManager.FLAG_SYSTEM, next -> {
                scenery = next;
                known = true;
                tell(context);
            });
        } else {
            tell(context);
        }
    }

    private void stop() {
        if (wallpaper == null) return;
        wallpaper.stop();
        wallpaper = null;
        scenery = null;
        known = false;
        last = null;
        worker.getLooper().quit();
    }

    private void tell(Context context) {
        if (!known) return;
        Told now = new Told(settings.ruling(), MainColor.cover(), scenery);
        if (now.equals(last)) return;
        Bundle told = new Bundle();
        told.putString(SettingsProvider.MOMENT, now.moment);
        told.putInt(SettingsProvider.COVER, now.cover);
        if (last == null || !Objects.equals(last.scenery, scenery)) {
            told.putParcelable(SettingsProvider.IMAGE, scenery == null ? null : scenery.blurred());
        }
        last = now;
        worker.post(() -> send(context, told));
    }

    private void send(Context context, Bundle told) {
        try {
            context.getContentResolver().call(
                    SettingsProvider.URI, SettingsProvider.METHOD_HOME, null, told);
        } catch (RuntimeException e) {
            // Normal mientras se actualiza la app.
            Main.log("couldn't tell the launcher, retrying: " + e);
            worker.postDelayed(() -> main.post(() -> {
                last = null;
                tell(context);
            }), RETRY_MS);
        }
    }
}
