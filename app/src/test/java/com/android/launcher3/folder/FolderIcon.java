package com.android.launcher3.folder;

import android.content.Context;
import android.graphics.Canvas;
import android.widget.FrameLayout;

import com.android.launcher3.BubbleTextView;

import de.robv.android.xposed.XposedBridge;

/** Imitación: una carpeta cerrada. */
public class FolderIcon extends FrameLayout {
    public PreviewBackground mBackground = new PreviewBackground();
    public BubbleTextView mFolderName;

    public FolderIcon(Context context) {
        super(context);
        mBackground.setInvalidateDelegate(this);
        XposedBridge.call(FolderIcon.class, "<init>", this, () -> null, context);
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        super.dispatchDraw(canvas);
        mBackground.drawBackground(canvas);
    }
}
