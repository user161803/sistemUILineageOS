package dev.sysuitweaks;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

import java.util.function.IntConsumer;

/**
 * Entrega los ajustes a SystemUI. Es de solo lectura.
 *
 * No se usa XSharedPreferences porque depende de que el framework redirija el archivo de
 * preferencias de esta app; si no lo consigue, SystemUI recibe los valores por defecto sin error.
 */
public final class SettingsProvider extends ContentProvider {
    public static final Uri URI = Uri.parse("content://" + BuildConfig.APPLICATION_ID + ".settings");
    public static final String METHOD_GET = "get";
    private static final String SYSTEMUI = "com.android.systemui";

    /** Al cambiar su valor, el módulo cierra SystemUI. Va con los ajustes para que solo la app pueda. */
    public static final String RESTART_REQUEST = "restart_request";
    /** Primera versión del módulo que atiende {@link #RESTART_REQUEST}. */
    static final int FIRST_RESTARTABLE = 4;

    /**
     * Se llama en el hilo principal cada vez que SystemUI lee los ajustes, con la versión del
     * módulo que tiene cargada (0 si es anterior a la que empezó a decirla).
     */
    static IntConsumer onSystemUiRead;

    /** Almacenamiento disponible también antes del primer desbloqueo tras reiniciar. */
    static SharedPreferences prefs(Context context) {
        return context.createDeviceProtectedStorageContext()
                .getSharedPreferences("settings", Context.MODE_PRIVATE);
    }

    static void notifyChanged(Context context) {
        context.getContentResolver().notifyChange(URI, null);
    }

    @Override
    public Bundle call(String method, String arg, Bundle extras) {
        if (!METHOD_GET.equals(method)) return null;
        if (SYSTEMUI.equals(getCallingPackage())) {
            int version = arg == null ? 0 : Integer.parseInt(arg);
            new Handler(Looper.getMainLooper()).post(() -> {
                if (onSystemUiRead != null) onSystemUiRead.accept(version);
            });
        }
        return Prefs.toBundle(prefs(getContext()));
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
