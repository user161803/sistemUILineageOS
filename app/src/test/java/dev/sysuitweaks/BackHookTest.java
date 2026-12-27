package dev.sysuitweaks;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.widget.FrameLayout;

import com.android.systemui.navigationbar.gestural.BackPanel;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import de.robv.android.xposed.XposedBridge;

/** El gesto de volver, con los valores que le da SystemUI imitados aquí. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "w411dp-h891dp-night-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class BackHookTest extends InSystemUi {
    private BackPanel panel;

    @Before
    public void setUp() {
        load();
        panel = new BackPanel(activity);
        activity.setContentView(panel, new FrameLayout.LayoutParams(dp(105), dp(268)));
        idle(50);
    }

    @Test
    public void offByDefault() {
        waiting(38f);
        assertEquals("la de Android", Color.GREEN, shot("back_android").getPixel(10, 10));
        assertNoErrors();
    }

    @Test
    public void aDropTakesItsPlace() {
        on();
        waiting(38f);
        int before = panel.drawn;
        Bitmap seen = shot("back_waiting");
        assertNotEquals("ya no se ve la de Android", Color.GREEN, seen.getPixel(10, 10));
        assertTrue("pero sigue midiendo lo que tarda", panel.drawn > before);
        assertEquals("sale del borde", Color.BLACK, seen.getPixel(0, seen.getHeight() / 2));
        int near = depth(seen, true);
        assertTrue("" + near, near > dp(14) && near < dp(30));

        ready(62f);
        idle(700);
        int far = depth(shot("back_ready"), true);
        assertTrue(near + " " + far, far > near + dp(8));
        assertTrue("pequeña: " + far, far <= dp(38));
        ready(90f);
        assertTrue("y no se estira sin fin", depth(shot("back_far"), true) < dp(50));
        assertNoErrors();
    }

    /** Del punto en que ya vuelve se entera por lo que la de Android busca, no por dónde va. */
    @Test
    public void theArrowLightsWhenLettingGoWouldGoBack() {
        set(e -> e.putInt(Prefs.BACK_ENABLED.key(), 1).putString(Prefs.MAIN_COLOR.key(), "CUSTOM")
                .putInt(Prefs.MAIN_HUE.key(), 130).putInt(Prefs.MAIN_SATURATION.key(), 90)
                .putString(Prefs.CONTROLS_COLOR.key(), "MAIN"));
        waiting(60f);
        assertTrue("gris", saturation(brightest(shot("back_grey"))) < 0.1f);
        ready(60f);
        shot("back_lighting_0");
        for (int i = 1; i < 6; i++) {
            idle(48);
            shot("back_lighting_" + i);
        }
        idle(600);
        assertTrue("del color principal", saturation(brightest(shot("back_lit"))) > 0.3f);
        // Al volver a acercar el dedo se apaga.
        waiting(50f);
        shot("back_unlit_0");
        idle(600);
        assertTrue(saturation(brightest(shot("back_unlit"))) < 0.1f);
        assertNoErrors();
    }

    @Test
    public void fromTheRightItIsMirrored() {
        on();
        ready(62f);
        shot("back_left");
        idle(700);
        Bitmap left = shot("back_left");
        panel.isLeftPanel = false;
        Bitmap right = shot("back_right");
        int width = left.getWidth();
        assertEquals(depth(left, true), depth(right, false), 1);
        for (int x = 0; x < dp(40); x += 5) {
            int a = left.getPixel(x, left.getHeight() / 2 + dp(4));
            int b = right.getPixel(width - 1 - x, left.getHeight() / 2 + dp(4));
            assertEquals("x " + x, Color.luminance(a), Color.luminance(b), 0.12f);
        }
        assertNoErrors();
    }

    /** Al soltar, Android la desvanece; la gota vuelve al borde. */
    @Test
    public void theEdgeTakesItBack() {
        on();
        ready(62f);
        int last = depth(shot("back_going_0"), true);
        for (int i = 1; i < 5; i++) {
            panel.backgroundAlpha.pos = 1f - 0.2f * i;
            int now = depth(shot("back_going_" + i), true);
            assertTrue(now + " < " + last, now < last);
            last = now;
        }
        panel.backgroundAlpha.pos = 0f;
        assertEquals(0, depth(shot("back_gone"), true));
        assertNoErrors();
    }

    @Test
    public void itFollowsTheFingerUpAndDown_andTheSize() {
        on();
        ready(62f);
        panel.verticalTranslation.pos = dp(40);
        Bitmap low = shot("back_low");
        assertEquals(Color.BLACK, low.getPixel(2, low.getHeight() / 2 + dp(40)));
        assertNotEquals(Color.BLACK, low.getPixel(2, low.getHeight() / 2 - dp(45)));
        panel.verticalTranslation.pos = 0f;
        int usual = depth(shot("back_usual"), true);
        set(e -> e.putInt(Prefs.BACK_SIZE.key(), 140));
        assertEquals(1.4f * usual, depth(shot("back_large"), true), 2f);
        set(e -> e.putInt(Prefs.BACK_SIZE.key(), 70));
        assertEquals(0.7f * usual, depth(shot("back_small"), true), 2f);
        assertNoErrors();
    }

    @Test
    public void theLongSwipeHasTwoArrows() {
        on();
        ready(74f);
        shot("back_one");
        idle(700);
        int one = lit(shot("back_one"));
        panel.triggerLongSwipe = true;
        int two = lit(shot("back_two"));
        assertTrue(one + " " + two, two > 1.6f * one);
        assertNoErrors();
    }

    @Test
    public void aFailureGivesAndroidsBack() {
        on();
        panel.backgroundWidth = null;
        assertEquals("en el mismo fotograma", Color.GREEN, shot("back_failed").getPixel(10, 10));
        assertTrue(XposedBridge.LOG.toString(), logged("the back gesture has failed"));
        ready(62f);
        assertEquals("y ya se queda", Color.GREEN, shot("back_failed").getPixel(10, 10));
    }

    @Test
    public void eachStyle() {
        for (Prefs.Look look : Prefs.LOOKS) {
            set(e -> {
                look.put(e);
                e.putInt(Prefs.BACK_ENABLED.key(), 1);
            });
            ready(66f);
            shot("back_style_" + look.key());
            idle(700);
            shot("back_style_" + look.key());
        }
        assertNoErrors();
    }

    private void on() {
        set(e -> e.putInt(Prefs.BACK_ENABLED.key(), 1));
    }

    /** Tirando, sin llegar: como la deja Android antes del umbral. */
    private void waiting(float reach) {
        pose(reach, 4f, 16f);
        panel.arrowLength.pos = dp(5);
        panel.arrowHeight.pos = dp(6);
    }

    private void ready(float reach) {
        pose(reach, 14f, 24f);
        panel.arrowLength.pos = dp(6.4f);
        panel.arrowHeight.pos = dp(7.2f);
    }

    private void pose(float reach, float margin, float corner) {
        panel.horizontalTranslation.pos = dp(margin);
        panel.backgroundWidth = panel.backgroundWidth == null
                ? null : value(panel.backgroundWidth, dp(reach) - dp(margin));
        panel.backgroundAlpha.pos = 1f;
        panel.backgroundEdgeCornerRadius.restingPosition = dp(corner);
        idle(16);
    }

    private static BackPanel.AnimatedFloat value(BackPanel.AnimatedFloat it, float now) {
        it.pos = now;
        return it;
    }

    private Bitmap shot(String name) {
        return shot(panel, 0f, name);
    }

    /** Lo que sobresale, en px. */
    private static int depth(Bitmap seen, boolean left) {
        int middle = seen.getHeight() / 2;
        int width = seen.getWidth();
        int last = 0;
        for (int x = 0; x < width; x++) {
            int color = seen.getPixel(left ? x : width - 1 - x, middle - 1);
            if (Color.luminance(color) < 0.004f) last = x + 1;
        }
        return last;
    }

    private int brightest(Bitmap seen) {
        int best = 0;
        for (int y = seen.getHeight() / 2 - dp(9); y < seen.getHeight() / 2 + dp(9); y++) {
            for (int x = dp(8); x < dp(28); x++) {
                int color = seen.getPixel(x, y);
                if (Color.luminance(color) > Color.luminance(best)) best = color;
            }
        }
        return best;
    }

    /** Cuántos píxeles ocupa la flecha. */
    private int lit(Bitmap seen) {
        int count = 0;
        for (int y = seen.getHeight() / 2 - dp(10); y < seen.getHeight() / 2 + dp(10); y++) {
            for (int x = dp(6); x < dp(34); x++) {
                if (Color.luminance(seen.getPixel(x, y)) > 0.5f) count++;
            }
        }
        return count;
    }

    private static float saturation(int color) {
        float[] hsv = new float[3];
        Color.colorToHSV(color, hsv);
        return hsv[1];
    }
}
