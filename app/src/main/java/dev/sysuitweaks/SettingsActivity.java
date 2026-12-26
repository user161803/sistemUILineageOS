package dev.sysuitweaks;

import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Insets;
import android.os.Bundle;
import android.transition.TransitionManager;
import android.view.Gravity;
import android.view.MenuItem;
import android.view.View;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.tabs.TabLayout;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.UUID;

public final class SettingsActivity extends AppCompatActivity {
    private static final long ANSWER_TIMEOUT_MS = 2000;
    private static final long RESTART_TIMEOUT_MS = 20000;
    private static final int SLOWDOWN = 5;
    /** La vista previa ocupa esta parte del alto, sin pasarse. */
    private static final float PREVIEW_PART = 0.4f;
    private static final int PREVIEW_MOST_DP = 380;

    private SharedPreferences prefs;
    private Controls make;
    private PreviewView preview;
    private MaterialToolbar toolbar;
    private MenuItem slowItem;
    private TabLayout tabs;
    private LinearLayout column;
    private LinearLayout sections;
    private LinearLayout rows;
    private LinearLayout advancedRows;
    private View moreCard;
    /** Aviso de que algo no va; null si no hay ninguno. */
    private View warning;
    /** Muestra del color personalizado; null si no está a la vista. */
    private View swatch;
    /** Versión del módulo cargada en SystemUI; 0 si no se sabe. */
    private int loadedVersion;
    private List<Prefs.Row> shownRows = List.of();
    private boolean slow;
    private boolean advanced;
    private final Runnable noAnswer = () -> showWarning(R.string.inactive);

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = SettingsProvider.prefs(this);
        make = new Controls(this);
        slow = state != null && state.getBoolean("slow");
        advanced = state != null && state.getBoolean("advanced");

        boolean sideways = getResources().getConfiguration().orientation
                == Configuration.ORIENTATION_LANDSCAPE;
        LinearLayout stage = new LinearLayout(this);
        stage.setOrientation(LinearLayout.VERTICAL);
        stage.addView(toolbar(), Controls.wide());
        stage.addView(preview(sideways), Controls.wide());

        column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(make.dp(16), make.dp(12), make.dp(16), 0);
        sections = new LinearLayout(this);
        sections.setOrientation(LinearLayout.VERTICAL);
        column.addView(sections, Controls.wide());
        ScrollView scroll = new ScrollView(this);
        scroll.addView(column);
        scroll.setClipToPadding(false);
        tabs = tabs(state == null ? 0 : state.getInt("tab"));
        LinearLayout settings = new LinearLayout(this);
        settings.setOrientation(LinearLayout.VERTICAL);
        settings.addView(tabs, Controls.wide());
        settings.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(sideways ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        root.setBackgroundColor(make.color(com.google.android.material.R.attr.colorSurface));
        root.addView(stage, sideways ? half() : Controls.wide());
        root.addView(settings, sideways ? half() : new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            Insets bars = insets.getInsets(
                    WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            view.setPadding(bars.left, bars.top, bars.right, 0);
            // La lista pasa por debajo de la barra de gestos.
            scroll.setPadding(0, 0, 0, bars.bottom + make.dp(12));
            return WindowInsets.CONSUMED;
        });
        setContentView(root);
        showSection();
        if (section().style() == null) play(); // Es una imagen fija: se enseña ya.
    }

