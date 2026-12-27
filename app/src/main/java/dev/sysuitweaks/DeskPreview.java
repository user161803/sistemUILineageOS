package dev.sysuitweaks;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.os.Bundle;

import dev.sysuitweaks.anim.Motion;
import dev.sysuitweaks.pill.Glide;
import dev.sysuitweaks.pill.IconLook;
import dev.sysuitweaks.pill.PageDots;

/** El escritorio de la vista previa: se pasa de página un par de veces y se tocan un icono y otro. */
final class DeskPreview extends SampleDesk {
    private static final int PAGES = 3;
    /** Las filas de cada página. Debajo van los puntos y las apps de abajo, que no se mueven. */
    private static final int LAST = 4 * COLUMNS;
    private static final float HIGHER_DP = 9f;
    private static final float DOT_DP = 3.5f;
    private static final float PITCH_DP = 12f;
    private static final int SWIPE_MS = 520;
    private static final float SUNK = 0.88f;
    private static final int[] TOUCHED = {9, 6};

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final PageDots dots = new PageDots(this);
    private final Glide page = new Glide(this::invalidate, 1f / 500);
    private final Glide press = new Glide(this::invalidate, 1f / 500);
    private Bundle settings = Bundle.EMPTY;
    private IconLook look;
    private int touched;

    DeskPreview(Context context) {
        super(context, -1);
        press.set(1f);
        setVisibility(INVISIBLE);
    }

    /** @return lo que tarda, en milisegundos */
    long play(Bundle settings, int slowdown, PanelPreview.Later later) {
        this.settings = settings;
        Motion motion = Prefs.MOTION.get(settings);
        dots.dress(settings, slowdown);
        look = Prefs.DESK_THEMED.get(settings) ? IconLook.of(getContext(), settings) : null;
        setVisibility(VISIBLE);
        long at = 500;
        for (int to : new int[] {1, 2, 0}) {
            later.run(at, () -> page.bounceTo(to, SWIPE_MS * slowdown, 0.86f));
            at += 350 + 600L * slowdown;
        }
        if (!Prefs.DESK_PRESS.get(settings)) return at;
        for (int icon : TOUCHED) {
            later.run(at, () -> {
                touched = icon;
                press.springTo(SUNK, 190 * motion.pace() * slowdown);
            });
            at += 260L * slowdown;
            later.run(at, () -> press.bounceTo(1f, 460 * motion.pace() * slowdown, motion.damping(0.5f)));
            at += 250 + 450L * slowdown;
        }
        return at;
    }

    void stop() {
        page.set(0f);
        press.set(1f);
        setVisibility(INVISIBLE);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        for (int on = 0; on < PAGES; on++) {
            float aside = (on - page.get()) * getWidth();
            if (Math.abs(aside) >= getWidth()) continue;
            for (int i = COLUMNS; i < LAST; i++) {
                float size = on == 0 && i == touched ? press.get() : 1f;
                icon(canvas, i + 3 * on, x(i) + aside, y(i) - dp(HIGHER_DP), size);
            }
        }
        for (int i = LAST; i < LAST + COLUMNS; i++) icon(canvas, i, x(i), y(i), 1f);
        if (!Prefs.DESK_DOTS.get(settings)) return;
        int save = canvas.save();
        // Los dibuja en medio de la vista: aquí van entre las páginas y lo de abajo.
        canvas.translate(0f, (y(LAST - 1) + y(LAST) - dp(HIGHER_DP) - getHeight()) / 2f);
        dots.draw(canvas, dp(DOT_DP), dp(PITCH_DP), PAGES, page.get(), Color.WHITE, 1f, null);
        canvas.restoreToCount(save);
    }

    private void icon(Canvas canvas, int which, float x, float y, float size) {
        paint.setColor(look != null ? look.back() : COLORS[which % COLORS.length]);
        canvas.drawCircle(x, y, dp(ICON_DP) / 2f * size, paint);
        paint.setColor(look != null ? look.front() : 0xE6FFFFFF);
        float half = dp(8f) * size;
        float round = which % 3 == 0 ? half : which % 3 == 1 ? half * 0.4f : half * 0.7f;
        float tall = which % 3 == 2 ? half * 0.65f : half;
        canvas.drawRoundRect(x - half, y - tall, x + half, y + tall, round, round, paint);
    }
}
