package dev.sysuitweaks.pill;

/** Cuánto se queda la píldora con la música en pausa. */
public enum Linger {
    NONE(0), ONE(1), FIVE(5), TEN(10), THIRTY(30), HOUR(60), TWO_HOURS(120),
    /** Mientras la app de música siga abierta. */
    ALWAYS(-1);

    private final int minutes;

    Linger(int minutes) {
        this.minutes = minutes;
    }

    public long millis() {
        return this == ALWAYS ? Long.MAX_VALUE : minutes * 60_000L;
    }
}
