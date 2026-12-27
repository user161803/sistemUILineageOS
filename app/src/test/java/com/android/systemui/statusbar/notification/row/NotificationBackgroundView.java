package com.android.systemui.statusbar.notification.row;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.view.View;

/** Imitación: el fondo de una notificación, con las mismas capas. */
public class NotificationBackgroundView extends View {
    public Drawable mBackground;
    public final float[] mCornerRadii = new float[8];
    public int mTintColor;

    public NotificationBackgroundView(Context context) {
        super(context);
        renew();
    }

    /** En SystemUI es setCustomBackground, y lo llama al cambiar de tema. */
    public void renew() {
        mBackground = new LayerDrawable(new Drawable[] {
                new GradientDrawable(), new GradientDrawable(), new GradientDrawable()});
        mBackground.setCallback(this);
        setTint(mTintColor);
        updateBackgroundRadii();
    }

    public void setTint(int color) {
        ((GradientDrawable) ((LayerDrawable) mBackground).getDrawable(0).mutate()).setColor(color);
        mTintColor = color;
        invalidate();
    }

    public void setRadius(float top, float bottom) {
        for (int i = 0; i < 8; i++) mCornerRadii[i] = i < 4 ? top : bottom;
        updateBackgroundRadii();
    }

    public void updateBackgroundRadii() {
        LayerDrawable layers = (LayerDrawable) mBackground;
        for (int i = 0; i < layers.getNumberOfLayers(); i++) {
            ((GradientDrawable) layers.getDrawable(i)).setCornerRadii(mCornerRadii);
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        mBackground.setBounds(0, 0, getWidth(), getHeight());
        mBackground.draw(canvas);
    }
}
