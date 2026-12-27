package com.android.launcher3.folder;

import android.content.Context;
import android.graphics.Canvas;
import android.widget.FrameLayout;

/** Imitación: una carpeta cerrada. */
public class FolderIcon extends FrameLayout {
    public PreviewBackground mBackground = new PreviewBackground();

    public FolderIcon(Context context) {
        super(context);
        mBackground.setInvalidateDelegate(this);
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        super.dispatchDraw(canvas);
        mBackground.drawBackground(canvas);
    }
}
