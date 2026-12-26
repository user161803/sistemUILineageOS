package dev.sysuitweaks.hook;

import android.content.ContentProviderClient;
import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.RemoteException;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;

import dev.sysuitweaks.SettingsProvider;
import dev.sysuitweaks.pill.Lyrics;
import dev.sysuitweaks.pill.Track;

/** Pide las letras a la app del módulo: así se puede cortar su acceso a internet sin tocar SystemUI. */
final class LyricsFinder {
    private static final int KEPT = 20;
    /** Al pasar canciones deprisa solo se busca la última. */
    private static final long PATIENCE_MS = 300;
    private static final long RETRY_MS = 10_000;

    private record Song(String title, String artist, long duration) {}

    private final Context context;
    private final Consumer<Lyrics> onChange;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Handler worker;
    private final Map<Song, Lyrics> found = new LinkedHashMap<>(KEPT, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Song, Lyrics> eldest) {
            return size() > KEPT;
        }
    };
    /** La que se está viendo, o null si no hace falta ninguna. */
    private volatile Song wanted;

    /** @param onChange se llama en el hilo principal */
    LyricsFinder(Context context, Consumer<Lyrics> onChange) {
        this.context = context;
        this.onChange = onChange;
        HandlerThread thread = new HandlerThread("SysuiTweaksLyrics");
        thread.start();
        worker = new Handler(thread.getLooper());
    }

    void stop() {
        wanted = null;
        worker.getLooper().quit();
    }

    /** Se puede llamar en cada fotograma. @param track null para dejar de buscar */
    void follow(Track track) {
        // Sin duración es una emisora o un directo.
        Song song = track == null || track.duration() <= 0 || track.title().isEmpty() ? null
                : new Song(track.title(), track.artist(), track.duration());
        if (Objects.equals(song, wanted)) return;
        wanted = song;
        if (track == null) return;
        Lyrics known = song == null ? Lyrics.NONE : found.get(song);
        onChange.accept(known == null ? Lyrics.NONE : known);
        if (known == null) worker.postDelayed(() -> find(song), PATIENCE_MS);
    }

    private void find(Song song) {
        if (!song.equals(wanted)) return;
        try {
            Lyrics lyrics = ask(song);
            main.post(() -> {
                found.put(song, lyrics);
                if (song.equals(wanted)) onChange.accept(lyrics);
            });
        } catch (Throwable t) {
            Main.log("no se pudo buscar la letra, se reintenta: " + t);
            main.post(() -> {
                if (song.equals(wanted)) onChange.accept(Lyrics.UNREACHABLE);
            });
            worker.postDelayed(() -> find(song), RETRY_MS);
        }
    }

    private Lyrics ask(Song song) throws RemoteException {
        Bundle query = new Bundle();
        query.putString(SettingsProvider.TITLE, song.title());
        query.putString(SettingsProvider.ARTIST, song.artist());
        query.putLong(SettingsProvider.DURATION, song.duration());
        // «Unstable»: si la app se cierra a medias (p. ej. al actualizarla), no arrastra a SystemUI.
        try (ContentProviderClient app = context.getContentResolver()
                .acquireUnstableContentProviderClient(SettingsProvider.URI)) {
            Bundle answer = app == null ? null
                    : app.call(SettingsProvider.METHOD_LYRICS, null, query);
            String lrc = answer == null ? null : answer.getString(SettingsProvider.LRC);
            if (lrc == null) throw new IllegalStateException("la app no ha podido");
            Lyrics lyrics = Lyrics.parse(lrc);
            return lyrics.lines().isEmpty() ? Lyrics.MISSING : lyrics;
        }
    }
}
