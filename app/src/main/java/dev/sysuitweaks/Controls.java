package dev.sysuitweaks;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.slider.LabelFormatter;
import com.google.android.material.slider.Slider;

import java.util.function.Consumer;
import java.util.function.IntConsumer;

/** Las piezas de nuestras páginas, con las medidas y los colores de los Ajustes de Android. */
final class Controls {
    static final int ROW = com.google.android.material.R.attr.colorSurfaceBright;
    static final int HIGHLIGHT = com.google.android.material.R.attr.colorPrimaryContainer;
    static final int ON_HIGHLIGHT = com.google.android.material.R.attr.colorOnPrimaryContainer;
    static final int WARNING = com.google.android.material.R.attr.colorErrorContainer;
    static final int ON_WARNING = com.google.android.material.R.attr.colorOnErrorContainer;
    private static final int TITLE = com.google.android.material.R.attr.textAppearanceTitleMedium;
    private static final int STRONG_TITLE =
            com.google.android.material.R.attr.textAppearanceTitleMediumEmphasized;
    private static final int DETAIL = com.google.android.material.R.attr.textAppearanceBodyMedium;
    private static final int HEADING = com.google.android.material.R.attr.textAppearanceTitleSmall;
    private static final int STRONG = com.google.android.material.R.attr.colorOnSurface;
    private static final int SOFT = com.google.android.material.R.attr.colorOnSurfaceVariant;
    private static final int ACCENT = androidx.appcompat.R.attr.colorPrimary;
    /** De los bordes de una fila a lo que lleva dentro. */
    private static final int EDGE_DP = 16;
    private static final int ROW_DP = 72;

    private final Context context;

    Controls(Context context) {
        this.context = context;
    }

    LinearLayout group(LinearLayout parent) {
        return group(parent, ROW);
    }

    LinearLayout group(LinearLayout parent, int colorAttr) {
        Group group = new Group(context, color(colorAttr), pressed());
        LinearLayout.LayoutParams params = wide();
        params.bottomMargin = dp(16);
        parent.addView(group, params);
        return group;
    }

    /** Título de lo que viene debajo. */
    void heading(LinearLayout parent, int text) {
        TextView view = text(HEADING, ACCENT);
        view.setText(text);
        view.setAccessibilityHeading(true);
        view.setPadding(dp(8), dp(8), dp(8), dp(8));
        parent.addView(view, wide());
    }

    /** Un párrafo suelto. */
    TextView note(LinearLayout parent, CharSequence text) {
        TextView view = text(DETAIL, SOFT);
        view.setText(text);
        view.setPadding(dp(EDGE_DP), 0, dp(EDGE_DP), dp(12));
        parent.addView(view, wide());
        return view;
    }

    /**
     * Abre otra página.
     *
     * @param front color del dibujo, y {@code back} el del círculo donde va
     * @param on si está encendido, o null para no poner interruptor
     */
    void link(LinearLayout parent, int icon, int front, int back, int title, String summary,
            Runnable onOpen, Boolean on, Consumer<Boolean> onChange) {
        LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(ROW_DP));
        row.setPaddingRelative(dp(EDGE_DP), 0, dp(on == null ? EDGE_DP : 4), 0);
        row.setOnClickListener(v -> onOpen.run());

        ImageView image = new ImageView(context);
        image.setImageResource(icon);
        image.setImageTintList(ColorStateList.valueOf(context.getColor(front)));
        image.setPadding(dp(8), dp(8), dp(8), dp(8));
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(context.getColor(back));
        image.setBackground(circle);
        row.addView(image, new LinearLayout.LayoutParams(dp(40), dp(40)));

        LinearLayout texts = new LinearLayout(context);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setPaddingRelative(dp(12), dp(16), dp(12), dp(16));
        TextView name = text(TITLE, STRONG);
        name.setText(title);
        TextView state = text(DETAIL, SOFT);
        state.setText(summary);
        texts.addView(name);
        texts.addView(state);
        row.addView(texts, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        if (on != null) {
            // Dos cosas que tocar: lo de la izquierda abre, y el interruptor va aparte.
            ImageView opens = new ImageView(context);
            opens.setImageResource(R.drawable.ic_chevron);
            LinearLayout.LayoutParams beside = new LinearLayout.LayoutParams(dp(18), dp(18));
            beside.setMarginEnd(dp(12));
            row.addView(opens, beside);
            View line = new View(context);
            line.setBackgroundColor(color(com.google.android.material.R.attr.colorOutlineVariant));
            row.addView(line, new LinearLayout.LayoutParams(Math.max(1, dp(1)), dp(40)));
            MaterialSwitch toggle = new MaterialSwitch(context);
            toggle.setThumbIconResource(R.drawable.ic_switch);
            toggle.setChecked(on);
            toggle.setContentDescription(context.getString(title));
            toggle.setPadding(dp(16), dp(12), dp(12), dp(12));
            toggle.setOnCheckedChangeListener((view, checked) -> {
                state.setText(checked ? R.string.on : R.string.off);
                onChange.accept(checked);
            });
            row.addView(toggle);
        }
        parent.addView(row, wide());
    }

