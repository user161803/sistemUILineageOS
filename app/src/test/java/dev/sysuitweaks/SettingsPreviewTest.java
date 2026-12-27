package dev.sysuitweaks;

import static org.junit.Assert.assertEquals;

import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowChoreographer;

import java.time.Duration;

import dev.sysuitweaks.anim.RippleEffect;
import dev.sysuitweaks.pill.MainColor;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "w411dp-h891dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class SettingsPreviewTest extends InSettings {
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
                .putInt(Prefs.ISLAND_ENABLED.key(), 1)
                .putInt(Prefs.VOLUME_ENABLED.key(), 1)
                .putInt(Prefs.PANEL_ENABLED.key(), 1)
                .putInt(Prefs.PILL_ENABLED.key(), 1).apply();
        for (Prefs.Section one : Prefs.SECTIONS) {
            SectionActivity shown = section(one.key(), true);
            SettingsProvider.onSystemUiRead.accept(
                    one.key().equals("ripple") ? 3 : BuildConfig.VERSION_CODE);
            idle(400);
            save(shown.getWindow().getDecorView(), "settings_" + one.key());
        }
        SettingsActivity home = Robolectric.buildActivity(SettingsActivity.class).setup().get();
        SettingsProvider.onSystemUiRead.accept(BuildConfig.VERSION_CODE);
        idle(400);
        save(home.getWindow().getDecorView(), "settings_home");

        // De noche y con el fondo de pantalla del móvil.
        RuntimeEnvironment.setQualifiers("+night");
        SettingsProvider.wallpaper = wallpaper();
        SectionActivity night = section("pill", false);
        SettingsProvider.onSystemUiRead.accept(BuildConfig.VERSION_CODE);
        idle(400);
        save(night.getWindow().getDecorView(), "settings_night");
        SettingsProvider.wallpaper = null;
        RuntimeEnvironment.setQualifiers("+notnight");

        PreviewView preview = new PreviewView(activity, 1f);
        activity.setContentView(preview, new android.view.ViewGroup.LayoutParams(380, 580));
        idle(50);
        for (Prefs.Section section : Prefs.SECTIONS) {
            if (section.key().equals("island")) {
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
            if (section.key().equals("status")) {
                Bundle b = new Bundle();
                preview.play(section, b, 1);
                idle(400);
                save(preview, "status_preview_off");
                b.putInt(Prefs.STATUS_ENABLED.key(), 1);
                b.putInt(Prefs.ISLAND_ENABLED.key(), 1);
                b.putString(Prefs.STATUS_COLOR.key(), MainColor.Use.MAIN.name());
                preview.play(section, b, 1);
                idle(1040);
                save(preview, "status_preview_minute");
                idle(1300);
                save(preview, "status_preview_plugged");
                idle(4200);
                save(preview, "status_preview_island");
                continue;
            }
            if (section.key().equals("controls")) {
                Bundle b = new Bundle();
                View tiles = views(activity, ControlsPreview.class).get(0);
                preview.play(section, b, 1);
                idle(1500);
                assertEquals("apagado no se ve", View.INVISIBLE, tiles.getVisibility());
                b.putInt(Prefs.CONTROLS_ENABLED.key(), 1);
                b.putString(Prefs.CONTROLS_COLOR.key(), MainColor.Use.MAIN.name());
                preview.play(section, b, 1);
                idle(420);
                save(preview, "controls_preview_opening");
                idle(900);
                save(preview, "controls_preview");
                idle(3600);
                save(preview, "controls_preview_song");
                b = new Bundle(b);
                b.putInt(Prefs.CONTROLS_TILES.key(), 0);
                b.putInt(Prefs.CONTROLS_LIGHT.key(), 0);
                b.putInt(Prefs.CONTROLS_SONG.key(), 0);
                preview.play(section, b, 1);
                idle(1800);
                save(preview, "controls_preview_stock");
                b = new Bundle();
                b.putInt(Prefs.CONTROLS_ENABLED.key(), 1);
                b.putInt(Prefs.OUTLINE.key(), 1);
                preview.play(section, b, 1);
                idle(3000);
                save(preview, "controls_preview_outline");
                continue;
            }
            if (section.key().equals("shortcuts")) {
                Bundle b = new Bundle();
                preview.play(section, b, 1);
                idle(1500);
                save(preview, "shortcuts_preview_off");
                b.putInt(Prefs.SHORTCUTS_ENABLED.key(), 1);
                b.putInt(Prefs.PILL_ENABLED.key(), 1);
                preview.play(section, b, 1);
                idle(900 + 250);
                save(preview, "shortcuts_preview_hold");
                idle(1000);
                save(preview, "shortcuts_preview_on");
                continue;
            }
            if (section.key().equals("back")) {
                Bundle b = new Bundle();
                preview.play(section, b, 1);
                idle(1500);
                save(preview, "back_preview_off");
                b.putInt(Prefs.BACK_ENABLED.key(), 1);
                preview.play(section, b, 1);
                idle(900);
                save(preview, "back_preview_left");
                idle(2400);
                save(preview, "back_preview_ready");
                idle(1500);
                save(preview, "back_preview_gone");
                continue;
            }
            if (section.key().equals("power")) {
                Bundle b = new Bundle();
                View menu = views(activity, PowerPreview.class).get(0);
                preview.play(section, b, 1);
                idle(1500);
                assertEquals("apagado no sale", View.INVISIBLE, menu.getVisibility());
                b.putInt(Prefs.POWER_ENABLED.key(), 1);
                preview.play(section, b, 1);
                idle(300 + 110);
                save(preview, "power_preview_neck");
                idle(1300);
                assertEquals(View.VISIBLE, menu.getVisibility());
                save(preview, "power_preview_open");
                idle(500);
                save(preview, "power_preview_press");
                idle(2500);
                assertEquals("y se va", View.INVISIBLE, menu.getVisibility());
                // Se puede cambiar de ajuste a medias, y también sin desenfoque.
                b.putInt(Prefs.POWER_BLUR.key(), 0);
                preview.play(section, b, 1);
                idle(400);
                preview.play(section, b, 1);
                idle(1500);
                save(preview, "power_preview_clear");
                continue;
            }
            if (section.key().equals("folders")) {
                Bundle b = new Bundle();
                View desk = views(activity, FoldersPreview.class).get(0);
                preview.play(section, b, 1);
                idle(1500);
                assertEquals("apagado no se ve", View.INVISIBLE, desk.getVisibility());
                b.putInt(Prefs.FOLDERS_ENABLED.key(), 1);
                preview.play(section, b, 1);
                idle(500);
                assertEquals(View.VISIBLE, desk.getVisibility());
                save(preview, "folders_preview_closed");
                idle(200 + 90);
                save(preview, "folders_preview_drop");
                idle(900);
                save(preview, "folders_preview_open");
                idle(1210 + 80);
                save(preview, "folders_preview_back");
                b.putInt(Prefs.FOLDERS_BLUR.key(), 0);
                b.putInt(Prefs.OUTLINE.key(), 1);
                preview.play(section, b, 1);
                idle(1600);
                save(preview, "folders_preview_clear");
                continue;
            }
            if (section.key().equals("panel")) {
                Bundle b = new Bundle();
                View cards = views(activity, PanelPreview.class).get(0);
                assertEquals("cerrado no se ve", View.INVISIBLE, cards.getVisibility());
                preview.play(section, b, 1);
                idle(1500);
                assertEquals("y apagado tampoco", View.INVISIBLE, cards.getVisibility());
                b.putInt(Prefs.PANEL_ENABLED.key(), 1);
                preview.play(section, b, 1);
                idle(480);
                save(preview, "panel_preview_opening");
                idle(900);
                save(preview, "panel_preview");
                idle(700);
                save(preview, "panel_preview_new");
                b = new Bundle(b);
                b.putInt(Prefs.PANEL_SPLIT.key(), 0);
                b.putInt(Prefs.OUTLINE.key(), 1);
                preview.play(section, b, 1);
                idle(2600);
                save(preview, "panel_preview_joined");
                continue;
            }
            if (section.key().equals("volume")) {
                Bundle b = new Bundle();
                b.putInt(Prefs.VOLUME_ENABLED.key(), 1);
                preview.play(section, b, 1);
                idle(1700);
                save(preview, "volume_preview");
                idle(1600);
                save(preview, "volume_preview_open");
                b.putString(Prefs.VOLUME_SIDE.key(), "LEFT");
                b.putInt(Prefs.VOLUME_HEIGHT.key(), 70);
                b.putString(Prefs.VOLUME_COLOR.key(), "ACCENT");
                preview.play(section, b, 1);
                idle(1700);
                save(preview, "volume_preview_left");
                continue;
            }
            if (section.key().equals("style")) {
                for (Prefs.Look look : Prefs.LOOKS) {
                    var edit = activity.getSharedPreferences("aspecto", 0).edit();
                    look.put(edit);
                    edit.commit();
                    preview.play(section, Prefs.toBundle(
                            activity.getSharedPreferences("aspecto", 0)), 1);
                    idle(500);
                    save(preview, "look_" + activity.getString(look.name()));
                }
                preview.play(section, new Bundle(), 1);
                idle(400);
                save(preview, "style_lock");
                idle(1200);
                save(preview, "style_player");
                idle(2250);
                save(preview, "style_unlock");
                idle(1000);
                save(preview, "style_island");
                idle(1300);
                save(preview, "style_card");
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
}
