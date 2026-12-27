package dev.sysuitweaks.pill;

/** Cómo se dibuja la huella. */
public enum PrintStyle {
    LINES(1.15f), FINE(0.75f), DOTS(1.1f), RING(1.15f);

    /** El grosor, en las medidas de {@link PrintArt}. */
    final float width;

    PrintStyle(float width) {
        this.width = width;
    }
}
