package dev.sysuitweaks;

import android.content.SharedPreferences;
import android.os.Bundle;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Lo que el usuario ha decidido para una app. Va con los ajustes, en una clave por app: así llega
 * también a SystemUI.
 *
 * @param color el de lo suyo, o 0 para el que diga la app
 */
public record AppRule(Where where, int color) {
    /** Dónde sale, además de en el panel de notificaciones: de ahí no se quita nada. */
    public enum Where {
        EVERYWHERE, UNLOCKED, LOCKED, PANEL;

        /** Si puede salir mientras se usa el móvil: en la isla, o como aviso de Android. */
        public boolean unlocked() {
            return this == EVERYWHERE || this == UNLOCKED;
        }

        /** Si puede salir en el bloqueo y en la pantalla siempre activa. */
        public boolean locked() {
            return this == EVERYWHERE || this == LOCKED;
        }
    }

    public static final AppRule NONE = new AppRule(Where.EVERYWHERE, 0);
    /** Los nombres de paquete no llevan dos puntos: no se confunde con ningún otro ajuste. */
    private static final String PREFIX = "app:";

    /** @param app su paquete */
    public static AppRule of(Bundle settings, String app) {
        return read(settings.getString(PREFIX + app));
    }

    /** @return las que hay, por paquete */
    public static Map<String, AppRule> all(Bundle settings) {
        Map<String, AppRule> all = new HashMap<>();
        for (String key : settings.keySet()) {
            if (!key.startsWith(PREFIX)) continue;
            AppRule rule = read(settings.getString(key));
            if (!rule.equals(NONE)) all.put(key.substring(PREFIX.length()), rule);
        }
        return all;
    }

    void put(SharedPreferences.Editor edit, String app) {
        if (equals(NONE)) edit.remove(PREFIX + app);
        else edit.putString(PREFIX + app, write());
    }

    String write() {
        return String.format(Locale.ROOT, "%s %08x", where, color);
    }

    /** @param saved como lo deja {@link #write}, o null */
    static AppRule read(String saved) {
        if (saved == null) return NONE;
        String[] parts = saved.split(" ");
        try {
            return new AppRule(Where.valueOf(parts[0]),
                    parts.length < 2 ? 0 : Integer.parseUnsignedInt(parts[1], 16));
        } catch (IllegalArgumentException e) {
            return NONE; // De otra versión.
        }
    }
}
