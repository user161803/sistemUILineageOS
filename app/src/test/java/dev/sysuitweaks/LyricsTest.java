package dev.sysuitweaks;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import android.net.Uri;
import android.os.Bundle;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowContentProvider;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import dev.sysuitweaks.pill.Lyrics;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class LyricsTest {
    private final LyricsSource.Web real = LyricsSource.web;
    private final List<Uri> asked = new ArrayList<>();
    private String exact;
    private String search = "[]";

    @Before
    public void setUp() {
        LyricsSource.web = url -> {
            Uri uri = Uri.parse(url);
            asked.add(uri);
            return uri.getPath().endsWith("/get") ? exact : search;
        };
    }

    @After
    public void tearDown() {
        LyricsSource.web = real;
    }

    private static String text(String lrc) {
        return Lyrics.parse(lrc).lines().stream().map(l -> l.at() + " " + l.text())
                .collect(Collectors.joining("\n"));
    }

    @Test
    public void parsesTimesAndBreaks() {
        assertEquals("0 ♪\n18830 Uno\n22800 Dos\n65004 Tres", text("""
                [ar:Alguien]
                [00:18.83]Uno\s
                sin tiempo
                [00:22.8] Dos
                [01:05.004]Tres"""));
        assertEquals("sin introducción no hace falta la nota", "0 Uno", text("[00:00.00]Uno"));
        assertEquals("ni en una muy corta", "1000 Uno", text("[00:01.00]Uno"));
        assertEquals("un estribillo repetido", "0 ♪\n10000 La\n20000 Medio\n30000 La",
                text("[00:10.00][00:30.00]La\n[00:20.00]Medio"));
        assertEquals("solo las pausas largas", "0 A\n4000 B\n6000 ♪\n12000 C\n15000 ♪",
                text("[00:00]A\n[00:02]\n[00:04]B\n[00:06]\n[00:12]C\n[00:15]"));
        assertEquals("con el tiempo de cada palabra", "0 Hola a todos",
                text("[00:00.00]<00:00.10>Hola <00:00.50>a <00:00.90>todos"));
        for (String none : new String[] {"", "Sin tiempos", "[00:01.00]\n[00:05.00]", "[]", "[00:]"}) {
            assertEquals(none, Lyrics.NONE, Lyrics.parse(none));
        }
    }

    @Test
    public void prefersExactMatch() throws Exception {
        exact = "{\"syncedLyrics\":\"[00:01.00]Sí\"}";
        assertEquals("[00:01.00]Sí", LyricsSource.find("Canción (Official Video) [4K]",
                "Artista - Topic", 200_400));
        assertEquals(1, asked.size());
        assertEquals("lrclib.net", asked.get(0).getHost());
        assertEquals("Canción", asked.get(0).getQueryParameter("track_name"));
        assertEquals("Artista", asked.get(0).getQueryParameter("artist_name"));
        assertEquals("200", asked.get(0).getQueryParameter("duration"));
    }

    /** Con otra duración es otra versión, y la letra iría a destiempo. */
    @Test
    public void otherwiseClosestDuration() throws Exception {
        exact = "{\"syncedLyrics\":null}";
        search = """
                [{"duration":230,"syncedLyrics":"[00:01]Directo"},
                 {"duration":202.5,"syncedLyrics":"[00:01]Lejos"},
                 {"duration":200,"syncedLyrics":null},
                 {"duration":201,"syncedLyrics":"[00:01]Cerca"},
                 {"duration":199,"syncedLyrics":"[00:01]Igual de cerca"}]""";
        assertEquals("[00:01]Cerca", LyricsSource.find("Canción - Remastered 2011",
                "Uno, Dos & Tres", 200_000));
        assertEquals("Canción", asked.get(1).getQueryParameter("track_name"));
        assertEquals("Uno", asked.get(1).getQueryParameter("artist_name"));
        assertEquals("", LyricsSource.find("Canción", "Uno", 300_000));
    }

    @Test
    public void videoTitles_nameTheArtistToo() throws Exception {
        assertEquals("", LyricsSource.find("Artista - Canción (Letra)", "Un canal", 200_000));
        assertEquals("Artista - Canción", asked.get(2).getQueryParameter("q"));
        asked.clear();
        assertEquals("", LyricsSource.find("(Official Video)", "Lil Nas X", 200_000));
        assertEquals("no se queda sin título", "(Official Video)",
                asked.get(0).getQueryParameter("track_name"));
        assertEquals("Lil Nas X", asked.get(1).getQueryParameter("artist_name"));
    }

    @Test
    public void insistsIfNetworkIsNotReady() throws Exception {
        LyricsSource.Web web = LyricsSource.web;
        exact = "{\"syncedLyrics\":\"[00:01]Sí\"}";
        LyricsSource.web = url -> {
            if (asked.isEmpty()) {
                asked.add(null);
                throw new IOException("sin red");
            }
            return web.get(url);
        };
        assertEquals("[00:01]Sí", LyricsSource.find("Canción", "Artista", 200_000));
        LyricsSource.web = url -> {
            throw new IOException("sin red");
        };
        assertThrows(IOException.class, () -> LyricsSource.find("Canción", "Artista", 200_000));
    }

    /** Cualquier app puede llamar al proveedor: no debe servirle para salir a internet. */
    @Test
    public void onlySystemUiCanAsk() {
        exact = "{\"syncedLyrics\":\"[00:01]Sí\"}";
        SettingsProvider provider = Robolectric.setupContentProvider(SettingsProvider.class);
        ShadowContentProvider shadow = Shadow.extract(provider);
        Bundle query = new Bundle();
        query.putString(SettingsProvider.TITLE, "Canción");
        shadow.setCallingPackage("otra.app");
        assertNull(provider.call(SettingsProvider.METHOD_LYRICS, null, query));
        assertTrue(asked.isEmpty());
        shadow.setCallingPackage("com.android.systemui");
        assertEquals("[00:01]Sí", provider.call(SettingsProvider.METHOD_LYRICS, null, query)
                .getString(SettingsProvider.LRC));
    }
}
