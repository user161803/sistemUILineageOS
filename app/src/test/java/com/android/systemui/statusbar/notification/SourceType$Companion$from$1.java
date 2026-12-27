package com.android.systemui.statusbar.notification;

/** Imitación: así se llama en SystemUI después de pasar por R8. */
public final class SourceType$Companion$from$1 {
    private final String name;

    private SourceType$Companion$from$1(String name) {
        this.name = name;
    }

    public static SourceType$Companion$from$1 from(String name) {
        return new SourceType$Companion$from$1(name);
    }

    @Override
    public String toString() {
        return name;
    }
}
