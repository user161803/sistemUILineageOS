package dev.sysuitweaks.pill;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.Bundle;
import android.view.View;

import dev.sysuitweaks.Prefs;

/** La línea que rodea a la isla, a la píldora y a la burbuja, del color de lo que enseñan. */
final class Outline {
    private static final float WIDTH_DP = 1.5f;
    /** Lo clara que tiene que ser para verse sobre negro, y lo oscura, sobre un fondo claro. */
    private static final float ON_DARK = 0.25f;
    private static final float ON_LIGHT = 0.3f;
    private static final int FADE_MS = 420;

    private final View view;
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF inner = new RectF();
    /** 0 con el color de antes, 1 con el de ahora. */
    private final Glide fade;
    private int before;
    private int now;
    private boolean on;
    private Bundle settings = Bundle.EMPTY;

    Outline(View view) {
        this.view = view;
        fade = Glide.fraction(view::invalidate);
        fade.set(1f);
        line.setStyle(Paint.Style.STROKE);
    }

    void setSettings(Bundle settings) {
        this.settings = settings;
        on = Prefs.OUTLINE.get(settings);
    }

    boolean isOn() {
        return on;
    }

    /**
     * @param content el de lo que enseña
     * @param chosen si lo ha elegido el usuario para esa app: entonces manda sobre el del estilo
     * @param text el del texto, que dice si el fondo es claro u oscuro
     */
    int color(int content, boolean chosen, int text) {
        return color(view.getContext(), settings, content, chosen, text);
    }

    static int color(Context context, Bundle settings, int content, boolean chosen, int text) {
        int color = chosen ? content : switch (Prefs.ISLAND_TINT.get(settings)) {
            case CONTENT -> content;
            case ACCENT -> main(context, settings);
            case BLACK -> Color.GRAY;
        };
        return text == Color.BLACK ? Tone.darken(color, ON_LIGHT)
                : color == Color.GRAY ? color : Tone.lighten(color, ON_DARK);
    }

    static int main(Context context, Bundle settings) {
        return MainColor.of(settings, context.getColor(android.R.color.system_accent1_300));
    }

    /** Para quien no lleve la cuenta de los cambios: pasa de un color a otro poco a poco. */
    void setColor(int color, boolean atOnce) {
        if (color != now) {
            before = shown();
            now = color;
            fade.set(0f);
            fade.springTo(1f, FADE_MS);
        }
        if (atOnce) fade.set(1f);
    }

    int shown() {
        return Tone.mix(before, now, Blob.clamp(fade.get()));
    }

    boolean isMoving() {
        return fade.isMoving();
    }

    void draw(Canvas canvas, RectF shape, float corner, int color, float alpha) {
        if (!on || alpha <= 0f) return;
        float width = width();
        inner.set(shape);
        inner.inset(width / 2f, width / 2f);
        float round = Math.max(0f, corner - width / 2f);
        line.setStrokeWidth(width);
        line.setColor(PillView.withAlpha(color, Math.min(1f, alpha)));
        canvas.drawRoundRect(inner, round, round, line);
    }

    float width() {
        return WIDTH_DP * view.getResources().getDisplayMetrics().density;
    }

    /** @param inside por donde pasa la línea, ya metida hacia dentro: así no hay que recortar nada */
    void drawAlong(Canvas canvas, Path inside, int color, float alpha) {
        if (!on || alpha <= 0f) return;
        line.setStrokeWidth(width());
        line.setColor(PillView.withAlpha(color, Math.min(1f, alpha)));
        canvas.drawPath(inside, line);
    }

    void draw(Canvas canvas, Path shape, int color, float alpha) {
        if (!on || alpha <= 0f) return;
        // La mitad de fuera se recorta.
        line.setStrokeWidth(2f * width());
        line.setColor(PillView.withAlpha(color, Math.min(1f, alpha)));
        int save = canvas.save();
        canvas.clipPath(shape);
        canvas.drawPath(shape, line);
        canvas.restoreToCount(save);
    }
}
