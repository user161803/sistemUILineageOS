package dev.sysuitweaks.hook;

import android.app.PendingIntent;
import android.content.Context;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;

import dev.sysuitweaks.pill.Linger;
import dev.sysuitweaks.pill.PillView;
import dev.sysuitweaks.pill.Track;

/** Sigue lo que suena en el móvil. SystemUI ya tiene el permiso para verlo. Hilo principal. */
final class NowPlaying {
    private final MediaSessionManager manager;
    private final Consumer<Track> onChange;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable update = this::update;
    private final MediaSessionManager.OnActiveSessionsChangedListener onSessions = this::watch;
    private final MediaController.Callback callback = new MediaController.Callback() {
        @Override
        public void onPlaybackStateChanged(PlaybackState state) {
            update();
        }

        @Override
        public void onMetadataChanged(MediaMetadata metadata) {
            update();
        }
    };
    private List<MediaController> sessions = List.of();
    /** La última que sonó. */
    private MediaController current;
    private boolean playing;
    private long pausedAt;
    /** Tras pausar se sigue mostrando un rato, para poder reanudar. */
    private Linger linger;
    private final Predicate<String> wanted;

    /**
     * @param wanted dice de qué paquetes se muestra lo que suena
     * @param onChange recibe null cuando no hay nada que mostrar
     */
    NowPlaying(Context context, Linger linger, Predicate<String> wanted, Consumer<Track> onChange) {
        this.linger = linger;
        this.wanted = wanted;
        this.onChange = onChange;
        manager = context.getSystemService(MediaSessionManager.class);
    }

    void start() {
        manager.addOnActiveSessionsChangedListener(onSessions, null, handler);
        watch(manager.getActiveSessions(null));
    }

    void stop() {
        manager.removeOnActiveSessionsChangedListener(onSessions);
        watch(List.of());
    }

    /** Hay que llamarlo también si ha cambiado qué paquetes interesan. */
    void setLinger(Linger linger) {
        this.linger = linger;
        update();
    }

    /** Con el móvil dormido los avisos programados se retrasan; se comprueba al dibujar. */
    void checkExpired() {
        if (current != null && !playing && timeLeft() <= 0) handler.post(update);
    }

    private long timeLeft() {
        if (linger == Linger.ALWAYS) return Long.MAX_VALUE;
        return pausedAt + linger.millis() - SystemClock.elapsedRealtime();
    }

    void perform(PillView.Action action) {
        if (current == null) return;
        MediaController.TransportControls controls = current.getTransportControls();
        switch (action) {
            case PLAY_PAUSE -> {
                if (isPlaying(current)) controls.pause(); else controls.play();
            }
            case NEXT -> controls.skipToNext();
            case PREVIOUS -> controls.skipToPrevious();
            case NOTHING, EXPAND -> { }
        }
    }

    void seekTo(long position) {
        if (current != null) current.getTransportControls().seekTo(position);
    }

    /** @return el paquete de la app que suena, o "" */
    String app() {
        return current == null ? "" : current.getPackageName();
    }

    /** @return lo que abre su reproductor, o null si la app no lo dice */
    PendingIntent opens() {
        return current == null ? null : current.getSessionActivity();
    }

    private void watch(List<MediaController> active) {
        for (MediaController session : sessions) session.unregisterCallback(callback);
        sessions = active == null ? List.of() : List.copyOf(active);
        for (MediaController session : sessions) session.registerCallback(callback, handler);
        update();
    }

    private void update() {
        handler.removeCallbacks(update);
        MediaController next = null;
        for (MediaController session : sessions) {
            if (!wanted.test(session.getPackageName())) continue;
            boolean same = current != null
                    && session.getSessionToken().equals(current.getSessionToken());
            // Con varias a la vez manda la primera que suena; en pausa solo vale la última.
            if (isPlaying(session)) {
                next = session;
                break;
            }
            if (same) next = session;
        }
        // P. ej. tras reiniciar SystemUI con la música en pausa.
        if (next == null && linger == Linger.ALWAYS) next = firstPaused();
        current = next;
        if (current != null && isPlaying(current)) {
            playing = true;
        } else {
            // Mientras suena no llega ningún aviso: cuenta desde que deja de sonar.
            if (playing) pausedAt = SystemClock.elapsedRealtime();
            playing = false;
            long left = timeLeft();
            if (left <= 0) current = null;
            else if (current != null && linger != Linger.ALWAYS) handler.postDelayed(update, left);
        }
        onChange.accept(current == null ? null : track(current));
    }

    private MediaController firstPaused() {
        for (MediaController session : sessions) {
            PlaybackState state = session.getPlaybackState();
            if (state != null && state.getState() == PlaybackState.STATE_PAUSED
                    && wanted.test(session.getPackageName())) return session;
        }
        return null;
    }

    private static boolean isPlaying(MediaController session) {
        PlaybackState state = session.getPlaybackState();
        return state != null && state.isActive();
    }

    private static Track track(MediaController session) {
        MediaMetadata data = session.getMetadata();
        PlaybackState state = session.getPlaybackState();
        if (data == null || state == null) return null;
        String title = first(data, MediaMetadata.METADATA_KEY_TITLE,
                MediaMetadata.METADATA_KEY_DISPLAY_TITLE);
        String artist = first(data, MediaMetadata.METADATA_KEY_ARTIST,
                MediaMetadata.METADATA_KEY_ALBUM_ARTIST,
                MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE);
        if (title.isEmpty() && artist.isEmpty()) return null;
        var art = data.getBitmap(MediaMetadata.METADATA_KEY_ART);
        if (art == null) art = data.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
        if (art == null) art = data.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);
        // Mientras carga sigue sonando para quien mira, aunque no avance.
        float speed = state.getState() == PlaybackState.STATE_PLAYING
                ? state.getPlaybackSpeed() : 0f;
        return new Track(title, artist, art, state.isActive(),
                state.getPosition(), state.getLastPositionUpdateTime(), speed,
                data.getLong(MediaMetadata.METADATA_KEY_DURATION),
                (state.getActions() & PlaybackState.ACTION_SEEK_TO) != 0);
    }

    private static String first(MediaMetadata data, String... keys) {
        for (String key : keys) {
            CharSequence value = data.getText(key);
            if (value != null && !value.toString().isBlank()) return value.toString().trim();
        }
        return "";
    }
}
