package dev.sysuitweaks;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.RippleDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.android.material.card.MaterialCardView;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.slider.LabelFormatter;
import com.google.android.material.slider.Slider;

import java.util.function.Consumer;
import java.util.function.IntConsumer;

/** Las piezas de la pantalla de ajustes. */
final class Controls {
    static final int CARD = com.google.android.material.R.attr.colorSurfaceContainer;
    static final int HIGHLIGHT = com.google.android.material.R.attr.colorSecondaryContainer;
    static final int ON_HIGHLIGHT =
            com.google.android.material.R.attr.colorOnSecondaryContainer;
    static final int WARNING = com.google.android.material.R.attr.colorErrorContainer;
    static final int ON_WARNING = com.google.android.material.R.attr.colorOnErrorContainer;
    private static final int TITLE = com.google.android.material.R.attr.textAppearanceBodyLarge;
    private static final int DETAIL = com.google.android.material.R.attr.textAppearanceBodyMedium;
    private static final int STRONG = com.google.android.material.R.attr.colorOnSurface;
    private static final int SOFT = com.google.android.material.R.attr.colorOnSurfaceVariant;

    private final Context context;

    Controls(Context context) {
        this.context = context;
    }

    /** @return la columna de dentro, donde van los controles */
    LinearLayout card(LinearLayout parent, int colorAttr) {
        MaterialCardView card = new MaterialCardView(context, null,
                com.google.android.material.R.attr.materialCardViewFilledStyle);
        card.setRadius(dp(24));
        card.setCardBackgroundColor(MaterialColors.getColor(context, colorAttr, Color.GRAY));
        LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(0, dp(8), 0, dp(8));
        card.addView(column);
        LinearLayout.LayoutParams params = wide();
        params.bottomMargin = dp(12);
        parent.addView(card, params);
        return column;
    }

    TextView note(LinearLayout parent, int text) {
        TextView view = text(DETAIL, SOFT);
        view.setText(text);
        view.setPadding(dp(20), dp(8), dp(20), dp(8));
        parent.addView(view, wide());
        return view;
    }

    void toggle(LinearLayout parent, int label, boolean on, Consumer<Boolean> onChange) {
        toggle(parent, label, on, STRONG, onChange);
    }

    /** El que enciende o apaga una parte entera, en una tarjeta {@link #HIGHLIGHT}. */
    void mainToggle(LinearLayout parent, int label, boolean on, Consumer<Boolean> onChange) {
        toggle(parent, label, on, ON_HIGHLIGHT, onChange);
    }

    private void toggle(LinearLayout parent, int label, boolean on, int colorAttr,
            Consumer<Boolean> onChange) {
        // Toda la fila responde, y TalkBack la lee como un solo interruptor.
        MaterialSwitch row = new MaterialSwitch(context);
        row.setText(label);
        row.setTextAppearance(style(TITLE));
        row.setTextColor(color(colorAttr));
        row.setChecked(on);
        row.setMinHeight(dp(56));
        row.setSwitchPadding(dp(16));
        row.setPadding(dp(20), dp(4), dp(20), dp(4));
        row.setBackground(ripple());
        row.setOnCheckedChangeListener((view, checked) -> onChange.accept(checked));
        parent.addView(row, wide());
    }

    /**
     * @param onChange con cada paso del dedo
     * @param onStop al soltarla
     */
    void slider(LinearLayout parent, Prefs.IntPref pref, int value, IntConsumer onChange,
            Runnable onStop) {
        TextView caption = text(TITLE, STRONG);
        caption.setPadding(dp(20), dp(10), dp(20), 0);
        // Un valor guardado por otra versión puede caer entre dos pasos, y Slider no lo admite.
        int steps = Math.round((float) (value - pref.min()) / pref.step());
        int start = Math.min(pref.max(), pref.min() + steps * pref.step());
        caption.setText(context.getString(pref.label(), start));
        parent.addView(caption, wide());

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
                onStop.run();
            }
        });
        LinearLayout.LayoutParams params = wide();
        params.leftMargin = params.rightMargin = dp(8);
        parent.addView(slider, params);
    }

    /** El valor se elige en una lista aparte. */
    void choice(LinearLayout parent, int label, String[] names, int selected,
            IntConsumer onChange) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(64));
        row.setPadding(dp(20), dp(8), dp(20), dp(8));
        row.setBackground(ripple());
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
        parent.addView(row, wide());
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
        group.setPadding(dp(20), dp(4), dp(20), dp(4));
        for (int i = 0; i < names.length; i++) {
            Chip chip = new Chip(context, null,
                    com.google.android.material.R.attr.chipStyle);
            chip.setId(View.generateViewId());
            chip.setText(names[i]);
            chip.setCheckable(true);
            chip.setCheckedIconVisible(false);
            chip.setChecked(i == selected);
            chip.setChipBackgroundColor(states(HIGHLIGHT, CARD));
            chip.setTextColor(states(ON_HIGHLIGHT, SOFT));
            int which = i;
            chip.setOnClickListener(v -> {
                chip.setChecked(true); // Tocar la elegida la repite, no la quita.
                onChange.accept(which);
            });
            group.addView(chip);
        }
        if (!oneLine) {
            parent.addView(group, wide());
            return;
        }
        HorizontalScrollView scroll = new HorizontalScrollView(context);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.setHorizontalFadingEdgeEnabled(true);
        scroll.setFadingEdgeLength(dp(24));
        scroll.addView(group);
        parent.addView(scroll, wide());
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

    private RippleDrawable ripple() {
        return new RippleDrawable(ColorStateList.valueOf(MaterialColors.compositeARGBWithAlpha(
                color(STRONG), 26)), null, new ColorDrawable(Color.WHITE));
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
