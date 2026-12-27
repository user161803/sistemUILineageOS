package dev.sysuitweaks.pill;

import android.app.PendingIntent;
import android.app.RemoteInput;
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
 * @param tint su color, o 0 para el de su tipo
 */
public record Happening(Kind kind, String key, String app, String title, String text,
        Drawable icon, Clock clock, float progress, PendingIntent open, List<Deed> deeds,
        Track track, int tint) {
    /** De más a menos importante: la primera se queda con la isla. */
    public enum Kind {
        /** Alguien llama, y espera respuesta. */
        RINGING(0xFF30D158),
        /** Una notificación que acaba de llegar. */
        NOTE(0xFFFFFFFF),
        /** El reconocimiento facial; solo en el bloqueo. */
        FACE(0xFFFFFFFF),
        /** Pasajeros: por eso van delante de lo que dura. */
        CHARGING(0xFF30D158), NOTICE(0xFFFFFFFF),
        CALL(0xFF30D158), TIMER(0xFFFF9F0A), RECORDING(0xFFFF453A), MUSIC(0xFFFFFFFF),
        TORCH(0xFFFFD66B), PROGRESS(0xFF64B5F6);

        final int color;

        Kind(int color) {
            this.color = color;
        }

        /** Si cae de la isla ya abierta en cuanto llega. */
        boolean pops() {
            return this == RINGING || this == NOTE;
        }

        /** Si se va solo enseguida: ni se queda de segunda ni se elige deslizando. */
        boolean isBrief() {
            return this == NOTE || this == FACE || this == CHARGING || this == NOTICE;
        }

        /** Si tiene tarjeta. */
        boolean opens() {
            return this != FACE;
        }
    }

    /** Cómo va el reconocimiento facial. */
    public enum Look {
        LOOKING(-1f, "Looking for you"), KNOWN(1f, "Recognized"), UNKNOWN(0f, "Not recognized");

        private final float progress;
        private final String text;

        Look(float progress, String text) {
            this.progress = progress;
            this.text = text;
        }
    }

    /**
     * Un botón de su notificación.
     *
     * @param ends si acaba con ella, como colgar
     * @param starts si la acepta, como contestar
     * @param reply si pide escribir algo, para mandarlo con {@code intent}
     * @param action si no es de una notificación, lo que hace
     */
    public record Deed(String label, PendingIntent intent, boolean ends, boolean starts,
            RemoteInput[] reply, Runnable action) {
        public Deed(String label, PendingIntent intent, boolean ends) {
            this(label, intent, ends, false, null, null);
        }
    }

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

    public Happening(Kind kind, String key, String app, String title, String text, Drawable icon,
            Clock clock, float progress, PendingIntent open, List<Deed> deeds, Track track) {
        this(kind, key, app, title, text, icon, clock, progress, open, deeds, track, 0);
    }

    int color() {
        return tint != 0 ? tint : kind.color;
    }

    public static Happening music(String app, Track track, PendingIntent open) {
        boolean named = !track.title().isEmpty();
        return new Happening(Kind.MUSIC, "music", app, named ? track.title() : track.artist(),
                named ? track.artist() : "", null, null, -1f, open, List.of(), track);
    }

    /** @param level 0..1 */
    public static Happening charging(float level, String text) {
        return new Happening(Kind.CHARGING, "charging", "", "Charging", text, null, null, level,
                null, List.of(), null);
    }

    /** Algo que acaba de cambiar en el móvil; en la isla se lee {@code text}. */
    public static Happening notice(String title, String text, Drawable icon, int tint) {
        return new Happening(Kind.NOTICE, title, "", title, text, icon, null, -1f, null, List.of(),
                null, tint);
    }

    /** @param level 0..1, o -1 si solo se puede encender y apagar */
    public static Happening torch(float level, Drawable icon, Runnable off) {
        return new Happening(Kind.TORCH, "torch", "", "Flashlight", "On", icon, null, level,
                null, List.of(new Deed("Turn off", null, false, false, null, off)), null);
    }

    public static Happening face(Look look) {
        return new Happening(Kind.FACE, "face", "", "Face Unlock", look.text, null, null,
                look.progress, null, List.of(), null);
    }

    /** Solo si es {@link Kind#FACE}. */
    Look look() {
        return progress < 0f ? Look.LOOKING : progress > 0f ? Look.KNOWN : Look.UNKNOWN;
    }

    boolean isSameAs(Happening other) {
        return other != null && kind == other.kind && key.equals(other.key);
    }
}
