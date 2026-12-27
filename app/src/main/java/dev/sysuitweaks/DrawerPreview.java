package dev.sysuitweaks;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;

import dev.sysuitweaks.anim.Motion;
import dev.sysuitweaks.pill.DrawerSheet;
import dev.sysuitweaks.pill.Glide;
import dev.sysuitweaks.pill.Scenery;
import dev.sysuitweaks.pill.SearchField;

/** El cajón de apps de la vista previa: sube, se busca algo y se va. El desenfoque imita al del launcher. */
@SuppressLint("ViewConstructor")
final class DrawerPreview extends FrameLayout {
    private static final float TOP_DP = 40f;
    private static final float FIELD_TOP_DP = 26f;
    private static final float FIELD_DP = 40f;
    private static final float SIDE_DP = 18f;
    private static final float APPS_TOP_DP = 84f;
    private static final float ROW_DP = 66f;
    private static final float ICON_DP = 42f;
    private static final int APPS = 24;
    /** Las que quedan al buscar. */
    private static final int FOUND = 3;
    private static final int BLUR_DP = 14;
    private static final int RISE_MS = 460;

    private final View behind;
    private final SampleDesk desk;
    private final Sheet sheet;
    private final TextView field;
    private final SearchField around;
    private final Glide open = new Glide(this::arrange, 1f / 500);
    private final Glide found;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int blurred;

    DrawerPreview(Context context) {
        super(context);
        behind = new View(context);
        desk = new SampleDesk(context, -1);
        sheet = new Sheet(context);
        found = Glide.fraction(sheet::invalidate);
        addView(behind, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        addView(desk, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        addView(sheet, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        field = new TextView(context);
        field.setHint(R.string.sample_search);
        field.setGravity(Gravity.CENTER_VERTICAL);
        field.setSingleLine();
        field.setFocusableInTouchMode(false);
        // No crece con la letra del sistema: es un dibujo.
        field.setTextSize(TypedValue.COMPLEX_UNIT_PX, dp(14));
        field.setPadding(px(12), 0, px(12), 0);
        Drawable icon = context.getDrawable(R.drawable.ic_sample_search).mutate();
        icon.setBounds(0, 0, px(18), px(18));
        field.setCompoundDrawablesRelative(icon, null, null, null);
        field.setCompoundDrawablePadding(px(8));
        LayoutParams at = new LayoutParams(LayoutParams.MATCH_PARENT, px(FIELD_DP));
        at.leftMargin = at.rightMargin = px(SIDE_DP);
        at.topMargin = px(TOP_DP + FIELD_TOP_DP);
        addView(field, at);
        around = new SearchField(field);
        field.setBackground(around);
        setVisibility(INVISIBLE);
    }

    /** @param scenery lo que hay detrás; se ve ya desenfocado, como con el cajón abierto */
    void setScenery(Scenery scenery) {
        behind.setBackground(new BitmapDrawable(getResources(), scenery.blurred()));
    }

    /** @return lo que tarda, en milisegundos */
    long play(Bundle settings, int slowdown, PanelPreview.Later later) {
        float rise = RISE_MS * Prefs.MOTION.get(settings).pace() * slowdown;
        sheet.card.dress(settings);
        around.dress(settings, sheet.card.look());
        setVisibility(VISIBLE);
        arrange();
        later.run(600, () -> open.springTo(1f, rise));
        long writes = 1300 + 600L * slowdown;
        later.run(writes, () -> around.setState(new int[] {android.R.attr.state_focused}));
        String name = getContext().getString(R.string.sample_searched);
        for (int i = 1; i <= name.length(); i++) {
            String typed = name.substring(0, i);
            later.run(writes + 250 + 140L * i, () -> field.setText(typed));
        }
        later.run(writes + 420, () -> found.springTo(1f, 260f * slowdown));
        long closes = writes + 1700 + 300L * slowdown;
        later.run(closes, () -> open.springTo(0f, rise));
        return closes + 200 + 500L * slowdown;
    }

    void stop() {
        open.set(0f);
        found.set(0f);
        field.setText("");
        setVisibility(INVISIBLE);
        around.setState(new int[0]);
        arrange();
    }

    private void arrange() {
        float there = Math.max(0f, Math.min(1f, open.get()));
        float away = (1f - there) * getHeight();
        sheet.setTranslationY(away);
        field.setTranslationY(away);
        behind.setAlpha(there);
        int radius = Math.round(dp(BLUR_DP) * there);
        if (radius == blurred) return;
        blurred = radius;
        desk.setRenderEffect(radius == 0 ? null
                : RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.DECAL));
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }

    private int px(float value) {
        return Math.round(dp(value));
    }

    /** El fondo, de donde se tira y las apps. */
    private final class Sheet extends View {
        final DrawerSheet card = new DrawerSheet(this);
        private final RectF bar = new RectF();

        Sheet(Context context) {
            super(context);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (card.look() == null) return;
            float top = dp(TOP_DP);
            card.draw(canvas, 0f, top, getWidth(), getHeight(), true);
            paint.setColor(card.handle());
            bar.set(getWidth() / 2f - dp(14), top + dp(10), getWidth() / 2f + dp(14), top + dp(13));
            canvas.drawRoundRect(bar, dp(2), dp(2), paint);
            float wide = (getWidth() - 2 * dp(SIDE_DP)) / SampleDesk.COLUMNS;
            for (int i = 0; i < APPS; i++) {
                float shown = i < FOUND ? 1f : 1f - found.get();
                if (shown <= 0f) continue;
                float x = dp(SIDE_DP) + (i % SampleDesk.COLUMNS + 0.5f) * wide;
                float y = top + dp(APPS_TOP_DP) + dp(ICON_DP) / 2f + i / SampleDesk.COLUMNS * dp(ROW_DP);
                paint.setColor(SampleDesk.COLORS[i * 5 % SampleDesk.COLORS.length]);
                paint.setAlpha(Math.round(255 * Math.min(1f, shown)));
                canvas.drawCircle(x, y, dp(ICON_DP) / 2f * (0.8f + 0.2f * shown), paint);
                paint.setColor(card.look().ink());
                paint.setAlpha(Math.round(130 * Math.min(1f, shown)));
                float half = dp(i % 3 == 0 ? 12f : 15f);
                canvas.drawRoundRect(x - half, y + dp(26), x + half, y + dp(30), dp(2), dp(2), paint);
            }
        }
    }
}
