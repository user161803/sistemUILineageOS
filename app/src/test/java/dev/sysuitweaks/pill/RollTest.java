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
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.RelativeSizeSpan;
import android.text.style.ReplacementSpan;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;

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

/** Los números del reloj de la barra de estado. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "w411dp-h923dp-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class RollTest {
    private TextView clock;
    private Roll roll;

    @Before
    public void setUp() {
        ShadowChoreographer.setPaused(true);
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16));
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        clock = new TextView(activity);
        clock.setTextSize(14);
        clock.setTextColor(Color.WHITE);
        clock.setGravity(Gravity.CENTER_VERTICAL);
        clock.setTypeface(Typeface.create(
                Typeface.create("sans-serif", Typeface.NORMAL), 600, false));
        FrameLayout root = new FrameLayout(activity);
        root.addView(clock, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT)); // Como en la barra.
        activity.setContentView(root);
        idle(48);
        roll = new Roll(clock);
    }

    @Test
    public void onlyWhatChangesRolls() {
        change("9:41", "9:42");
        assertEquals(1, digits().length);
        assertEquals(3, ((Spanned) clock.getText()).getSpanStart(digits()[0]));
        change("9:59", "10:00");
        assertEquals("la decena de la hora no estaba", 4, digits().length);
        change("10:00", "10:00");
        assertEquals("no ha cambiado nada", 0, digits().length);
        assertEquals("10:00", clock.getText().toString());
    }

    @Test
    public void itEndsAsAnyOtherText() {
        clock.setText("9:42");
        idle(32);
        Bitmap plain = draw();
        change("9:41", "9:42");
        idle(120);
        assertTrue(roll.isMoving());
        assertFalse("a medias se ve otra cosa", plain.sameAs(draw()));
        idle(3000);
        assertFalse(roll.isMoving());
        Bitmap last = draw();
        assertEquals(plain.getWidth(), last.getWidth(), 1);
        int different = 0;
        for (int x = 0; x < Math.min(plain.getWidth(), last.getWidth()); x++) {
            for (int y = 0; y < plain.getHeight(); y++) {
                if (Math.abs(Color.alpha(plain.getPixel(x, y)) - Color.alpha(last.getPixel(x, y)))
                        > 130) different++;
            }
        }
        assertTrue("nada fuera de su sitio: " + different, different < 12);
    }

    @Test
    public void hiddenItJustChanges() {
        ((View) clock.getParent()).setVisibility(View.INVISIBLE);
        change("9:41", "9:42");
        assertEquals(0, digits().length);
        assertFalse(roll.isMoving());
    }

    @Test
    public void itKeepsTheStylesOfTheText() {
        SpannableString small = new SpannableString("9:42 PM");
        small.setSpan(new RelativeSizeSpan(0.7f), 4, 7, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        clock.setText(small);
        roll.from("9:41 PM", Motion.NATURAL, 1);
        assertEquals(1, digits().length);
        assertEquals(1, ((Spanned) clock.getText()).getSpans(
                0, 7, RelativeSizeSpan.class).length);
    }

    /** Para verlo, fotograma a fotograma. */
    @Test
    public void film() throws Exception {
        int zoom = 3;
        Bitmap sheet = Bitmap.createBitmap(zoom * 8 * 130, zoom * 7 * 110, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(sheet);
        canvas.scale(zoom, zoom);
        canvas.drawColor(0xFF17323A);
        change("9:41", "9:42");
        for (int i = 0; i < 56; i++) {
            if (i == 24) {
                change("9:59", "10:00");
                idle(16);
            }
            canvas.save();
            canvas.translate(i % 8 * 130 + 8, i / 8 * 110);
            clock.draw(canvas);
            canvas.restore();
            idle(32);
        }
        File file = new File("build/previews/roll.png");
        file.getParentFile().mkdirs();
        try (FileOutputStream out = new FileOutputStream(file)) {
            sheet.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
    }

    private void change(String before, String now) {
        clock.setText(now);
        roll.from(before, Motion.NATURAL, 1);
    }

    private ReplacementSpan[] digits() {
        return clock.getText() instanceof Spanned text
                ? text.getSpans(0, text.length(), ReplacementSpan.class) : new ReplacementSpan[0];
    }

    private Bitmap draw() {
        Bitmap shown = Bitmap.createBitmap(clock.getWidth(), clock.getHeight(),
                Bitmap.Config.ARGB_8888);
        clock.draw(new Canvas(shown));
        return shown;
    }

    private static void idle(long millis) {
        for (long t = 0; t < millis; t += 16) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16));
        }
    }
}
