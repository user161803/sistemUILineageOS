package com.android.systemui.qs.panels.ui.compose.infinitegrid;

import androidx.compose.runtime.Composer;
import androidx.compose.runtime.ScopeUpdateScope;
import androidx.compose.ui.Modifier;
import androidx.compose.ui.graphics.Shape;

import com.android.systemui.qs.panels.ui.viewmodel.TileUiState;

import java.util.HashMap;
import java.util.Map;

import de.robv.android.xposed.XposedBridge;
import kotlin.Unit;
import kotlin.jvm.functions.Function0;
import kotlin.jvm.functions.Function3;

/** Imitación: un botón pide sus colores y sus esquinas, y los apunta. */
public final class TileKt {
    /** @param modifier con el que se dibuja */
    public record Drawn(TileColors colors, float corner, float badge, float otherBadge,
            Modifier modifier) { }

    public static final Map<TileUiState, Drawn> drawn = new HashMap<>();
    private static Modifier last;

    public static void Tile(
            TileUiState tile, boolean iconOnly, Shape shape, Composer composer, int changed) {
        Composer inside = composer.startRestartGroup(8765);
        TileColors colors = TileDefaults.getColorForState(tile, iconOnly, inside, 0);
        float corner = TileDefaults.animateShapeAsState(24f, "QSTileCornerRadius", inside, 0);
        float badge = TileDefaults.animateShapeAsState(16f, "QSTileIconCornerRadius", inside, 0);
        float other = CommonTileDefaults.getInactiveIconCornerRadius(inside);
        TileExpandable(null, null, shape, null, null, Modifier.Companion, null, inside, 0);
        drawn.put(tile, new Drawn(colors, corner, badge, other, last));
        ScopeUpdateScope scope = inside.endRestartGroup();
        if (scope != null) {
            scope.updateScope((next, flags) -> {
                Tile(tile, iconOnly, shape, next, changed | 1);
                return Unit.INSTANCE;
            });
        }
    }

    public static void TileExpandable(Object expandable, Function0<?> color, Shape shape,
            Function0<?> squish, Object haptics, Modifier modifier, Function3<?, ?, ?, ?> content,
            Composer composer, int changed) {
        Object[] args = {expandable, color, shape, squish, haptics, modifier, content, composer,
                changed};
        XposedBridge.call(TileKt.class, "TileExpandable", null, () -> {
            last = (Modifier) args[5];
            return null;
        }, args);
    }
}
