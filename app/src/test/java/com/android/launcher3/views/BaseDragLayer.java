package com.android.launcher3.views;

import android.content.Context;
import android.widget.FrameLayout;

/** Imitación: donde va todo lo que hay encima del escritorio. */
public class BaseDragLayer extends FrameLayout {
    public BaseDragLayer(Context context) {
        super(context);
        setClipChildren(false);
        setClipToPadding(false);
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        for (int i = 0; i < getChildCount(); i++) {
            if (getChildAt(i).getLayoutParams() instanceof LayoutParams at && at.custom) {
                getChildAt(i).layout(at.x, at.y, at.x + at.width, at.y + at.height);
            }
        }
    }

    public static class LayoutParams extends FrameLayout.LayoutParams {
        public int x;
        public int y;
        public boolean custom;

        public LayoutParams(int width, int height) {
            super(width, height);
        }
    }
}
