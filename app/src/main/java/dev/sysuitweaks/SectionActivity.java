package dev.sysuitweaks;

import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.transition.TransitionManager;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import java.util.List;

/**
 * Los ajustes de una parte, con su vista previa. Se abre desde la portada o desde las entradas de
 * los Ajustes de Android, que son alias suyos.
 */
public final class SectionActivity extends PageActivity {
    /** Qué parte enseñar; los alias lo dicen en el manifiesto. */
    static final String SECTION = "section";
    private static final int SLOWDOWN = 5;
    /** La vista previa ocupa esta parte del alto, sin pasarse. */
    private static final float PREVIEW_PART = 0.4f;
    private static final int PREVIEW_MOST_DP = 380;

    private Prefs.Section section;
    private PreviewView preview;
    /** Solo en la página de estilo. */
    private StylePicker picker;
    private LinearLayout sections;
    /** Donde se elige el estilo; vacío en las demás páginas. */
    private LinearLayout looks;
    private LinearLayout rows;
    private LinearLayout more;
    /** Muestra del color personalizado; null si no está a la vista. */
    private View swatch;
    private List<Prefs.Row> shownRows = List.of();
    private boolean slow;
    private boolean advanced;

    @Override
    protected void onCreate(Bundle state) {
        section = asked();
        setTitle(section.title());
        slow = state != null && state.getBoolean("slow");
        advanced = state != null && state.getBoolean("advanced");
        super.onCreate(state);
        if (section.key().equals("style")) {
            picker = new StylePicker(this, () -> {
                showLooks();
                showRows();
                play();
            });
        }
        toolbar.getMenu().add(R.string.slow).setCheckable(true).setChecked(slow)
                .setOnMenuItemClickListener(item -> {
                    slow = !slow;
                    item.setChecked(slow);
                    play();
                    return true;
                });
        toolbar.getMenu().add(R.string.reset).setOnMenuItemClickListener(item -> {
            reset();
            return true;
        });
        sections = new LinearLayout(this);
        sections.setOrientation(LinearLayout.VERTICAL);
        column.addView(sections, Controls.wide());
        showSection();
        if (section.style() == null) play(); // Lo que enseña está siempre: que se vea ya.
    }

    private Prefs.Section asked() {
        String key = getIntent().getStringExtra(SECTION);
        if (key == null) {
            try {
                Bundle entry = getPackageManager().getActivityInfo(
                        getComponentName(), PackageManager.GET_META_DATA).metaData;
                if (entry != null) key = entry.getString(SettingsProvider.ENTRY);
            } catch (PackageManager.NameNotFoundException e) {
                throw new IllegalStateException(e); // Es esta misma.
            }
        }
        Prefs.Section asked = Prefs.section(key);
        return asked == null ? Prefs.SECTIONS.get(0) : asked;
    }

    @Override
    View stage(boolean sideways) {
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
        frame.setPadding(0, make.dp(4), 0, make.dp(8));
        return frame;
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putBoolean("slow", slow);
        out.putBoolean("advanced", advanced);
    }

    /** El interruptor también está en la portada y en los Ajustes de Android. */
    @Override
    protected void onRestart() {
        super.onRestart();
        showSection();
        play(); // El estilo se cambia en otra página.
    }

    @Override
    void onWallpaper() {
        preview.setWallpaper(SettingsProvider.wallpaper);
        play();
    }

    private void play() {
        preview.play(section, current(), slow ? SLOWDOWN : 1);
    }

    /** Vuelve a los valores de serie. */
    private void reset() {
        SharedPreferences.Editor edit = prefs.edit();
        if (section.style() != null) edit.remove(section.style().key());
        for (Prefs.Row row : section.rows()) edit.remove(row.setting().key());
        // Los estilos cambian también algo de otras páginas.
        if (picker != null) for (Prefs.Setting setting : Prefs.LOOK) edit.remove(setting.key());
        save(edit);
        showSection();
        play();
    }

