package dev.sysuitweaks.pill;

import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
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

    /** @param blurred si lo que hay detrás se ve desenfocado */
    public void draw(Canvas canvas, float left, float top, float right, float bottom, boolean blurred) {
        float corner = dp(Math.max(LEAST_CORNER_DP, CORNER_DP * Prefs.PILL_CORNERS.percent(settings)));
        // Solo tiene esquinas arriba: las de abajo quedan fuera de la pantalla.
        shape.set(left - dp(BEYOND_DP), top, right + dp(BEYOND_DP), bottom + corner);
        float opacity = Color.alpha(look.off()) / 255f;
        if (!blurred) opacity = Math.max(opacity, LEAST_OPACITY);
        paint.setColor(PillView.withAlpha(look.off() | 0xFF000000, opacity));
        canvas.drawRoundRect(shape, corner, corner, paint);
        surface.edge(canvas, shape, corner, 1f);
        outline.draw(canvas, shape, corner, around, 1f);
    }

    private float dp(float value) {
        return value * view.getResources().getDisplayMetrics().density;
    }
}
