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
import java.util.ArrayList;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class GlideTest {
    private static final int FRAME_MS = 8;
    private final List<Float> path = new ArrayList<>();
    private Glide glide;

    @Before
    public void setUp() {
        ShadowChoreographer.setPaused(true);
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(FRAME_MS));
        glide = new Glide(() -> path.add(glide().get()), 1f / 2000);
    }

    private Glide glide() {
        return glide;
    }

    @Test
    public void arrivesWithoutOvershooting() {
        glide.springTo(1f, 400);
        run(250);
        assertTrue("casi ha llegado: " + glide.get(), glide.get() > 0.85f);
        run(700);
        assertEquals(1f, glide.get(), 0f);
        assertFalse(glide.isMoving());
        for (int i = 1; i < path.size(); i++) assertTrue(path.get(i) >= path.get(i - 1));
        assertTrue(path.stream().allMatch(v -> v <= 1f));
    }

    @Test
    public void thrownOvershootsALittleAndSettles() {
        glide.set(0.6f);
        path.clear();
        glide.throwTo(0f, -2f, 400);
        run(1200);
        float lowest = path.stream().min(Float::compare).orElseThrow();
        assertTrue("se pasa un poco: " + lowest, lowest < -0.005f && lowest > -0.1f);
        assertEquals(0f, glide.get(), 0f);
        assertFalse(glide.isMoving());
    }

    /** Al darle la vuelta a medias sigue un momento con lo que llevaba, en vez de saltar. */
    @Test
    public void turningBackKeepsItsSpeed() {
        glide.springTo(1f, 400);
        run(80);
        float before = path.get(path.size() - 1) - path.get(path.size() - 2);
        float at = glide.get();
        glide.springTo(0f, 400);
        run(FRAME_MS);
        float after = glide.get() - at;
        assertTrue(before + " y luego " + after, after > 0f && after < before);
        run(1000);
        assertEquals(0f, glide.get(), 0f);
    }

    /** El resultado no puede depender de a cuántos fotogramas vaya la pantalla. */
    @Test
    public void sameAtAnyFrameRate() {
        glide.throwTo(1f, 3f, 400);
        run(160);
        float fast = glide.get();
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(32));
        Glide slow = new Glide(() -> {}, 1f / 2000);
        slow.throwTo(1f, 3f, 400);
        run(160 + 24); // El primer paso siempre cuenta lo mismo.
        assertEquals(fast, slow.get(), 0.03f);
    }

    private static void run(long millis) {
        for (long t = 0; t < millis; t += FRAME_MS) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(FRAME_MS));
        }
    }
}