    void toggle(LinearLayout parent, int label, boolean on, Consumer<Boolean> onChange) {
        parent.addView(toggle(label, on, TITLE, STRONG, ROW_DP, EDGE_DP, onChange), wide());
    }

    /** El que enciende o apaga una parte entera. */
    void mainToggle(LinearLayout parent, int label, boolean on, Consumer<Boolean> onChange) {
        MaterialSwitch row = toggle(label, on, STRONG_TITLE, ON_HIGHLIGHT, ROW_DP, 24, onChange);
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color(HIGHLIGHT));
        shape.setCornerRadius(dp(42));
        row.setBackground(new RippleDrawable(ColorStateList.valueOf(pressed()), shape, null));
        LinearLayout.LayoutParams params = wide();
        params.bottomMargin = dp(16);
        parent.addView(row, params);
    }

    private MaterialSwitch toggle(int label, boolean on, int styleAttr, int colorAttr, int height,
            int edge, Consumer<Boolean> onChange) {
        // Toda la fila responde, y TalkBack la lee como un solo interruptor.
        MaterialSwitch row = new MaterialSwitch(context);
        row.setText(label);
        row.setTextAppearance(style(styleAttr));
        row.setTextColor(color(colorAttr));
        row.setThumbIconResource(R.drawable.ic_switch);
        row.setChecked(on);
        row.setMinHeight(dp(height));
        row.setSwitchPadding(dp(16));
        row.setPadding(dp(edge), dp(12), dp(edge), dp(12));
        row.setOnCheckedChangeListener((view, checked) -> onChange.accept(checked));
        return row;
    }

    /** Una fila con lo que se le ponga dentro. */
    private LinearLayout row(LinearLayout parent) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(ROW_DP));
        row.setPadding(0, dp(12), 0, dp(12));
        parent.addView(row, wide());
        return row;
    }

    /**
     * @param onChange con cada paso del dedo
     * @param onStop al soltarla
     */
    void slider(LinearLayout parent, Prefs.IntPref pref, int value, IntConsumer onChange,
            Runnable onStop) {
        LinearLayout row = row(parent);
        TextView caption = text(TITLE, STRONG);
        caption.setPadding(dp(EDGE_DP), 0, dp(EDGE_DP), 0);
        // Un valor guardado por otra versión puede caer entre dos pasos, y Slider no lo admite.
        int steps = Math.round((float) (value - pref.min()) / pref.step());
        int start = Math.min(pref.max(), pref.min() + steps * pref.step());
        caption.setText(context.getString(pref.label(), start));
        row.addView(caption, wide());

        Slider slider = new Slider(context);
        slider.setValueFrom(pref.min());
        slider.setValueTo(pref.max());
        slider.setStepSize(pref.step());
        slider.setValue(start);
        slider.setTickVisible(false);
        slider.setLabelBehavior(LabelFormatter.LABEL_GONE);
        slider.setContentDescription(caption.getText());
        slider.addOnChangeListener((view, now, fromUser) -> {
            caption.setText(context.getString(pref.label(), Math.round(now)));
            slider.setContentDescription(caption.getText());
            onChange.accept(Math.round(now));
            if (!view.isPressed()) onStop.run(); // Con TalkBack o el teclado no hay dedo que soltar.
        });
        slider.addOnSliderTouchListener(new Slider.OnSliderTouchListener() {
            @Override
            public void onStartTrackingTouch(Slider view) {}

            @Override
            public void onStopTrackingTouch(Slider view) {
                // Android aún le está entregando el toque: quitarlo ahora lo cancelaría y volvería aquí.
                view.post(onStop);
            }
        });
        LinearLayout.LayoutParams params = wide();
        params.leftMargin = params.rightMargin = dp(4);
        row.addView(slider, params);
    }

    /** Algo que se puede hacer. */
    void action(LinearLayout parent, CharSequence label, Runnable onTap) {
        LinearLayout row = row(parent);
        row.setPadding(dp(EDGE_DP), dp(12), dp(EDGE_DP), dp(12));
        TextView title = text(TITLE, ACCENT);
        title.setText(label);
        row.addView(title);
        row.setOnClickListener(v -> onTap.run());
    }

    /** El valor se elige en una lista aparte. */
    void choice(LinearLayout parent, int label, String[] names, int selected,
            IntConsumer onChange) {
        LinearLayout row = row(parent);
        row.setPadding(dp(EDGE_DP), dp(16), dp(EDGE_DP), dp(16));
        TextView title = text(TITLE, STRONG);
        title.setText(label);
        TextView value = text(DETAIL, SOFT);
        value.setText(names[selected]);
        row.addView(title);
        row.addView(value);
        int[] now = {selected};
        row.setOnClickListener(v -> new MaterialAlertDialogBuilder(context)
                .setTitle(label)
                .setSingleChoiceItems(names, now[0], (dialog, which) -> {
                    dialog.dismiss();
                    if (which == now[0]) return;
                    now[0] = which;
                    value.setText(names[which]);
                    onChange.accept(which);
                })
                .show());
    }

    /**
     * Todas las opciones a la vista.
     *
     * @param selected -1 si ninguna
     * @param oneLine si van en una fila que se desplaza
     */
    void chips(LinearLayout parent, String[] names, int selected, boolean oneLine,
            IntConsumer onChange) {
        ChipGroup group = new ChipGroup(context);
        group.setSingleSelection(true);
        group.setSingleLine(oneLine);
        group.setChipSpacingHorizontal(dp(8));
        group.setPadding(dp(EDGE_DP), 0, dp(EDGE_DP), 0);
        for (int i = 0; i < names.length; i++) {
            Chip chip = new Chip(context, null,
                    com.google.android.material.R.attr.chipStyle);
            chip.setId(View.generateViewId());
            chip.setText(names[i]);
            chip.setCheckable(true);
            chip.setCheckedIconVisible(false);
            chip.setChecked(i == selected);
            chip.setChipBackgroundColor(states(HIGHLIGHT, ROW));
            chip.setTextColor(states(ON_HIGHLIGHT, SOFT));
            int which = i;
            chip.setOnClickListener(v -> {
                chip.setChecked(true); // Tocar la elegida la repite, no la quita.
                onChange.accept(which);
            });
            group.addView(chip);
        }
        LinearLayout row = row(parent);
        if (!oneLine) {
            row.addView(group, wide());
            return;
        }
        HorizontalScrollView scroll = new HorizontalScrollView(context);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.setHorizontalFadingEdgeEnabled(true);
        scroll.setFadingEdgeLength(dp(24));
        scroll.addView(group);
        row.addView(scroll, wide());
        // Que la elegida se vea desde el principio.
        scroll.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View view, int left, int top, int right, int bottom,
                    int oldLeft, int oldTop, int oldRight, int oldBottom) {
                view.removeOnLayoutChangeListener(this);
                View chosen = group.getChildAt(Math.max(0, selected));
                scroll.scrollTo(chosen.getLeft() - (scroll.getWidth() - chosen.getWidth()) / 2, 0);
            }
        });
    }

    private ColorStateList states(int checkedAttr, int otherAttr) {
        return new ColorStateList(new int[][] {{android.R.attr.state_checked}, {}},
                new int[] {color(checkedAttr), color(otherAttr)});
    }

    int color(int attr) {
        return MaterialColors.getColor(context, attr, Color.GRAY);
    }

    /** Lo que oscurece una fila mientras se toca. */
    private int pressed() {
        return MaterialColors.compositeARGBWithAlpha(color(STRONG), 26);
    }

    /** Muestra de un color, en su propia fila. */
    View swatch(LinearLayout parent, int color) {
        LinearLayout row = row(parent);
        View view = new View(context);
        GradientDrawable shape = new GradientDrawable();
        shape.setCornerRadius(dp(16));
        shape.setColor(color);
        view.setBackground(shape);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(32));
        params.leftMargin = params.rightMargin = dp(EDGE_DP);
        row.addView(view, params);
        return view;
    }

    private TextView text(int styleAttr, int colorAttr) {
        TextView view = new TextView(context);
        view.setTextAppearance(style(styleAttr));
        view.setTextColor(color(colorAttr));
        return view;
    }

    private int style(int attr) {
        TypedValue value = new TypedValue();
        context.getTheme().resolveAttribute(attr, value, true);
        return value.resourceId;
    }

    static LinearLayout.LayoutParams wide() {
        return new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
    }

    int dp(int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}
