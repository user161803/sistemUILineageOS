package dev.sysuitweaks.pill;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Letra con el momento en que empieza cada línea.
 *
 * @param notice qué decir si no hay ninguna, o vacío
 */
public record Lyrics(List<Line> lines, String notice) {
    /** @param at en ms desde el principio de la canción */
    public record Line(long at, String text) {}

    /** Aún no se sabe, o no se quiere. */
    public static final Lyrics NONE = new Lyrics(List.of(), "");
    public static final Lyrics MISSING =
            new Lyrics(List.of(), "Esta canción no tiene letra sincronizada");
    public static final Lyrics UNREACHABLE =
            new Lyrics(List.of(), "Ahora no se puede buscar la letra. ¿Hay conexión?");
    private static final String MUSIC = "♪";
    /** Un silencio más corto no merece una línea. */
    private static final long SHORTEST_BREAK_MS = 3000;
    private static final Pattern TIME = Pattern.compile("\\G\\s*\\[(\\d+):(\\d+)(?:[.:](\\d+))?]");
    /** Algunas traen también el momento de cada palabra. */
    private static final Pattern WORD_TIME = Pattern.compile("<\\d+:\\d+(?:[.:]\\d+)?>");

    /** @param lrc líneas como {@code [01:23.45]texto}; lo que no lo sea se ignora */
    public static Lyrics parse(String lrc) {
        List<Line> found = new ArrayList<>();
        for (String line : lrc.split("\n")) {
            Matcher time = TIME.matcher(line);
            List<Long> starts = new ArrayList<>(); // Un estribillo puede llevar varios.
            int end = 0;
            while (time.find()) {
                starts.add(millis(time.group(1), time.group(2), time.group(3)));
                end = time.end();
            }
            String text = WORD_TIME.matcher(line.substring(end)).replaceAll("").trim();
            for (long start : starts) found.add(new Line(start, text));
        }
        found.sort(Comparator.comparingLong(Line::at));
        if (found.stream().allMatch(l -> l.text().isEmpty())) return NONE;

        if (found.get(0).at() > 0) found.add(0, new Line(0, ""));
        List<Line> lines = new ArrayList<>();
        for (int i = 0; i < found.size(); i++) {
            Line line = found.get(i);
            if (!line.text().isEmpty()) {
                lines.add(line);
            } else if (i + 1 == found.size()
                    || found.get(i + 1).at() - line.at() >= SHORTEST_BREAK_MS) {
                lines.add(new Line(line.at(), MUSIC));
            }
        }
        return new Lyrics(List.copyOf(lines), "");
    }

    private static long millis(String minutes, String seconds, String fraction) {
        String thousandths = fraction == null ? "0" : (fraction + "00").substring(0, 3);
        return Long.parseLong(minutes) * 60_000 + Long.parseLong(seconds) * 1000
                + Long.parseLong(thousandths);
    }

    /** @return la línea que toca; la primera si aún no ha empezado ninguna */
    int indexAt(long position) {
        int index = 0;
        while (index + 1 < lines.size() && lines.get(index + 1).at() <= position) index++;
        return index;
    }
}
