package dev.sysuitweaks;

import static org.junit.Assert.assertEquals;

import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Bundle;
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

import dev.sysuitweaks.anim.Curve;
import dev.sysuitweaks.anim.ExitEffect;
import dev.sysuitweaks.anim.Pose;
import dev.sysuitweaks.anim.RippleEffect;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class SettingsTest {
    @Test
    public void namesMatchEnums() {
        var res = Robolectric.buildActivity(SettingsActivity.class).get().getResources();
        for (Prefs.Section section : Prefs.SECTIONS) {
            if (section.style() != null) check(res, section.style());
            for (Prefs.Row row : section.rows()) {
                if (row.setting() instanceof Prefs.EnumPref<?> pref) check(res, pref);
                if (row.setting() instanceof Prefs.IntPref pref) {
                    assertEquals(pref.key(), 0, pref.fallback() % pref.step());
                    assertEquals(pref.key(), 0, pref.min() % pref.step());
                    assertEquals(pref.key(), 0, pref.max() % pref.step());
                    res.getString(pref.label(), 1);
                }
            }
        }
    }

    private static void check(Resources res, Prefs.EnumPref<?> pref) {
        assertEquals(pref.key(), pref.values().length, res.getStringArray(pref.names()).length);
    }

    /** Con cualquier combinación, el bloqueo empieza intacto y acaba invisible. */
    @Test
    public void everyExitCombination_startsAtRestAndEndsInvisible() {
        Pose pose = new Pose();
        for (ExitEffect style : ExitEffect.values()) {
            if (style == ExitEffect.STOCK || style == ExitEffect.INSTANT) continue;
            for (Curve curve : Curve.values()) {
                for (int extreme : new int[] {0, 1}) {
                    Bundle b = new Bundle();
                    b.putString(Prefs.EXIT_STYLE.key(), style.name());
                    b.putString(Prefs.EXIT_CURVE.key(), curve.name());
                    for (Prefs.Row row : Prefs.SECTIONS.get(0).rows()) {
                        if (row.setting() instanceof Prefs.IntPref pref) {
                            b.putInt(pref.key(), extreme == 0 ? pref.min() : pref.max());
                        }
                    }
                    ExitEffect.Params params = new ExitEffect.Params(b);
                    for (boolean notifications : new boolean[] {false, true}) {
                        String at = style + " " + curve + " " + extreme + " " + notifications;
                        params.pose(0f, notifications, 1080, 2400, pose);
                        assertEquals(at, 1f, pose.alpha, 1e-4f);
                        assertEquals(at, 1f, pose.scale, 1e-4f);
                        assertEquals(at, 0f, pose.x, 1e-2f);
                        assertEquals(at, 0f, pose.y, 1e-2f);
                        assertEquals(at, 0f, pose.rotation, 1e-2f);
                        params.pose(ExitEffect.GONE_AT, notifications, 1080, 2400, pose);
                        assertEquals(at, 0f, pose.alpha, 1e-4f);
                    }
                }
            }
        }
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
        SettingsProvider.prefs(activity).edit()
                .putString(Prefs.EXIT_STYLE.key(), "CUSTOM")
                .putString(Prefs.RIPPLE_COLOR.key(), "CUSTOM")
                .putInt(Prefs.PILL_ENABLED.key(), 1).apply();
        for (int tab = 0; tab < Prefs.SECTIONS.size(); tab++) {
            Bundle state = new Bundle();
            state.putInt("tab", tab);
            state.putBoolean("advanced", true);
            SettingsActivity shown = Robolectric.buildActivity(SettingsActivity.class)
                    .setup(state).get();
            idle(50);
            save(shown.getWindow().getDecorView(), "settings" + (tab + 1));
        }

        PreviewView preview = new PreviewView(activity);
        activity.setContentView(preview, new android.view.ViewGroup.LayoutParams(380, 580));
        idle(50);
        for (Prefs.Section section : Prefs.SECTIONS) {
            if (section.title() == R.string.island_title) {
                Bundle b = new Bundle();
                b.putInt(Prefs.ISLAND_ENABLED.key(), 1);
                preview.play(section, b, 1);
                idle(900);
                save(preview, "island_preview");
                idle(1500);
                save(preview, "island_preview_open");
                idle(3300);
                save(preview, "island_preview_charging");
                continue;
            }
            if (section.style() == null) {
                Bundle b = new Bundle();
                b.putInt(Prefs.PILL_ENABLED.key(), 1);
                preview.play(section, b, 1);
                idle(300);
                save(preview, "pill_closed");
                idle(1000);
                save(preview, "pill_open");
                idle(2000);
                save(preview, "pill_closed_again");
                continue;
            }
            for (Enum<?> style : section.style().values()) {
                Bundle b = new Bundle();
                b.putString(section.style().key(), style.name());
                if (style == RippleEffect.CONFETTI || style == RippleEffect.SPIRAL) {
                    b.putString(Prefs.RIPPLE_COLOR.key(), "RAINBOW");
                }
                preview.play(section, b, 1);
                idle(section.style() == Prefs.BOUNCER_STYLE ? 350 + 130 : 200);
                save(preview, section.style().key().split("_")[0] + "_" + style.name());
            }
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
