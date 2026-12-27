package dev.sysuitweaks;

import android.content.Context;
import android.net.Uri;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Objects;

/** Un archivo que el usuario ha elegido en la ventana de Android: así no hace falta permiso. */
final class TextFile {
    static final String JSON = "application/json";
    /** Según de dónde venga el archivo, Android no sabe que es JSON. */
    static final String[] LIKELY = {JSON, "text/*", "application/octet-stream"};

    private TextFile() {}

    static void write(Context context, Uri where, String text) throws IOException {
        try (OutputStream out = Objects.requireNonNull(
                context.getContentResolver().openOutputStream(where, "wt"))) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
        }
    }

    /** @param most lo que puede ocupar: si es mayor, no es de los nuestros */
    static String read(Context context, Uri where, int most) throws IOException {
        try (InputStream in = Objects.requireNonNull(
                context.getContentResolver().openInputStream(where))) {
            byte[] bytes = in.readNBytes(most + 1);
            if (bytes.length > most) throw new IOException("too large");
            return new String(bytes, StandardCharsets.UTF_8);
        }
    }
}
