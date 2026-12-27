package dev.sysuitweaks.pill;

import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.Bundle;
import android.view.View;

import dev.sysuitweaks.Prefs;
import dev.sysuitweaks.anim.Motion;

/**
 * Una carpeta abierta. Las vistas, el sitio y los muelles que la mueven son de Android, que la va
 * destapando desde su icono: aquí se pinta lo que hay debajo, y a mitad de camino es una gota. El lado que
 * más lejos va se adelanta, el que se queda junto al icono se retrasa, y las esquinas se redondean hasta
 * que llega.
 */
public final class FolderCard {
    /** Lo que duran los muelles con los que el launcher la abre y la cierra. */
    public static final float SPRING_MS = 322f;
    /** Lo que rebotan. En Android, 0,8 siempre. */
    private static final float OPEN_BOUNCE = 0.76f;
    private static final float CLOSE_BOUNCE = 0.86f;
    /** El muelle de Android no admite 1. */
    private static final float STIFFEST = 0.99f;
    private static final float CORNER_DP = 40f;
    private static final float LEAST_CORNER_DP = 14f;
    private static final int SHADE_DP = 22;
    /** Sin material se transparentarían los iconos que hay debajo. */
    private static final float LEAST_OPACITY = 0.92f;
    /** Lo cerca que se queda de un óvalo a mitad de camino. */
    private static final float ROUNDER = 0.6f;
    private static final float AHEAD = 0.74f;
    private static final float BEHIND = 1.4f;
    private static final float SOFT = 0.72f;

    private final View view;
    private final Pane pane;
    private Bundle settings = Bundle.EMPTY;
    /** El icono del que sale, medido desde donde queda la tarjeta. */
    private final RectF icon = new RectF();
    private final RectF whole = new RectF();
    private final RectF shape = new RectF();
    private final Path path = new Path();
    /** La de Android, si no es un rectángulo redondeado. */
    private Path strange;
    private float roundX;
    private float roundY;
    private float opened;
    private float opacityClosed;
    private float opacityOpen;

    /** @param view la de Android; tiene que dibujarla antes que lo suyo */
    public FolderCard(View view) {
        this.view = view;
        pane = new Pane(view);
    }

    /** Cuánto rebota con ese carácter, sin llegar a 1. */
    public static float damping(Motion motion, boolean opening) {
        return Math.min(STIFFEST, motion.damping(opening ? OPEN_BOUNCE : CLOSE_BOUNCE));
    }

    /** @param scenery el fondo de inicio, o null si no se sabe cómo es */
    public void dress(Bundle settings, Scenery scenery) {
        this.settings = settings;
        pane.dress(settings, scenery);
        if (!whole.isEmpty()) choose();
    }

    /** Las esquinas que tiene abierta, en px. */
    public float corner() {
        return dp(Math.max(LEAST_CORNER_DP, CORNER_DP * Prefs.PILL_CORNERS.percent(settings)));
    }

    /**
     * Se llama cuando ya se sabe dónde va a quedar, antes de que empiece a abrirse.
     *
     * @param x su esquina en la pantalla
     * @param icon de dónde sale, medido desde esa esquina
     */
    public void put(int x, int y, int width, int height, RectF icon) {
        whole.set(0f, 0f, width, height);
        this.icon.set(icon);
        pane.surface.pin(x, y);
        choose();
        pane.surface.unpin();
        follow(this.icon, icon.width() / 2f, null, 1f);
    }

    private void choose() {
        opacityClosed = pane.choose(icon, true).opacity();
        opacityOpen = pane.choose(whole, true).opacity();
        if (!pane.surface.covers()) opacityOpen = Math.max(opacityOpen, LEAST_OPACITY);
    }

    /** Con qué se escribe en ella. */
    public int ink() {
        return pane.ink().text();
    }

    /** Y lo que importa menos. */
    public int soft() {
        return PillView.withAlpha(ink(), SOFT);
    }

    /** 0 en el icono, 1 del todo abierta. */
    public float opened() {
        return opened;
    }

    /**
     * Se llama antes de dibujar cada fotograma.
     *
     * @param bounds hasta dónde la ha destapado Android, o null si ya no la tapa
     * @param corner las esquinas de eso
     * @param strange su forma, si es otra
     * @param scale lo que ha crecido lo de dentro: al llegar se pasa un poco, y ella con ello
     */
    public void follow(RectF bounds, float corner, Path strange, float scale) {
        this.strange = strange;
        if (bounds == null) {
            opened = 1f;
            shape.set(whole);
            roundX = roundY = corner();
            return;
        }
        float far = whole.width() - icon.width();
        opened = far <= 0f ? 1f : Blob.clamp((bounds.width() - icon.width()) / far);
        shape.set(bounds);
        roundX = roundY = corner;
        if (strange != null) return;
        float left = -icon.left;
        float top = -icon.top;
        float right = whole.right - icon.right;
        float bottom = whole.bottom - icon.bottom;
        float most = Math.max(Math.max(Math.abs(left), Math.abs(right)),
                Math.max(Math.abs(top), Math.abs(bottom)));
        if (most == 0f) return;
        shape.left += astray(left, most);
        shape.top += astray(top, most);
        shape.right += astray(right, most);
        shape.bottom += astray(bottom, most);
        if (scale > 1f) {
            shape.right += (scale - 1f) * shape.width();
            shape.bottom += (scale - 1f) * shape.height();
        }
        float halfway = ROUNDER * 4f * opened * (1f - opened);
        roundX += Math.max(0f, shape.width() / 2f - roundX) * halfway;
        roundY += Math.max(0f, shape.height() / 2f - roundY) * halfway;
    }

    /** @return lo que se aparta un lado de por donde iría, según lo que le toque recorrer */
    private float astray(float way, float most) {
        float pace = BEHIND + (AHEAD - BEHIND) * Math.abs(way) / most;
        return ((float) Math.pow(opened, pace) - opened) * way;
    }

    public void draw(Canvas canvas) {
        if (shape.isEmpty()) return;
        float opacity = opacityClosed + (opacityOpen - opacityClosed) * opened;
        int shade = Math.round(FolderTile.SHADE_DP + (SHADE_DP - FolderTile.SHADE_DP) * opened);
        if (strange == null && roundX == roundY) {
            pane.draw(canvas, shape, roundX, opacity, shade);
            return;
        }
        if (strange == null) {
            path.rewind();
            path.addRoundRect(shape, roundX, roundY, Path.Direction.CW);
        }
        pane.draw(canvas, strange == null ? path : strange, shape, Math.min(roundX, roundY), opacity, shade);
    }

    private float dp(float value) {
        return value * view.getResources().getDisplayMetrics().density;
    }
}
