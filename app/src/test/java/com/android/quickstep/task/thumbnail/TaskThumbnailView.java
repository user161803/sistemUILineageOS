package com.android.quickstep.task.thumbnail;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Path;
import android.graphics.Rect;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;

/** Imitación: la captura, recortada con las esquinas de la tarjeta. */
public class TaskThumbnailView extends FrameLayout {
    public static final int SHOT = 0xFFE0E0E0;

    private final Rect bounds = new Rect();
    private final Path outlinePath = new Path();
    private Rect outlineBounds;
    private float cornerRadius;
    private float parentScaleX = 1f;
    private float parentScaleY = 1f;

    public TaskThumbnailView(Context context) {
        super(context);
        View shot = new View(context);
        shot.setBackgroundColor(SHOT);
        addView(shot, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        setBackgroundColor(Color.BLACK);
    }

    public final Rect getOutlineBounds() {
        return outlineBounds;
    }

    public final void setOutlineBounds(Rect outlineBounds) {
        this.outlineBounds = outlineBounds;
        invalidateOutline();
    }

    public final float getCornerRadius() {
        return cornerRadius;
    }

    public final void setCornerRadius(float cornerRadius) {
        this.cornerRadius = cornerRadius;
        invalidateOutline();
    }

    public final void setParentScaleX(float scale) {
        parentScaleX = scale;
        invalidateOutline();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        setClipToOutline(true);
        setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                Rect at = outlineBounds != null ? outlineBounds : bounds;
                outlinePath.rewind();
                outlinePath.addRoundRect(at.left, at.top, at.right, at.bottom,
                        cornerRadius / getScaleX() / parentScaleX, cornerRadius / getScaleY() / parentScaleY,
                        Path.Direction.CW);
                outline.setPath(outlinePath);
            }
        });
    }

    @Override
    protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width, height, oldWidth, oldHeight);
        bounds.set(0, 0, width, height);
        invalidateOutline();
    }
}
