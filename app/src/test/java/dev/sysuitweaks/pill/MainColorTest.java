package dev.sysuitweaks.pill;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.Bundle;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import dev.sysuitweaks.Prefs;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class MainColorTest {
    private static final int WALLPAPER = 0xFF445566;

    @After
    public void tearDown() {
        MainColor.setCover(null);
    }

    @Test
    public void comesFromWhereItIsAsked() {
        Bundle b = new Bundle();
        assertEquals("de serie, como siempre", WALLPAPER, MainColor.of(b, WALLPAPER));
        assertEquals(WALLPAPER, MainColor.light(b, WALLPAPER));

        b.putString(Prefs.MAIN_COLOR.key(), "COVER");
        assertEquals("sin música", WALLPAPER, MainColor.of(b, WALLPAPER));
        assertTrue(MainColor.setCover(art(0xFFCC2200)));
        assertFalse("la misma otra vez", MainColor.setCover(art(0xFFCC2200)));
        assertEquals(0xFFCC2200, MainColor.of(b, WALLPAPER));
        assertTrue(MainColor.setCover(null));
        assertEquals(WALLPAPER, MainColor.of(b, WALLPAPER));

        b.putString(Prefs.MAIN_COLOR.key(), "CUSTOM");
        b.putInt(Prefs.MAIN_HUE.key(), 240);
        b.putInt(Prefs.MAIN_SATURATION.key(), 100);
        assertEquals(Color.BLUE, MainColor.of(b, WALLPAPER));
        assertTrue("sobre la pantalla se tiene que ver",
                Color.luminance(MainColor.light(b, WALLPAPER)) >= 0.25f);
    }

    /** Las partes que tienen elegido el principal lo llevan, y las demás siguen como estaban. */
    @Test
    public void thePartsFollowIt() {
        Context context = RuntimeEnvironment.getApplication();
        Bundle b = new Bundle();
        int black = PillView.baseColor(context, b, Color.RED);
        b.putString(Prefs.PILL_BACKGROUND.key(), "ACCENT");
        int system = PillView.baseColor(context, b, Color.RED);
        assertEquals(context.getColor(android.R.color.system_accent1_200), system);
        b.putString(Prefs.MAIN_COLOR.key(), "CUSTOM");
        assertEquals(Prefs.mainColor(b), PillView.baseColor(context, b, Color.RED));
        assertNotEquals(system, Prefs.mainColor(b));
        assertEquals(Prefs.mainColor(b), Outline.main(context, b));
        b.remove(Prefs.PILL_BACKGROUND.key());
        assertEquals(black, PillView.baseColor(context, b, Color.RED));
    }

    private static Bitmap art(int color) {
        Bitmap art = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888);
        art.eraseColor(color);
        return art;
    }
}
