package com.android.launcher3.icons;

import android.animation.ObjectAnimator;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

import de.robv.android.xposed.XposedBridge;

/** Imitación: el icono de una app. Al tocarlo crece. */
public final class FastBitmapDrawable extends Drawable {
    public final FastBitmapDrawableDelegate delegate;
    public final FastBitmapDrawableDelegate.DelegateFactory delegateFactory;
    public final Paint paint = new Paint();
    public final boolean isAnimationEnabled = true;
    public final boolean hoverScaleEnabledForDisplay = true;
    public boolean isPressed;
    public boolean isHovered;
    public float scale = 1f;
    public ObjectAnimator scaleAnimation;
    public int stockPresses;

    /** Uno normal, con sus colores. */
    public FastBitmapDrawable(int color) {
        this(paint -> new FastBitmapDrawableDelegate() {
            @Override
            public void drawContent(Canvas canvas, Rect rect, Paint paint) {
                paint.setColor(color);
                canvas.drawRect(rect, paint);
            }

            @Override
            public void updateFilter(ColorFilter filter) {}
        });
    }

    public FastBitmapDrawable(FastBitmapDrawableDelegate.DelegateFactory factory) {
        delegateFactory = factory;
        delegate = factory.newDelegate(paint);
        XposedBridge.call(FastBitmapDrawable.class, "<init>", this, () -> null, factory);
    }

    /** Lo que hace el launcher al empezar a arrastrarlo. */
    public void resetScale() {
        if (scaleAnimation != null) scaleAnimation.cancel();
        scaleAnimation = null;
        scale = 1f;
        invalidateSelf();
    }

    public float getAnimatedScale() {
        return scaleAnimation == null ? 1f : scale;
    }

    public void updateFilter() {
        delegate.updateFilter(null);
        invalidateSelf();
    }

    @Override
    public boolean isStateful() {
        return true;
    }

    @Override
    protected boolean onStateChange(int[] state) {
        return (boolean) XposedBridge.call(FastBitmapDrawable.class, "onStateChange", this, () -> {
            boolean down = false;
            for (int one : state) down |= one == android.R.attr.state_pressed;
            if (down == isPressed) return false;
            stockPresses++;
            isPressed = down;
            scale = down ? 1.1f : 1f;
            return true;
        }, (Object) state);
    }

    @Override
    public void draw(Canvas canvas) {
        int save = canvas.save();
        Rect bounds = getBounds();
        canvas.scale(scale, scale, bounds.exactCenterX(), bounds.exactCenterY());
        delegate.drawContent(canvas, bounds, paint);
        canvas.restoreToCount(save);
    }

    @Override
    public void setAlpha(int alpha) {
        paint.setAlpha(alpha);
    }

    @Override
    public void setColorFilter(ColorFilter filter) {}

    @Override
    public int getOpacity() {
        return Color.alpha(paint.getColor());
    }
}
