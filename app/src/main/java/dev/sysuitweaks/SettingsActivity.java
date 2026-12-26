package dev.sysuitweaks;

import android.content.Intent;
import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.TextView;

/** La portada: todas las partes, con cómo está cada una. */
public final class SettingsActivity extends PageActivity {
    private LinearLayout list;
    private TextView footer;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        column.addView(list, Controls.wide());
        footer = make.note(column, "");
    }

    /** Se rehace siempre: lo que enseña ha podido cambiar en otra página. */
    @Override
    protected void onResume() {
        super.onResume();
        list.removeAllViews();
        LinearLayout group = make.group(list);
        make.link(group, R.drawable.ic_style, R.color.yellow_front, R.color.yellow_back,
                R.string.style, StylePicker.nameOfCurrent(this), () -> open("style"), null, null);
        make.link(group, R.drawable.ic_apps, R.color.red_front, R.color.red_back,
                R.string.apps_title, AppsActivity.summary(this),
                () -> startActivity(new Intent(this, AppsActivity.class)), null, null);
        make.heading(list, R.string.group_unlocked);
        group = make.group(list);
        show(group, "island", R.drawable.ic_island, R.color.orange_front, R.color.orange_back);
        show(group, "volume", R.drawable.ic_volume, R.color.blue_front, R.color.blue_back);
        make.heading(list, R.string.group_locked);
        group = make.group(list);
        show(group, "pill", R.drawable.ic_pill, R.color.pink_front, R.color.pink_back);
        show(group, "bubble", R.drawable.ic_bubble, R.color.purple_front, R.color.purple_back);
        make.heading(list, R.string.group_unlocking);
        group = make.group(list);
        show(group, "exit", R.drawable.ic_exit, R.color.green_front, R.color.green_back);
        show(group, "ripple", R.drawable.ic_ripple, R.color.blue_front, R.color.blue_back);
        show(group, "bouncer", R.drawable.ic_bouncer, R.color.cyan_front, R.color.cyan_back);
    }

    @Override
    void onModuleActive() {
        footer.setText(getString(R.string.active, BuildConfig.VERSION_NAME));
    }

    private void show(LinearLayout group, String key, int icon, int front, int back) {
        Prefs.Section section = Prefs.section(key);
        Prefs.BoolPref main = section.main();
        make.link(group, icon, front, back, section.title(),
                section.summary(getResources(), current()),
                () -> open(key),
                main == null ? null : main.get(current()), on -> turn(main, on));
    }
}
