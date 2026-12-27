package androidx.compose.foundation;

import androidx.compose.ui.Modifier;
import androidx.compose.ui.graphics.Shape;

/** Imitación: el de verdad lleva detrás del nombre un guion y unas letras. */
public final class BorderKt {
    public record Border(float width, long color, Shape shape) implements Modifier { }

    public static Modifier border(Modifier modifier, float width, long color, Shape shape) {
        return new Border(width, color, shape);
    }
}
