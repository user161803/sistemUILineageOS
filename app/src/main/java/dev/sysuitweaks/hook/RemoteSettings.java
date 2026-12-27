package dev.sysuitweaks.hook;

import android.app.AndroidAppHelper;
import android.app.WallpaperManager;
import android.content.Context;
import android.database.ContentObserver;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.Process;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;

import dev.sysuitweaks.BuildConfig;
import dev.sysuitweaks.Moments;
import dev.sysuitweaks.Prefs;
import dev.sysuitweaks.SettingsProvider;

/**
 * Copia en SystemUI de los ajustes de la app. Se lee en segundo plano al arrancar y con cada
 * cambio, así que un desbloqueo nunca espera por ella.
 */
final class RemoteSettings {
    private static final long RETRY_MS = 5000;
    private static final int PREVIEW_WIDTH = 540;

    private volatile Bundle current = Bundle.EMPTY;
    /** Los de siempre, sin el estilo del momento. */
    private Bundle usual = Bundle.EMPTY;
    private MomentWatcher moments;
    private String ruling;
    /** Se llaman en el hilo principal. */
    final List<Runnable> listeners = new CopyOnWriteArrayList<>();
    private Handler worker;
    private boolean observing;
    private boolean firstLoad = true;
    private String restartRequest;

    /** Null si el módulo funciona; si no, solo se espera a que la app pida que vuelva. */
    private final Breaker breaker;

    /** @param breaker si el módulo está apartado, o null */
    RemoteSettings(Breaker breaker) {
        this.breaker = breaker;
    }

    /** Se puede llamar antes de que exista la Application de SystemUI. */
    void start() {
        new Handler(Looper.getMainLooper()).post(() -> {
            HandlerThread thread = new HandlerThread("SysuiTweaks");
            thread.start();
            worker = new Handler(thread.getLooper());
            worker.post(this::load);
        });
    }

    Bundle get() {
        return current;
    }

    private void load() {
        try {
            Context context = AndroidAppHelper.currentApplication();
            if (!observing) {
                context.getContentResolver().registerContentObserver(SettingsProvider.URI, false,
                        new ContentObserver(worker) {
                    @Override
                    public void onChange(boolean selfChange) {
                        load();
                    }
                });
                if (breaker == null) {
                    moments = new MomentWatcher(context, worker, this::onMoment);
                    moments.start();
                }
                observing = true;
            }
            Bundle told = new Bundle();
            told.putBoolean(SettingsProvider.PAUSED, breaker != null);
            if (breaker == null) {
                moments.setSettings(usual);
                told.putStringArrayList(SettingsProvider.RECENT_APPS, RecentApps.list());
                told.putParcelableArrayList(SettingsProvider.MODES, modes());
            }
            Bundle loaded = context.getContentResolver().call(
                    SettingsProvider.URI, SettingsProvider.METHOD_GET,
                    String.valueOf(BuildConfig.VERSION_CODE), told);
            if (loaded == null) throw new IllegalStateException("the app isn't responding");
            if (breaker == null) take(context, loaded);
            else Main.log("off, waiting for the app to turn it back on");
            // La petición que ya estaba al arrancar es la que causó este arranque, o una antigua.
            String request = loaded.getString(SettingsProvider.RESTART_REQUEST);
            boolean restart = !firstLoad && request != null && !request.equals(restartRequest);
            firstLoad = false;
            restartRequest = request;
            if (restart) {
                Main.log("restarting SystemUI as the app asked");
                if (breaker != null) breaker.close();
                Process.killProcess(Process.myPid()); // El sistema lo vuelve a abrir enseguida.
            }
        } catch (Throwable t) {
            // Normal durante el arranque o mientras se actualiza la app.
            Main.log("couldn't read the settings, retrying: " + t);
            worker.postDelayed(this::load, RETRY_MS);
        }
    }

    private void take(Context context, Bundle loaded) {
        // Forzar la lectura aquí: el Bundle llega comprimido y se abre al primer acceso.
        String summary = Prefs.EXIT_STYLE.get(loaded) + ", " + Prefs.RIPPLE_STYLE.get(loaded) + ", "
                + Prefs.BOUNCER_STYLE.get(loaded)
                + (Prefs.PILL_ENABLED.get(loaded) ? ", pill" : "")
                + (Prefs.BUBBLE_ENABLED.get(loaded) ? ", bubble" : "")
                + (Prefs.SHORTCUTS_ENABLED.get(loaded) ? ", shortcuts" : "")
                + (Prefs.BACK_ENABLED.get(loaded) ? ", back" : "")
                + (Prefs.POWER_ENABLED.get(loaded) ? ", power menu" : "")
                + (Prefs.ISLAND_ENABLED.get(loaded) ? ", island" : "")
                + (Prefs.PANEL_ENABLED.get(loaded) ? ", panel" : "")
                + (Prefs.STATUS_ENABLED.get(loaded) ? ", status bar" : "")
                + (Prefs.CONTROLS_ENABLED.get(loaded) ? ", quick settings" : "");
        usual = loaded;
        moments.setSettings(loaded);
        use(moments.ruling());
        Main.log("settings read: " + summary
                + (moments.modes().isEmpty() ? "" : ", " + moments.modes().size() + " modes")
                + (ruling == null ? "" : ", with the style for " + ruling));
        if (loaded.getString(SettingsProvider.WALLPAPER_REQUEST) != null) sendWallpaper(context);
    }

    private void onMoment() {
        String next = moments.ruling();
        if (Objects.equals(next, ruling)) return;
        use(next);
        Main.log("style for: " + (next == null ? "the rest of the time" : next));
    }

    private void use(String moment) {
        ruling = moment;
        current = Moments.apply(usual, moment);
        Handler main = new Handler(Looper.getMainLooper());
        for (Runnable listener : listeners) main.post(listener);
    }

    private ArrayList<Bundle> modes() {
        ArrayList<Bundle> all = new ArrayList<>();
        for (Moments.Mode mode : moments.modes()) {
            Bundle one = new Bundle();
            one.putString(SettingsProvider.MODE_ID, mode.id());
            one.putString(SettingsProvider.MODE_NAME, mode.name());
            one.putBoolean(SettingsProvider.MODE_ON, mode.on());
            all.add(one);
        }
        return all;
    }

    /** La app lo pide al abrirse, para que la vista previa se parezca a este móvil. */
    private static void sendWallpaper(Context context) {
        Bundle answer = new Bundle();
        try {
            Bitmap image = WallpaperReader.image(
                    WallpaperManager.getInstance(context), PREVIEW_WIDTH);
            if (image != null && image.getWidth() > PREVIEW_WIDTH) {
                image = Bitmap.createScaledBitmap(image, PREVIEW_WIDTH,
                        Math.max(1, image.getHeight() * PREVIEW_WIDTH / image.getWidth()), true);
            }
            answer.putParcelable(SettingsProvider.IMAGE, image);
            context.getContentResolver().call(
                    SettingsProvider.URI, SettingsProvider.METHOD_WALLPAPER, null, answer);
        } catch (IOException | RuntimeException e) {
            Main.log("no wallpaper for the preview: " + e);
        }
    }
}
