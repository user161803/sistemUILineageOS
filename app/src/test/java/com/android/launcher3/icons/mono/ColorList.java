package com.android.launcher3.icons.mono;

/** Imitación. */
public final class ColorList {
    public final int iconBackgroundColor;
    public final int iconForegroundColor;
    public final int badgeBackgroundColor;

    public ColorList(int back, int front, int adaptive, int badgeBack, int badgeFront) {
        iconBackgroundColor = back;
        iconForegroundColor = front;
        badgeBackgroundColor = badgeBack;
    }
}
