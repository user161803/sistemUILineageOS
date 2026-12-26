package dev.sysuitweaks.hook;

import android.app.AndroidAppHelper;
import android.content.Context;
import android.database.ContentObserver;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.Process;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import dev.sysuitweaks.BuildConfig;
import dev.sysuitweaks.Prefs;
import dev.sysuitweaks.SettingsProvider;

/**
 * Copia en SystemUI de los ajustes de la app. Se lee en segundo plano al arrancar y con cada
 * cambio, así que un desbloqueo nunca espera por ella.
 */
final class RemoteSettings {
    private static final long RETRY_MS = 5000;

    private volatile Bundle current = Bundle.EMPTY;
    /** Se llaman en el hilo principal. */
    final List<Runnable> listeners = new CopyOnWriteArrayList<>();
    private Handler worker;
    private boolean observing;
    private boolean firstLoad = true;
    private String restartRequest;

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
                observing = true;
            }
            Bundle loaded = context.getContentResolver().call(
                    SettingsProvider.URI, SettingsProvider.METHOD_GET,
                    String.valueOf(BuildConfig.VERSION_CODE), null);
            if (loaded == null) throw new IllegalStateException("la app no responde");
            // Forzar la lectura aquí: el Bundle llega comprimido y se abre al primer acceso.
            String summary = Prefs.EXIT_STYLE.get(loaded) + ", " + Prefs.RIPPLE_STYLE.get(loaded) + ", "
                    + Prefs.BOUNCER_STYLE.get(loaded)
                    + (Prefs.PILL_ENABLED.get(loaded) ? ", píldora" : "")
                    + (Prefs.BUBBLE_ENABLED.get(loaded) ? ", burbuja" : "")
                    + (Prefs.ISLAND_ENABLED.get(loaded) ? ", isla" : "");
            current = loaded;
            Handler main = new Handler(Looper.getMainLooper());
            for (Runnable listener : listeners) main.post(listener);
            Main.log("ajustes leídos: " + summary);
            // La petición que ya estaba al arrancar es la que causó este arranque, o una antigua.
            String request = loaded.getString(SettingsProvider.RESTART_REQUEST);
            boolean restart = !firstLoad && request != null && !request.equals(restartRequest);
            firstLoad = false;
            restartRequest = request;
            if (restart) {
                Main.log("reiniciando SystemUI a petición de la app");
                Process.killProcess(Process.myPid()); // El sistema lo vuelve a abrir enseguida.
            }
        } catch (Throwable t) {
            // Normal durante el arranque o mientras se actualiza la app.
            Main.log("no se pudieron leer los ajustes, se reintenta: " + t);
            worker.postDelayed(this::load, RETRY_MS);
        }
    }
}
