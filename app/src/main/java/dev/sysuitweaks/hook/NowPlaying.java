package dev.sysuitweaks.hook;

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

import dev.sysuitweaks.pill.PillView;
import dev.sysuitweaks.pill.Track;

/** Sigue lo que suena en el móvil. SystemUI ya tiene el permiso para verlo. Hilo principal. */
final class NowPlaying {
    /** Tras pausar se sigue mostrando un rato, para poder reanudar. */
    private static final long PAUSED_MS = 10 * 60 * 1000;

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
    private long lastPlaying;

    /** @param onChange recibe null cuando no hay nada que mostrar */
    NowPlaying(Context context, Consumer<Track> onChange) {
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
            boolean same = current != null
                    && session.getSessionToken().equals(current.getSessionToken());
            // Con varias a la vez manda la primera que suena; en pausa solo vale la última.
            if (isPlaying(session)) {
                next = session;
                break;
            }
            if (same) next = session;
        }
        long now = SystemClock.elapsedRealtime();
        current = next;
        if (current != null && isPlaying(current)) {
            lastPlaying = now;
        } else if (current != null) {
            long left = lastPlaying + PAUSED_MS - now;
            if (left <= 0) current = null; else handler.postDelayed(update, left);
        }
        onChange.accept(current == null ? null : track(current));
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
        return new Track(title, artist, art, state.getState() == PlaybackState.STATE_PLAYING,
                state.getPosition(), state.getLastPositionUpdateTime(), state.getPlaybackSpeed(),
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
