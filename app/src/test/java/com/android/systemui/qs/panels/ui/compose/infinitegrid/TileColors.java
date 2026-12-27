package com.android.systemui.qs.panels.ui.compose.infinitegrid;

/** Imitación de la de SystemUI. */
public final class TileColors {
    public final long background;
    public final long iconBackground;
    public final long label;
    public final long secondaryLabel;
    public final long icon;

    TileColors(long background, long iconBackground, long label, long secondaryLabel, long icon) {
        this.background = background;
        this.iconBackground = iconBackground;
        this.label = label;
        this.secondaryLabel = secondaryLabel;
        this.icon = icon;
    }
}