    private static LinearLayout.LayoutParams half() {
        return new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f);
    }

    private View toolbar() {
        toolbar = new MaterialToolbar(this);
        toolbar.setTitle(R.string.app_name);
        toolbar.setSubtitle(R.string.checking_short);
        toolbar.getMenu().add(R.string.restart).setOnMenuItemClickListener(item -> {
            restartSystemUi();
            return true;
        });
        slowItem = toolbar.getMenu().add(R.string.slow).setCheckable(true).setChecked(slow);
        slowItem.setOnMenuItemClickListener(item -> {
            slow = !slow;
            item.setChecked(slow);
            play();
            return true;
        });
        toolbar.getMenu().add(R.string.reset).setOnMenuItemClickListener(item -> {
            reset();
            return true;
        });
        return toolbar;
    }

    private View preview(boolean sideways) {
        float screen = getResources().getConfiguration().screenHeightDp;
        float height = Math.min(PREVIEW_MOST_DP, screen * (sideways ? 0.6f : PREVIEW_PART));
        float zoom = height / PreviewView.HEIGHT_DP;
        preview = new PreviewView(this, zoom);
        preview.setWallpaper(SettingsProvider.wallpaper);
        preview.setContentDescription(getString(R.string.play));
        preview.setOnClickListener(v -> play());
        FrameLayout frame = new FrameLayout(this);
        frame.addView(preview, new FrameLayout.LayoutParams(
                make.dp(Math.round(PreviewView.WIDTH_DP * zoom)), make.dp(Math.round(height)),
                Gravity.CENTER_HORIZONTAL));
        frame.setPadding(0, make.dp(4), 0, make.dp(12));
        return frame;
    }

    private TabLayout tabs(int selected) {
        TabLayout tabs = new TabLayout(this);
        tabs.setTabMode(TabLayout.MODE_SCROLLABLE);
        tabs.setBackgroundColor(0);
        for (int i = 0; i < Prefs.SECTIONS.size(); i++) {
            tabs.addTab(tabs.newTab().setText(Prefs.SECTIONS.get(i).title()), i == selected);
        }
        tabs.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override
            public void onTabSelected(TabLayout.Tab tab) {
                showSection();
                play();
            }

            @Override
            public void onTabUnselected(TabLayout.Tab tab) {}

            @Override
            public void onTabReselected(TabLayout.Tab tab) {
                play();
            }
        });
        // Hasta que se mide no se sabe dónde queda la elegida.
        tabs.post(() -> tabs.setScrollPosition(tabs.getSelectedTabPosition(), 0f, true));
        return tabs;
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("tab", tabs.getSelectedTabPosition());
        out.putBoolean("slow", slow);
        out.putBoolean("advanced", advanced);
    }

    /** Pide a SystemUI que relea los ajustes: si lo hace, el módulo funciona de verdad. */
    @Override
    protected void onResume() {
        super.onResume();
        SettingsProvider.onSystemUiRead = version -> {
            toolbar.removeCallbacks(noAnswer);
            loadedVersion = version;
            if (version != BuildConfig.VERSION_CODE) {
                showWarning(R.string.outdated);
                return;
            }
            hideWarning();
            toolbar.setSubtitle(R.string.active_short);
        };
        SettingsProvider.onWallpaper = () -> {
            preview.setWallpaper(SettingsProvider.wallpaper);
            play();
        };
        toolbar.postDelayed(noAnswer, ANSWER_TIMEOUT_MS);
        // De paso, el fondo de pantalla: puede haber cambiado.
        save(prefs.edit().putString(SettingsProvider.WALLPAPER_REQUEST, "1"));
    }

    @Override
    protected void onPause() {
        super.onPause();
        SettingsProvider.onSystemUiRead = null;
        SettingsProvider.onWallpaper = null;
        toolbar.removeCallbacks(noAnswer);
    }

    /**
     * Carga la versión nueva del módulo sin reiniciar el móvil. Lo hace el propio módulo; si el
     * que está cargado no sabe o no hay ninguno, se recurre a root.
     */
    private void restartSystemUi() {
        toolbar.removeCallbacks(noAnswer);
        showWarning(R.string.restarting);
        if (loadedVersion >= SettingsProvider.FIRST_RESTARTABLE) {
            loadedVersion = 0;
            save(prefs.edit().putString(SettingsProvider.RESTART_REQUEST,
                    UUID.randomUUID().toString()));
            toolbar.postDelayed(noAnswer, RESTART_TIMEOUT_MS);
            return;
        }
        new Thread(() -> {
            boolean done = killWithRoot();
            runOnUiThread(() -> {
                if (!done) showWarning(R.string.no_root);
                else if (SettingsProvider.onSystemUiRead != null) {
                    toolbar.postDelayed(noAnswer, RESTART_TIMEOUT_MS);
                }
            });
        }).start();
    }

    /** Puede tardar: el gestor de root pregunta al usuario. */
    private static boolean killWithRoot() {
        try {
            return new ProcessBuilder("su", "-c", "kill $(pidof com.android.systemui)")
                    .redirectErrorStream(true)
                    .redirectOutput(new File("/dev/null"))
                    .start().waitFor() == 0;
        } catch (IOException | InterruptedException e) {
            return false; // Sin root, o el gestor lo oculta a esta app.
        }
    }

    private void showWarning(int message) {
        hideWarning();
        toolbar.setSubtitle(null);
        boolean busy = message == R.string.restarting;
        LinearLayout card = make.card(column, busy ? Controls.HIGHLIGHT : Controls.WARNING);
        make.note(card, message).setTextColor(make.color(
                busy ? Controls.ON_HIGHLIGHT : Controls.ON_WARNING));
        if (!busy) {
            MaterialButton restart = new MaterialButton(this);
            restart.setText(R.string.restart);
            restart.setOnClickListener(v -> restartSystemUi());
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            params.leftMargin = params.rightMargin = make.dp(20);
            card.addView(restart, params);
        }
        warning = (View) card.getParent();
        // Lo primero de todo.
        column.removeView(warning);
        column.addView(warning, 0);
    }

    private void hideWarning() {
        if (warning != null) column.removeView(warning);
        warning = null;
    }

    private void save(SharedPreferences.Editor edit) {
        edit.apply();
        SettingsProvider.notifyChanged(this);
    }

    private Bundle current() {
        return Prefs.toBundle(prefs);
    }

    private Prefs.Section section() {
        return Prefs.SECTIONS.get(tabs.getSelectedTabPosition());
    }

    private void play() {
        preview.play(section(), current(), slow ? SLOWDOWN : 1);
    }

    /** Vuelve a los valores de serie de la pestaña que se ve. */
    private void reset() {
        SharedPreferences.Editor edit = prefs.edit();
        if (section().style() != null) edit.remove(section().style().key());
        for (Prefs.Row row : section().rows()) edit.remove(row.setting().key());
        save(edit);
        showSection();
        play();
    }

    private void showSection() {
        sections.removeAllViews();
        Prefs.Section section = section();
        if (section.style() != null) {
            LinearLayout card = make.card(sections, Controls.CARD);
            Prefs.EnumPref<?> style = section.style();
            make.chips(card, getResources().getStringArray(style.names()),
                    style.get(current()).ordinal(), true, which -> put(style, which));
        }
        rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);
        sections.addView(rows, Controls.wide());
        LinearLayout more = make.card(sections, Controls.CARD);
        moreCard = (View) more.getParent();
        make.toggle(more, R.string.advanced, advanced, on -> {
            advanced = on;
            showRows();
        });
        advancedRows = new LinearLayout(this);
        advancedRows.setOrientation(LinearLayout.VERTICAL);
        more.addView(advancedRows, Controls.wide());
        showRows();
    }

    private void turn(Prefs.BoolPref pref, boolean on) {
        save(prefs.edit().putInt(pref.key(), on ? 1 : 0));
        refresh();
    }

    private void put(Prefs.EnumPref<?> pref, int which) {
        save(prefs.edit().putString(pref.key(), pref.values()[which].name()));
        refresh();
    }

    private List<Prefs.Row> visibleRows() {
        Bundle now = current();
        return section().rows().stream()
                .filter(row -> row.when().test(now) && (advanced || !row.advanced())).toList();
    }

    /** Tras un cambio, rehace los controles solo si ahora hacen falta otros. */
    private void refresh() {
        if (!visibleRows().equals(shownRows)) {
            TransitionManager.beginDelayedTransition(sections);
            showRows();
        }
        play();
    }

    /** Muestra solo los controles que influyen en lo elegido. */
    private void showRows() {
        rows.removeAllViews();
        advancedRows.removeAllViews();
        swatch = null;
        shownRows = visibleRows();
        Bundle now = current();
        moreCard.setVisibility(section().rows().stream().anyMatch(
                row -> row.advanced() && row.when().test(now)) ? View.VISIBLE : View.GONE);
        LinearLayout basic = null;
        for (int i = 0; i < shownRows.size(); i++) {
            Prefs.Row row = shownRows.get(i);
            // El interruptor principal de la píldora, la burbuja y la isla va aparte.
            if (i == 0 && section().style() == null) {
                Prefs.BoolPref main = (Prefs.BoolPref) row.setting();
                make.mainToggle(make.card(rows, Controls.HIGHLIGHT), main.label(), main.get(now),
                        on -> turn(main, on));
                if (section().title() == R.string.pill_title && shownRows.size() > 1) looks();
            } else if (row.advanced()) {
                show(advancedRows, row.setting());
            } else {
                if (basic == null) basic = make.card(rows, Controls.CARD);
                show(basic, row.setting());
            }
        }
    }

    /** Los estilos listos. Retocar cualquiera de sus ajustes los deja sin marcar. */
    private void looks() {
        LinearLayout card = make.card(rows, Controls.CARD);
        make.note(card, R.string.look_help);
        Bundle now = current();
        int selected = -1;
        String[] names = new String[Prefs.LOOKS.size()];
        for (int i = 0; i < names.length; i++) {
            names[i] = getString(Prefs.LOOKS.get(i).name());
            if (Prefs.LOOKS.get(i).isOn(now)) selected = i;
        }
        make.chips(card, names, selected, false, which -> {
            SharedPreferences.Editor edit = prefs.edit();
            Prefs.LOOKS.get(which).put(edit);
            save(edit);
            showRows();
            play();
        });
    }

    private void show(LinearLayout parent, Prefs.Setting setting) {
        Bundle now = current();
        if (setting == Prefs.RIPPLE_HUE) swatch(parent);
        if (setting instanceof Prefs.BoolPref pref) {
            make.toggle(parent, pref.label(), pref.get(now), on -> turn(pref, on));
        } else if (setting instanceof Prefs.EnumPref<?> pref) {
            make.choice(parent, pref.label(), getResources().getStringArray(pref.names()),
                    pref.get(now).ordinal(), which -> put(pref, which));
        } else if (setting instanceof Prefs.IntPref pref) {
            make.slider(parent, pref, pref.get(now), value -> {
                save(prefs.edit().putInt(pref.key(), value));
                if (swatch != null) swatch.setBackgroundColor(Prefs.customColor(current()));
            }, this::refresh);
        }
    }

    private void swatch(LinearLayout parent) {
        swatch = new View(this);
        swatch.setBackgroundColor(Prefs.customColor(current()));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, make.dp(32));
        params.topMargin = make.dp(8);
        params.leftMargin = params.rightMargin = make.dp(20);
        parent.addView(swatch, params);
    }
}
