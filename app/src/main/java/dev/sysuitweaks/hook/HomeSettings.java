package dev.sysuitweaks.hook;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.WindowManager;

import java.util.List;

import dev.sysuitweaks.Moments;
import dev.sysuitweaks.Prefs;
import dev.sysuitweaks.SettingsProvider;
import dev.sysuitweaks.pill.MainColor;
import dev.sysuitweaks.pill.Scenery;

/**
 * Los ajustes en el launcher. Con ellos llega lo que ha dejado dicho SystemUI, porque desde aquí no se
 * puede leer el fondo de pantalla ni lo que suena; ver {@link HomeLink}.
 */
final class HomeSettings extends RemoteSettings {
    private final Handler main = new Handler(Looper.getMainLooper());
    /** Qué fondo se tiene ya: solo vuelve a llegar si es otro. */
    private int imageId = -1;
    /** Hilo principal. */
    private Scenery scenery;

    HomeSettings(Breaker breaker) {
        super(breaker);
    }

    /** El fondo de inicio, o null si no se sabe cómo es. Hilo principal. */
    Scenery scenery() {
        return scenery;
    }

    @Override
    boolean followsHome() {
        return true;
    }

    @Override
    void begin(Context context, Handler worker) {}

    @Override
    void tell(Bundle told) {
        told.putInt(SettingsProvider.IMAGE_ID, imageId);
    }

    @Override
    String restartRequest(Bundle loaded) {
        String both = loaded.getString(SettingsProvider.RESTART_REQUEST, "")
                + loaded.getString(SettingsProvider.HOME_RESTART_REQUEST, "");
        return both.isEmpty() ? null : both;
    }

    @Override
    void take(Context context, Bundle loaded) {
        String moment = loaded.getString(SettingsProvider.MOMENT);
        // Puede ser de un estilo que se acaba de borrar.
        if (moment != null && !Moments.hasStyle(loaded, moment)) moment = null;
        int cover = loaded.getInt(SettingsProvider.COVER);
        int id = loaded.getInt(SettingsProvider.IMAGE_ID);
        if (id != imageId) {
            Bitmap image = loaded.getParcelable(SettingsProvider.IMAGE, Bitmap.class);
            loaded.remove(SettingsProvider.IMAGE);
            Scenery next = image == null ? null : scenery(context, image);
            imageId = id;
            main.post(() -> scenery = next);
        }
        main.post(() -> MainColor.setCover(cover));
        use(Moments.apply(loaded, moment));
        List<String> on = Prefs.atHome(loaded);
        Main.log("settings read: " + (on.isEmpty() ? "nothing on" : String.join(", ", on))
                + (moment == null ? "" : ", with the style for " + moment));
    }

    private static Scenery scenery(Context context, Bitmap image) {
        Rect screen = context.getSystemService(WindowManager.class)
                .getMaximumWindowMetrics().getBounds();
        return Scenery.atHome(image, screen.width(), screen.height());
    }
}
