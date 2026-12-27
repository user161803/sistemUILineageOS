package com.android.launcher3;

import android.content.Context;
import android.view.View;

/** Imitación. */
public class Workspace extends PagedView {
    public Workspace(Context context, View dots) {
        super(context);
        mPageIndicator = dots;
    }
}
