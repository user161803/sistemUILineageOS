package com.android.keyguard;

import android.content.Context;
import android.view.View;
import android.widget.FrameLayout;

/** Imitación: lo que se lleva escrito. */
public class PasswordTextView extends FrameLayout {
    public View mPinShapeInput;

    public PasswordTextView(Context context) {
        super(context);
        setShapes(new PinShapeNonHintingView(context));
    }

    public void setShapes(View shapes) {
        if (mPinShapeInput != null) removeView(mPinShapeInput);
        mPinShapeInput = shapes;
        addView(shapes);
    }
}
