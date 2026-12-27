package dev.sysuitweaks;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

/**
 * Los estilos que guarda el usuario: cómo se ve y se mueve todo, pero no qué se enseña ni qué hace cada
 * gesto. En un archivo van como JSON, para pasarlos a otro móvil.
 */
final class Styles {
    /** Lo que ocupa uno, de sobra: un archivo mayor no es un estilo. */
    static final int MOST_BYTES = 64 * 1024;
    private static final int LONGEST_NAME = 40;
    private static final String FORMAT = "format";
    private static final String STYLE_FORMAT = "sysuitweaks-style";
    private static final String NAME = "name";
    private static final String VALUES = "values";

    /**
     * @param values con las claves de {@link Prefs#APPEARANCE}. Lo que falte es de cuando ese ajuste no
     *     existía, y ponerlo no lo cambia
     */
    record Style(String name, Bundle values) {
        boolean isOn(Bundle now) {
            return known().allMatch(setting ->
                    Prefs.valueOf(setting, values).equals(Prefs.valueOf(setting, now)));
        }

        private Stream<Prefs.Setting> known() {
            return Prefs.APPEARANCE.stream().filter(setting -> values.containsKey(setting.key()));
        }

        /** Pasa por los límites de cada ajuste: un archivo puede traer cualquier cosa. */
        void put(SharedPreferences.Editor edit) {
            known().forEach(setting ->
                    Prefs.put(edit, setting, Prefs.valueOf(setting, values)));
        }

        /** Todo lo que cambia. */
        Bundle all() {
            Bundle all = new Bundle();
            known().forEach(setting -> Prefs.put(all, setting, Prefs.valueOf(setting, values)));
            return all;
        }
    }

    private Styles() {}

    private static SharedPreferences saved(Context context) {
        return context.createDeviceProtectedStorageContext()
                .getSharedPreferences("styles", Context.MODE_PRIVATE);
    }

    /** Por orden alfabético. */
    static List<Style> all(Context context) {
        List<Style> all = new ArrayList<>();
        for (Map.Entry<String, ?> one : new TreeMap<>(saved(context).getAll()).entrySet()) {
            try {
                all.add(read(String.valueOf(one.getValue())));
            } catch (JSONException e) {
                throw new IllegalStateException(e); // Solo se guarda lo que ya se ha podido leer.
            }
        }
        return all;
    }

    /** @return el propio que está puesto, o null */
    static Style current(Context context, Bundle now) {
        return all(context).stream().filter(style -> style.isOn(now)).findFirst().orElse(null);
    }

    /** Si ya hay uno con ese nombre, lo cambia. */
    static void save(Context context, Style style) {
        saved(context).edit().putString(style.name(), write(style)).apply();
    }

    /** Se queda solo con estos. */
    static void replace(Context context, List<Style> all) {
        SharedPreferences.Editor edit = saved(context).edit().clear();
        for (Style style : all) edit.putString(style.name(), write(style));
        edit.apply();
    }

    static void delete(Context context, String name) {
        saved(context).edit().remove(name).apply();
    }

    /** @return ese nombre, o con un número detrás si ya está cogido */
    static String free(Context context, String name) {
        String free = name;
        for (int i = 2; saved(context).contains(free); i++) free = name + " " + i;
        return free;
    }

    /** @return el nombre como se puede guardar; vacío si no queda nada */
    static String clean(String name) {
        String clean = name.replaceAll("\\p{C}", " ").trim();
        // Sin partir por la mitad un emoji.
        return clean.codePointCount(0, clean.length()) <= LONGEST_NAME ? clean
                : clean.substring(0, clean.offsetByCodePoints(0, LONGEST_NAME)).trim();
    }

    static String write(Style style) {
        try {
            JSONObject values = new JSONObject();
            for (Prefs.Setting setting : Prefs.APPEARANCE) {
                Object value = Prefs.valueOf(setting, style.values());
                values.put(setting.key(), value instanceof Enum<?> option ? option.name() : value);
            }
            return new JSONObject().put(FORMAT, STYLE_FORMAT).put(NAME, style.name())
                    .put(VALUES, values).toString(2);
        } catch (JSONException e) {
            throw new IllegalStateException(e); // Solo falla con números que no lo son.
        }
    }

    /** @throws JSONException si no es un estilo; lo que no se conozca se deja pasar */
    static Style read(String json) throws JSONException {
        JSONObject file = new JSONObject(json);
        if (!STYLE_FORMAT.equals(file.optString(FORMAT))) throw new JSONException("not a style");
        String name = clean(file.getString(NAME));
        if (name.isEmpty()) throw new JSONException("no name");
        JSONObject from = file.getJSONObject(VALUES);
        Bundle values = new Bundle();
        Prefs.read(from, Prefs.APPEARANCE, values);
        if (values.isEmpty()) throw new JSONException("no values");
        return new Style(name, values);
    }
}
