package com.android.systemui.qs.panels.ui.viewmodel;

/** Imitación de la de SystemUI: lo que sabe un botón de sí mismo. */
public final class TileUiState {
    public final int visualState;
    public final boolean handlesToggleClick;

    /** @param visualState 0 no se puede usar, 1 apagado, 2 encendido */
    public TileUiState(int visualState, boolean handlesToggleClick) {
        this.visualState = visualState;
        this.handlesToggleClick = handlesToggleClick;
    }
}
