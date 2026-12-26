package dev.sysuitweaks;

import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

/** Busca letras sincronizadas en lrclib.net, una base pública que no pide cuenta ni clave. */
final class LyricsSource {
    interface Web {
        /** @return el contenido, o null si no existe */
        String get(String url) throws IOException;
    }

    static Web web = LyricsSource::download;

    private static final String API = "https://lrclib.net/api/";
    private static final int TIMEOUT_MS = 8000;
    /** Con más diferencia es otra versión de la canción y la letra iría a destiempo. */
    private static final double TOLERANCE_S = 3;
    private static final int ATTEMPTS = 3;
    private static final long PAUSE_MS = 500;

    /** Lo que las apps añaden al título y no es parte de él. */
    private static final Pattern EXTRAS = Pattern.compile("\\s*[(\\[][^)\\]]*\\b(official|oficial"
            + "|video|vídeo|videoclip|audio|lyrics?|letra|visuali[sz]er|remaster(ed)?|remasterizado"
            + "|feat|ft|with|prod|hd|hq|4k)\\b[^)\\]]*[)\\]]|\\s+-\\s+([0-9]{4}\\s+)?remaster.*$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    /** Los canales de YouTube. */
    private static final Pattern CHANNEL = Pattern.compile("\\s+-\\s+Topic$|\\s*VEVO$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern MORE_ARTISTS = Pattern.compile(
            "\\s*[,;&].*$|\\s+(feat|ft)\\b.*$|\\s+x\\s.*$", Pattern.CASE_INSENSITIVE);

    private LyricsSource() {}

    /** Espera a la red. @return la letra en formato LRC, o "" si no la hay sincronizada */
    static String find(String title, String artist, long durationMs)
            throws IOException, JSONException {
        String song = EXTRAS.matcher(title).replaceAll("").trim();
        if (song.isEmpty()) song = title;
        String singer = CHANNEL.matcher(artist).replaceAll("").trim();
        double seconds = durationMs / 1000.0;

        String exact = get("get", "track_name", song, "artist_name", singer,
                "duration", String.valueOf(Math.round(seconds)));
        String lrc = exact == null ? "" : synced(new JSONObject(exact));
        if (!lrc.isEmpty()) return lrc;

        lrc = closest(seconds, "track_name", song,
                "artist_name", MORE_ARTISTS.matcher(singer).replaceAll(""));
        // En un vídeo, el título suele ser «Artista - Canción» y el artista, el canal.
        if (lrc.isEmpty() && song.contains(" - ")) lrc = closest(seconds, "q", song);
        return lrc;
    }

    private static String closest(double seconds, String... query)
            throws IOException, JSONException {
        String answer = get("search", query);
        JSONArray results = answer == null ? new JSONArray() : new JSONArray(answer);
        String best = "";
        double margin = TOLERANCE_S;
        for (int i = 0; i < results.length(); i++) {
            JSONObject result = results.getJSONObject(i);
            double away = Math.abs(result.optDouble("duration", 0) - seconds);
            String lrc = synced(result);
            if (lrc.isEmpty() || away > margin || !best.isEmpty() && away == margin) continue;
            best = lrc;
            margin = away;
        }
        return best;
    }

    private static String synced(JSONObject result) {
        return result.isNull("syncedLyrics") ? "" : result.optString("syncedLyrics").trim();
    }

    private static String get(String method, String... query) throws IOException {
        Uri.Builder url = Uri.parse(API + method).buildUpon();
        for (int i = 0; i < query.length; i += 2) {
            if (!query[i + 1].isEmpty()) url.appendQueryParameter(query[i], query[i + 1]);
        }
        for (int attempt = 1; ; attempt++) {
            try {
                return web.get(url.toString());
            } catch (IOException e) {
                // Android tarda un instante en dar red a una app que acaba de despertar.
                if (attempt == ATTEMPTS) throw e;
                try {
                    Thread.sleep(PAUSE_MS);
                } catch (InterruptedException stop) {
                    throw e;
                }
            }
        }
    }

    private static String download(String url) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        try {
            connection.setConnectTimeout(TIMEOUT_MS);
            connection.setReadTimeout(TIMEOUT_MS);
            // El de Android dice el modelo del móvil.
            connection.setRequestProperty("User-Agent", "LyricsClient/1.0");
            int code = connection.getResponseCode();
            if (code == HttpURLConnection.HTTP_NOT_FOUND) return null;
            if (code != HttpURLConnection.HTTP_OK) throw new IOException("HTTP " + code);
            try (InputStream in = connection.getInputStream()) {
                return new String(in.readAllBytes(), StandardCharsets.UTF_8);
            }
        } finally {
            connection.disconnect();
        }
    }
}
