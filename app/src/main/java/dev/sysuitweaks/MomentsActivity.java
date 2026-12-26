package dev.sysuitweaks;

import android.os.Bundle;
import android.text.format.DateFormat;
import android.widget.LinearLayout;

import com.google.android.material.timepicker.MaterialTimePicker;
import com.google.android.material.timepicker.TimeFormat;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.stream.Collectors;

/** Qué estilo se pone solo de noche, y con cada modo de Android. */
public final class MomentsActivity extends PageActivity {
    private LinearLayout list;

    @Override
    protected void onCreate(Bundle state) {
        setTitle(R.string.moments_title);
        super.onCreate(state);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        column.addView(list, Controls.wide());
        // Si se gira el móvil con el reloj abierto, sigue abierto, pero ya no avisa a nadie.
        for (Prefs.IntPref pref : List.of(Moments.NIGHT_FROM, Moments.NIGHT_TO)) {
            if (getSupportFragmentManager().findFragmentByTag(pref.key())
                    instanceof MaterialTimePicker picker) listen(picker, pref);
        }
        show();
    }

    /** Con la respuesta de SystemUI llegan los modos que hay, y cuál manda ahora. */
    @Override
    void onModuleActive() {
        show();
    }

    private void show() {
        list.removeAllViews();
        Bundle now = current();
        List<Moments.Choice> styles = Moments.choices(this);
        String ruling = ruling(this);
        if (ruling != null) {
            LinearLayout group = make.group(list, Controls.HIGHLIGHT);
            LinearLayout inside = new LinearLayout(this);
            inside.setPadding(0, make.dp(16), 0, make.dp(4));
            group.addView(inside, Controls.wide());
            make.note(inside, ruling).setTextColor(make.color(Controls.ON_HIGHLIGHT));
        }
        make.note(list, getString(R.string.moments_help));
        LinearLayout night = make.group(list);
        choice(night, getString(R.string.moment_night), Moments.NIGHT, styles, now);
        if (Moments.chosen(styles, now, Moments.NIGHT) != 0) {
            Moments.NightBy by = Moments.NIGHT_BY.get(now);
            make.choice(night, getString(Moments.NIGHT_BY.label()),
                    getResources().getStringArray(Moments.NIGHT_BY.names()), by.ordinal(), which -> {
                save(prefs.edit().putString(Moments.NIGHT_BY.key(),
                        Moments.NightBy.values()[which].name()));
                show();
            });
            if (by == Moments.NightBy.HOURS) {
                hour(night, Moments.NIGHT_FROM, now);
                hour(night, Moments.NIGHT_TO, now);
            }
        }
        if (SettingsProvider.modes.isEmpty()) return;
        make.heading(list, R.string.moment_modes);
        LinearLayout modes = make.group(list);
        for (Moments.Mode mode : SettingsProvider.modes) {
            choice(modes, mode.name(), mode.moment(), styles, now);
        }
        make.note(list, getString(R.string.moment_modes_help));
    }

    private void choice(LinearLayout group, String title, String moment, List<Moments.Choice> styles,
            Bundle now) {
        make.choice(group, title,
                styles.stream().map(Moments.Choice::name).toArray(String[]::new),
                Moments.chosen(styles, now, moment), which -> {
            var edit = prefs.edit();
            Moments.put(edit, moment, styles.get(which));
            save(edit);
            show();
        });
    }

    private void hour(LinearLayout group, Prefs.IntPref pref, Bundle now) {
        int minutes = pref.get(now);
        Calendar time = Calendar.getInstance();
        time.set(Calendar.HOUR_OF_DAY, minutes / 60);
        time.set(Calendar.MINUTE, minutes % 60);
        make.value(group, getString(pref.label()),
                DateFormat.getTimeFormat(this).format(time.getTime()), () -> {
            MaterialTimePicker picker = new MaterialTimePicker.Builder()
                    .setTitleText(pref.label())
                    .setTimeFormat(DateFormat.is24HourFormat(this)
                            ? TimeFormat.CLOCK_24H : TimeFormat.CLOCK_12H)
                    .setHour(minutes / 60).setMinute(minutes % 60).build();
            listen(picker, pref);
            picker.show(getSupportFragmentManager(), pref.key());
        });
    }

    private void listen(MaterialTimePicker picker, Prefs.IntPref pref) {
        picker.addOnPositiveButtonClickListener(
                v -> setHour(pref, 60 * picker.getHour() + picker.getMinute()));
    }

    void setHour(Prefs.IntPref pref, int minutes) {
        save(prefs.edit().putInt(pref.key(), minutes));
        show();
    }

    /** @return qué estilo está puesto ahora y por qué, o null si es el del usuario */
    static String ruling(PageActivity page) {
        Bundle now = page.current();
        List<Moments.Choice> styles = Moments.choices(page);
        for (String moment : Moments.now(now, SettingsProvider.modes, page)) {
            int chosen = Moments.chosen(styles, now, moment);
            if (chosen != 0) {
                return page.getString(R.string.moment_now, name(page, moment),
                        styles.get(chosen).name());
            }
        }
        return null;
    }

    private static String name(PageActivity page, String moment) {
        for (Moments.Mode mode : SettingsProvider.modes) {
            if (mode.moment().equals(moment)) return mode.name();
        }
        return page.getString(R.string.moment_night);
    }

    /** @return qué manda ahora o, si nada, cuándo cambia */
    static String summary(PageActivity page) {
        String ruling = ruling(page);
        if (ruling != null) return ruling;
        Bundle now = page.current();
        List<Moments.Choice> styles = Moments.choices(page);
        List<String> moments = new ArrayList<>(List.of(Moments.NIGHT));
        SettingsProvider.modes.forEach(mode -> moments.add(mode.moment()));
        String when = moments.stream().filter(one -> Moments.chosen(styles, now, one) != 0)
                .map(one -> name(page, one)).collect(Collectors.joining(", "));
        return when.isEmpty() ? page.getString(R.string.moments_none) : when;
    }
}
