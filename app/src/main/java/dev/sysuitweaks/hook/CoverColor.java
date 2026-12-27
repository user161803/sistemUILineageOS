package dev.sysuitweaks.hook;

import android.app.AndroidAppHelper;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

import java.util.ArrayList;
import java.util.List;

import dev.sysuitweaks.AppRule;
import dev.sysuitweaks.Prefs;
import dev.sysuitweaks.pill.MainColor;
import dev.sysuitweaks.pill.Track;

/** Con la carátula como color principal, lo tiene al día para todas las partes. Hilo principal. */
final class CoverColor {
    /** Entre una canción y otra puede no haber carátula un momento: que no vaya y vuelva. */
    private static final long PATIENCE_MS = 600;

    /** Se avisa al cambiar: solo hay que volver a pintar. */
    final List<Runnable> listeners = new ArrayList<>();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable clear = () -> guard(() -> set(null));
    private NowPlaying music;
    private Bitmap last;
    private boolean broken;

    void start() {
        Main.onSettingsChanged(() -> guard(this::apply));
    }

    private void apply() {
        Bundle settings = Main.prefs();
        if (Prefs.MAIN_COLOR.get(settings) != MainColor.From.COVER) {
            stop();
        } else if (music == null) {
            music = new NowPlaying(AndroidAppHelper.currentApplication(),
                    Prefs.PILL_LINGER.get(settings), CoverColor::isWanted,
                    track -> guard(() -> show(track)));
            music.start();
        } else {
            music.setLinger(Prefs.PILL_LINGER.get(settings));
        }
    }

    /** Si no sale en ningún sitio, que tampoco se note en el color. */
    private static boolean isWanted(String app) {
        return AppRule.of(Main.prefs(), app).where() != AppRule.Where.PANEL;
    }

    private void show(Track track) {
        handler.removeCallbacks(clear);
        if (track != null && track.art() == null && last != null) {
            handler.postDelayed(clear, PATIENCE_MS);
        } else {
            set(track == null ? null : track.art());
        }
    }

    private void set(Bitmap art) {
        if (art == last) return; // P. ej. al pausar.
        last = art;
        if (MainColor.setCover(art)) listeners.forEach(Runnable::run);
    }

    private void stop() {
        if (music == null) return;
        NowPlaying old = music;
        music = null;
        old.stop();
        handler.removeCallbacks(clear);
        set(null);
    }

    private void guard(Runnable step) {
        if (broken) return;
        try {
            step.run();
        } catch (Throwable t) {
            broken = true;
            Main.log("cover color failed, using the wallpaper", t);
        }
    }
}
