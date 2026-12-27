package androidx.compose.material3;

import android.content.Context;
import android.view.View;

import androidx.compose.runtime.Composer;
import androidx.compose.runtime.ScopeUpdateScope;
import androidx.compose.ui.Modifier;
import androidx.compose.ui.viewinterop.AndroidView_androidKt;

import de.robv.android.xposed.XposedBridge;
import kotlin.Unit;
import kotlin.jvm.functions.Function0;
import kotlin.jvm.functions.Function1;
import kotlin.jvm.functions.Function3;
import kotlin.ranges.ClosedFloatingPointRange;

/** Imitación de la barra de Material que usa SystemUI: aquí es una vista cualquiera. */
public final class SliderKt {
    public static final String TAG = "slider";
    private static final Function1<Context, View> MAKE = context -> {
        View view = new View(context);
        view.setTag(TAG);
        return view;
    };
    private static final Function1<View, Unit> NOTHING = view -> Unit.INSTANCE;

    public static void Slider(float value, Function1<? super Float, Unit> onChange, Modifier modifier,
            boolean enabled, Function0<Unit> onDone, Object colors, Object touches,
            Function3<?, ?, ?, ?> thumb, Function3<?, ?, ?, ?> track,
            ClosedFloatingPointRange<Float> range, Composer composer, int changed, int more,
            int missing) {
        XposedBridge.call(SliderKt.class, "Slider", null, () -> {
            Composer inside = composer.startRestartGroup(4321);
            AndroidView_androidKt.AndroidView(MAKE, modifier, NOTHING, inside, 0, 0);
            ScopeUpdateScope scope = inside.endRestartGroup();
            if (scope != null) {
                scope.updateScope((next, flags) -> {
                    Slider(value, onChange, modifier, enabled, onDone, colors, touches, thumb, track,
                            range, next, changed | 1, more, missing);
                    return Unit.INSTANCE;
                });
            }
            return null;
        }, value, onChange, modifier, enabled, onDone, colors, touches, thumb, track, range, composer,
                changed, more, missing);
    }

    /** Otra que se llama igual, como en el de verdad. */
    public static void Slider(float value, Function1<? super Float, Unit> onChange, Modifier modifier,
            boolean enabled, ClosedFloatingPointRange<Float> range, Function0<Unit> onDone,
            Object colors, Composer composer, int changed) {
        throw new AssertionError("no es esta");
    }
}
