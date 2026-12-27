package dev.sysuitweaks;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Todo lo que ha elegido el usuario, en un archivo: los ajustes, las reglas de cada app, los estilos
 * propios y cuándo se pone cada uno.
 */
final class Backup {
    static final int MOST_BYTES = 1024 * 1024;
    private static final String FORMAT = "format";
    private static final String BACKUP_FORMAT = "sysuitweaks-backup";
    private static final String SETTINGS = "settings";
    private static final String APPS = "apps";
    private static final String MOMENTS = "moments";
    private static final String STYLES = "styles";

    private final Bundle settings = new Bundle();
    private final Map<String, AppRule> apps;
    private final Map<String, String> moments;
    private final List<Styles.Style> styles;

    private Backup(Map<String, AppRule> apps, Map<String, String> moments,
            List<Styles.Style> styles) {
        this.apps = apps;
        this.moments = moments;
        this.styles = styles;
    }

    static String write(Context context) {
        Bundle now = Prefs.toBundle(SettingsProvider.prefs(context));
        try {
            JSONObject settings = new JSONObject();
            for (Prefs.Setting setting : settings()) {
                // Lo que no se ha tocado sigue siendo lo de serie, aunque cambie en otra versión.
                if (!now.containsKey(setting.key())) continue;
                Object value = Prefs.valueOf(setting, now);
                settings.put(setting.key(), value instanceof Enum<?> option ? option.name() : value);
            }
            JSONObject apps = new JSONObject();
            for (Map.Entry<String, AppRule> one : AppRule.all(now).entrySet()) {
                apps.put(one.getKey(), one.getValue().write());
            }
            JSONArray styles = new JSONArray();
            for (Styles.Style one : Styles.all(context)) styles.put(new JSONObject(Styles.write(one)));
            return new JSONObject().put(FORMAT, BACKUP_FORMAT).put(SETTINGS, settings).put(APPS, apps)
                    .put(MOMENTS, new JSONObject(Moments.chosen(now))).put(STYLES, styles).toString(2);
        } catch (JSONException e) {
            throw new IllegalStateException(e); // Solo falla con números que no lo son.
        }
    }

    /**
     * No cambia nada todavía.
     *
     * @throws JSONException si no es una copia; lo que no se conozca se deja pasar
     */
    static Backup read(String json) throws JSONException {
        JSONObject file = new JSONObject(json);
        if (!BACKUP_FORMAT.equals(file.optString(FORMAT))) throw new JSONException("not a backup");
        List<Styles.Style> styles = new ArrayList<>();
        JSONArray own = file.getJSONArray(STYLES);
        for (int i = 0; i < own.length(); i++) styles.add(Styles.read(own.getString(i)));
        Map<String, AppRule> apps = new HashMap<>();
        strings(file.getJSONObject(APPS)).forEach((app, rule) -> apps.put(app, AppRule.read(rule)));
        Backup backup = new Backup(apps, strings(file.getJSONObject(MOMENTS)), styles);
        Prefs.read(file.getJSONObject(SETTINGS), settings(), backup.settings);
        return backup;
    }

    private static Map<String, String> strings(JSONObject from) {
        Map<String, String> all = new HashMap<>();
        for (Iterator<String> keys = from.keys(); keys.hasNext();) {
            String key = keys.next();
            all.put(key, from.optString(key));
        }
        return all;
    }

    /** Lo que había se pierde. */
    void restore(Context context) {
        Styles.replace(context, styles);
        SharedPreferences prefs = SettingsProvider.prefs(context);
        SharedPreferences.Editor edit = prefs.edit();
        for (Prefs.Setting setting : settings()) {
            if (settings.containsKey(setting.key())) {
                Prefs.put(edit, setting, Prefs.valueOf(setting, settings));
            } else {
                edit.remove(setting.key());
            }
        }
        for (String app : AppRule.all(Prefs.toBundle(prefs)).keySet()) AppRule.NONE.put(edit, app);
        apps.forEach((app, rule) -> rule.put(edit, app));
        Moments.replace(context, prefs, edit, moments);
        edit.apply();
        SettingsProvider.notifyChanged(context);
    }

    private static List<Prefs.Setting> settings() {
        List<Prefs.Setting> all = new ArrayList<>(Prefs.ALL);
        all.addAll(List.of(Moments.NIGHT_BY, Moments.NIGHT_FROM, Moments.NIGHT_TO));
        return all;
    }
}
