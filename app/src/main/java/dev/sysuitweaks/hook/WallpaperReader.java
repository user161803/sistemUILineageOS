package dev.sysuitweaks.hook;

import android.app.WallpaperColors;
import android.app.WallpaperManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Rect;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.view.WindowManager;

import java.io.IOException;
import java.util.function.Consumer;

import dev.sysuitweaks.pill.Scenery;

/** Lee el fondo del bloqueo, que solo puede leer SystemUI, y otra vez cada vez que cambia. */
final class WallpaperReader implements WallpaperManager.OnColorsChangedListener {
    /** Se va a encoger mucho más: así no hay que descomprimirlo entero. */
    private static final int ENOUGH_WIDTH = 160;

    private final Context context;
    private final WallpaperManager manager;
    private final Consumer<Scenery> onChange;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Handler worker;
    private volatile boolean stopped;

    /** @param onChange se llama en el hilo principal; null si no se puede saber cómo es */
    WallpaperReader(Context context, Consumer<Scenery> onChange) {
        this.context = context;
        this.onChange = onChange;
        manager = WallpaperManager.getInstance(context);
        HandlerThread thread = new HandlerThread("SysuiTweaksWallpaper");
        thread.start();
        worker = new Handler(thread.getLooper());
        manager.addOnColorsChangedListener(this, worker);
        worker.post(this::read);
    }

    void stop() {
        stopped = true;
        manager.removeOnColorsChangedListener(this);
        worker.getLooper().quit();
    }

    @Override
    public void onColorsChanged(WallpaperColors colors, int which) {
        worker.removeCallbacksAndMessages(null);
        read();
    }

    private void read() {
        Scenery scenery = null;
        try {
            Bitmap image = image(manager, ENOUGH_WIDTH);
            Rect screen = context.getSystemService(WindowManager.class)
                    .getMaximumWindowMetrics().getBounds();
            if (image != null) scenery = Scenery.of(image, screen.width(), screen.height());
            Main.log("activo: " + (image != null ? "fondo de pantalla a la vista"
                    : "sin fondo de pantalla fijo, píldora lisa"));
        } catch (IOException | RuntimeException e) {
            Main.log("no se pudo leer el fondo de pantalla: " + e);
        }
        Scenery result = scenery;
        main.post(() -> {
            if (!stopped) onChange.accept(result);
        });
    }

    /** @return el fondo del bloqueo, con al menos ese ancho, o null si no es una imagen */
    static Bitmap image(WallpaperManager manager, int enoughWidth) throws IOException {
        // Sin fondo propio, el bloqueo usa el de inicio.
        int which = manager.getWallpaperId(WallpaperManager.FLAG_LOCK) < 0
                ? WallpaperManager.FLAG_SYSTEM : WallpaperManager.FLAG_LOCK;
        if (manager.getWallpaperInfo(which) != null) return null; // Es animado.
        try (ParcelFileDescriptor file = manager.getWallpaperFile(which)) {
            if (file == null) return null;
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            BitmapFactory.decodeFileDescriptor(file.getFileDescriptor(), null, options);
            options.inJustDecodeBounds = false;
            options.inSampleSize = Math.max(1, options.outWidth / enoughWidth);
            return BitmapFactory.decodeFileDescriptor(file.getFileDescriptor(), null, options);
        }
    }
}
