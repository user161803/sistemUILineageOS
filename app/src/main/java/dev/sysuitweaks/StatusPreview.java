package dev.sysuitweaks;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.Resources;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.LinkedHashMap;
import java.util.Map;

import dev.sysuitweaks.anim.Motion;
import dev.sysuitweaks.pill.Cell;
import dev.sysuitweaks.pill.MainColor;
import dev.sysuitweaks.pill.Roll;
import dev.sysuitweaks.pill.Type;

/** La barra de estado de la vista previa: cambia el minuto, se enchufa el móvil y le deja sitio a la isla. */
final class StatusPreview extends FrameLayout {
    private static final String BEFORE = "9:41";
    private static final String AFTER = "9:42";
    private static final int EDGE_DP = 18;
    private static final int ICON_DP = 15;
    private static final int ICON_SPACE_DP = 3;
    private static final int TEXT_DP = 14;
    /** Lo mismo que se apartan los lados de la de verdad. */
    private static final int ASIDE_DP = 5;
    private static final int GROWN_DP = 120;
    private static final int FADE_DP = 4;
    private static final Cell.Charge CHARGED = new Cell.Charge(0.62f, false, false);
    private static final Cell.Charge PLUGGED = new Cell.Charge(0.64f, true, false);

    private final TextView clock = new TextView(getContext());
    private final Roll roll = new Roll(clock);
    private final Typeface face = clock.getTypeface();
    private final Cell cell = new Cell(getContext());
    private final View battery = new View(getContext());
    /** La de Android, más o menos: blanca, con el número en negro. */
    private final TextView plain = new TextView(getContext());
    private final LinearLayout left = new LinearLayout(getContext());
    private final LinearLayout right = new LinearLayout(getContext());
    /** Cada icono, con el ajuste que lo enseña. */
    private final Map<View, Prefs.BoolPref> icons = new LinkedHashMap<>();
    private Motion motion = Motion.NATURAL;
    private boolean on;
    private int slowdown = 1;
    private final int camera;
    private int island;

