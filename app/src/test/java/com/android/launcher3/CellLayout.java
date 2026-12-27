package com.android.launcher3;

import android.content.Context;
import android.graphics.Canvas;
import android.widget.FrameLayout;

import com.android.launcher3.folder.PreviewBackground;

/** Imitación: una página de iconos. */
public class CellLayout extends FrameLayout {
    public static final int CELL = 200;
    public PreviewBackground drawing;

    public CellLayout(Context context) {
        super(context);
        setWillNotDraw(false);
    }

    public void cellToPoint(int cellX, int cellY, int[] out) {
        out[0] = cellX * CELL;
        out[1] = cellY * CELL;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (drawing == null) return;
        int[] at = new int[2];
        cellToPoint(drawing.mDelegateCellX, drawing.mDelegateCellY, at);
        canvas.save();
        canvas.translate(at[0], at[1]);
        drawing.drawBackground(canvas);
        canvas.restore();
    }
}
