package dev.sysuitweaks;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

import dev.sysuitweaks.pill.MenuCard;
import dev.sysuitweaks.pill.Scenery;

/** El escritorio de la vista previa, con un icono que se mantiene pulsado y el menú que le sale. */
@SuppressLint("ViewConstructor")
final class MenuPreview extends FrameLayout {
    /** En qué hueco del escritorio está el que se pulsa. */
    private static final int HELD = 14;
    private static final float WIDTH_DP = 196f;
    private static final float ROW_DP = 46f;
    /** Lo que se separa del icono, y lo que sobresale por el lado de él. */
    private static final float GAP_DP = 15f;
    private static final float BEYOND_DP = 27f;
    private static final float HELD_SCALE = 1.08f;

    private final SampleDesk desk;
    private final View held;
    private final LinearLayout menu;
    private final List<View> rows = new ArrayList<>();
    private MenuCard card;
    private Animator moves;
    private Scenery scenery;

    MenuPreview(Context context) {
        super(context);
        setClipChildren(false);
        desk = new SampleDesk(context, HELD);
        addView(desk, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        menu = new LinearLayout(context);
        menu.setOrientation(LinearLayout.VERTICAL);
        menu.setClipChildren(false);
        LinearLayout own = group();
        row(own, dot(SampleDesk.COLORS[0]), R.string.sample_menu_message);
        row(own, dot(SampleDesk.COLORS[1]), R.string.sample_menu_photo);
        LinearLayout android = group();
        row(android, context.getDrawable(R.drawable.ic_sample_info).mutate(), R.string.sample_menu_info);
        ((LinearLayout.LayoutParams) android.getLayoutParams()).topMargin = Math.round(dp(2));
        addView(menu, new LayoutParams(Math.round(dp(WIDTH_DP)), LayoutParams.WRAP_CONTENT));
        held = new View(context);
        held.setBackground(dot(SampleDesk.COLORS[0]));
        int size = Math.round(dp(SampleDesk.ICON_DP));
        addView(held, new LayoutParams(size, size));
        setVisibility(INVISIBLE);
    }

    private LinearLayout group() {
        LinearLayout group = new LinearLayout(getContext());
        group.setOrientation(LinearLayout.VERTICAL);
        menu.addView(group, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT,
                LayoutParams.WRAP_CONTENT));
        return group;
    }

    private void row(LinearLayout group, Drawable icon, int name) {
        TextView row = new TextView(getContext());
        row.setText(name);
        row.setGravity(Gravity.CENTER_VERTICAL);
        // No crece con la letra del sistema: es un dibujo.
        row.setTextSize(TypedValue.COMPLEX_UNIT_PX, dp(14));
        row.setPadding(Math.round(dp(16)), 0, Math.round(dp(16)), 0);
        int size = Math.round(dp(20));
        icon.setBounds(0, 0, size, size);
        row.setCompoundDrawablesRelative(icon, null, null, null);
        row.setCompoundDrawablePadding(Math.round(dp(14)));
        group.addView(row, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT,
                Math.round(dp(ROW_DP))));
        rows.add(row);
    }

    private static Drawable dot(int color) {
        GradientDrawable dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        dot.setColor(color);
        return dot;
    }

    void setScenery(Scenery scenery) {
        this.scenery = scenery;
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        float x = desk.x(HELD);
        float y = desk.y(HELD);
        held.setTranslationX(x - held.getWidth() / 2f);
        held.setTranslationY(y - held.getHeight() / 2f);
        menu.setTranslationX(Math.max(dp(14), x + dp(BEYOND_DP) - menu.getWidth()));
        menu.setTranslationY(y - held.getHeight() / 2f - dp(GAP_DP) - menu.getHeight());
    }

    /** @return lo que tarda, en milisegundos */
    long play(Bundle settings, int slowdown, PanelPreview.Later later) {
        setVisibility(VISIBLE);
        later.run(700, () -> {
            held.animate().scaleX(HELD_SCALE).scaleY(HELD_SCALE).setDuration(200L * slowdown);
            open(settings, slowdown);
        });
        long touches = 1500 + 900L * slowdown;
        later.run(touches, () -> rows.get(1).setPressed(true));
        later.run(touches + 260, () -> rows.get(1).setPressed(false));
        long closes = touches + 700;
        later.run(closes, () -> {
            held.animate().scaleX(1f).scaleY(1f).setDuration(200L * slowdown);
            move(false);
        });
        return closes + 400 + 400L * slowdown;
    }

    private void open(Bundle settings, int slowdown) {
        card = new MenuCard(menu);
        card.setSlowdown(slowdown);
        card.dress(settings, scenery);
        menu.setBackground(card.back());
        menu.setVisibility(VISIBLE);
        float half = held.getWidth() * 0.43f;
        float x = desk.x(HELD) - menu.getX();
        float y = desk.y(HELD) - menu.getY();
        card.lay(new RectF(x - half, y - half, x + half, y + half), rows,
                List.of((menu.getChildAt(0).getBottom() + menu.getChildAt(1).getTop()) / 2f));
        for (View row : rows) {
            row.setBackground(card.touch());
            ((TextView) row).setTextColor(card.ink());
        }
        // Los otros dos son de la app, y tienen sus colores.
        ((TextView) rows.get(2)).getCompoundDrawablesRelative()[0]
                .setTintList(ColorStateList.valueOf(card.ink()));
        move(true);
    }

    private void move(boolean opening) {
        if (moves != null) moves.cancel();
        moves = card.animator(opening);
        if (!opening) {
            moves.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animator) {
                    menu.setVisibility(INVISIBLE);
                }
            });
        }
        moves.start();
    }

    void stop() {
        if (moves != null) moves.cancel();
        if (card != null) card.undress();
        moves = null;
        card = null;
        rows.get(1).setPressed(false);
        menu.setVisibility(INVISIBLE);
        held.animate().cancel();
        held.setScaleX(1f);
        held.setScaleY(1f);
        setVisibility(INVISIBLE);
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }
}
