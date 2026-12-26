package dev.sysuitweaks;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputFilter;
import android.text.InputType;
import android.util.Log;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import org.json.JSONException;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Donde se elige un estilo, listo o propio, y se guarda, se exporta y se importa. Los archivos los
 * elige el usuario en la ventana de Android: no hace falta permiso.
 */
final class StylePicker {
    private static final String JSON = "application/json";

    private final PageActivity page;
    private final Runnable onPicked;
    private final ActivityResultLauncher<String> exporter;
    private final ActivityResultLauncher<String[]> importer;

    /**
     * Hay que crearlo en {@code onCreate}.
     *
     * @param onPicked se llama tras cambiar de estilo, o lo que se puede hacer con ellos
     */
    StylePicker(PageActivity page, Runnable onPicked) {
        this.page = page;
        this.onPicked = onPicked;
        exporter = page.registerForActivityResult(
                new ActivityResultContracts.CreateDocument(JSON), this::export);
        importer = page.registerForActivityResult(
                new ActivityResultContracts.OpenDocument(), this::importFrom);
    }

    /** @return el nombre del que está puesto, propio o listo */
    static String nameOfCurrent(PageActivity page) {
        Styles.Style own = Styles.current(page, page.current());
        return own != null ? own.name()
                : Prefs.section("style").summary(page.getResources(), page.current());
    }

    void show(LinearLayout parent) {
        Bundle now = page.current();
        List<Styles.Style> own = Styles.all(page);
        List<String> names = new ArrayList<>();
        int selected = -1;
        for (Prefs.Look look : Prefs.LOOKS) {
            if (look.isOn(now)) selected = names.size();
            names.add(page.getString(look.name()));
        }
        // Uno propio dice más que el listo del que salió: si están los dos, gana.
        Styles.Style current = Styles.current(page, now);
        for (Styles.Style style : own) {
            if (current != null && style.name().equals(current.name())) selected = names.size();
            names.add(style.name());
        }
        page.make.heading(parent, R.string.look);
        LinearLayout group = page.make.group(parent);
        page.make.chips(group, names.toArray(new String[0]), selected, false, which -> {
            var edit = page.prefs.edit();
            if (which < Prefs.LOOKS.size()) Prefs.LOOKS.get(which).put(edit);
            else own.get(which - Prefs.LOOKS.size()).put(edit);
            page.save(edit);
            onPicked.run();
        });
        if (current == null) {
            page.make.action(group, page.getString(R.string.style_save), this::askName);
        } else {
            page.make.action(group, page.getString(R.string.style_export, current.name()),
                    () -> exporter.launch(current.name() + ".json"));
            page.make.action(group, page.getString(R.string.style_delete, current.name()),
                    () -> confirmDelete(current.name()));
        }
        page.make.action(group, page.getString(R.string.style_import),
                // Según de dónde venga el archivo, Android no sabe que es JSON.
                () -> importer.launch(new String[] {JSON, "text/*", "application/octet-stream"}));
        page.make.note(parent, page.getString(R.string.look_help));
        page.make.link(page.make.group(parent), R.drawable.ic_moments, R.color.blue_front,
                R.color.blue_back, R.string.moments_title, MomentsActivity.summary(page),
                () -> page.startActivity(new Intent(page, MomentsActivity.class)), null, null);
    }

    private void askName() {
        EditText field = new EditText(page);
        field.setSingleLine();
        field.setHint(R.string.style_name);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        field.setFilters(new InputFilter[] {new InputFilter.LengthFilter(40)});
        FrameLayout frame = new FrameLayout(page);
        frame.setPadding(page.make.dp(20), page.make.dp(8), page.make.dp(20), 0);
        frame.addView(field);
        new MaterialAlertDialogBuilder(page)
                .setTitle(R.string.style_save_title)
                .setMessage(R.string.style_save_help)
                .setView(frame)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.save, (dialog, which) -> save(field.getText().toString()))
                .show();
        field.requestFocus();
    }

    void save(String typed) {
        String name = Styles.clean(typed);
        if (name.isEmpty()) {
            tell(R.string.style_no_name);
            return;
        }
        Styles.save(page, new Styles.Style(name, page.current()));
        SettingsProvider.notifyChanged(page); // Puede ser el de algún momento, que ha cambiado.
        onPicked.run();
    }

    private void confirmDelete(String name) {
        new MaterialAlertDialogBuilder(page)
                .setTitle(page.getString(R.string.style_delete_title, name))
                .setMessage(R.string.style_delete_help)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.delete, (dialog, which) -> delete(name))
                .show();
    }

    void delete(String name) {
        Styles.delete(page, name);
        var edit = page.prefs.edit();
        Moments.forget(page.prefs, edit, name);
        page.save(edit);
        onPicked.run();
    }

    /** @param where null si el usuario se ha echado atrás */
    void export(Uri where) {
        Styles.Style style = Styles.current(page, page.current());
        if (where == null || style == null) return;
        try (OutputStream out = Objects.requireNonNull(
                page.getContentResolver().openOutputStream(where, "wt"))) {
            out.write(Styles.write(style).getBytes(StandardCharsets.UTF_8));
            tell(R.string.style_exported);
        } catch (IOException | RuntimeException e) {
            Log.w("SysuiTweaks", "Couldn't export the style", e);
            tell(R.string.style_export_failed);
        }
    }

    /** Lo guarda y lo pone. */
    void importFrom(Uri where) {
        if (where == null) return;
        try (InputStream in = Objects.requireNonNull(
                page.getContentResolver().openInputStream(where))) {
            byte[] bytes = in.readNBytes(Styles.MOST_BYTES + 1);
            if (bytes.length > Styles.MOST_BYTES) throw new JSONException("too large");
            Styles.Style found = Styles.read(new String(bytes, StandardCharsets.UTF_8));
            Styles.Style style = new Styles.Style(
                    Styles.free(page, found.name()), found.values());
            Styles.save(page, style);
            var edit = page.prefs.edit();
            style.put(edit);
            page.save(edit);
            onPicked.run();
        } catch (IOException | JSONException | RuntimeException e) {
            Log.w("SysuiTweaks", "Couldn't import the style", e);
            tell(R.string.style_import_failed);
        }
    }

    private void tell(int message) {
        Toast.makeText(page, message, Toast.LENGTH_LONG).show();
    }
}
