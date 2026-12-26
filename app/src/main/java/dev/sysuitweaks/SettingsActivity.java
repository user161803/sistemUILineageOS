package dev.sysuitweaks;

import android.app.Activity;
import android.content.SharedPreferences;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

public final class SettingsActivity extends Activity {
    private static final long ANSWER_TIMEOUT_MS = 2000;
    private static final long RESTART_TIMEOUT_MS = 20000;
    private static final int SLOWDOWN = 5;
    /** En el orden de Prefs.SECTIONS. */
    private static final int[] TABS = {R.id.tab_exit, R.id.tab_ripple, R.id.tab_bouncer,
            R.id.tab_pill, R.id.tab_bubble, R.id.tab_island};

    private SharedPreferences prefs;
    private PreviewView preview;
    private LinearLayout content;
    private LinearLayout controls;
    private LinearLayout rows;
    private LinearLayout advancedRows;
    private RadioGroup tabs;
    private TextView status;
    /** Muestra del color personalizado; null si no está a la vista. */
    private View swatch;
    /** Versión del módulo cargada en SystemUI; 0 si no se sabe. */
    private int loadedVersion;
    private List<Prefs.Row> shownRows = List.of();
    private boolean slow;
    private boolean advanced;
    private final Runnable noAnswer = () -> showStatus(R.string.inactive, true);

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = SettingsProvider.prefs(this);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            Insets bars = insets.getInsets(
                    WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return WindowInsets.CONSUMED;
        });

        preview = new PreviewView(this);
        LinearLayout.LayoutParams previewParams = new LinearLayout.LayoutParams(dp(170), dp(260));
        previewParams.gravity = Gravity.CENTER_HORIZONTAL;
        previewParams.topMargin = previewParams.bottomMargin = dp(16);
        root.addView(preview, previewParams);

        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(24), 0, dp(24), dp(24));
        ScrollView scroll = new ScrollView(this);
        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        status = text(content, getString(R.string.checking));
        LinearLayout restart = new LinearLayout(this);
        button(restart, R.string.restart, this::restartSystemUi);
        content.addView(restart);

        tabs = new RadioGroup(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < Prefs.SECTIONS.size(); i++) {
            RadioButton tab = new RadioButton(this);
            tab.setId(TABS[i]);
            tab.setText(Prefs.SECTIONS.get(i).title());
            tab.setMinimumHeight(dp(48));
            tab.setPadding(tab.getPaddingLeft(), 0, dp(6), 0);
            tabs.addView(tab);
        }
        // Con letra grande no caben todas a lo ancho.
        HorizontalScrollView tabScroll = new HorizontalScrollView(this);
        tabScroll.setHorizontalScrollBarEnabled(false);
        tabScroll.addView(tabs);
        content.addView(tabScroll);
        controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.VERTICAL);
        content.addView(controls);
        setContentView(root);

        slow = state != null && state.getBoolean("slow");
        advanced = state != null && state.getBoolean("advanced");
        tabs.check(TABS[state == null ? 0 : state.getInt("tab")]);
        tabs.setOnCheckedChangeListener((group, id) -> {
            showSection();
            play();
        });
        showSection();
        if (section().style() == null) play(); // Es una imagen fija: se enseña ya.
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("tab", tab());
        out.putBoolean("slow", slow);
        out.putBoolean("advanced", advanced);
    }

    /** Pide a SystemUI que relea los ajustes: si lo hace, el módulo funciona de verdad. */
    @Override
    protected void onResume() {
        super.onResume();
        SettingsProvider.onSystemUiRead = version -> {
            status.removeCallbacks(noAnswer);
            loadedVersion = version;
            boolean outdated = version != BuildConfig.VERSION_CODE;
            showStatus(outdated ? R.string.outdated : R.string.active, outdated);
        };
        status.postDelayed(noAnswer, ANSWER_TIMEOUT_MS);
        SettingsProvider.notifyChanged(this);
    }

    @Override
    protected void onPause() {
        super.onPause();
        SettingsProvider.onSystemUiRead = null;
        status.removeCallbacks(noAnswer);
    }

    /**
     * Carga la versión nueva del módulo sin reiniciar el móvil. Lo hace el propio módulo; si el
     * que está cargado no sabe o no hay ninguno, se recurre a root.
     */
    private void restartSystemUi() {
        status.removeCallbacks(noAnswer);
        showStatus(R.string.restarting, false);
        if (loadedVersion >= SettingsProvider.FIRST_RESTARTABLE) {
            loadedVersion = 0;
            save(prefs.edit().putString(SettingsProvider.RESTART_REQUEST,
                    UUID.randomUUID().toString()));
            status.postDelayed(noAnswer, RESTART_TIMEOUT_MS);
            return;
        }
        new Thread(() -> {
            boolean done = killWithRoot();
            runOnUiThread(() -> {
                if (!done) showStatus(R.string.no_root, true);
                else if (SettingsProvider.onSystemUiRead != null) {
                    status.postDelayed(noAnswer, RESTART_TIMEOUT_MS);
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

    private void showStatus(int message, boolean warning) {
        status.setText(message);
        status.setTypeface(null, warning ? Typeface.BOLD : Typeface.NORMAL);
    }

    private void save(SharedPreferences.Editor edit) {
        edit.apply();
        SettingsProvider.notifyChanged(this);
    }

    private Bundle current() {
        return Prefs.toBundle(prefs);
    }

    private Prefs.Section section() {
        return Prefs.SECTIONS.get(tab());
    }

    private int tab() {
        return tabs.indexOfChild(tabs.findViewById(tabs.getCheckedRadioButtonId()));
    }

    private void play() {
        preview.play(section(), current(), slow ? SLOWDOWN : 1);
    }

    private void showSection() {
        controls.removeAllViews();
        Prefs.Section section = section();
        if (section.style() != null) choice(controls, section.style());

        LinearLayout buttons = new LinearLayout(this);
        if (section.style() != null) button(buttons, R.string.play, this::play);
        button(buttons, R.string.reset, () -> {
            SharedPreferences.Editor edit = prefs.edit();
            if (section.style() != null) edit.remove(section.style().key());
            for (Prefs.Row row : section.rows()) edit.remove(row.setting().key());
            save(edit);
            showSection();
            play();
        });
        controls.addView(buttons);
        if (section.style() != null) {
            toggle(controls, R.string.slow, slow, on -> {
                slow = on;
                play();
            });
        }

        rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);
        controls.addView(rows);
        toggle(controls, R.string.advanced, advanced, on -> {
            advanced = on;
            showRows();
        });
        advancedRows = new LinearLayout(this);
        advancedRows.setOrientation(LinearLayout.VERTICAL);
        controls.addView(advancedRows);
        showRows();
    }

    private List<Prefs.Row> visibleRows() {
        Bundle now = current();
        return section().rows().stream()
                .filter(row -> row.when().test(now) && (advanced || !row.advanced())).toList();
    }

    /** Tras un cambio, rehace los controles solo si ahora hacen falta otros. */
    private void refresh() {
        if (!visibleRows().equals(shownRows)) showRows();
        play();
    }

    /** Muestra solo los controles que influyen en lo elegido. */
    private void showRows() {
        rows.removeAllViews();
        advancedRows.removeAllViews();
        swatch = null;
        Bundle now = current();
        shownRows = visibleRows();
        for (Prefs.Row row : shownRows) {
            LinearLayout parent = row.advanced() ? advancedRows : rows;
            if (row.setting() == Prefs.RIPPLE_HUE) swatch(parent);
            if (row.setting() instanceof Prefs.IntPref pref) slider(parent, pref);
            if (row.setting() instanceof Prefs.EnumPref<?> pref) choice(parent, pref);
            if (row.setting() instanceof Prefs.BoolPref pref) {
                toggle(parent, pref.label(), pref.get(now), on -> {
                    save(prefs.edit().putInt(pref.key(), on ? 1 : 0));
                    refresh();
                });
            }
        }
    }

    private void choice(LinearLayout parent, Prefs.EnumPref<?> pref) {
        text(parent, getString(pref.label()));
        Spinner spinner = new Spinner(this);
        ArrayAdapter<CharSequence> adapter = ArrayAdapter.createFromResource(
                this, pref.names(), android.R.layout.simple_spinner_item);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
        spinner.setMinimumHeight(dp(48));
        spinner.setContentDescription(getString(pref.label()));
        int selected = pref.get(current()).ordinal();
        spinner.setSelection(selected);
        spinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            private int last = selected;

            @Override
            public void onItemSelected(AdapterView<?> adapterView, View view, int position,
                    long id) {
                if (position == last) return; // Android avisa también al crear la lista.
                last = position;
                save(prefs.edit().putString(pref.key(), pref.values()[position].name()));
                refresh();
            }

            @Override
            public void onNothingSelected(AdapterView<?> adapterView) {}
        });
        parent.addView(spinner);
    }

    private void slider(LinearLayout parent, Prefs.IntPref pref) {
        int value = pref.get(current());
        TextView caption = text(parent, getString(pref.label(), value));
        SeekBar bar = new SeekBar(this);
        bar.setMin(pref.min() / pref.step());
        bar.setMax(pref.max() / pref.step());
        bar.setProgress(value / pref.step());
        bar.setMinimumHeight(dp(48));
        bar.setStateDescription(caption.getText());
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                caption.setText(getString(pref.label(), progress * pref.step()));
                bar.setStateDescription(caption.getText());
                save(prefs.edit().putInt(pref.key(), progress * pref.step()));
                if (swatch != null) swatch.setBackgroundColor(Prefs.customColor(current()));
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {}

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                play();
            }
        });
        parent.addView(bar);
    }

    private void swatch(LinearLayout parent) {
        swatch = new View(this);
        swatch.setBackgroundColor(Prefs.customColor(current()));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(32));
        params.topMargin = dp(8);
        parent.addView(swatch, params);
    }

    private void toggle(LinearLayout parent, int label, boolean on, Consumer<Boolean> onChange) {
        Switch view = new Switch(this);
        view.setText(label);
        view.setMinimumHeight(dp(48));
        view.setChecked(on);
        view.setOnCheckedChangeListener((button, checked) -> onChange.accept(checked));
        parent.addView(view);
    }

    private void button(LinearLayout parent, int label, Runnable onClick) {
        Button button = new Button(this);
        button.setText(label);
        button.setOnClickListener(v -> onClick.run());
        parent.addView(button);
    }

    private TextView text(LinearLayout parent, String value) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(14);
        view.setPadding(0, dp(8), 0, 0);
        parent.addView(view);
        return view;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
