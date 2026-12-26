package dev.sysuitweaks.pill;

import android.app.PendingIntent;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;

import java.util.List;

/**
 * Algo que está pasando y que enseña la isla.
 *
 * @param key distingue una de otra del mismo tipo
 * @param app paquete, para no repetir lo que ya se ve en pantalla
 * @param icon el de la app, o su silueta si no es una descarga
 * @param clock o null
 * @param progress 0..1, o -1 si no tiene
 * @param open lo que abre al tocarla, o null
 * @param track solo si es música
 */
public record Happening(Kind kind, String key, String app, String title, String text,
        Drawable icon, Clock clock, float progress, PendingIntent open, List<Deed> deeds,
        Track track) {
    /** De más a menos importante: la primera se queda con la isla. */
    public enum Kind {
        /** Pasajero: por eso va delante. */
        CHARGING(0xFF30D158),
        CALL(0xFF30D158), TIMER(0xFFFF9F0A), RECORDING(0xFFFF453A), MUSIC(0xFFFFFFFF),
        PROGRESS(0xFF64B5F6);

        final int color;

        Kind(int color) {
            this.color = color;
        }
    }

    /**
     * Un botón de su notificación.
     *
     * @param ends si acaba con ella, como colgar
     */
    public record Deed(String label, PendingIntent intent, boolean ends) {}

    /**
     * @param base cuándo empezó o cuándo acaba, según el reloj elapsedRealtime
     * @param down si cuenta hacia atrás
     * @param still lo que marca parado, o null si anda
     */
    public record Clock(long base, boolean down, String still) {
        String text() {
            if (still != null) return still;
            long now = SystemClock.elapsedRealtime();
            // Hacia atrás se redondea hacia arriba: así marca 00:00 justo al acabar.
            return SeekLine.time(Math.max(0, down ? base - now + 999 : now - base));
        }

        /** @return los ms que faltan para que cambie */
        long untilNext() {
            long now = SystemClock.elapsedRealtime();
            long part = Math.floorMod(down ? base - now : now - base, 1000L);
            return down ? part + 1 : 1000 - part;
        }
    }

    public static Happening music(String app, Track track, PendingIntent open) {
        boolean named = !track.title().isEmpty();
        return new Happening(Kind.MUSIC, "music", app, named ? track.title() : track.artist(),
                named ? track.artist() : "", null, null, -1f, open, List.of(), track);
    }

    /** @param level 0..1 */
    public static Happening charging(float level, String text) {
        return new Happening(Kind.CHARGING, "charging", "", "Cargando", text, null, null, level,
                null, List.of(), null);
    }

    boolean isSameAs(Happening other) {
        return other != null && kind == other.kind && key.equals(other.key);
    }
}
