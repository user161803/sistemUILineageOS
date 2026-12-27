package dev.sysuitweaks.pill;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Bundle;

import dev.sysuitweaks.Prefs;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.util.Random;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ToneTest {
    /** Con cualquier fondo de píldora y cualquier fondo de pantalla, el texto se lee. */
    @Test
    public void automaticTextIsAlwaysReadable() {
        Random random = new Random(7);
        for (int i = 0; i < 4000; i++) {
            Bundle settings = new Bundle();
            settings.putInt(Prefs.PILL_OPACITY.key(), random.nextInt(21) * 5);
            int base = i % 3 == 0 ? Color.BLACK : i % 3 == 1 ? Color.WHITE : any(random);
            int behind = i % 5 == 0 ? Color.WHITE : any(random);
            Ink ink = Ink.on(settings, base, behind, 0f, 1f);
            float contrast = Tone.contrast(ink.text(), Tone.mix(behind, base, ink.opacity()));
            assertTrue(contrast + " con " + Integer.toHexString(base) + " sobre "
                    + Integer.toHexString(behind), contrast >= Tone.READABLE - 0.05f);
            assertTrue("no baja lo elegido",
                    ink.opacity() >= Prefs.PILL_OPACITY.percent(settings) - 0.001f);

            // Lo secundario también, salvo sobre los tonos medios en que no hay color que baste.
            Ink softer = Ink.on(settings, base, behind, 0f, PillView.SOFT);
            int under = Tone.mix(behind, base, softer.opacity());
            float faint = Tone.contrast(Tone.mix(under, softer.text(), PillView.SOFT), under);
            assertTrue(faint + " lo secundario, con " + Integer.toHexString(base) + " sobre "
                    + Integer.toHexString(behind), faint >= 3f);
        }
    }

    @Test
    public void respectsWhatTheUserChose() {
        Bundle settings = new Bundle();
        assertEquals("ya se lee: no se toca", 0.35f,
                Ink.on(settings, Color.BLACK, 0xFF204040, 0f, 1f).opacity(), 0.001f);
        assertEquals("sin saber qué hay detrás, tampoco", 0.35f,
                Ink.on(settings, Color.BLACK, 0, 0f, 1f).opacity(), 0.001f);
        settings.putString(Prefs.PILL_TEXT_COLOR.key(), PillView.TextColor.WHITE.name());
        Ink ink = Ink.on(settings, Color.WHITE, Color.WHITE, 0f, 1f);
        assertEquals(Color.WHITE, ink.text());
        assertEquals(0.35f, ink.opacity(), 0.001f);
    }

    @Test
    public void findsTheColorsThatStandOut() {
        // Casi todo gris, con una franja roja y otra azul más pequeña.
        Bitmap art = Bitmap.createBitmap(600, 600, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(art);
        canvas.drawColor(0xFF808080);
        Paint paint = new Paint();
        paint.setColor(0xFFD02020);
        canvas.drawRect(0, 0, 600, 150, paint);
        paint.setColor(0xFF2040C0);
        canvas.drawRect(0, 500, 600, 600, paint);
        Palette palette = Palette.of(Palette.pixels(art));
        assertTrue(Color.red(palette.main()) > 2 * Color.blue(palette.main()));
        assertTrue(Color.blue(palette.second()) > 2 * Color.red(palette.second()));

        art.eraseColor(0xFF505050);
        palette = Palette.of(Palette.pixels(art));
        assertEquals("sin color, el suyo", 0xFF505050, palette.main());
        assertEquals(palette.main(), palette.second());

        // El rojo cae justo donde empieza y acaba el círculo de tonos.
        art.eraseColor(0xFFE01020);
        assertEquals(0xFFE01020, Palette.of(Palette.pixels(art)).main());
    }

    @Test
    public void darkensOnlyWhatIsTooBright() {
        Random random = new Random(3);
        for (int i = 0; i < 500; i++) {
            assertTrue(Color.luminance(Tone.darken(any(random), 0.09f)) <= 0.09f);
        }
        assertEquals(0xFF101820, Tone.darken(0xFF101820, 0.09f));
        int dark = Tone.darken(0xFFFF7043, 0.09f);
        assertTrue("sigue siendo naranja", Color.red(dark) > 1.5f * Color.green(dark));
    }

    /** Lo que dice que hay detrás es lo que se ve en ese sitio de la pantalla. */
    @Test
    public void knowsWhatIsBehind() {
        Bitmap wallpaper = Bitmap.createBitmap(540, 1212, Bitmap.Config.ARGB_8888);
        wallpaper.eraseColor(0xFF002040);
        Canvas canvas = new Canvas(wallpaper);
        canvas.clipRect(0, 0, 540, 606);
        canvas.drawColor(0xFFF0E0C0);
        Scenery scenery = new Scenery(wallpaper, 1080, 2424, 1f);
        near(0xFFF0E0C0, scenery.at(new RectF(300, 200, 780, 300)));
        near(0xFF002040, scenery.at(new RectF(300, 2200, 780, 2300)));
        near(0xFFF0E0C0, scenery.brightest);
        near(0xFF002040, scenery.at(new RectF(-500, 5000, -400, 5100)));
        scenery.startAt(0, 2000);
        near(0xFFF0E0C0, scenery.at(new RectF(300, 2200, 780, 2300)));
    }

    private static void near(int expected, int actual) {
        String message = Integer.toHexString(expected) + " y es " + Integer.toHexString(actual);
        assertEquals(message, Color.red(expected), Color.red(actual), 3);
        assertEquals(message, Color.green(expected), Color.green(actual), 3);
        assertEquals(message, Color.blue(expected), Color.blue(actual), 3);
    }

    private static int any(Random random) {
        return Color.rgb(random.nextInt(256), random.nextInt(256), random.nextInt(256));
    }
}
