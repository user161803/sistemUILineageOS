package com.android.keyguard;

import android.content.Context;
import android.widget.LinearLayout;

/** Imitación: los seis huecos de un PIN que se acepta solo. */
public class PinShapeHintingView extends LinearLayout {
    public final int mPinLength = 6;
    public int mPosition;

    public PinShapeHintingView(Context context) {
        super(context);
    }

    public void append() {
        mPosition++;
        invalidate();
    }
}
