package com.android.launcher3.icons;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Rect;

/** Imitación: quien pinta un icono por dentro. */
public interface FastBitmapDrawableDelegate {
    interface DelegateFactory {
        FastBitmapDrawableDelegate newDelegate(Paint paint);
    }

    void drawContent(Canvas canvas, Rect rect, Paint paint);

    void updateFilter(ColorFilter filter);
}
