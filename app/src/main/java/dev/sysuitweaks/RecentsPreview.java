package dev.sysuitweaks;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

import dev.sysuitweaks.anim.Motion;
import dev.sysuitweaks.pill.CardLine;
import dev.sysuitweaks.pill.Glide;
import dev.sysuitweaks.pill.MenuCard;
import dev.sysuitweaks.pill.Scenery;
import dev.sysuitweaks.pill.Slab;

/** Unas apps recientes de mentira: se encoge la que estaba abierta, se pasa a otra y se abre su menú. */
@SuppressLint("ViewConstructor")
final class RecentsPreview extends FrameLayout implements ViewTreeObserver.OnPreDrawListener {
    /** Lo que ocupa una tarjeta de lo que ocupa la pantalla. */
    private static final float CARD = 0.62f;
    private static final float TOP = 0.13f;
    private static final float GAP_DP = 12f;
    private static final float CORNER_DP = 38f;
    private static final float STOCK_CORNER_DP = 28f;
    private static final float SCREEN_DP = 26f;
    private static final float ASIDE = 0.45f;
    private static final float CHIP_DP = 36f;
    private static final float NARROW_DP = 112f;
    private static final float WIDE_DP = 146f;
    private static final float ROW_DP = 44f;
    private static final int SWIPE_MS = 520;
    private static final int SHRINK_MS = 460;

    private final Glide page = new Glide(this::arrange, 1f / 500);
    /** 0 con la app a pantalla completa, 1 en su tarjeta. */
    private final Glide shrunk = new Glide(this::arrange, 1f / 500);
    private final Glide wide = new Glide(this::arrange, 1f / 500);
    private final List<Card> cards = new ArrayList<>();
    private final List<TextView> buttons = new ArrayList<>();
    private final LinearLayout below;
    private final TextView chip;
    private final LinearLayout menu;
    private final List<View> rows = new ArrayList<>();
    private final Rect rect = new Rect();
    private final RectF from = new RectF();
    private final Path cover = new Path();
    private Bundle settings = Bundle.EMPTY;
    private MenuCard card;
    private Animator moves;
    private Scenery scenery;

    /** La captura de una app, como si lo fuera. */
    private static final class Card extends View {
        final CardLine line = new CardLine(this);
        private final int color;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        float corner;

