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
import dev.sysuitweaks.SettingsProvider;

/**
 * Copia de los ajustes de la app en el proceso donde está el módulo. Se lee en segundo plano al
 * arrancar y con cada cambio, así que nada de lo que se dibuja espera por ella.
 */
abstract class RemoteSettings {
    private static final long RETRY_MS = 5000;

    private volatile Bundle current = Bundle.EMPTY;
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

    /** Se puede llamar antes de que exista la Application del proceso. */
    final void start() {
        new Handler(Looper.getMainLooper()).post(() -> {
            HandlerThread thread = new HandlerThread("SysuiTweaks");
            thread.start();
            worker = new Handler(thread.getLooper());
            worker.post(this::load);
        });
    }

    final Bundle get() {
        return current;
    }

    /** Una vez, antes de leerlos. Solo si el módulo funciona, como los dos siguientes. */
    abstract void begin(Context context, Handler worker);

    /** Lo que se le cuenta a la app al pedírselos. */
    abstract void tell(Bundle told);

    abstract void take(Context context, Bundle loaded);

    /** @return lo que cambia cuando la app quiere que se reinicie este proceso, o null */
    abstract String restartRequest(Bundle loaded);

    /** Pone esos, y avisa. */
    final void use(Bundle next) {
        current = next;
        Handler main = new Handler(Looper.getMainLooper());
        for (Runnable listener : listeners) main.post(listener);
    }

    private void load() {
        try {
            Context context = AndroidAppHelper.currentApplication();
            if (!observing) {
                // También lo que cuelga de ahí; ver SettingsProvider.HOME_URI.
                context.getContentResolver().registerContentObserver(SettingsProvider.URI,
                        followsHome(), new ContentObserver(worker) {
                    @Override
                    public void onChange(boolean selfChange) {
                        load();
                    }
                });
                if (breaker == null) begin(context, worker);
                observing = true;
            }
            Bundle told = new Bundle();
            told.putBoolean(SettingsProvider.PAUSED, breaker != null);
            if (breaker == null) tell(told);
            Bundle loaded = context.getContentResolver().call(
                    SettingsProvider.URI, SettingsProvider.METHOD_GET,
                    String.valueOf(BuildConfig.VERSION_CODE), told);
            if (loaded == null) throw new IllegalStateException("the app isn't responding");
            if (breaker == null) take(context, loaded);
            else Main.log("off, waiting for the app to turn it back on");
            // La petición que ya estaba al arrancar es la que causó este arranque, o una antigua.
            String request = restartRequest(loaded);
            boolean restart = !firstLoad && request != null && !request.equals(restartRequest);
            firstLoad = false;
            restartRequest = request;
            if (restart) {
                Main.log("restarting " + context.getPackageName() + " as the app asked");
                if (breaker != null) breaker.close();
                Process.killProcess(Process.myPid()); // El sistema lo vuelve a abrir enseguida.
            }
        } catch (Throwable t) {
            // Normal durante el arranque o mientras se actualiza la app.
            Main.log("couldn't read the settings, retrying: " + t);
            worker.postDelayed(this::load, RETRY_MS);
        }
    }

    /** Si también tiene que enterarse de lo que SystemUI deja para el launcher. */
    boolean followsHome() {
        return false;
    }
}
