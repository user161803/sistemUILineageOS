package com.android.launcher3.icons.mono;

import android.graphics.Paint;

import com.android.launcher3.icons.FastBitmapDrawableDelegate;

/** Imitación. */
public final class ThemedIconInfo implements FastBitmapDrawableDelegate.DelegateFactory {
    public final int colorBg;
    public final int colorFg;

    public ThemedIconInfo(int back, int front) {
        colorBg = back;
        colorFg = front;
    }

    @Override
    public FastBitmapDrawableDelegate newDelegate(Paint paint) {
        return new ThemedIconDelegate(this, paint);
    }
}
