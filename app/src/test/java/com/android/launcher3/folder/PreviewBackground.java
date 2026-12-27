package com.android.launcher3.folder;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.view.View;

import com.android.launcher3.CellLayout;
import com.android.launcher3.celllayout.DelegatedCellDrawing;
import com.android.launcher3.graphics.PathWrapper;

import de.robv.android.xposed.XposedBridge;

/** Imitación: lo que hay debajo de los iconos de una carpeta cerrada. */
public class PreviewBackground extends DelegatedCellDrawing {
    public static final int STOCK = Color.GREEN;

    private final PathWrapper mPath = new PathWrapper();
    private View mInvalidateDelegate;
    private CellLayout mDrawingDelegate;
    public int size;
    public int x;
    public int y;
    /** Si no es un círculo. */
    public Path strange;
    public int stockDrawn;

    public void setInvalidateDelegate(View view) {
        mInvalidateDelegate = view;
    }

    public void delegateDrawing(CellLayout page, int cellX, int cellY) {
        mDrawingDelegate = page;
        mDelegateCellX = cellX;
        mDelegateCellY = cellY;
        page.drawing = this;
    }

    public PathWrapper getClipPath() {
        if (strange != null) mPath.setStrange(strange);
        else mPath.set(x, y, x + size, y + size, size / 2f);
        return mPath;
    }

    public void getBounds(Rect out) {
        out.set(x, y, x + size, y + size);
    }

    public void drawBackground(Canvas canvas) {
        XposedBridge.call(PreviewBackground.class, "drawBackground", this, () -> {
            stockDrawn++;
            Paint paint = new Paint();
            paint.setColor(STOCK);
            canvas.drawPath(getClipPath().getPath(), paint);
            return null;
        }, canvas);
    }
}
