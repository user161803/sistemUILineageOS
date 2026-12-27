package dev.sysuitweaks.pill;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

/**
 * Por dónde va la canción en el reproductor del panel: como nuestra {@link SeekLine}, dentro de la barra de
 * Android. Es siempre blanca: no hace caso de los tintes que le pone.
 */
public final class SongLine extends Drawable {
    /** De grosor, quieta y con el dedo encima. */
    private static final float THIN_DP = 6f;
    private static final float THICK_DP = 12f;
    private static final int HOLD_MS = 250;
    private static final int MOST = 10_000;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path clip = new Path();
    private final RectF bar = new RectF();
    private final Glide held = Glide.fraction(this::invalidateSelf);
    private final float density;

    public SongLine(float density) {
        this.density = density;
    }

    @Override
    protected boolean onLevelChange(int level) {
        invalidateSelf();
        return true;
    }

    @Override
    public boolean isStateful() {
        return true;
    }

    @Override
    protected boolean onStateChange(int[] state) {
        float next = 0f;
        for (int one : state) if (one == android.R.attr.state_pressed) next = 1f;
        if (held.target() == next) return false;
        held.springTo(next, HOLD_MS);
        return true;
    }

    @Override
    public void draw(Canvas canvas) {
        float half = density * (THIN_DP + (THICK_DP - THIN_DP) * held.get()) / 2f;
        float middle = getBounds().exactCenterY();
        bar.set(getBounds().left, middle - half, getBounds().right, middle + half);
        paint.setColor(PillView.withAlpha(Color.WHITE, 0.25f));
        canvas.drawRoundRect(bar, half, half, paint);
        clip.rewind();
        clip.addRoundRect(bar, half, half, Path.Direction.CW);
        canvas.save();
        canvas.clipPath(clip);
        paint.setColor(PillView.withAlpha(Color.WHITE, 0.88f + 0.12f * Blob.clamp(held.get())));
        bar.right = bar.left + bar.width() * getLevel() / MOST;
        canvas.drawRect(bar, paint);
        canvas.restore();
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
