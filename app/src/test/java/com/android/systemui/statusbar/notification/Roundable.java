package com.android.systemui.statusbar.notification;

/** Imitación: quien quiera esquinas redondas las pide en su nombre, y gana la petición mayor. */
public interface Roundable {
    RoundableState getRoundableState();

    void applyRoundnessAndInvalidate();

    default boolean requestTopRoundness(
            float value, SourceType$Companion$from$1 source, boolean animate) {
        RoundableState state = getRoundableState();
        float before = state.topRoundness;
        state.topRoundness = RoundableState.ask(state.topRoundnessMap, source, value);
        applyRoundnessAndInvalidate();
        return state.topRoundness != before;
    }

    default boolean requestBottomRoundness(
            float value, SourceType$Companion$from$1 source, boolean animate) {
        RoundableState state = getRoundableState();
        float before = state.bottomRoundness;
        state.bottomRoundness = RoundableState.ask(state.bottomRoundnessMap, source, value);
        applyRoundnessAndInvalidate();
        return state.bottomRoundness != before;
    }
}
