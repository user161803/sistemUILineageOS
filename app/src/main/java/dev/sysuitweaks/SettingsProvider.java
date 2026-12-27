package dev.sysuitweaks;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import org.json.JSONException;

import java.io.IOException;
import java.util.List;
import java.util.function.IntConsumer;

/**
 * Entrega los ajustes a SystemUI, y le busca las letras de las canciones. A los Ajustes de Android
 * les dice cómo está cada parte, y les deja encenderla y apagarla.
 *
 * No se usa XSharedPreferences porque depende de que el framework redirija el archivo de
 * preferencias de esta app; si no lo consigue, SystemUI recibe los valores por defecto sin error.
 */
public final class SettingsProvider extends ContentProvider {
    public static final Uri URI = Uri.parse("content://" + BuildConfig.APPLICATION_ID + ".settings");
    public static final String METHOD_GET = "get";
    public static final String METHOD_LYRICS = "lyrics";
    /** Lo que recibe y lo que devuelve {@link #METHOD_LYRICS}. */
    public static final String TITLE = "title";
    public static final String ARTIST = "artist";
    public static final String DURATION = "duration";
    public static final String LRC = "lrc";
    /** SystemUI entrega el fondo del bloqueo, para la vista previa: la app no puede leerlo. */
    public static final String METHOD_WALLPAPER = "wallpaper";
    public static final String IMAGE = "image";
    /** Con {@link #METHOD_GET}, SystemUI cuenta qué apps han mandado notificaciones hace poco. */
    public static final String RECENT_APPS = "recent_apps";
    /** Y qué modos de Android hay, por si se les quiere poner un estilo; ver {@link Moments}. */
    public static final String MODES = "modes";
    public static final String MODE_ID = "id";
    public static final String MODE_NAME = "name";
    public static final String MODE_ON = "on";
    /** Que el módulo se ha apartado porque SystemUI se cerraba una y otra vez. */
    public static final String PAUSED = "paused";
    /** Si está, la app espera el fondo de pantalla. */
    public static final String WALLPAPER_REQUEST = "wallpaper_request";
    private static final String SYSTEMUI = "com.android.systemui";

    /** Lo que piden los Ajustes de Android por cada entrada del manifiesto; ver su TileUtils. */
    private static final String SETTINGS = "com.android.settings";
    static final String METHOD_SUMMARY = "getDynamicSummary";
    static final String METHOD_IS_ON = "isChecked";
    static final String METHOD_TURN = "onCheckedChanged";
    static final String ENTRY = "com.android.settings.keyhint";
    static final String ENTRY_SUMMARY = "com.android.settings.summary";
    static final String ENTRY_ON = "checked_state";
    static final String ENTRY_FAILED = "set_checked_error";

    /** Al cambiar su valor, el módulo cierra SystemUI. Va con los ajustes para que solo la app pueda. */
    public static final String RESTART_REQUEST = "restart_request";
    /** Primera versión del módulo que atiende {@link #RESTART_REQUEST}. */
    static final int FIRST_RESTARTABLE = 4;

    /**
     * Se llama en el hilo principal cada vez que SystemUI lee los ajustes, con la versión del
     * módulo que tiene cargada (0 si es anterior a la que empezó a decirla).
     */
    static IntConsumer onSystemUiRead;
    /** Paquetes, de más a menos reciente. Solo en memoria. */
    static volatile List<String> recentApps = List.of();
    static volatile List<Moments.Mode> modes = List.of();
    /** Lo último que ha dicho SystemUI de {@link #PAUSED}. */
    static volatile boolean paused;
    /** Solo en memoria, mientras la app esté abierta; null si no ha llegado. */
    static Bitmap wallpaper;
    /** Se llama en el hilo principal al llegar {@link #wallpaper}. */
    static Runnable onWallpaper;

    /** Almacenamiento disponible también antes del primer desbloqueo tras reiniciar. */
    static SharedPreferences prefs(Context context) {
        return context.createDeviceProtectedStorageContext()
                .getSharedPreferences("settings", Context.MODE_PRIVATE);
    }

