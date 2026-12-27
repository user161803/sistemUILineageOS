package com.android.launcher3;

import android.content.Context;
import android.view.View;
import android.widget.FrameLayout;

/** Imitación: páginas una al lado de otra. */
public class PagedView extends FrameLayout {
    protected View mPageIndicator;

    public PagedView(Context context) {
        super(context);
    }

    /** Las recientes ya van cada una en su sitio. */
    protected int pageStep() {
        return getWidth();
    }

    public boolean snapToPage(int page, int duration) {
        return false;
    }

    public final int getScrollForPage(int index) {
        return index * getWidth();
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        for (int i = 0; i < getChildCount(); i++) getChildAt(i).offsetLeftAndRight(i * pageStep());
    }
}
