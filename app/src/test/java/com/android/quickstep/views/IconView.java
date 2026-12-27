package com.android.quickstep.views;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.view.View;

/** Imitación. */
public class IconView extends View {
    private Drawable mDrawable;

    public IconView(Context context) {
        super(context);
    }

    public void setDrawable(Drawable drawable) {
        mDrawable = drawable;
        if (drawable != null) drawable.setBounds(0, 0, 63, 63);
        invalidate();
    }

    public Drawable getDrawable() {
        return mDrawable;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (mDrawable != null) mDrawable.draw(canvas);
    }
}
