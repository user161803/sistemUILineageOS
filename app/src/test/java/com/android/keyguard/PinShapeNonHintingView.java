package com.android.keyguard;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;

/** Imitación: una figura por cifra. */
public class PinShapeNonHintingView extends LinearLayout {
    public int mPosition;
    public boolean mIsAnimatingReset;

    public PinShapeNonHintingView(Context context) {
        super(context);
    }

    public void append() {
        mPosition++;
        addView(new View(getContext()), new LayoutParams(30, 30));
    }

    public void delete() {
        removeViewAt(--mPosition);
    }

    /** Las quita de una en una. */
    public void reset() {
        if (mPosition == 0) return;
        mIsAnimatingReset = true;
        for (int i = 0; i < mPosition; i++) postDelayed(this::delete, i * 40L);
        postDelayed(() -> mIsAnimatingReset = false, mPosition * 40L);
    }
}
