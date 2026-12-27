package dev.sysuitweaks.pill;

import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;

/** Un aspa como los dibujos del launcher, que no tiene ninguna. */
public final class CrossIcon extends Drawable {
    private static final float PART = 0.24f;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private ColorStateList tint;

    public CrossIcon() {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setColor(Color.WHITE);
    }

    @Override
    public void draw(Canvas canvas) {
        float size = getBounds().width();
        paint.setStrokeWidth(size / 12f);
        canvas.save();
        canvas.translate(getBounds().left, getBounds().top);
        canvas.drawLine(PART * size, PART * size, size - PART * size, size - PART * size, paint);
        canvas.drawLine(size - PART * size, PART * size, PART * size, size - PART * size, paint);
        canvas.restore();
    }

    @Override
    public void setTintList(ColorStateList tint) {
        this.tint = tint;
        onStateChange(getState());
        invalidateSelf();
    }

    @Override
    public boolean isStateful() {
        return tint != null && tint.isStateful();
    }

    @Override
    protected boolean onStateChange(int[] state) {
        int color = tint == null ? Color.WHITE : tint.getColorForState(state, tint.getDefaultColor());
        if (color == paint.getColor()) return false;
        paint.setColor(color);
        return true;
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