    /** Se enteran SystemUI y, si están abiertos, los Ajustes de Android. */
    static void notifyChanged(Context context) {
        context.getContentResolver().notifyChange(URI, null);
    }

    @Override
    public Bundle call(String method, String arg, Bundle extras) {
        if (METHOD_LYRICS.equals(method)) return lyrics(extras);
        if (METHOD_WALLPAPER.equals(method)) receiveWallpaper(extras);
        if (extras != null && extras.containsKey(ENTRY)) return entry(method, extras);
        if (!METHOD_GET.equals(method)) return null;
        if (SYSTEMUI.equals(getCallingPackage())) {
            int version = arg == null ? 0 : Integer.parseInt(arg);
            if (extras != null) listen(extras);
            new Handler(Looper.getMainLooper()).post(() -> {
                if (onSystemUiRead != null) onSystemUiRead.accept(version);
            });
        }
        Bundle settings = Prefs.toBundle(prefs(getContext()));
        Moments.addValues(getContext(), settings);
        return settings;
    }

    /** Lo que cuenta SystemUI al leer los ajustes. */
    private static void listen(Bundle told) {
        paused = told.getBoolean(PAUSED);
        List<String> recent = told.getStringArrayList(RECENT_APPS);
        if (recent != null) recentApps = List.copyOf(recent);
        List<Bundle> found = told.getParcelableArrayList(MODES, Bundle.class);
        if (found != null) {
            modes = found.stream().map(mode -> new Moments.Mode(
                    mode.getString(MODE_ID), mode.getString(MODE_NAME), mode.getBoolean(MODE_ON)))
                    .toList();
        }
    }

    private Bundle entry(String method, Bundle extras) {
        Prefs.Section section = Prefs.section(extras.getString(ENTRY));
        if (section == null) return null;
        Prefs.BoolPref main = section.main();
        SharedPreferences prefs = prefs(getContext());
        Bundle answer = new Bundle();
        if (METHOD_SUMMARY.equals(method)) {
            answer.putString(ENTRY_SUMMARY, section.summary(getContext().getResources(),
                    Prefs.toBundle(prefs)));
        } else if (METHOD_IS_ON.equals(method) && main != null) {
            answer.putBoolean(ENTRY_ON, main.get(Prefs.toBundle(prefs)));
        } else if (METHOD_TURN.equals(method) && main != null) {
            boolean allowed = SETTINGS.equals(getCallingPackage());
            answer.putBoolean(ENTRY_FAILED, !allowed);
            if (!allowed) return answer;
            prefs.edit().putInt(main.key(), extras.getBoolean(ENTRY_ON) ? 1 : 0).apply();
            notifyChanged(getContext());
        }
        return answer;
    }

    private void receiveWallpaper(Bundle extras) {
        if (!SYSTEMUI.equals(getCallingPackage())) return;
        prefs(getContext()).edit().remove(WALLPAPER_REQUEST).apply();
        Bitmap image = extras.getParcelable(IMAGE, Bitmap.class);
        new Handler(Looper.getMainLooper()).post(() -> {
            wallpaper = image;
            if (onWallpaper != null) onWallpaper.run();
        });
    }

    /** @return null si no se ha podido buscar */
    private Bundle lyrics(Bundle query) {
        // Otra app podría usarlo para salir a internet sin tener permiso.
        if (!SYSTEMUI.equals(getCallingPackage())) return null;
        try {
            Bundle answer = new Bundle();
            answer.putString(LRC, LyricsSource.find(query.getString(TITLE, ""),
                    query.getString(ARTIST, ""), query.getLong(DURATION)));
            return answer;
        } catch (IOException | JSONException e) {
            Log.w("SysuiTweaks", "No lyrics", e);
            return null;
        }
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] args,
            String order) {
        return null;
    }

    @Override
    public String getType(Uri uri) {
        return null;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        throw new UnsupportedOperationException();
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] args) {
        throw new UnsupportedOperationException();
    }

    @Override
    public int delete(Uri uri, String selection, String[] args) {
        throw new UnsupportedOperationException();
    }
}
