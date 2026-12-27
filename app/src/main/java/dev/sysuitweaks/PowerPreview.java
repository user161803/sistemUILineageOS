package dev.sysuitweaks;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import dev.sysuitweaks.pill.PowerCard;
import dev.sysuitweaks.pill.Scenery;

/** El menú de apagado de la vista previa, con las medidas del de Android: sale, se pulsa algo y se va. */
@SuppressLint("ViewConstructor")
final class PowerPreview extends FrameLayout {
    private static final int EMERGENCY = 0xFFF55E57;
    private static final int EMERGENCY_INK = 0xFF3A0907;
    private static final int CIRCLE_DP = 96;
    private static final int ITEM_DP = 132;
    /** El menú de verdad sale en una pantalla entera; en esta, más corta, no cabría. */
    private static final float SCALE = 0.8f;

    private final FrameLayout list;
    private final View behind;
    private final View pressed;
    private final PowerCard card;
    private final boolean dark;

    PowerPreview(Context context) {
        super(context);
        dark = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        behind = new View(context);
        addView(behind, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        list = new FrameLayout(context);
        int pad = dp(24);
        list.setPadding(pad, pad, pad, pad);
        int[][] what = {{R.drawable.ic_sample_emergency, R.string.sample_emergency},
                {R.drawable.ic_sample_lockdown, R.string.sample_lockdown},
                {R.drawable.ic_sample_power_off, R.string.sample_power_off},
                {R.drawable.ic_sample_restart, R.string.sample_restart}};
        for (int i = 0; i < what.length; i++) {
            LayoutParams params = new LayoutParams(dp(ITEM_DP), LayoutParams.WRAP_CONTENT);
            params.leftMargin = i % 2 * dp(ITEM_DP);
            params.topMargin = i / 2 * dp(ITEM_DP + 8);
            list.addView(item(what[i][0], what[i][1], i == 0), params);
        }
        pressed = list.getChildAt(what.length - 1).findViewById(android.R.id.icon);
        addView(list, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT,
                Gravity.CENTER));
        card = new PowerCard(list);
        hide(); // Hasta que se abra.
    }

    private View item(int icon, int name, boolean emergency) {
        LinearLayout item = new LinearLayout(getContext());
        item.setOrientation(LinearLayout.VERTICAL);
        item.setGravity(Gravity.CENTER_HORIZONTAL);
        ImageView circle = new ImageView(getContext());
        circle.setId(android.R.id.icon);
        circle.setPadding(dp(34), dp(34), dp(34), dp(34));
        circle.setImageDrawable(getContext().getDrawable(icon).mutate());
        if (emergency) {
            circle.setBackgroundTintList(ColorStateList.valueOf(EMERGENCY));
            circle.setColorFilter(EMERGENCY_INK);
        }
        item.addView(circle, new LinearLayout.LayoutParams(dp(CIRCLE_DP), dp(CIRCLE_DP)));
        TextView label = new TextView(getContext());
        label.setId(android.R.id.message);
        label.setText(name);
        label.setGravity(Gravity.CENTER_HORIZONTAL);
        label.setTextColor(dark ? Color.WHITE : Color.BLACK);
        // No crece con la letra del sistema: es un dibujo.
        label.setTextSize(TypedValue.COMPLEX_UNIT_PX, dp(14));
        label.setPadding(0, dp(8), 0, 0);
        item.addView(label);
        return item;
    }

    /** @param scenery lo que hay detrás; se ve ya desenfocado, como con el menú abierto */
    void setScenery(Scenery scenery) {
        Drawable blurred = new BitmapDrawable(getResources(), scenery.blurred());
        blurred.setTint(0x61000000);
        blurred.setTintMode(android.graphics.PorterDuff.Mode.SRC_ATOP);
        behind.setBackground(blurred);
    }

    /** @return lo que tarda, en milisegundos */
    long play(Bundle settings, int slowdown, PanelPreview.Later later) {
        boolean blurs = Prefs.POWER_BLUR.get(settings);
        later.run(300, () -> {
            setVisibility(VISIBLE);
            card.setSlowdown(slowdown);
            card.dress(settings);
            card.enter(this, 0, amount -> behind.setAlpha(blurs ? amount : 0f), blurs);
        });
        later.run(1200 + 700L * slowdown, () -> pressed.setPressed(true));
        later.run(1550 + 900L * slowdown, () -> pressed.setPressed(false));
        later.run(2100 + 1300L * slowdown, () -> card.leave(this::hide));
        return 2300 + 1600L * slowdown;
    }

    void stop() {
        pressed.setPressed(false);
        card.settle();
        hide();
    }

    private void hide() {
        setVisibility(INVISIBLE);
        behind.setAlpha(0f);
    }

    private int dp(int value) {
        return Math.round(SCALE * value * getResources().getDisplayMetrics().density);
    }
}
