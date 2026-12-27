package com.android.launcher3.pageindicators;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

import de.robv.android.xposed.XposedBridge;

/** Imitación: los puntos de las páginas. */
public class PageIndicatorDots extends View {
    public static final int STOCK = 0xFFABCDEF;
    public final Paint mPaginationPaint = new Paint();
    public final float mDotRadius = 8f;
    public final float mCircleGap = 26f;
    public int mNumPages = 3;
    public float mCurrentPosition;
    public float[] mEntryAnimationRadiusFactors;
    public boolean mShouldAutoHide;
    public int mTotalScroll;
    public boolean mIsRtl;
    public int stockDrawn;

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

    @Override
    protected void onDraw(Canvas canvas) {
        XposedBridge.call(PageIndicatorDots.class, "onDraw", this, () -> {
            stockDrawn++;
            return null;
        }, canvas);
    }
}
