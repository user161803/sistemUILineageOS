package com.android.launcher3.pageindicators;

import android.content.Context;
import android.graphics.Paint;
import android.view.View;

/** Imitación: los puntos de las páginas. */
public class PageIndicatorDots extends View {
    public static final int STOCK = 0xFFABCDEF;
    private final Paint mPaginationPaint = new Paint();

    public PageIndicatorDots(Context context) {
        super(context);
        mPaginationPaint.setColor(STOCK);
    }

    public void setPaintColor(int color) {
        mPaginationPaint.setColor(color);
    }

    public int color() {
        return mPaginationPaint.getColor();
    }
}
