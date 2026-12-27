package com.android.systemui.brightness.ui.compose;

import androidx.compose.animation.SingleValueAnimationKt;
import androidx.compose.material3.SliderKt;
import androidx.compose.runtime.Composer;
import androidx.compose.runtime.ScopeUpdateScope;
import androidx.compose.ui.Modifier;

import com.android.systemui.qs.panels.ui.compose.infinitegrid.Mangled;

import java.util.ArrayList;
import java.util.List;

import de.robv.android.xposed.XposedBridge;
import kotlin.Unit;
import kotlin.jvm.functions.Function0;
import kotlin.jvm.functions.Function1;
import kotlin.jvm.functions.Function3;
import kotlin.ranges.IntRange;
import kotlin.ranges.RangesKt;

/** Imitación: la barra de brillo y, a su lado, el botón de brillo automático. */
public final class BrightnessSliderKt {
    public static final long BACK = 0x11L;
    public static final long ICON = 0x22L;
    /** Los dos últimos colores del botón automático. */
    public static final List<Long> autoColors = new ArrayList<>();

    public static void BrightnessSlider(int value, IntRange range, boolean auto,
            Function1<?, ?> icon, Function3<?, ?, ?, ?> load, Object policy,
            Function1<?, ?> onRestricted, Function1<? super Integer, Unit> onDrag,
            Function1<? super Integer, Unit> onStop, Function1<?, ?> onAuto, boolean overridden,
            Modifier modifier, boolean enabled, Function0<?> notice, Object haptics,
            Object dimensions, Composer composer, int changed, int more, int missing) {
        XposedBridge.call(BrightnessSliderKt.class, "BrightnessSlider", null, () -> {
            Composer inside = composer.startRestartGroup(1234);
            int[] last = {value};
            SliderKt.Slider(value, next -> {
                last[0] = Math.round(next);
                return onDrag.invoke(last[0]);
            }, modifier, enabled, () -> onStop.invoke(last[0]), null, null, null, null,
                    RangesKt.rangeTo(range.getFirst(), (float) range.getLast()), inside, 0, 0, 0);
            drawAutoBrightnessButton(auto, onAuto, inside, 0);
            ScopeUpdateScope scope = inside.endRestartGroup();
            if (scope != null) {
                scope.updateScope((next, flags) -> {
                    BrightnessSlider(value, range, auto, icon, load, policy, onRestricted, onDrag,
                            onStop, onAuto, overridden, modifier, enabled, notice, haptics,
                            dimensions, next, changed | 1, more, missing);
                    return Unit.INSTANCE;
                });
            }
            return null;
        }, value, range, auto, icon, load, policy, onRestricted, onDrag, onStop, onAuto, overridden,
                modifier, enabled, notice, haptics, dimensions, composer, changed, more, missing);
    }

    public static void drawAutoBrightnessButton(boolean auto, Function1<?, ?> onAuto,
            Composer composer, int changed) {
        XposedBridge.call(BrightnessSliderKt.class, "drawAutoBrightnessButton", null, () -> {
            Composer inside = composer.startRestartGroup(5678);
            autoColors.clear();
            for (long color : new long[] {BACK, ICON}) {
                autoColors.add(Mangled.color(SingleValueAnimationKt.class, "animateColorAsState",
                        color, null, "", inside, 0, 0));
            }
            ScopeUpdateScope scope = inside.endRestartGroup();
            if (scope != null) {
                scope.updateScope((next, flags) -> {
                    drawAutoBrightnessButton(auto, onAuto, next, changed | 1);
                    return Unit.INSTANCE;
                });
            }
            return null;
        }, auto, onAuto, composer, changed);
    }
}
