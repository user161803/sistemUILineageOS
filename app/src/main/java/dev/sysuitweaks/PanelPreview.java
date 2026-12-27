package dev.sysuitweaks;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

import dev.sysuitweaks.anim.Motion;
import dev.sysuitweaks.pill.Glide;
import dev.sysuitweaks.pill.NoteCard;
import dev.sysuitweaks.pill.Scenery;

/** El panel de notificaciones de la vista previa: se abre, llega una más y se pulsa otra. */
final class PanelPreview extends FrameLayout {
    private static final int TOP_DP = 58;
    private static final int SIDE_DP = 14;
    private static final int CARD_DP = 74;
    private static final int SPACE_DP = 8;
    private static final int DROP_DP = 46;
    private static final int JOINED_DP = 2;
    private static final int JOINED_CORNER_DP = 4;
    /** Más o menos lo que pone Android sobre el fondo desenfocado. */
    private static final int DARK = 0x8C1B1B1F;
    private static final int LIGHT = 0x99FFFFFF;
    /** Como los de Android. */
    private static final float DAMPING = 0.68f;
    private static final int[] COLORS = {0xFF25D366, 0xFF4285F4, 0xFFEA4335, 0xFFFBBC04};

    private final class Card {
        final LinearLayout view = new LinearLayout(getContext());
        final NoteCard back = new NoteCard(view, null);
        /** En qué puesto va. */
        final Glide place = Glide.fraction(PanelPreview.this::arrange);
        final Glide press = Glide.fraction(PanelPreview.this::arrange);
        final Glide shown = Glide.fraction(PanelPreview.this::arrange);
        final Matrix matrix = new Matrix();
    }

    private final List<Card> cards = new ArrayList<>();
    private final Glide opened = Glide.fraction(this::arrange);
    private final boolean dark;
    private Motion motion = Motion.NATURAL;
    private int space;
    private int slowdown = 1;

    PanelPreview(Context context) {
        super(context);
        dark = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        int[][] texts = {{R.string.sample_message, R.string.sample_text},
                {R.string.sample_app, R.string.sample_message},
                {R.string.sample_title, R.string.sample_artist},
                {R.string.sample_app, R.string.sample_text}};
        for (int i = 0; i < COLORS.length; i++) {
            Card card = new Card();
            card.view.setGravity(Gravity.CENTER_VERTICAL);
            card.view.setPadding(dp(16), 0, dp(16), 0);
            View icon = new View(context);
            icon.setBackground(PreviewView.dot(COLORS[i]));
            card.view.addView(icon, new LinearLayout.LayoutParams(dp(34), dp(34)));
            LinearLayout words = new LinearLayout(context);
            words.setOrientation(LinearLayout.VERTICAL);
            words.setPadding(dp(14), 0, 0, 0);
            words.addView(text(texts[i][0], 16, 1f));
            words.addView(text(texts[i][1], 14, 0.75f));
            card.view.addView(words);
            card.view.setBackground(card.back);
            card.back.setColor(dark ? DARK : LIGHT);
            card.back.setApp(COLORS[i], false, false);
            LayoutParams params = new LayoutParams(LayoutParams.MATCH_PARENT, dp(CARD_DP));
            params.leftMargin = params.rightMargin = dp(SIDE_DP);
            addView(card.view, params);
            cards.add(card);
        }
        setVisibility(INVISIBLE); // Hasta que se abra.
    }

    private TextView text(int what, int size, float alpha) {
        TextView view = new TextView(getContext());
        view.setText(what);
        view.setTextColor(dark ? Color.WHITE : Color.BLACK);
        view.setAlpha(alpha);
        // No crece con la letra del sistema: es un dibujo.
        view.setTextSize(TypedValue.COMPLEX_UNIT_PX, dp(size));
        return view;
    }

    /** @param scenery lo que hay detrás; se ve ya desenfocado, como en el panel */
    void setScenery(Scenery scenery) {
        Drawable behind = new BitmapDrawable(getResources(), scenery.blurred());
        behind.setTint(dark ? 0x59000000 : 0x40FFFFFF);
        behind.setTintMode(android.graphics.PorterDuff.Mode.SRC_ATOP);
        setBackground(behind);
    }

    interface Later {
        void run(long millis, Runnable step);
    }

    /** @return lo que tarda, en milisegundos */
    long play(Bundle settings, int slowdown, Later later) {
        this.slowdown = slowdown;
        motion = Prefs.MOTION.get(settings);
        boolean split = Prefs.PANEL_SPLIT.get(settings);
        space = dp(split ? SPACE_DP : JOINED_DP);
        float corner = NoteCard.corner(settings, getResources().getDisplayMetrics().density);
        float joined = Math.min(corner, dp(JOINED_CORNER_DP));
        opened.set(0f);
        for (int i = 0; i < cards.size(); i++) {
            Card card = cards.get(i);
            card.back.setSettings(settings);
            // La primera llega después, y entonces las demás le dejan sitio.
            card.place.set(Math.max(0, i - 1));
            card.shown.set(i == 0 ? 0f : 1f);
            card.press.set(0f);
            float top = split || i == 0 ? corner : joined;
            float bottom = split || i == cards.size() - 1 ? corner : joined;
            card.back.setCornerRadii(new float[] {
                    top, top, top, top, bottom, bottom, bottom, bottom});
        }
        float pace = motion.pace() * slowdown;
        later.run(200, () -> opened.springTo(1f, 620 * pace));
        later.run(1300 + 300L * slowdown, () -> {
            for (int i = 1; i < cards.size(); i++) {
                cards.get(i).place.bounceTo(i, 420 * pace, motion.damping(DAMPING));
            }
            cards.get(0).shown.springTo(1f, 420 * pace);
        });
        Card pressed = cards.get(1);
        later.run(2300 + 700L * slowdown, () -> pressed.press.springTo(1f, 160 * pace));
        later.run(2600 + 900L * slowdown,
                () -> pressed.press.bounceTo(0f, 420 * pace, motion.damping(0.55f)));
        later.run(3300 + 1300L * slowdown, () -> opened.springTo(0f, 480 * pace));
        return 3500 + 1800L * slowdown;
    }

    void stop() {
        opened.set(0f);
    }

    private void arrange() {
        float open = Math.max(0f, opened.get());
        setVisibility(open > 0f ? VISIBLE : INVISIBLE);
        setAlpha(Math.min(1f, 2f * open));
        for (int i = 0; i < cards.size(); i++) {
            Card card = cards.get(i);
            float shown = Math.max(0f, card.shown.get());
            // Bajan todas juntas, como tirando del panel; cada una acaba de llegar a su tiempo.
            card.view.setTranslationY(dp(TOP_DP) - (1f - Math.min(1f, open)) * dp(DROP_DP)
                    + card.place.get() * (dp(CARD_DP) + space));
            card.view.setAlpha(Math.min(1f, 1.5f * shown));
            NoteCard.pose(card.matrix, card.view, Math.min(open, shown), i, card.press.get());
            card.view.setAnimationMatrix(card.matrix);
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