        Card(Context context, int color) {
            super(context);
            this.color = color;
            getOverlay().add(line);
            setClipToOutline(true);
            setOutlineProvider(new ViewOutlineProvider() {
                @Override
                public void getOutline(View view, Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), corner);
                }
            });
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float unit = getWidth() / 20f;
            canvas.drawColor(0xFFF4F4F7);
            paint.setColor(color);
            canvas.drawRect(0f, 0f, getWidth(), 6.4f * unit, paint);
            for (int i = 0; i < 7; i++) {
                float y = (9.4f + 4.2f * i) * unit;
                paint.setColor(0x33000000);
                canvas.drawCircle(3f * unit, y, 1.2f * unit, paint);
                canvas.drawRoundRect(5.4f * unit, y - 0.8f * unit, (16f - i % 3 * 2f) * unit, y - 0.1f * unit,
                        unit, unit, paint);
                paint.setColor(0x1F000000);
                canvas.drawRoundRect(5.4f * unit, y + 0.5f * unit, (12f + i % 2 * 3f) * unit, y + 1.1f * unit,
                        unit, unit, paint);
            }
        }
    }

    RecentsPreview(Context context) {
        super(context);
        setClipChildren(false);
        for (int color : new int[] {SampleDesk.COLORS[1], SampleDesk.COLORS[0], SampleDesk.COLORS[2]}) {
            Card card = new Card(context, color);
            cards.add(card);
            addView(card, new LayoutParams(1, 1));
        }
        below = new LinearLayout(context);
        below.setClipChildren(false);
        button(R.string.sample_recents_screenshot);
        button(R.string.sample_recents_clear);
        addView(below, new LayoutParams(LayoutParams.WRAP_CONTENT, Math.round(dp(40))));
        chip = text(R.string.sample_recents_app);
        chip.setPadding(Math.round(dp(9)), 0, 0, 0);
        icon(chip, dot(SampleDesk.COLORS[1]), 20, 8);
        chip.setClipToOutline(true);
        chip.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                int width = Math.round(dp(NARROW_DP + (WIDE_DP - NARROW_DP) * wide.get()));
                outline.setRoundRect(0, 0, width, view.getHeight(), Slab.corner(settings, view.getHeight()));
            }
        });
        addView(chip, new LayoutParams(Math.round(dp(WIDE_DP + 24)), Math.round(dp(CHIP_DP))));
        menu = new LinearLayout(context);
        menu.setOrientation(LinearLayout.VERTICAL);
        menu.setClipChildren(false);
        row(R.string.sample_menu_info);
        row(R.string.sample_recents_split);
        row(R.string.sample_recents_close);
        addView(menu, new LayoutParams(Math.round(dp(WIDE_DP)), LayoutParams.WRAP_CONTENT));
        setVisibility(INVISIBLE);
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }

    private static Drawable dot(int color) {
        GradientDrawable dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        dot.setColor(color);
        return dot;
    }

    private TextView text(int name) {
        TextView text = new TextView(getContext());
        text.setText(name);
        text.setGravity(Gravity.CENTER_VERTICAL);
        text.setSingleLine();
        // No crece con la letra del sistema: es un dibujo.
        text.setTextSize(TypedValue.COMPLEX_UNIT_PX, dp(13));
        return text;
    }

    private void icon(TextView text, Drawable icon, int size, int gap) {
        icon.setBounds(0, 0, Math.round(dp(size)), Math.round(dp(size)));
        text.setCompoundDrawablesRelative(icon, null, null, null);
        text.setCompoundDrawablePadding(Math.round(dp(gap)));
    }

    private void button(int name) {
        TextView button = text(name);
        button.setPadding(Math.round(dp(16)), 0, Math.round(dp(16)), 0);
        LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT,
                LayoutParams.MATCH_PARENT);
        if (!buttons.isEmpty()) at.setMarginStart(Math.round(dp(10)));
        below.addView(button, at);
        buttons.add(button);
    }

    private void row(int name) {
        TextView row = text(name);
        row.setPadding(Math.round(dp(18)), 0, Math.round(dp(18)), 0);
        menu.addView(row, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, Math.round(dp(ROW_DP))));
        rows.add(row);
    }

    void setScenery(Scenery scenery) {
        this.scenery = scenery;
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        getViewTreeObserver().addOnPreDrawListener(this);
    }

    @Override
    protected void onDetachedFromWindow() {
        getViewTreeObserver().removeOnPreDrawListener(this);
        super.onDetachedFromWindow();
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        int width = Math.round(CARD * getWidth());
        int height = Math.round(CARD * getHeight());
        for (Card card : cards) card.layout(0, 0, width, height);
        below.setTranslationX((getWidth() - below.getWidth()) / 2f);
        below.setTranslationY((TOP + CARD) * getHeight() + dp(22));
        arrange();
    }

    /** Dónde va cada tarjeta ahora, y lo que llevan encima. */
    private void arrange() {
        if (getWidth() == 0) return;
        float in = shrunk.get();
        float width = CARD * getWidth();
        float small = Prefs.RECENTS_CORNERS.get(settings)
                ? dp(CORNER_DP * Prefs.PILL_CORNERS.percent(settings)) : dp(STOCK_CORNER_DP);
        // Es una pantalla más pequeña que la de verdad.
        small *= CARD;
        for (int i = 0; i < cards.size(); i++) {
            Card card = cards.get(i);
            float away = i - page.get();
            float scale = (1f + (CARD - 1f) * in) / CARD;
            float middle = getWidth() / 2f + away * (width + dp(GAP_DP)) * scale;
            float top = TOP * getHeight() * in;
            card.setPivotX(0f);
            card.setPivotY(0f);
            card.setScaleX(scale);
            card.setScaleY(scale);
            card.setTranslationX(middle - width * scale / 2f);
            card.setTranslationY(top);
            card.corner = (dp(SCREEN_DP) + (small - dp(SCREEN_DP)) * Math.min(1f, in)) / scale;
            card.invalidateOutline();
            boolean lined = Prefs.RECENTS_LINE.get(settings);
            card.line.follow(0f, 0f, card.getWidth(), card.getHeight(), card.corner, !lined ? 0f
                    : Math.max(0f, Math.min(1f, in)) * (1f - (1f - ASIDE) * Math.min(1f, Math.abs(away))));
        }
        chip.setTranslationX(cards.get(0).getTranslationX() + dp(9));
        chip.setTranslationY(cards.get(0).getTranslationY() + dp(9));
        chip.setAlpha(Math.max(0f, Math.min(1f, 4f * in - 3f)));
        below.setAlpha(Math.max(0f, Math.min(1f, 4f * in - 3f)));
        chip.invalidateOutline();
        menu.setTranslationX(chip.getTranslationX());
        menu.setTranslationY(chip.getTranslationY() + dp(CHIP_DP + 2));
    }

    @Override
    public boolean onPreDraw() {
        if (getVisibility() != VISIBLE) return true;
        if (chip.getBackground() instanceof Slab slab) {
            int width = Math.round(dp(NARROW_DP + (WIDE_DP - NARROW_DP) * wide.get()));
            rect.set(0, 0, width, chip.getHeight());
            slab.setShape(rect, Slab.corner(settings, chip.getHeight()));
            slab.show(chip.getAlpha() > 0f, 0);
            if (slab.follow()) chip.setTextColor(slab.ink());
            if (card != null) {
                from.set(rect);
                from.offset(chip.getTranslationX() - menu.getTranslationX(),
                        chip.getTranslationY() - menu.getTranslationY());
                cover.rewind();
                float round = Slab.corner(settings, from.height());
                cover.addRoundRect(from, round, round, Path.Direction.CW);
                card.comeFrom(cover);
            }
        }
        for (int i = 0; i < buttons.size(); i++) {
            TextView button = buttons.get(i);
            if (!(button.getBackground() instanceof Slab slab)) continue;
            slab.show(below.getAlpha() > 0f, 45L * i);
            if (slab.follow()) button.setTextColor(slab.ink());
        }
        return true;
    }

    private void slab(TextView view, int slowdown) {
        Slab slab = new Slab(view);
        slab.setSlowdown(slowdown);
        slab.dress(settings, scenery);
        view.setBackground(slab);
    }

    /** @return lo que tarda, en milisegundos */
    long play(Bundle settings, int slowdown, PanelPreview.Later later) {
        this.settings = settings;
        boolean dressed = Prefs.RECENTS_BUTTONS.get(settings);
        for (Card card : cards) {
            card.line.dress(settings);
            card.line.setColor(card.color);
        }
        for (TextView button : buttons) {
            if (dressed) slab(button, slowdown);
            else stock(button);
        }
        if (dressed) {
            slab(chip, slowdown);
            ((Slab) chip.getBackground()).setColor(SampleDesk.COLORS[1]);
        }
        else stock(chip);
        shrunk.set(0f);
        setVisibility(VISIBLE);
        arrange();
        Motion motion = Prefs.MOTION.get(settings);
        later.run(500, () -> shrunk.bounceTo(1f, SHRINK_MS * motion.pace() * slowdown, 0.9f));
        long at = 1000 + 700L * slowdown;
        for (int to : new int[] {1, 0}) {
            later.run(at, () -> page.bounceTo(to, SWIPE_MS * slowdown, 0.88f));
            at += 300 + 650L * slowdown;
        }
        if (!dressed) return at;
        later.run(at, () -> buttons.get(0).setPressed(true));
        later.run(at + 220, () -> buttons.get(0).setPressed(false));
        at += 500 + 400L * slowdown;
        later.run(at, () -> open(motion, slowdown));
        at += 900 + 900L * slowdown;
        later.run(at, () -> {
            wide.springTo(0f, 260 * slowdown);
            move(false);
        });
        return at + 300 + 500L * slowdown;
    }

    /** Más o menos como los de Android. */
    private void stock(TextView view) {
        GradientDrawable back = new GradientDrawable();
        back.setColor(0xFF33353F);
        back.setCornerRadius(dp(20));
        view.setBackground(back);
        view.setTextColor(0xFFE2E2EA);
    }

    private void open(Motion motion, int slowdown) {
        card = new MenuCard(menu);
        card.setSlowdown(slowdown);
        card.setSnug();
        card.setColor(SampleDesk.COLORS[1]);
        card.dress(settings, scenery);
        menu.setBackground(card.back());
        menu.setVisibility(VISIBLE);
        float left = chip.getTranslationX() - menu.getTranslationX();
        float top = chip.getTranslationY() - menu.getTranslationY();
        card.lay(new RectF(left, top, left + dp(NARROW_DP), top + chip.getHeight()), rows, List.of());
        for (View row : rows) {
            row.setBackground(card.touch());
            ((TextView) row).setTextColor(ColorStateList.valueOf(card.ink()));
        }
        wide.bounceTo(1f, 300 * motion.pace() * slowdown, motion.damping(0.7f));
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
        page.set(0f);
        shrunk.set(0f);
        wide.set(0f);
        for (TextView button : buttons) button.setPressed(false);
        for (TextView view : slabs()) {
            if (view.getBackground() instanceof Slab slab) slab.undress();
        }
        menu.setVisibility(INVISIBLE);
        setVisibility(INVISIBLE);
    }

    private List<TextView> slabs() {
        List<TextView> all = new ArrayList<>(buttons);
        all.add(chip);
        return all;
    }
}
