package dev.sysuitweaks.pill;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowChoreographer;
import org.robolectric.util.ReflectionHelpers;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import dev.sysuitweaks.Prefs;
import dev.sysuitweaks.anim.Motion;

/** Cómo nacen, cambian y responden al dedo la píldora y la burbuja. Las láminas, en app/build/previews. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "w411dp-h891dp-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class BlobTest {
    private static final int FRAME_MS = 16;
    private static final int WIDTH = 760;
    private static final int HEIGHT = 170;

    private Activity activity;
    private FrameLayout window;
    private PillView pill;
    private BubbleView bubble;
    private Bitmap wallpaper;
    private final List<Bitmap> film = new ArrayList<>();
    private final Bitmap art = SurfaceTest.art(0);

    @Before
    public void setUp() {
        ShadowChoreographer.setPaused(true);
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(FRAME_MS));
        activity = Robolectric.buildActivity(Activity.class).setup().get();
        wallpaper = Bitmap.createScaledBitmap(SurfaceTest.wallpaper(0), WIDTH, HEIGHT, true);
        window = new FrameLayout(activity);
        window.setClipChildren(false);
        pill = new PillView(activity);
        pill.setMaxWidth(640);
        pill.setPull(new PillView.Pull() {
            @Override public boolean isAllowed() {
                return true;
            }
            @Override public void onGrab() {}
            @Override public void onPull(float down) {}
            @Override public void onRelease(float velocity) {}
        });
        window.addView(pill, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                pill.heightPx(), Gravity.CENTER));
        bubble = new BubbleView(activity, new BubbleView.Listener() {
            @Override public void onTap() {}
            @Override public void onDrag(float up) {}
            @Override public void onRelease(float velocity) {}
        });
        window.addView(bubble, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                bubble.heightPx(), Gravity.CENTER));
        activity.setContentView(window, new ViewGroup.LayoutParams(WIDTH, HEIGHT));
        Scenery scenery = new Scenery(wallpaper, WIDTH, HEIGHT, 1f);
        pill.setScenery(scenery);
        bubble.setScenery(scenery);
        show(pill);
    }

    @After
    public void tearDown() {
        animations(1f);
    }

    private static void animations(float scale) {
        ReflectionHelpers.callStaticMethod(ValueAnimator.class, "setDurationScale",
                ReflectionHelpers.ClassParameter.from(float.class, scale));
    }

    private void show(View one) {
        pill.setVisibility(one == pill ? View.VISIBLE : View.GONE);
        bubble.setVisibility(one == bubble ? View.VISIBLE : View.GONE);
        run(50);
    }

    private static void run(int millis) {
        for (int t = 0; t < millis; t += FRAME_MS) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(FRAME_MS));
        }
    }

    /** Lo que pasa después de eso, en una tira de fotogramas. */
    private void film(String name, int frames, int every, Runnable what) throws Exception {
        film.clear();
        what.run();
        for (int i = 0; i < frames; i++) {
            run(every);
            film.add(snap());
        }
        int columns = 3;
        int rows = (frames + columns - 1) / columns;
        Bitmap sheet = Bitmap.createBitmap(columns * WIDTH, rows * HEIGHT, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(sheet);
        for (int i = 0; i < frames; i++) {
            canvas.drawBitmap(film.get(i), i % columns * WIDTH, i / columns * HEIGHT, null);
        }
        SurfaceTest.save(sheet, name);
    }

    private Bitmap snap() {
        return SurfaceTest.accelerated(WIDTH, HEIGHT, c -> {
            c.drawBitmap(wallpaper, 0f, 0f, null);
            window.draw(c);
        });
    }

    private Track track(String title, Bitmap art, boolean playing, long position) {
        return new Track(title, "Los Ejemplos", art, playing, position,
                SystemClock.elapsedRealtime(), playing ? 1f : 0f, 200_000, true);
    }

    private static Drawable dot(int color) {
        GradientDrawable dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        dot.setColor(color);
        return dot;
    }

    private void touch(View view, int action, float x, float y) {
        long now = SystemClock.uptimeMillis();
        MotionEvent event = MotionEvent.obtain(now, now, action, x, y, 0);
        view.dispatchTouchEvent(event);
        event.recycle();
    }

    private void set(View view, Consumer<Bundle> change) {
        Bundle settings = new Bundle();
        change.accept(settings);
        if (view == pill) pill.setSettings(settings); else bubble.setSettings(settings);
    }

    @Test
    public void thePillIsBornAsADrop() throws Exception {
        pill.setTrack(track("Mañana en la playa", art, true, 80_000));
        run(50);
        pill.appear(false, true);
        float full = pill.getWidth();
        assertTrue("una gota", pill.capsuleInParent().width() < 0.5f * pill.getHeight());
        film("motion_pill_birth", 12, 48, () -> pill.appear(true, false));
        run(900);
        assertFalse(pill.isMoving());
        assertEquals(full, pill.capsuleInParent().width(), 0.5f);
        float[] widest = {0f};
        pill.appear(false, true);
        pill.appear(true, false);
        for (int i = 0; i < 60; i++) {
            run(FRAME_MS);
            widest[0] = Math.max(widest[0], pill.capsuleInParent().width());
        }
        assertTrue("rebota: " + widest[0] + " de " + full, widest[0] > full + 2f);
        film("motion_pill_leaving", 6, 48, () -> pill.appear(false, false));
        assertTrue(pill.capsuleInParent().width() < pill.getHeight());
    }

    @Test
    public void anotherSongStretchesIt() throws Exception {
        set(pill, s -> s.putInt(Prefs.PILL_PROGRESS.key(), 1));
        pill.setTrack(track("Mañana en la playa", art, true, 150_000));
        run(600);
        float before = pill.capsuleInParent().width();
        film("motion_pill_song", 12, 40,
                () -> pill.setTrack(track("Sol", SurfaceTest.art(3), true, 0)));
        run(900);
        assertFalse(pill.isMoving());
        assertTrue(pill.capsuleInParent().width() < before - 50f);
        Coin coin = ReflectionHelpers.getField(pill, "coin");
        assertEquals("la carátula acaba de frente", 0f, coin.glide.get(), 0f);
        // En las pruebas "Camera" no gira nada: aquí solo se puede mirar que da vueltas.
        pill.setTrack(track("Otra", SurfaceTest.art(1), true, 0));
        assertTrue(coin.glide.isMoving());
        assertEquals(pill.getWidth(), pill.capsuleInParent().width(), 0.5f);
    }

    @Test
    public void pausingShowsOnTheCover() throws Exception {
        pill.setTrack(track("Mañana en la playa", art, true, 80_000));
        run(600);
        film("motion_pill_pause", 9, 40,
                () -> pill.setTrack(track("Mañana en la playa", art, false, 80_000)));
        run(600);
        int[] icons = {0, 0, 0, 0};
        int i = 0;
        for (PillView.Icon icon : PillView.Icon.values()) {
            set(pill, s -> s.putString(Prefs.PILL_ICON.key(), icon.name()));
            run(200);
            film.add(snap());
            icons[i++] = pill.getWidth();
        }
        assertTrue(icons[3] < icons[0]);
        Bitmap sheet = Bitmap.createBitmap(WIDTH, 4 * HEIGHT, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(sheet);
        for (int k = 0; k < 4; k++) canvas.drawBitmap(film.get(9 + k), 0f, k * HEIGHT, null);
        SurfaceTest.save(sheet, "motion_pill_paused_icons");
    }

    @Test
    public void bothSwellUnderTheFinger() {
        pill.setTrack(track("Mañana en la playa", art, true, 80_000));
        run(600);
        float rest = pill.capsuleInParent().height();
        touch(pill, MotionEvent.ACTION_DOWN, 100, 50);
        run(100);
        float pressed = pill.capsuleInParent().height();
        assertTrue(pressed > 1.02f * rest);
        run(250);
        assertTrue("si se va a abrir, sigue creciendo", pill.capsuleInParent().height() > pressed);
        touch(pill, MotionEvent.ACTION_CANCEL, 100, 50);
        float smallest = rest;
        for (int i = 0; i < 60; i++) {
            run(FRAME_MS);
            smallest = Math.min(smallest, pill.capsuleInParent().height());
        }
        assertTrue("al soltarla rebota", smallest < rest - 0.5f);
        assertEquals(rest, pill.capsuleInParent().height(), 0.1f);
    }

    @Test
    public void iconsComeAndGoOneByOne() throws Exception {
        Drawable green = dot(0xFF25D366);
        Drawable blue = dot(0xFF2A8CFF);
        Drawable red = dot(0xFFFF453A);
        show(bubble);
        bubble.setContent(List.of(green, blue), 2);
        run(300);
        bubble.appear(false, true);
        film("motion_bubble_birth", 9, 48, () -> bubble.appear(true, false));
        run(600);
        film("motion_bubble_arrival", 9, 48, () -> bubble.setContent(List.of(red, green, blue), 5));
        run(600);
        film("motion_bubble_leaving", 9, 40, () -> bubble.setContent(List.of(red, blue), 3));
        run(600);
        film("motion_bubble_announce", 12, 48, () -> bubble.announce(
                new BubbleView.Item("Messages", "See you at eight?", red, 0)));
        run(4600);
        assertFalse(bubble.isMoving());
        film("motion_bubble_merge", 6, 16, () -> {});
        Bitmap sheet = Bitmap.createBitmap(WIDTH, 6 * HEIGHT, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(sheet);
        for (int i = 0; i < 6; i++) {
            bubble.setMerge(i / 5f, 700f);
            canvas.drawBitmap(snap(), 0f, i * HEIGHT, null);
        }
        SurfaceTest.save(sheet, "motion_bubble_merge");
    }

    @Test
    public void withoutAnimations_everythingIsJustThere() {
        animations(0f);
        pill.appear(false, true);
        pill.setTrack(track("Mañana en la playa", art, true, 80_000));
        pill.appear(true, false);
        run(120);
        assertFalse(pill.isMoving());
        assertEquals(pill.getWidth(), pill.capsuleInParent().width(), 0f);
        pill.setTrack(track("Sol", art, false, 0));
        run(48);
        assertFalse(pill.isMoving());
        assertEquals(pill.getWidth(), pill.capsuleInParent().width(), 0f);
    }

    /** El carácter elegido manda también aquí. */
    @Test
    public void aCalmOneDoesNotBounce() {
        set(pill, s -> s.putString(Prefs.MOTION.key(), Motion.CALM.name()));
        pill.setTrack(track("Mañana en la playa", art, true, 80_000));
        run(50);
        pill.appear(false, true);
        pill.appear(true, false);
        float widest = 0f;
        for (int i = 0; i < 90; i++) {
            run(FRAME_MS);
            RectF now = pill.capsuleInParent();
            widest = Math.max(widest, now.width());
        }
        assertEquals(pill.getWidth(), widest, 0.6f);
    }

    /** Android empieza a desplazarlo en cuanto lo ve, y así no se leía el principio. */
    @Test
    public void longTitles_canBeReadBeforeTheyMove() {
        TextView text = ReflectionHelpers.getField(pill, "text");
        pill.setTrack(track("Mañana en la playa", art, true, 80_000));
        run(1500);
        assertFalse(text.isSelected());
        pill.setTrack(track("Mañana en la playa", art, false, 80_000));
        run(500);
        assertTrue("pausarla no alarga la espera", text.isSelected());
        pill.setTrack(track("Otra mañana en la playa", art, true, 0));
        run(1500);
        assertFalse("cada canción empieza por el principio", text.isSelected());
        pill.setAmbient(1f, true);
        run(3000);
        assertFalse("en la pantalla siempre activa, quieto", text.isSelected());
    }

    /** A los lados están los accesos directos. */
    @Test
    public void bouncingStaysClearOfTheShortcuts() {
        set(pill, s -> s.putString(Prefs.MOTION.key(), Motion.SPRINGY.name()));
        pill.setTrack(track("Mañana en la playa y en la montaña", art, true, 80_000));
        run(50);
        float room = 640 + 2 * 5 * activity.getResources().getDisplayMetrics().density + 1f;
        pill.appear(false, true);
        pill.appear(true, false);
        for (int i = 0; i < 80; i++) {
            if (i == 40) touch(pill, MotionEvent.ACTION_DOWN, 100, 50);
            run(FRAME_MS);
            float now = pill.capsuleInParent().width();
            assertTrue(now + " de " + room, now <= room);
        }
    }
}