    private void showSection() {
        sections.removeAllViews();
        Bundle now = current();
        Prefs.BoolPref main = section.main();
        if (main != null) {
            make.mainToggle(sections, main.label(), main.get(now), on -> {
                turn(main, on);
                refresh();
            });
        } else if (section.style() != null) {
            Prefs.EnumPref<?> style = section.style();
            make.chips(make.group(sections), getResources().getStringArray(style.names()),
                    style.get(now).ordinal(), true, which -> put(style, which));
        }
        looks = new LinearLayout(this);
        looks.setOrientation(LinearLayout.VERTICAL);
        looks.addOnLayoutChangeListener((view, left, top, right, bottom, oldLeft, oldTop, oldRight,
                oldBottom) -> {
            // Si queda por encima de lo que se ve, que lo que se está tocando no se mueva.
            if (oldBottom > 0 && scroll.getScrollY() > oldBottom) {
                scroll.scrollBy(0, bottom - oldBottom);
            }
        });
        sections.addView(looks, Controls.wide());
        rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);
        sections.addView(rows, Controls.wide());
        showLooks();
        showRows();
    }

    private void showLooks() {
        looks.removeAllViews();
        if (picker != null) picker.show(looks);
    }

    private void put(Prefs.EnumPref<?> pref, int which) {
        save(prefs.edit().putString(pref.key(), pref.values()[which].name()));
        refresh();
    }

    private List<Prefs.Row> visibleRows() {
        Bundle now = current();
        return section.rows().stream().filter(row -> row.setting() != section.main()
                && row.when().test(now) && (advanced || !row.advanced())).toList();
    }

    /** Tras un cambio, rehace los controles solo si ahora hacen falta otros. */
    private void refresh() {
        if (!visibleRows().equals(shownRows)) {
            TransitionManager.beginDelayedTransition(sections);
            showRows();
        }
        showLooks(); // Retocar un estilo lo deja sin marcar.
        play();
    }

    /** Muestra solo los controles que influyen en lo elegido. */
    private void showRows() {
        rows.removeAllViews();
        swatch = null;
        shownRows = visibleRows();
        Bundle now = current();
        LinearLayout basic = null;
        for (Prefs.Row row : shownRows) {
            if (row.advanced()) continue;
            if (basic == null) basic = make.group(rows);
            show(basic, row.setting());
        }
        if (section.main() != null && basic != null) {
            make.link(make.group(rows), R.drawable.ic_style, R.color.yellow_front,
                    R.color.yellow_back, R.string.style, getString(R.string.style_shared),
                    () -> open("style"), null, null);
        }
        if (section.rows().stream().noneMatch(row -> row.advanced() && row.when().test(now))) {
            return;
        }
        more = make.group(rows);
        make.toggle(more, R.string.advanced, advanced, on -> {
            advanced = on;
            shownRows = visibleRows();
            TransitionManager.beginDelayedTransition((ViewGroup) sections.getParent());
            showAdvanced();
        });
        showAdvanced();
    }

    /** Van debajo de su interruptor, que no se rehace para que se vea moverse. */
    private void showAdvanced() {
        more.removeViews(1, more.getChildCount() - 1);
        for (Prefs.Row row : shownRows) {
            if (row.advanced()) show(more, row.setting());
        }
    }

    private void show(LinearLayout parent, Prefs.Setting setting) {
        Bundle now = current();
        if (setting == Prefs.RIPPLE_HUE) swatch = make.swatch(parent, Prefs.customColor(now));
        if (setting instanceof Prefs.BoolPref pref) {
            make.toggle(parent, pref.label(), pref.get(now), on -> {
                turn(pref, on);
                refresh();
            });
        } else if (setting instanceof Prefs.EnumPref<?> pref) {
            make.choice(parent, pref.label(), getResources().getStringArray(pref.names()),
                    pref.get(now).ordinal(), which -> put(pref, which));
        } else if (setting instanceof Prefs.IntPref pref) {
            make.slider(parent, pref, pref.get(now), value -> {
                save(prefs.edit().putInt(pref.key(), value));
                if (swatch != null) {
                    ((GradientDrawable) swatch.getBackground().mutate())
                            .setColor(Prefs.customColor(current()));
                }
            }, this::refresh);
        }
    }
}
