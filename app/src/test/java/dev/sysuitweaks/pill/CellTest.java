package dev.sysuitweaks.pill;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Looper;

import org.junit.Before;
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

import dev.sysuitweaks.anim.Motion;

/** La batería de la barra de estado. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "w411dp-h923dp-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class CellTest {
    private Cell cell;
    private Typeface face;

    @Before
    public void setUp() {
        ShadowChoreographer.setPaused(true);
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16));
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        cell = new Cell(activity);
        face = Typeface.create(Typeface.create("sans-serif", Typeface.NORMAL), 700, false);
        cell.setLook(face, false, Motion.NATURAL);
        cell.setBounds(0, 0, cell.getIntrinsicWidth(), cell.getIntrinsicHeight());
    }

    @Test
    public void itIsAsFullAsTheBattery() {
        charge(0.5f, false, false);
        int empty = pixel(0.75f);
        assertEquals("llena, del color de los iconos", Color.WHITE, pixel(0.25f));
        assertEquals("lo vacío se ve tenue", 0.34f, Color.alpha(empty) / 255f, 0.02f);
        charge(0.8f, false, false);
        assertEquals(Color.WHITE, pixel(0.75f));
        assertEquals("fuera de la cápsula, nada", 0, Color.alpha(at(0, 0)));
    }

    @Test
    public void colorSaysHowItIs() {
        charge(0.6f, true, false);
        assertGreen(pixel(0.2f));
        charge(0.15f, false, false);
        int low = pixel(0.08f);
        assertTrue("queda poca: roja", Color.red(low) > 2 * Color.green(low));
        charge(0.6f, false, true);
        int saving = pixel(0.2f);
        assertTrue("ahorrando: amarilla", Color.red(saving) > 200 && Color.green(saving) > 180
                && Color.blue(saving) < 60);
        charge(0.6f, false, false);
        assertEquals(Color.WHITE, pixel(0.2f));
        cell.setTone(0x99000000);
        assertEquals("sobre algo claro, tan tenue como los iconos", 0x99, Color.alpha(pixel(0.2f)), 1);
    }

    @Test
    public void itSplashesWhenPluggedAndSettles() {
        charge(0.5f, false, false);
        assertFalse(cell.isMoving());
        cell.set(new Cell.Charge(0.5f, true, false), true);
        float most = 0f;
        for (int i = 0; i < 30; i++) {
            idle(16);
            most = Math.max(most, Math.abs(front(0.1f) - front(0.5f)));
        }
        assertTrue("la superficie se ondula: " + most, most >= 2f);
        assertTrue("sin salirse: " + most, most < 0.35f * cell.getIntrinsicWidth());
        idle(4000);
        assertFalse(cell.isMoving());
        assertEquals("y se queda quieta y recta", front(0.15f), front(0.85f), 1f);
        assertGreen(pixel(0.2f));
    }

    @Test
    public void theNumberIsReadable() {
        cell.setLook(face, true, Motion.NATURAL);
        for (float level : new float[] {1f, 0.55f, 0.08f}) {
            charge(level, false, false);
            Bitmap shown = draw();
            int cut = 0;
            for (int x = shown.getWidth() / 4; x < 3 * shown.getWidth() / 4; x++) {
                int alpha = Color.alpha(shown.getPixel(x, shown.getHeight() / 2));
                boolean full = x < level * shown.getWidth();
                // Recortado de lo lleno; escrito encima de lo vacío.
                if (full ? alpha < 60 : alpha > 200) cut++;
            }
            assertTrue(level + ": " + cut, cut >= 3);
        }
    }

    /** Para verla: quieta, enchufándose y sobre algo claro. */
    @Test
    public void film() throws Exception {
        int step = cell.getIntrinsicWidth() + 20;
        int zoom = 4;
        Bitmap sheet = Bitmap.createBitmap(zoom * 6 * step, zoom * 11 * 56, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(sheet);
        canvas.scale(zoom, zoom);
        canvas.drawColor(0xFF17323A);
        int row = 0;
        for (int tone : new int[] {Color.WHITE, 0xFFB8E0D8, 0x99000000}) {
            cell.setTone(tone);
            android.graphics.Paint back = new android.graphics.Paint();
            back.setColor(Color.alpha(tone) < 255 ? 0xFFEDEDED : 0xFF17323A);
            canvas.drawRect(0, row * 56, 6 * step, (row + 2) * 56, back);
            float[][] states = {{1f, 0, 0}, {0.89f, 0, 0}, {0.55f, 0, 0}, {0.12f, 0, 0},
                    {0.55f, 0, 1}, {1f, 1, 0}};
            for (int look = 0; look < 2; look++) {
                cell.setLook(face, look == 0, Motion.NATURAL);
                for (int i = 0; i < states.length; i++) {
                    charge(states[i][0], states[i][1] > 0, states[i][2] > 0);
                    paint(canvas, i * step + 10, row * 56 + 10);
                }
                row++;
            }
        }
        cell.setTone(Color.WHITE);
        cell.setLook(face, true, Motion.NATURAL);
        charge(0.62f, false, false);
        cell.set(new Cell.Charge(0.64f, true, false), true);
        for (int i = 0; i < 30; i++) {
            paint(canvas, i % 6 * step + 10, (row + i / 6) * 56 + 10);
            idle(48);
        }
        File file = new File("build/previews/cell.png");
        file.getParentFile().mkdirs();
        try (FileOutputStream out = new FileOutputStream(file)) {
            sheet.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
    }

    private void paint(Canvas canvas, int x, int y) {
        canvas.save();
        canvas.translate(x, y);
        cell.draw(canvas);
        canvas.restore();
    }

    private void charge(float level, boolean plugged, boolean saving) {
        cell.set(new Cell.Charge(level, plugged, saving), false);
        idle(16);
    }

    private Bitmap draw() {
        Bitmap shown = Bitmap.createBitmap(cell.getIntrinsicWidth(), cell.getIntrinsicHeight(),
                Bitmap.Config.ARGB_8888);
        cell.draw(new Canvas(shown));
        return shown;
    }

    private int at(int x, int y) {
        return draw().getPixel(x, y);
    }

    /** Un poco por encima del centro, para no dar con el rayo. */
    private int pixel(float across) {
        Bitmap shown = draw();
        return shown.getPixel(Math.round(across * shown.getWidth()), shown.getHeight() / 5);
    }

    /** Hasta dónde llega el líquido a esa altura. */
    private int front(float down) {
        Bitmap shown = draw();
        int y = Math.round(down * (shown.getHeight() - 1));
        int last = 0;
        for (int x = 0; x < shown.getWidth(); x++) {
            if (Color.alpha(shown.getPixel(x, y)) > 200) last = x;
        }
        return last;
    }

    private static void assertGreen(int color) {
        assertTrue(Integer.toHexString(color), Color.green(color) > 1.5f * Color.red(color)
                && Color.green(color) > 1.5f * Color.blue(color));
    }

    private static void idle(long millis) {
        for (long t = 0; t < millis; t += 16) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16));
        }
    }
}
