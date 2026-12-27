package com.android.launcher3;

import android.annotation.SuppressLint;
import android.content.Context;
import android.widget.TextView;

/** Imitación: un icono con su nombre. */
@SuppressLint("AppCompatCustomView")
public class BubbleTextView extends TextView {
    public static final int STOCK = 0xFFE3E2E6;
    private int mTextColor;

    public BubbleTextView(Context context) {
        super(context);
        setTextColor(STOCK);
    }

    @Override
    public void setTextColor(int color) {
        mTextColor = color;
        super.setTextColor(color);
    }
}
