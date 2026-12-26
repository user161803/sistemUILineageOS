package dev.sysuitweaks.pill;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.os.Looper;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowChoreographer;

import java.time.Duration;

import dev.sysuitweaks.anim.Motion;

/** El carácter del movimiento: lo mismo, con más o menos calma y más o menos rebote. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class MotionTest {
    private static final int FRAME_MS = 8;
    /** Lo que más y lo que menos rebota de la isla. */
    private static final float[] USUAL = {0.16f, 0.54f, 0.63f, 0.74f, 0.82f, 1f};

    @Before
    public void setUp() {
        ShadowChoreographer.setPaused(true);
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(FRAME_MS));
    }

    @Test
    public void naturalChangesNothing() {
        for (float usual : USUAL) assertEquals(usual, Motion.NATURAL.damping(usual), 1e-5f);
        assertEquals(1f, Motion.NATURAL.pace(), 0f);
        assertEquals(1f, Motion.NATURAL.settling(), 0f);
    }

    @Test
    public void eachOneMovesItsOwnWay() {
        float[] natural = travel(Motion.NATURAL, 0.63f);
        float[] calm = travel(Motion.CALM, 0.63f);
        float[] springy = travel(Motion.SPRINGY, 0.63f);
        float[] crisp = travel(Motion.CRISP, 0.63f);
        assertEquals("en calma no se pasa nada", 1f, calm[0], 1e-3f);
        assertTrue("con muelle, más de lo normal", springy[0] > natural[0] + 0.05f);
        assertTrue("seco, menos", crisp[0] < natural[0]);
        assertTrue("y llega antes", crisp[1] < natural[1] && crisp[1] < calm[1]);
    }

    /** Un muelle demasiado flojo no pararía nunca. */
    @Test
    public void everythingComesToRest() {
        for (Motion motion : Motion.values()) {
            for (float usual : USUAL) {
                float damping = motion.damping(usual);
                assertTrue(motion + " " + usual, damping > 0.1f && damping <= 1f);
                Glide glide = Glide.fraction(() -> {});
                glide.bounceTo(1f, 500 * motion.pace(), damping);
                run(4000);
                assertFalse(motion + " " + usual, glide.isMoving());
                assertEquals(1f, glide.get(), 0f);
            }
        }
    }

    /** @return hasta dónde llega como mucho, y cuántos ms tarda en llegar a su sitio */
    private static float[] travel(Motion motion, float usual) {
        float[] seen = new float[2];
        Glide[] glide = new Glide[1];
        glide[0] = Glide.fraction(() -> seen[0] = Math.max(seen[0], glide[0].get()));
        glide[0].bounceTo(1f, 500 * motion.pace(), motion.damping(usual));
        for (int t = 0; t < 3000; t += FRAME_MS) {
            run(FRAME_MS);
            if (seen[1] == 0f && glide[0].get() > 0.95f) seen[1] = t;
        }
        return seen;
    }

    private static void run(int millis) {
        for (int t = 0; t < millis; t += FRAME_MS) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(FRAME_MS));
        }
    }
}
