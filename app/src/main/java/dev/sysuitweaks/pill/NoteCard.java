package dev.sysuitweaks.pill;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.View;

import dev.sysuitweaks.Prefs;

/**
 * El fondo de una notificación en el panel, a juego con la tarjeta que cae de la isla. Ocupa el sitio
 * del color liso de Android, que sigue diciendo su forma, su tamaño y si deja ver lo de detrás.
 */
public final class NoteCard extends GradientDrawable {
    public static final int CORNER_DP = 28;
    private static final float LINE_DP = 1f;
    /** Arriba es negra, como la isla; el color llega poco a poco. */
    private static final float[] AT = {0f, 0.3f, 1f};
    /** En claro, lo mismo al revés: blanca, y teñida al final. */
    private static final float ON_LIGHT = 0.72f;
    /** Con el panel a medio abrir, lo que le falta a cada una por llegar. */
    private static final float SMALLEST = 0.9f;
    private static final float LATER = 0.07f;
    private static final int LATEST = 6;
    private static final int RISE_DP = 18;
    /** Lo que se hunde al pulsarla. */
    private static final float SUNK = 0.03f;

    /** Con esta altura ya no se ve nada, y con esta se ve del todo. */
    private static final int FLAT_DP = 12;
    private static final int WHOLE_DP = 36;
    /** La opacidad de su texto más flojo. */
    private static final float SOFT = 0.8f;

    public final View view;
    /** Lo que había en su sitio. */
    public final Drawable original;
    private Bundle settings = Bundle.EMPTY;
    private int given;
    private int app;
    private boolean chosen;
    private boolean own;
    private boolean lined = true;

    private Scenery scenery;
    private float awake = 1f;
    private float fade = 1f;
    private int limit;
    private Shader frost;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF shape = new RectF();
    private final Matrix matrix = new Matrix();
    private final int[] place = new int[2];
    private final int[] drawn = new int[2];
    private float[] radii = new float[8];

    /** @param view donde se pinta */
    public NoteCard(View view, Drawable original) {
        this.view = view;
        this.original = original;
    }

    public void setSettings(Bundle settings) {
        if (this.settings == settings) return;
        this.settings = settings;
        dress();
    }

    /** Ha cambiado el color principal. */
    public void recolor() {
        dress();
    }

    /**
     * @param color el de la app, o 0 si no se sabe
     * @param chosen si lo ha elegido el usuario: entonces manda sobre el del estilo
     * @param own si la notificación trae su propio fondo, que se respeta
     */
    public void setApp(int color, boolean chosen, boolean own) {
        if (app == color && this.chosen == chosen && this.own == own) return;
        app = color;
        this.chosen = chosen;
        this.own = own;
        dress();
    }

    /** @param lined sin línea si no es de ninguna app, como donde se recogen las que no caben */
    public void setLined(boolean lined) {
        if (this.lined == lined) return;
        this.lined = lined;
        dress();
    }

    /** @param scenery el fondo de pantalla, si lo tiene justo detrás y sin desenfocar; si no, null */
    public void setScenery(Scenery scenery) {
        if (this.scenery == scenery) return;
        this.scenery = scenery;
        frost = null;
        dress();
    }

    /** @param awake 0 en la pantalla siempre activa: negra y sin línea, como todo lo demás */
    public void setAwake(float awake) {
        if (this.awake == awake) return;
        this.awake = awake;
        view.invalidate();
    }

    /** @param fade 0..1, cuánto se ve */
    public void setFade(float fade) {
        if (this.fade == fade) return;
        this.fade = fade;
        view.invalidate();
    }

    /** @param limit lo más alta que puede ser, en píxeles; 0 o menos si no hay límite */
    public void setLimit(int limit) {
        if (this.limit == limit) return;
        this.limit = limit;
        view.invalidate();
    }

    @Override
    public void setBounds(int left, int top, int right, int bottom) {
        super.setBounds(left, top, right, limit > 0 ? Math.min(bottom, top + limit) : bottom);
    }

    /** Se viste igual que otra; las esquinas son cosa suya. */
    public void take(NoteCard other) {
        settings = other.settings;
        given = other.given;
        app = other.app;
        chosen = other.chosen;
        own = other.own;
        lined = other.lined;
        if (scenery != other.scenery) frost = null;
        scenery = other.scenery;
        awake = other.awake;
        dress();
    }

    /** @return si hay que volver a pintarla porque el fondo que enseña ya no es el que tiene detrás */
    public boolean hasMoved() {
        if (!isFrosted()) return false;
        view.getLocationOnScreen(place);
        return place[0] != drawn[0] || place[1] != drawn[1];
    }

    private boolean isFrosted() {
        return scenery != null && !own && Prefs.PILL_MATERIAL.get(settings) != Material.PLAIN;
    }

    /** Lo llama Android al cambiar de color; translúcido si detrás está desenfocado. */
    @Override
    public void setColor(int color) {
        given = color;
        dress();
    }

