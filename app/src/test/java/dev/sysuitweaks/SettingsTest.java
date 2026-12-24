package dev.sysuitweaks;

import static org.junit.Assert.assertEquals;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.view.View;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowChoreographer;

import java.io.File;
import java.io.FileOutputStream;
import java.time.Duration;

import dev.sysuitweaks.anim.BouncerEffect;
import dev.sysuitweaks.anim.ExitEffect;
import dev.sysuitweaks.anim.RippleEffect;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class SettingsTest {
    @Test
    public void namesMatchEnums() {
        var res = Robolectric.buildActivity(SettingsActivity.class).get().getResources();
        assertEquals(ExitEffect.values().length, res.getStringArray(R.array.exit_names).length);
        assertEquals(RippleEffect.values().length, res.getStringArray(R.array.ripple_names).length);
        assertEquals(BouncerEffect.values().length,
                res.getStringArray(R.array.bouncer_names).length);
    }

    /** Deja capturas en app/build/previews para revisar los efectos a ojo. */
    @Test
    public void renderPreviews() throws Exception {
        // Sin esto cada fotograma adelanta el reloj y la animación acaba al instante.
        ShadowChoreographer.setPaused(true);
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16));
        SettingsActivity activity = Robolectric.buildActivity(SettingsActivity.class)
                .setup().get();
        idle(100);
        save(activity.getWindow().getDecorView(), "settings");

        PreviewView preview = new PreviewView(activity);
        activity.setContentView(preview, new android.view.ViewGroup.LayoutParams(380, 580));
        idle(50);
        for (ExitEffect e : ExitEffect.values()) {
            preview.playExit(e, 400, 0.5f);
            idle(200);
            save(preview, "exit_" + e);
        }
        for (RippleEffect e : RippleEffect.values()) {
            preview.playRipple(e, 600, 0.5f);
            idle(200);
            save(preview, "ripple_" + e);
        }
        for (BouncerEffect e : BouncerEffect.values()) {
            preview.playBouncer(e, 250, 0.5f);
            idle(350 + 130);
            save(preview, "bouncer_" + e);
        }
    }

    private static void idle(long millis) {
        // Fotograma a fotograma, como una pantalla real.
        for (long t = 0; t < millis; t += 16) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16));
        }
    }

    private static void save(View view, String name) throws Exception {
        Bitmap bitmap = Bitmap.createBitmap(
                view.getWidth(), view.getHeight(), Bitmap.Config.ARGB_8888);
        view.draw(new Canvas(bitmap));
        File dir = new File("build/previews");
        dir.mkdirs();
        try (FileOutputStream out = new FileOutputStream(new File(dir, name + ".png"))) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
    }
}
