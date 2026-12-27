package dev.sysuitweaks;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import org.json.JSONException;

import java.io.IOException;
import java.time.LocalDate;

/** La portada: todas las partes, con cómo está cada una. */
public final class SettingsActivity extends PageActivity {
    private final ActivityResultLauncher<String> saver = registerForActivityResult(
            new ActivityResultContracts.CreateDocument(TextFile.JSON), this::backUp);
    private final ActivityResultLauncher<String[]> opener = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(), this::askRestore);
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
        showList();
    }

    private void showList() {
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
        show(group, "status", R.drawable.ic_status, R.color.cyan_front, R.color.cyan_back);
        show(group, "controls", R.drawable.ic_controls, R.color.green_front, R.color.green_back);
        show(group, "panel", R.drawable.ic_panel, R.color.red_front, R.color.red_back);
        show(group, "volume", R.drawable.ic_volume, R.color.blue_front, R.color.blue_back);
        show(group, "back", R.drawable.ic_gesture, R.color.purple_front, R.color.purple_back);
        show(group, "power", R.drawable.ic_power, R.color.pink_front, R.color.pink_back);
        make.heading(list, R.string.group_home);
        group = make.group(list);
        show(group, "folders", R.drawable.ic_folders, R.color.blue_front, R.color.blue_back);
        show(group, "menu", R.drawable.ic_menu, R.color.green_front, R.color.green_back);
        show(group, "drawer", R.drawable.ic_drawer, R.color.orange_front, R.color.orange_back);
        show(group, "desk", R.drawable.ic_desk, R.color.purple_front, R.color.purple_back);
        show(group, "recents", R.drawable.ic_recents, R.color.cyan_front, R.color.cyan_back);
        make.heading(list, R.string.group_locked);
        group = make.group(list);
        show(group, "pill", R.drawable.ic_pill, R.color.pink_front, R.color.pink_back);
        show(group, "bubble", R.drawable.ic_bubble, R.color.purple_front, R.color.purple_back);
        show(group, "shortcuts", R.drawable.ic_shortcuts, R.color.orange_front, R.color.orange_back);
        show(group, "pin", R.drawable.ic_pin, R.color.blue_front, R.color.blue_back);
        show(group, "print", R.drawable.ic_print, R.color.green_front, R.color.green_back);
        make.heading(list, R.string.group_unlocking);
        group = make.group(list);
        show(group, "exit", R.drawable.ic_exit, R.color.green_front, R.color.green_back);
        show(group, "ripple", R.drawable.ic_ripple, R.color.blue_front, R.color.blue_back);
        show(group, "bouncer", R.drawable.ic_bouncer, R.color.cyan_front, R.color.cyan_back);
        make.heading(list, R.string.group_backup);
        group = make.group(list);
        make.action(group, getString(R.string.backup_save), () -> saver.launch(
                getString(R.string.backup_name, LocalDate.now().toString())));
        make.action(group, getString(R.string.backup_restore),
                () -> opener.launch(TextFile.LIKELY));
        make.note(list, getString(R.string.backup_help));
    }

    /** @param where null si el usuario se ha echado atrás */
    void backUp(Uri where) {
        if (where == null) return;
        try {
            TextFile.write(this, where, Backup.write(this));
            tell(R.string.backup_saved);
        } catch (IOException | RuntimeException e) {
            Log.w("SysuiTweaks", "Couldn't write the backup", e);
            tell(R.string.style_export_failed);
        }
    }

    void askRestore(Uri where) {
        if (where == null) return;
        try {
            Backup backup = Backup.read(TextFile.read(this, where, Backup.MOST_BYTES));
            new MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.backup_restore_title)
                    .setMessage(R.string.backup_restore_help)
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton(R.string.restore, (dialog, which) -> restore(backup))
                    .show();
        } catch (IOException | JSONException | RuntimeException e) {
            Log.w("SysuiTweaks", "Couldn't read the backup", e);
            tell(R.string.backup_restore_failed);
        }
    }

    private void restore(Backup backup) {
        backup.restore(this);
        showList();
        tell(R.string.backup_restored);
    }

    private void tell(int message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }

    @Override
    boolean needsHome() {
        return Prefs.usesHome(current());
    }

    @Override
    void onModuleActive() {
        footer.setText(getString(R.string.active, BuildConfig.VERSION_NAME));
    }

    private void show(LinearLayout group, String key, int icon, int front, int back) {
        Prefs.Section section = Prefs.section(key);
        make.link(group, icon, front, back, section.title(),
                section.summary(getResources(), current()),
                () -> open(key),
                section.isOn(current()), on -> {
                    turn(section, on);
                    return section.summary(getResources(), current());
                });
    }
}
