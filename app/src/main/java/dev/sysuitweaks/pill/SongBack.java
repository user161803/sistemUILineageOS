package dev.sysuitweaks.pill;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.Bundle;

import dev.sysuitweaks.Prefs;

/** El fondo del reproductor del panel: los colores de la carátula, difuminados unos en otros. */
public final class SongBack extends Drawable {
    /** Los trozos de carátula que se mezclan. */
    private static final int ACROSS = 6;
    private static final int DOWN = 4;
    private static final int DOUBLINGS = 5;
    /** El texto es blanco: ningún trozo puede ser más claro que esto. */
    static final float LUMINANCE = 0.1f;
    private static final float VIVID = 1.25f;
    private static final int FADE_MS = 700;
    private static final int PAUSE_MS = 550;
    /** Lo que se oscurece abajo, donde van los botones, y todo en pausa. */
    private static final float FOOT = 0.3f;
    private static final float ASLEEP = 0.28f;
    private static final int EMPTY = 0xFF1C1C1E;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG
            | Paint.DITHER_FLAG);
    private final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF shape = new RectF();
    private final Matrix matrix = new Matrix();
    private final Glide fade = Glide.fraction(this::invalidateSelf);
    private final Glide awake = Glide.fraction(this::invalidateSelf);
    private final float density;
    private Shader before;
    private Shader now;
    private Colors colors;
    private Shader foot;
    private Context context;
    private Bundle settings;
    private float corner;
    private int line;

    public SongBack(float density) {
        this.density = density;
        pen.setStyle(Paint.Style.STROKE);
        fade.set(1f);
        awake.set(1f);
    }

    /**
     * Lo que se saca de una carátula.
     *
     * @param mesh sus colores, difuminados
     * @param main el que más destaca
     */
    public record Colors(Bitmap mesh, int main) {
        /** Se puede preparar en otro hilo. @return null si no hay carátula */
        public static Colors of(Bitmap art) {
            Bitmap readable = Palette.readable(art);
            return readable == null ? null
                    : new Colors(blend(readable), Palette.of(Palette.pixels(readable)).main());
        }

        public boolean isSame(Colors other) {
            return other != null && main == other.main && mesh.sameAs(other.mesh);
        }
    }

    private static Bitmap blend(Bitmap readable) {
        Bitmap mesh = Bitmap.createScaledBitmap(readable, ACROSS, DOWN, true)
                .copy(Bitmap.Config.ARGB_8888, true);
        float[] hsv = new float[3];
        for (int y = 0; y < DOWN; y++) {
            for (int x = 0; x < ACROSS; x++) {
                Color.colorToHSV(mesh.getPixel(x, y) | 0xFF000000, hsv);
                hsv[1] = Math.min(1f, VIVID * hsv[1]);
                mesh.setPixel(x, y, Tone.darken(Color.HSVToColor(hsv), LUMINANCE));
            }
        }
        // Al doble varias veces en lugar de una sola: así no se notan los trozos.
        for (int i = 1; i <= DOUBLINGS; i++) {
            mesh = Bitmap.createScaledBitmap(mesh, ACROSS << i, DOWN << i, true);
        }
        return mesh;
    }

    /**
     * @param next null si no hay carátula
     * @param glides si se ve cambiar
     */
    public void setColors(Colors next, boolean glides) {
        if (next == null ? colors == null : next.isSame(colors)) return;
        before = now;
        colors = next;
        now = next == null ? null
                : new BitmapShader(next.mesh, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        fit(now);
        fade.set(glides ? 0f : 1f);
        fade.springTo(1f, FADE_MS);
        edge();
        invalidateSelf();
    }

    /** En pausa se apaga un poco, como en el reproductor grande. */
    public void setPlaying(boolean playing, boolean glides) {
        float next = playing ? 1f : 0f;
        if (glides) awake.springTo(next, PAUSE_MS); else awake.set(next);
    }

    /** Las esquinas, como las de las tarjetas, y la línea que lo rodea, como la de los botones. */
    public void setSettings(Context context, Bundle settings) {
        this.context = context;
        this.settings = settings;
        corner = NoteCard.corner(settings, density);
        edge();
        invalidateSelf();
    }

    /** @return las esquinas, en px */
    public float corner() {
        return corner;
    }

    private void edge() {
        if (context == null) return;
        line = Prefs.OUTLINE.get(settings)
                ? Outline.color(context, settings, colors == null ? Color.GRAY : colors.main | 0xFF000000,
                        false, Color.WHITE)
                : PillView.withAlpha(Color.WHITE, 0.1f);
    }

    boolean isMoving() {
        return fade.isMoving() || awake.isMoving();
    }

    @Override
    protected void onBoundsChange(Rect bounds) {
        shape.set(bounds);
        foot = new LinearGradient(0f, shape.top, 0f, Math.max(shape.top + 1f, shape.bottom),
                Color.TRANSPARENT, PillView.withAlpha(Color.BLACK, FOOT), Shader.TileMode.CLAMP);
        fit(before);
        fit(now);
    }

    private void fit(Shader shader) {
        if (shader == null) return;
        matrix.setScale(shape.width() / (ACROSS << DOUBLINGS), shape.height() / (DOWN << DOUBLINGS));
        matrix.postTranslate(shape.left, shape.top);
        shader.setLocalMatrix(matrix);
    }

    @Override
    public void draw(Canvas canvas) {
        float arrived = Blob.clamp(fade.get());
        if (arrived < 1f) paint(canvas, before, 1f);
        paint(canvas, now, arrived);
        paint.setColor(Color.BLACK);
        paint.setShader(foot);
        canvas.drawRoundRect(shape, corner, corner, paint);
        paint.setShader(null);
        float asleep = ASLEEP * (1f - Blob.clamp(awake.get()));
        if (asleep > 0f) {
            paint.setColor(PillView.withAlpha(Color.BLACK, asleep));
            canvas.drawRoundRect(shape, corner, corner, paint);
        }
        if (Color.alpha(line) == 0) return;
        float width = TileLook.LINE_DP * density;
        pen.setStrokeWidth(width);
        pen.setColor(line);
        float round = Math.max(0f, corner - width / 2f);
        canvas.drawRoundRect(shape.left + width / 2f, shape.top + width / 2f,
                shape.right - width / 2f, shape.bottom - width / 2f, round, round, pen);
    }

    private void paint(Canvas canvas, Shader shader, float alpha) {
        paint.setShader(shader);
        paint.setColor(EMPTY);
        paint.setAlpha(Math.round(255 * alpha));
        canvas.drawRoundRect(shape, corner, corner, paint);
        paint.setShader(null);
    }

    @Override
    public void setAlpha(int alpha) {}

    @Override
    public void setColorFilter(ColorFilter filter) {}

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