    private void dress() {
        float density = view.getResources().getDisplayMetrics().density;
        boolean light = Color.luminance(given) > 0.5f;
        boolean clear = isFrosted() || Color.alpha(given) < 255
                && Prefs.PILL_MATERIAL.get(settings) != Material.PLAIN;
        float opacity = clear ? Prefs.PANEL_OPACITY.percent(settings) : 1f;
        int start = light ? Color.WHITE : Color.BLACK;
        // Sobre un fondo de pantalla muy claro, lo que haga falta para que se lea.
        if (isFrosted()) {
            opacity = Math.min(1f, Tone.opacityFor(light ? Color.BLACK : Color.WHITE, SOFT, start,
                    scenery.brightest, opacity));
        }
        int content = app == 0 ? Color.WHITE : app;
        int tint = chosen ? content : switch (Prefs.ISLAND_TINT.get(settings)) {
            case CONTENT -> content;
            case ACCENT -> Outline.main(view.getContext(), settings);
            case BLACK -> start;
        };
        int end = light ? Tone.lighten(tint, ON_LIGHT) : Tone.darken(tint, IslandView.TINT_LUMINANCE);
        if (own) {
            super.setColor(given);
        } else {
            setColors(new int[] {PillView.withAlpha(start, opacity),
                    PillView.withAlpha(start, opacity), PillView.withAlpha(end, opacity)}, AT);
        }
        int width = Math.max(1, Math.round(LINE_DP * density));
        if (Prefs.OUTLINE.get(settings) && lined) {
            setStroke(width, Outline.color(view.getContext(), settings, content, chosen,
                    light ? Color.BLACK : Color.WHITE));
        } else if (clear || Prefs.PILL_BORDER.get(settings)) {
            setStroke(width, PillView.withAlpha(light ? Color.BLACK : Color.WHITE, 0.1f));
        } else {
            setStroke(0, Color.TRANSPARENT);
        }
        view.invalidate();
    }

    @Override
    public void setCornerRadii(float[] radii) {
        super.setCornerRadii(radii);
        this.radii = radii == null ? new float[8] : radii.clone();
    }

    @Override
    public void draw(Canvas canvas) {
        // A las que no caben, Android las aplasta hasta dejarlas en nada: solo se vería la línea, como una raya.
        float density = view.getResources().getDisplayMetrics().density;
        float room = (getBounds().height() / density - FLAT_DP) / (WHOLE_DP - FLAT_DP);
        float shown = fade * Math.max(0f, Math.min(1f, room));
        if (shown <= 0f) return;
        if (shown >= 1f) {
            paint(canvas);
            return;
        }
        shape.set(getBounds());
        int layer = canvas.saveLayerAlpha(shape, Math.round(255 * shown));
        paint(canvas);
        canvas.restoreToCount(layer);
    }

    private void paint(Canvas canvas) {
        if (isFrosted()) {
            shape.set(getBounds());
            path.rewind();
            path.addRoundRect(shape, radii, Path.Direction.CW);
            view.getLocationOnScreen(drawn);
            paint.setShader(frost());
            paint.setColorFilter(Surface.VIVID);
            paint.setAlpha(255);
            canvas.drawPath(path, paint);
            paint.setShader(null);
            paint.setColorFilter(null);
        }
        super.draw(canvas);
        // Con el tema claro el texto es negro: ahí no se puede apagar.
        if (awake < 1f && Color.luminance(given) <= 0.5f) {
            shape.set(getBounds());
            path.rewind();
            path.addRoundRect(shape, radii, Path.Direction.CW);
            paint.setColor(PillView.withAlpha(Color.BLACK, 1f - awake));
            canvas.drawPath(path, paint);
        }
    }

    private Shader frost() {
        if (frost == null) frost = scenery.shader();
        scenery.place(matrix, drawn[0], drawn[1]);
        frost.setLocalMatrix(matrix);
        return frost;
    }

    /** @return las esquinas de todas, en px */
    public static float corner(Bundle settings, float density) {
        return CORNER_DP * density * Prefs.PILL_CORNERS.percent(settings);
    }

    /**
     * Cómo se ve mientras llega o se pulsa: solo mueve lo ya pintado, no hay que pintar nada de nuevo.
     *
     * @param opened 0..1, cuánto se ha abierto el panel
     * @param index la primera es la 0, y llega antes
     * @param pressed 0..1; puede pasarse al rebotar
     * @return si hay algo que cambiar
     */
    public static boolean pose(Matrix out, View card, float opened, int index, float pressed) {
        out.reset();
        float wait = LATER * Math.min(index, LATEST);
        float arrived = Blob.clamp((opened - wait) / (1f - wait));
        arrived = 1f - (1f - arrived) * (1f - arrived);
        float scale = (SMALLEST + (1f - SMALLEST) * arrived) * (1f - SUNK * pressed);
        if (arrived >= 1f && pressed == 0f) return false;
        // Se aplica con la vista ya en su sitio, pero antes de moverla.
        float x = card.getTranslationX() + card.getWidth() / 2f;
        // Llegan desde arriba, que es de donde salen; al pulsarlas se hunden por el centro.
        float y = card.getTranslationY() + (arrived < 1f ? 0f : card.getHeight() / 2f);
        out.setScale(scale, scale, x, y);
        out.postTranslate(0f, -(1f - arrived) * RISE_DP
                * card.getResources().getDisplayMetrics().density);
        return true;
    }

    /** El color que más destaca de un icono. */
    public static int colorOf(Drawable icon) {
        return Palette.of(icon);
    }
}
