package dev.sysuitweaks.pill;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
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
import java.util.List;

import dev.sysuitweaks.Prefs;
import dev.sysuitweaks.anim.Motion;

/** La píldora que sale del borde y la línea de color, sobre la parte de abajo de un bloqueo de mentira. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "w411dp-h891dp-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class PlasmaTest {
    private static final int FRAME_MS = 16;
    private static final int WIDTH = 1080;
    private static final int HEIGHT = 520;

    private final Bitmap art = SurfaceTest.art(0);
    private final Bundle settings = new Bundle();
    private Activity activity;
    private FrameLayout screen;
    private PillView pill;
    private BubbleView bubble;
    private Bitmap wallpaper;
    /** Para que se dibuje en cada fotograma, como en el móvil. */
    private final Canvas nowhere = new Canvas(Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888));

    @Before
    public void setUp() {
        ShadowChoreographer.setPaused(true);
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(FRAME_MS));
        activity = Robolectric.buildActivity(Activity.class).setup().get();
        wallpaper = Bitmap.createScaledBitmap(SurfaceTest.wallpaper(0), WIDTH, HEIGHT, true);
        screen = new FrameLayout(activity);
        screen.setClipChildren(false);
        for (int gravity : new int[] {Gravity.START, Gravity.END}) {
            View shortcut = new View(activity);
            GradientDrawable round = new GradientDrawable();
            round.setShape(GradientDrawable.OVAL);
            round.setColor(0x99FFFFFF);
            shortcut.setBackground(round);
            FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(
                    dp(52), dp(52), gravity | Gravity.BOTTOM);
            at.setMargins(dp(24), 0, dp(24), dp(32));
            screen.addView(shortcut, at);
        }
        settings.putString(Prefs.PILL_SHAPE.key(), PillView.Shape.PLASMA.name());
        pill = new PillView(activity);
        pill.setPull(new PillView.Pull() {
            @Override public boolean isAllowed() {
                return true;
            }
            @Override public void onGrab() {}
            @Override public void onPull(float down) {}
            @Override public void onRelease(float velocity) {}
        });
        bubble = new BubbleView(activity, new BubbleView.Listener() {
            @Override public void onTap() {}
            @Override public void onDrag(float up) {}
            @Override public void onRelease(float velocity) {}
        });
        apply();
        pill.setMaxWidth(WIDTH - 2 * dp(24 + 52 + 8));
        FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                pill.heightPx(), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        at.bottomMargin = dp(32 + 26) - pill.heightPx() / 2;
        screen.addView(pill, at);
        FrameLayout.LayoutParams above = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, bubble.heightPx(), Gravity.BOTTOM);
        above.bottomMargin = at.bottomMargin + pill.heightPx() + dp(8);
        screen.addView(bubble, above);
        bubble.setVisibility(View.GONE);
        activity.setContentView(screen, new ViewGroup.LayoutParams(WIDTH, HEIGHT));
        Scenery scenery = new Scenery(wallpaper, WIDTH, HEIGHT, 1f);
        pill.setScenery(scenery);
        bubble.setScenery(scenery);
        // Lo que hace PillHook en cada fotograma.
        screen.getViewTreeObserver().addOnPreDrawListener(() -> {
            follow();
            return true;
        });
    }

    private void follow() {
        pill.setTranslationY(pill.sinks(screen.getHeight() - pill.getBottom()));
        pill.setEdge(screen.getHeight() - pill.getY());
        bubble.setTranslationY(pill.getTranslationY() - pill.bump());
    }

    private void apply() {
        pill.setSettings(settings);
        bubble.setSettings(settings);
    }

    private int dp(int value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }

    private void run(int millis) {
        for (int t = 0; t < millis; t += FRAME_MS) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(FRAME_MS));
            follow();
            bubble.draw(nowhere);
        }
    }

    private void play(String title, Bitmap art, boolean playing, long position) {
        pill.setTrack(new Track(title, "Los Ejemplos", art, playing, position,
                SystemClock.elapsedRealtime(), playing ? 1f : 0f, 200_000, true));
    }

    private void film(String name, int frames, int every, Runnable what) throws Exception {
        int columns = 3;
        Bitmap sheet = Bitmap.createBitmap(columns * WIDTH, (frames + columns - 1) / columns * HEIGHT,
                Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(sheet);
        what.run();
        for (int i = 0; i < frames; i++) {
            run(every);
            canvas.drawBitmap(snap(), i % columns * WIDTH, i / columns * HEIGHT, null);
        }
        SurfaceTest.save(sheet, name);
    }

    private Bitmap snap() {
        return SurfaceTest.accelerated(WIDTH, HEIGHT, c -> {
            c.drawBitmap(wallpaper, 0f, 0f, null);
            screen.draw(c);
        });
    }

    private static Drawable dot(int color) {
        GradientDrawable dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        dot.setColor(color);
        return dot;
    }

    private void touch(int action, float x) {
        long now = SystemClock.uptimeMillis();
        MotionEvent event = MotionEvent.obtain(now, now, action, x, 50, 0);
        pill.dispatchTouchEvent(event);
        event.recycle();
    }

    private void line(boolean on) {
        settings.putInt(Prefs.OUTLINE.key(), on ? 1 : 0);
        apply();
    }

    @Test
    public void risesFromTheEdgeAndSinksBack() throws Exception {
        play("Mañana en la playa", art, true, 80_000);
        run(50);
        pill.appear(false, true);
        assertTrue("hundida del todo", pill.capsuleInParent().height() < 1f);
        film("plasma_birth", 12, 48, () -> pill.appear(true, false));
        run(1200);
        assertFalse(pill.isMoving());
        RectF rest = pill.capsuleInParent();
        assertEquals("llega al borde", HEIGHT, rest.bottom, 0.5f);
        assertEquals("y sube hasta donde estaría la cápsula", pill.getY(), rest.top, 0.5f);
        assertEquals(pill.getWidth(), rest.width(), 0.5f);
        assertEquals("en reposo no empuja nada", 0f, pill.bump(), 0f);
        film("plasma_leaving", 6, 48, () -> pill.appear(false, false));
        assertTrue(pill.capsuleInParent().height() < 0.2f * rest.height());
    }

    @Test
    public void reactsToSongsPausesAndTheFinger() throws Exception {
        play("Mañana en la playa", art, true, 80_000);
        run(1200);
        film("plasma_song", 12, 40, () -> play("Sol", SurfaceTest.art(3), true, 0));
        run(1200);
        film("plasma_pause", 6, 48, () -> play("Sol", SurfaceTest.art(3), false, 0));
        run(1200);
        film("plasma_press", 6, 80, () -> touch(MotionEvent.ACTION_DOWN, pill.getWidth() * 0.7f));
        assertTrue("el líquido se acerca al dedo", pill.bump() > dp(5));
        touch(MotionEvent.ACTION_CANCEL, 0f);
        run(1500);
        assertEquals(0f, pill.bump(), 0.5f);
        assertFalse(pill.isMoving());
    }

    /** Por mucho que rebote no toca los accesos directos ni se le ve el canto de abajo. */
    @Test
    public void staysClearOfTheShortcuts() {
        settings.putString(Prefs.MOTION.key(), Motion.SPRINGY.name());
        apply();
        play("Mañana en la playa y en la montaña y en el campo", art, true, 80_000);
        run(50);
        pill.appear(false, true);
        pill.appear(true, false);
        Plasma plasma = ReflectionHelpers.getField(pill, "plasma");
        for (int i = 0; i < 90; i++) {
            if (i == 45) play("Otra mañana en la playa y en la montaña y en el campo", art, true, 0);
            run(FRAME_MS);
            RectF now = pill.capsuleInParent();
            assertTrue("a la izquierda: " + now.left, now.left > dp(24 + 52));
            assertTrue("a la derecha: " + now.right, now.right < WIDTH - dp(24 + 52));
            RectF whole = new RectF();
            plasma.path.computeBounds(whole, true);
            assertTrue("se sale por abajo", whole.bottom + pill.getY() > HEIGHT);
        }
    }

    /** En la pantalla siempre activa solo queda lo que lleva escrito, quieto. */
    @Test
    public void leavesOnlyTheTextInAod() {
        play("Mañana en la playa", art, true, 80_000);
        run(1200);
        pill.setAmbient(1f, true);
        run(50);
        Bitmap seen = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(seen);
        canvas.translate(pill.getX(), pill.getY());
        pill.draw(canvas);
        assertEquals("nada donde estaría el líquido", 0,
                seen.getPixel(WIDTH / 2, HEIGHT - dp(6)));
        play("Sol", art, false, 0);
        assertFalse(pill.isMoving());
    }

    @Test
    public void theLineTakesTheColorOfWhatItShows() throws Exception {
        line(true);
        bubble.setVisibility(View.VISIBLE);
        play("Mañana en la playa", art, true, 80_000);
        bubble.setContent(List.of(dot(0xFF25D366), dot(0xFF2A8CFF)), 4);
        run(900);
        Outline mine = ReflectionHelpers.getField(pill, "outline");
        Outline other = ReflectionHelpers.getField(bubble, "outline");
        assertEquals(Tone.lighten(pill.artColor(), 0.25f), mine.shown());
        float[] hsv = new float[3];
        Color.colorToHSV(other.shown(), hsv);
        assertEquals("verde, como su icono", 142f, hsv[0], 12f);

        Bitmap sheet = Bitmap.createBitmap(2 * WIDTH, 3 * HEIGHT, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(sheet);
        int at = 0;
        for (PillView.Shape shape : PillView.Shape.values()) {
            settings.putString(Prefs.PILL_SHAPE.key(), shape.name());
            apply();
            play("Mañana en la playa", art, true, 80_000);
            run(900);
            canvas.drawBitmap(snap(), at * WIDTH, 0f, null);
            play("Sol", SurfaceTest.art(3), true, 80_000);
            bubble.announce(new BubbleView.Item("Messages", "See you at eight?", dot(0xFFFF453A), 0));
            run(900);
            canvas.drawBitmap(snap(), at * WIDTH, HEIGHT, null);
            play("Sol", SurfaceTest.art(3), false, 80_000);
            run(4500);
            canvas.drawBitmap(snap(), at++ * WIDTH, 2 * HEIGHT, null);
        }
        SurfaceTest.save(sheet, "outline_shapes");

        // El color elegido para una app manda, y con el estilo en negro la línea es gris.
        bubble.announce(new BubbleView.Item("Messages", "Hi", dot(0xFFFF453A), 0xFFBF5AF2));
        settings.putString(Prefs.ISLAND_TINT.key(), IslandView.Tint.BLACK.name());
        apply();
        play("Sol", SurfaceTest.art(3), true, 0);
        run(900);
        assertEquals(Color.GRAY, mine.shown());
        assertEquals(Tone.lighten(0xFFBF5AF2, 0.25f), other.shown());
    }
}
