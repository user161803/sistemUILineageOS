package dev.sysuitweaks.pill;

import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.Bundle;
import android.view.View;

import dev.sysuitweaks.Prefs;

/**
 * El fondo del cajón de apps, que sube desde abajo. El sitio y el desenfoque de lo que hay detrás son del
 * launcher. No lleva sombra: con toda la pantalla de ancho no se vería, y habría que hacerla entera en cada
 * fotograma.
 */
public final class DrawerSheet {
    /** Sin desenfoque detrás se transparentarían los iconos. */
    private static final float LEAST_OPACITY = 0.92f;
    private static final float CORNER_DP = 38f;
    private static final float LEAST_CORNER_DP = 12f;
    /** Lo que se sale por los lados, para que la línea solo se vea arriba. */
    private static final float BEYOND_DP = 2f;
    private static final float HANDLE = 0.4f;

    private final View view;
    private final Surface surface;
    private final Outline outline;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF shape = new RectF();
    private final Path path = new Path();
    private Bundle settings = Bundle.EMPTY;
    private TileLook look;
    private int around;

    /** @param view cualquiera de su pantalla: dice el tema y las medidas */
    public DrawerSheet(View view) {
        this.view = view;
        surface = new Surface(view);
        outline = new Outline(view);
    }

    public void dress(Bundle settings) {
        this.settings = settings;
        surface.setSettings(settings);
        outline.setSettings(settings);
        // Con el tema, como los nombres de las apps, que los escribe el launcher.
        boolean dark = (view.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        look = TileLook.of(view.getContext(), settings, dark);
        around = Outline.color(view.getContext(), settings, look.on(), false, look.ink());
    }

    public TileLook look() {
        return look;
    }

    /** El color de la barrita de la que se tira. */
    public int handle() {
        return PillView.withAlpha(look.ink(), HANDLE);
    }

    /**
     * @param bend los píxeles que sobresale por el medio el borde de arriba
     * @param blurred si lo que hay detrás se ve desenfocado
     */
    public void draw(Canvas canvas, float left, float top, float right, float bottom, float bend,
            boolean blurred) {
        float corner = dp(Math.max(LEAST_CORNER_DP, CORNER_DP * Prefs.PILL_CORNERS.percent(settings)));
        // Solo tiene esquinas arriba: las de abajo quedan fuera de la pantalla.
        shape.set(left - dp(BEYOND_DP), top, right + dp(BEYOND_DP), bottom + corner);
        float opacity = Color.alpha(look.off()) / 255f;
        if (!blurred) opacity = Math.max(opacity, LEAST_OPACITY);
        paint.setColor(PillView.withAlpha(look.off() | 0xFF000000, opacity));
        if (Math.abs(bend) < 0.5f) {
            canvas.drawRoundRect(shape, corner, corner, paint);
            surface.edge(canvas, shape, corner, 1f);
            outline.draw(canvas, shape, corner, around, 1f);
            return;
        }
        // Solo lo de arriba es una forma cualquiera, que a la GPU le cuesta más; lo demás es un rectángulo.
        // Se juntan en un píxel entero para que no se vea la junta.
        float seam = (float) Math.ceil(top + corner + Math.max(0f, -bend));
        top(0f, corner, bend, seam);
        canvas.drawPath(path, paint);
        canvas.drawRect(shape.left, seam, shape.right, shape.bottom, paint);
        // Los lados solo se ven cuando encoge.
        float sides = left > 0f ? shape.bottom : seam;
        top(surface.edgeWidth() / 2f, corner, bend, sides);
        surface.edgeAlong(canvas, path, shape, 1f);
        top(outline.width() / 2f, corner, bend, sides);
        outline.drawAlong(canvas, path, around, 1f);
    }

    /** El borde de arriba, combado, hasta esa altura por los lados. */
    private void top(float inset, float corner, float bend, float down) {
        float left = shape.left + inset;
        float right = shape.right - inset;
        float top = shape.top + inset;
        float round = corner - inset;
        float middle = (left + right) / 2f;
        // La esquina gira un poco más o un poco menos, y sigue sin quiebro en un arco hasta el medio.
        double turn = Math.atan(2f * bend / (middle - left - round));
        float sweep = 90f - (float) Math.toDegrees(turn);
        float from = left + round - round * (float) Math.sin(turn);
        float drop = round * (1f - (float) Math.cos(turn)) + bend;
        float pull = from + drop / (float) Math.tan(turn);
        path.rewind();
        path.moveTo(left, down);
        path.lineTo(left, top + round);
        path.arcTo(left, top, left + 2f * round, top + 2f * round, 180f, sweep, false);
        path.quadTo(pull, top - bend, middle, top - bend);
        path.quadTo(2f * middle - pull, top - bend, 2f * middle - from, top - bend + drop);
        path.arcTo(right - 2f * round, top, right, top + 2f * round, 360f - sweep, sweep, false);
        path.lineTo(right, down);
    }

    private float dp(float value) {
        return value * view.getResources().getDisplayMetrics().density;
    }
}