    /**
     * @param middle dónde está el centro de la cámara, en px
     * @param camera lo que mide la cámara, en px
     */
    StatusPreview(Context context, int middle, int camera) {
        super(context);
        this.camera = camera;
        int height = 2 * middle;
        clock.setTextSize(TypedValue.COMPLEX_UNIT_PX, dp(TEXT_DP));
        clock.setIncludeFontPadding(false);
        clock.setText(BEFORE);
        left.addView(clock);
        for (int color : new int[] {0xFF25D366, 0xFF4285F4}) {
            add(left, PreviewView.dot(color), Prefs.STATUS_NOTES);
        }
        add(right, icon("ic_audio_alarm"), Prefs.STATUS_ALARM);
        add(right, icon("ic_qs_bluetooth"), Prefs.STATUS_BLUETOOTH);
        add(right, icon("ic_wifi_signal_4"), Prefs.STATUS_WIFI);
        add(right, icon("ic_signal_cellular_alt_24px"), Prefs.STATUS_MOBILE);
        battery.setBackground(cell);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                cell.getIntrinsicWidth(), cell.getIntrinsicHeight());
        params.leftMargin = dp(ICON_SPACE_DP + 1);
        right.addView(battery, params);
        GradientDrawable box = new GradientDrawable();
        box.setCornerRadius(dp(4));
        box.setColor(Color.WHITE);
        plain.setBackground(box);
        plain.setGravity(Gravity.CENTER);
        plain.setIncludeFontPadding(false);
        plain.setTextSize(TypedValue.COMPLEX_UNIT_PX, dp(10));
        plain.setTextColor(Color.BLACK);
        plain.setTypeface(Typeface.create(face, 600, false));
        right.addView(plain, params);
        for (LinearLayout side : new LinearLayout[] {left, right}) {
            side.setGravity(Gravity.CENTER_VERTICAL);
            LayoutParams place = new LayoutParams(LayoutParams.WRAP_CONTENT, height,
                    Gravity.TOP | (side == left ? Gravity.LEFT : Gravity.RIGHT));
            place.leftMargin = place.rightMargin = dp(EDGE_DP);
            addView(side, place);
        }
        charge(CHARGED, false);
        setVisibility(INVISIBLE);
    }

    private void add(LinearLayout side, Drawable picture, Prefs.BoolPref shown) {
        ImageView icon = new ImageView(getContext());
        icon.setImageDrawable(picture);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(ICON_DP), dp(ICON_DP));
        if (side == left) params.leftMargin = dp(2 * ICON_SPACE_DP);
        else params.leftMargin = dp(ICON_SPACE_DP);
        side.addView(icon, params);
        icons.put(icon, shown);
    }

    /** Uno de Android; null si no está. */
    @SuppressLint("DiscouragedApi")
    private Drawable icon(String name) {
        int id = Resources.getSystem().getIdentifier(name, "drawable", "android");
        return id == 0 ? null : getContext().getDrawable(id).mutate();
    }

    /** @param wallpaper el color que se supone que da el fondo de pantalla */
    void setSettings(Bundle settings, int wallpaper, int slowdown) {
        this.slowdown = slowdown;
        motion = Prefs.MOTION.get(settings);
        on = Prefs.STATUS_ENABLED.get(settings);
        int color = on && Prefs.STATUS_COLOR.get(settings) == MainColor.Use.MAIN
                ? MainColor.pale(settings, wallpaper) : Color.WHITE;
        Type.Weight weight = Prefs.STATUS_CLOCK.get(settings);
        clock.setTypeface(on && weight != Type.Weight.ANDROID
                ? Type.of(this, settings, weight.value) : Typeface.create(face, 500, false));
        clock.setTextColor(color);
        icons.forEach((icon, shown) -> {
            if (icon.getParent() == right) ((ImageView) icon).setColorFilter(color);
            icon.setVisibility(!on || shown.get(settings) ? VISIBLE : GONE);
        });
        Cell.Look look = Prefs.STATUS_BATTERY.get(settings);
        boolean ours = on && look != Cell.Look.ANDROID;
        battery.setVisibility(ours ? VISIBLE : GONE);
        plain.setVisibility(ours ? GONE : VISIBLE);
        plain.getBackground().setTint(color);
        cell.setLook(Type.of(this, settings, 700), look == Cell.Look.NUMBER, motion);
        cell.setSlowdown(slowdown);
        cell.setTone(color);
        setVisibility(VISIBLE);
    }

    /** @return lo que tarda, en milisegundos */
    long play(Bundle settings, PanelPreview.Later later) {
        clock.setText(BEFORE);
        charge(CHARGED, false);
        later.run(900, () -> {
            clock.setText(AFTER);
            if (on && Prefs.STATUS_ROLL.get(settings)) roll.from(BEFORE, motion, slowdown);
        });
        later.run(1700 + 500L * slowdown, () -> charge(PLUGGED, true));
        later.run(3300 + 900L * slowdown, () -> charge(CHARGED, true));
        return 3700 + 1400L * slowdown;
    }

    private void charge(Cell.Charge charge, boolean glides) {
        cell.set(charge, glides);
        plain.setText(String.valueOf(Math.round(100 * charge.level())));
    }

    /** @param beyond lo que sobresale la isla de la cámara, en px */
    void makeRoom(int beyond) {
        island = beyond;
        arrange();
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        arrange();
    }

    private void arrange() {
        float grown = !on ? 0f : Math.min(1.2f, island / (float) dp(GROWN_DP));
        left.setTranslationX(-grown * dp(ASIDE_DP));
        right.setTranslationX(grown * dp(ASIDE_DP));
        // Los que no caben se van, como en la de Android.
        float half = (camera + island) / 2f + dp(ICON_SPACE_DP);
        for (View icon : icons.keySet()) {
            boolean before = icon.getParent() == left;
            View side = before ? left : right;
            float room = before ? getWidth() / 2f - half - side.getX() - icon.getRight()
                    : side.getX() + icon.getLeft() - getWidth() / 2f - half;
            icon.setAlpha(Math.max(0f, Math.min(1f, 1f + room / dp(FADE_DP))));
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
