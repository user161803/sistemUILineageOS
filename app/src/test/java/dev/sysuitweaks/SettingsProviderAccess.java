package dev.sysuitweaks;

import android.content.Context;

/** Para las pruebas de otros paquetes. */
public final class SettingsProviderAccess {
    private SettingsProviderAccess() {}

    public static boolean paused() {
        return SettingsProvider.paused;
    }

    /** Como el botón de la app. */
    public static void askRestart(Context context, String request) {
        SettingsProvider.prefs(context).edit()
                .putString(SettingsProvider.RESTART_REQUEST, request).commit();
        SettingsProvider.notifyChanged(context);
    }
}
