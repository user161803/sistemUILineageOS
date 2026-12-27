package dev.sysuitweaks;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.os.Bundle;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * El estilo que toca en cada momento: de noche, o con un modo de Android puesto. La app guarda cuál es y
 * manda sus valores junto a los ajustes; SystemUI los pone encima mientras dure.
 */
public final class Moments {
    /** Cuándo es de noche. */
    public enum NightBy { HOURS, DARK_THEME }

    public static final String NIGHT = "night";
    public static final Prefs.EnumPref<NightBy> NIGHT_BY = new Prefs.EnumPref<>(
            "night_by", R.string.night_by, R.array.night_by_names, NightBy.HOURS);
    /** En minutos desde medianoche. */
    public static final Prefs.IntPref NIGHT_FROM =
            new Prefs.IntPref("night_from", R.string.night_from, 22 * 60, 0, 24 * 60 - 1, 1);
    public static final Prefs.IntPref NIGHT_TO =
            new Prefs.IntPref("night_to", R.string.night_to, 7 * 60, 0, 24 * 60 - 1, 1);
    /** Lo que guarda la app: qué estilo es. */
    private static final String CHOSEN = "auto:";
    /** Lo que recibe SystemUI: sus valores. */
    private static final String VALUES = "auto_values:";
    private static final String LOOK = "look:";
    private static final String OWN = "own:";

    /**
     * @param id el que le da Android
     * @param on si está puesto
     */
    public record Mode(String id, String name, boolean on) {
        public String moment() {
            return "mode:" + id;
        }
    }

    /** @param key con la que se guarda, o "" si no cambia nada */
    record Choice(String key, String name) {}

    private Moments() {}

    /**
     * @param modes en el orden en que mandan
     * @return los momentos que se dan, de más a menos importante: un modo dice más que la hora
     */
    public static List<String> now(Bundle settings, List<Mode> modes, Context context) {
        List<String> now = new ArrayList<>();
        for (Mode mode : modes) if (mode.on()) now.add(mode.moment());
        boolean dark = (context.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        LocalTime time = LocalTime.now();
        if (isNight(settings, dark, 60 * time.getHour() + time.getMinute())) now.add(NIGHT);
        return now;
    }

    static boolean isNight(Bundle settings, boolean dark, int minute) {
        if (NIGHT_BY.get(settings) == NightBy.DARK_THEME) return dark;
        int from = NIGHT_FROM.get(settings);
        int to = NIGHT_TO.get(settings);
        // Lo normal es que pase por medianoche.
        return from < to ? minute >= from && minute < to : minute >= from || minute < to;
    }

    /**
     * @param now los momentos que se dan, de más a menos importante
     * @return el que manda, o null si ninguno tiene estilo
     */
    public static String ruling(Bundle settings, List<String> now) {
        return now.stream().filter(one -> hasStyle(settings, one)).findFirst().orElse(null);
    }

    public static boolean hasStyle(Bundle settings, String moment) {
        return settings.containsKey(VALUES + moment);
    }

    /** @param moment o null */
    public static Bundle apply(Bundle settings, String moment) {
        if (moment == null) return settings;
        Bundle all = new Bundle(settings);
        all.putAll(settings.getBundle(VALUES + moment));
        return all;
    }

    /** Añade a los ajustes los valores de los estilos que se vayan a necesitar. */
    static void addValues(Context context, Bundle settings) {
        for (String key : List.copyOf(settings.keySet())) {
            if (!key.startsWith(CHOSEN)) continue;
            Bundle values = values(context, settings.getString(key));
            if (values != null) {
                settings.putBundle(VALUES + key.substring(CHOSEN.length()), values);
            }
        }
    }

    /** @return null si ya no existe */
    private static Bundle values(Context context, String key) {
        for (Prefs.Look look : Prefs.LOOKS) if (key.equals(LOOK + look.key())) return look.all();
        for (Styles.Style own : Styles.all(context)) if (key.equals(OWN + own.name())) return own.all();
        return null;
    }

    /** Todos los estilos que se pueden poner; el primero es ninguno. */
    static List<Choice> choices(Context context) {
        List<Choice> all = new ArrayList<>();
        all.add(new Choice("", context.getString(R.string.moment_none)));
        for (Prefs.Look look : Prefs.LOOKS) {
            all.add(new Choice(LOOK + look.key(), context.getString(look.name())));
        }
        for (Styles.Style own : Styles.all(context)) all.add(new Choice(OWN + own.name(), own.name()));
        return all;
    }

    /** @return cuál de {@link #choices} tiene; 0 también si era uno que ya no existe */
    static int chosen(List<Choice> choices, Bundle settings, String moment) {
        String key = settings.getString(CHOSEN + moment, "");
        for (int i = 0; i < choices.size(); i++) if (choices.get(i).key().equals(key)) return i;
        return 0;
    }

    static void put(SharedPreferences.Editor edit, String moment, Choice choice) {
        if (choice.key().isEmpty()) edit.remove(CHOSEN + moment);
        else edit.putString(CHOSEN + moment, choice.key());
    }

    /** @return el estilo de cada momento que lo tenga, con las claves de {@link Choice} */
    static Map<String, String> chosen(Bundle settings) {
        Map<String, String> all = new HashMap<>();
        for (String key : settings.keySet()) {
            if (key.startsWith(CHOSEN)) {
                all.put(key.substring(CHOSEN.length()), settings.getString(key));
            }
        }
        return all;
    }

    /** Deja solo estos; los de estilos que no existan se descartan. */
    static void replace(Context context, SharedPreferences prefs, SharedPreferences.Editor edit,
            Map<String, String> chosen) {
        for (String key : prefs.getAll().keySet()) if (key.startsWith(CHOSEN)) edit.remove(key);
        for (Choice choice : choices(context)) {
            chosen.forEach((moment, key) -> {
                if (choice.key().equals(key)) put(edit, moment, choice);
            });
        }
    }

    /** Al borrar un estilo propio. */
    static void forget(SharedPreferences prefs, SharedPreferences.Editor edit, String own) {
        prefs.getAll().forEach((key, value) -> {
            if (key.startsWith(CHOSEN) && (OWN + own).equals(value)) edit.remove(key);
        });
    }
}
