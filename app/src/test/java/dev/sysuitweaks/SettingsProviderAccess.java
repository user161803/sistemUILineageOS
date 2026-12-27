package dev.sysuitweaks;

import android.content.Context;

/** Para las pruebas de otros paquetes. */
public final class SettingsProviderAccess {
    private SettingsProviderAccess() {}

    public static boolean paused() {
        return SettingsProvider.paused;
    }

    public static boolean homePaused() {
        return SettingsProvider.homePaused;
    }

    /** Como el botón de la app. */
    public static void askRestart(Context context, String request) {
        ask(context, SettingsProvider.RESTART_REQUEST, request);
    }

    /** Y como el del launcher. */
    public static void askHomeRestart(Context context, String request) {
        ask(context, SettingsProvider.HOME_RESTART_REQUEST, request);
    }

    private static void ask(Context context, String key, String request) {
        SettingsProvider.prefs(context).edit().putString(key, request).commit();
        SettingsProvider.notifyChanged(context);
    }
}
