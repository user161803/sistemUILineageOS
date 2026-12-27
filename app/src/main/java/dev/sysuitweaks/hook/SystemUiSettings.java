package dev.sysuitweaks.hook;

import android.app.WallpaperManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.os.Handler;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Objects;

import dev.sysuitweaks.Moments;
import dev.sysuitweaks.Prefs;
import dev.sysuitweaks.SettingsProvider;

/** Los ajustes en SystemUI, que además sabe qué estilo toca en cada momento. */
final class SystemUiSettings extends RemoteSettings {
    private static final int PREVIEW_WIDTH = 540;

    /** Los de siempre, sin el estilo del momento. */
    private Bundle usual = Bundle.EMPTY;
    private MomentWatcher moments;
    private volatile String ruling;

    SystemUiSettings(Breaker breaker) {
        super(breaker);
    }

    /** El momento del que lleva puesto el estilo, o null. */
    String ruling() {
        return ruling;
    }

    @Override
    void begin(Context context, Handler worker) {
        moments = new MomentWatcher(context, worker, this::onMoment);
        moments.start();
    }

    @Override
    void tell(Bundle told) {
        moments.setSettings(usual);
        told.putStringArrayList(SettingsProvider.RECENT_APPS, RecentApps.list());
        told.putParcelableArrayList(SettingsProvider.MODES, modes());
    }

    @Override
    String restartRequest(Bundle loaded) {
        return loaded.getString(SettingsProvider.RESTART_REQUEST);
    }

    @Override
    void take(Context context, Bundle loaded) {
        // Forzar la lectura aquí: el Bundle llega comprimido y se abre al primer acceso.
        String summary = Prefs.EXIT_STYLE.get(loaded) + ", " + Prefs.RIPPLE_STYLE.get(loaded) + ", "
                + Prefs.BOUNCER_STYLE.get(loaded)
                + (Prefs.PILL_ENABLED.get(loaded) ? ", pill" : "")
                + (Prefs.BUBBLE_ENABLED.get(loaded) ? ", bubble" : "")
                + (Prefs.SHORTCUTS_ENABLED.get(loaded) ? ", shortcuts" : "")
                + (Prefs.PIN_ENABLED.get(loaded) ? ", PIN pad" : "")
                + (Prefs.BACK_ENABLED.get(loaded) ? ", back" : "")
                + (Prefs.POWER_ENABLED.get(loaded) ? ", power menu" : "")
                + (Prefs.ISLAND_ENABLED.get(loaded) ? ", island" : "")
                + (Prefs.PANEL_ENABLED.get(loaded) ? ", panel" : "")
                + (Prefs.STATUS_ENABLED.get(loaded) ? ", status bar" : "")
                + (Prefs.CONTROLS_ENABLED.get(loaded) ? ", quick settings" : "")
                + (Prefs.usesHome(loaded) ? ", home screen" : "");
        usual = loaded;
        moments.setSettings(loaded);
        use(moments.ruling());
        Main.log("settings read: " + summary
                + (moments.modes().isEmpty() ? "" : ", " + moments.modes().size() + " modes")
                + (ruling == null ? "" : ", with the style for " + ruling));
        if (loaded.getString(SettingsProvider.WALLPAPER_REQUEST) != null) sendWallpaper(context);
    }

    private void onMoment() {
        String next = moments.ruling();
        if (Objects.equals(next, ruling)) return;
        use(next);
        Main.log("style for: " + (next == null ? "the rest of the time" : next));
    }

    private void use(String moment) {
        ruling = moment;
        use(Moments.apply(usual, moment));
    }

    private ArrayList<Bundle> modes() {
        ArrayList<Bundle> all = new ArrayList<>();
        for (Moments.Mode mode : moments.modes()) {
            Bundle one = new Bundle();
            one.putString(SettingsProvider.MODE_ID, mode.id());
            one.putString(SettingsProvider.MODE_NAME, mode.name());
            one.putBoolean(SettingsProvider.MODE_ON, mode.on());
            all.add(one);
        }
        return all;
    }

    /** La app lo pide al abrirse, para que la vista previa se parezca a este móvil. */
    private static void sendWallpaper(Context context) {
        Bundle answer = new Bundle();
        try {
            Bitmap image = WallpaperReader.image(
                    WallpaperManager.getInstance(context), WallpaperManager.FLAG_LOCK, PREVIEW_WIDTH);
            if (image != null && image.getWidth() > PREVIEW_WIDTH) {
                image = Bitmap.createScaledBitmap(image, PREVIEW_WIDTH,
                        Math.max(1, image.getHeight() * PREVIEW_WIDTH / image.getWidth()), true);
            }
            answer.putParcelable(SettingsProvider.IMAGE, image);
            context.getContentResolver().call(
                    SettingsProvider.URI, SettingsProvider.METHOD_WALLPAPER, null, answer);
        } catch (IOException | RuntimeException e) {
            Main.log("no wallpaper for the preview: " + e);
        }
    }
}
