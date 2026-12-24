package dev.sysuitweaks;

import android.content.SharedPreferences;
import android.os.Bundle;

import java.util.Map;

import dev.sysuitweaks.anim.BouncerEffect;
import dev.sysuitweaks.anim.ExitEffect;
import dev.sysuitweaks.anim.RippleEffect;

/** Claves y valores por defecto, compartidos por la app de ajustes y los hooks. */
public final class Prefs {
    public static final String EXIT_STYLE = "exit_style";
    public static final String EXIT_DURATION = "exit_duration";
    public static final String EXIT_INTENSITY = "exit_intensity";
    public static final String RIPPLE_STYLE = "ripple_style";
    public static final String RIPPLE_DURATION = "ripple_duration";
    public static final String RIPPLE_INTENSITY = "ripple_intensity";
    public static final String BOUNCER_STYLE = "bouncer_style";
    public static final String BOUNCER_DURATION = "bouncer_duration";
    public static final String BOUNCER_INTENSITY = "bouncer_intensity";

    public static final int DEFAULT_INTENSITY = 50;

    private Prefs() {}

    /** Copia de los ajustes que puede viajar a otro proceso. */
    public static Bundle toBundle(SharedPreferences prefs) {
        Bundle out = new Bundle();
        for (Map.Entry<String, ?> e : prefs.getAll().entrySet()) {
            if (e.getValue() instanceof Integer i) out.putInt(e.getKey(), i);
            if (e.getValue() instanceof String s) out.putString(e.getKey(), s);
        }
        return out;
    }

    public static ExitEffect exitStyle(Bundle p) {
        return parse(ExitEffect.class, p.getString(EXIT_STYLE, null), ExitEffect.ZOOM);
    }

    public static RippleEffect rippleStyle(Bundle p) {
        return parse(RippleEffect.class, p.getString(RIPPLE_STYLE, null), RippleEffect.RINGS);
    }

    public static BouncerEffect bouncerStyle(Bundle p) {
        return parse(BouncerEffect.class, p.getString(BOUNCER_STYLE, null), BouncerEffect.CASCADE);
    }

    public static int exitDuration(Bundle p) {
        return p.getInt(EXIT_DURATION, 400);
    }

    public static int rippleDuration(Bundle p) {
        return p.getInt(RIPPLE_DURATION, 600);
    }

    public static int bouncerDuration(Bundle p) {
        return p.getInt(BOUNCER_DURATION, 250);
    }

    /** Intensidad normalizada a 0..1. */
    public static float intensity(Bundle p, String key) {
        return p.getInt(key, DEFAULT_INTENSITY) / 100f;
    }

    private static <E extends Enum<E>> E parse(Class<E> type, String name, E fallback) {
        if (name == null) return fallback;
        try {
            return Enum.valueOf(type, name);
        } catch (IllegalArgumentException e) {
            return fallback;
        }
    }
}
