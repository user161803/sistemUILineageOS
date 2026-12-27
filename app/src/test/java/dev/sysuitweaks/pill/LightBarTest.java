package dev.sysuitweaks.pill;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.pm.ApplicationInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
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

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import dev.sysuitweaks.Prefs;
import dev.sysuitweaks.anim.Motion;

/** La barra de brillo y el fondo del reproductor de los ajustes rápidos. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "w411dp-h923dp-night-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class LightBarTest {
    private static final int WIDTH = 800;

    private final List<Float> asked = new ArrayList<>();
    private Activity activity;
    private FrameLayout parent;
    private LightBar bar;
    private boolean held;
    private int done;

    @Before
    public void setUp() {
        ShadowChoreographer.setPaused(true);
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16));
        activity = Robolectric.buildActivity(Activity.class).setup().get();
        parent = new FrameLayout(activity) {
            @Override
            public void requestDisallowInterceptTouchEvent(boolean disallow) {
                held = disallow;
                super.requestDisallowInterceptTouchEvent(disallow);
            }
        };
        bar = new LightBar(activity);
        bar.setLook(Typeface.DEFAULT, TileLook.of(activity, Bundle.EMPTY, true), Motion.NATURAL, 1);
        bar.setListener(new LightBar.Listener() {
            @Override
            public void onLevel(float level) {
                asked.add(level);
            }

            @Override
            public void onDone() {
                done++;
            }
        });
        parent.addView(bar, new FrameLayout.LayoutParams(WIDTH, FrameLayout.LayoutParams.WRAP_CONTENT));
        activity.setContentView(parent);
        bar.set(0.5f);
        idle(32);
    }

    @Test
    public void itIsAsTallAsTheAutoButton() {
        assertEquals(Math.round(LightBar.HEIGHT_DP * 2.625f), bar.getHeight());
    }

    @Test
    public void theFirstLevelIsAlreadyThere_theRestFlow() {
        assertEquals(0.5f, bar.level(), 0f);
        assertFalse(bar.isMoving());
        bar.set(0.9f);
        idle(64);
        assertTrue(bar.level() > 0.5f && bar.level() < 0.9f);
        idle(2500);
        assertEquals(0.9f, bar.level(), 0.001f);
        assertFalse("se queda quieto", bar.isMoving());
        assertTrue("nadie lo ha pedido", asked.isEmpty());
    }

    @Test
    public void upAndDownIsForThePanel() {
        touch(MotionEvent.ACTION_DOWN, 400, 60);
        touch(MotionEvent.ACTION_MOVE, 410, 160);
        assertFalse("el panel se puede cerrar desde aquí", held);
        touch(MotionEvent.ACTION_CANCEL, 410, 160);
        idle(1000);
        assertTrue(asked.isEmpty());
        assertEquals(0, done);
        assertEquals(0.5f, bar.level(), 0.001f);
    }

    @Test
    public void draggingMovesItFromWhereItIs() {
        touch(MotionEvent.ACTION_DOWN, 100, 60);
        touch(MotionEvent.ACTION_MOVE, 130, 60);
        assertTrue(held);
        assertTrue("no da un salto hasta el dedo", asked.isEmpty());
        touch(MotionEvent.ACTION_MOVE, 290, 70);
        assertEquals(0.7f, asked.get(asked.size() - 1), 0.001f);
        touch(MotionEvent.ACTION_MOVE, 2000, 70);
        assertEquals(1f, asked.get(asked.size() - 1), 0f);
        touch(MotionEvent.ACTION_UP, 2000, 70);
        assertEquals(1, done);
        bar.set(1f);
        idle(1000);
        assertEquals(1f, bar.level(), 0f);
    }

    @Test
    public void tappingTakesItThere() {
        touch(MotionEvent.ACTION_DOWN, 200, 60);
        touch(MotionEvent.ACTION_UP, 200, 60);
        assertEquals(List.of(0.25f), asked);
        assertEquals(1, done);
        idle(200);
        assertTrue(bar.level() < 0.5f);
        // Android no ha contestado, p. ej. porque el móvil está muy caliente.
        idle(1500);
        assertEquals("vuelve a lo que hay", 0.5f, bar.level(), 0.001f);
    }

    @Test
    public void inArabicItFillsFromTheRight() {
        // SystemUI lo admite; la app del módulo no lo dice.
        activity.getApplicationInfo().flags |= ApplicationInfo.FLAG_SUPPORTS_RTL;
        bar.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        touch(MotionEvent.ACTION_DOWN, 200, 60);
        touch(MotionEvent.ACTION_UP, 200, 60);
        assertEquals(List.of(0.75f), asked);
        bar.set(0.75f);
        idle(1500);
        Bitmap seen = seen(bar);
        assertEquals(TileLook.of(activity, Bundle.EMPTY, true).on(),
                seen.getPixel(WIDTH / 2, bar.getHeight() / 2));
    }

    @Test
    public void talkBackCanMoveIt() {
        AccessibilityNodeInfo info = bar.createAccessibilityNodeInfo();
        assertEquals("android.widget.SeekBar", info.getClassName().toString());
        assertEquals("50%", info.getStateDescription().toString());
        assertTrue(bar.performAccessibilityAction(
                AccessibilityNodeInfo.ACTION_SCROLL_FORWARD, null));
        assertEquals(0.55f, asked.get(0), 0.001f);
        assertEquals(1, done);
        bar.setEnabled(false);
        assertFalse(bar.performAccessibilityAction(
                AccessibilityNodeInfo.ACTION_SCROLL_FORWARD, null));
    }

    @Test
    public void whiteTextIsReadableOverAnyCover() {
        for (int color : new int[] {Color.WHITE, Color.YELLOW, 0xFF00FFFF, Color.BLACK}) {
            Bitmap art = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888);
            art.eraseColor(color);
            SongBack back = new SongBack(2.625f);
            back.setSettings(activity, Bundle.EMPTY);
            back.setBounds(0, 0, 900, 400);
            back.setColors(SongBack.Colors.of(art), false);
            Bitmap seen = Bitmap.createBitmap(900, 400, Bitmap.Config.ARGB_8888);
            back.draw(new Canvas(seen));
            for (int x = 100; x < 900; x += 175) {
                assertTrue(Tone.contrast(Color.WHITE, seen.getPixel(x, 40)) > Tone.READABLE);
            }
        }
    }

    /** Deja láminas en app/build/previews para revisarlas a ojo. */
    @Test
    public void pictures() throws IOException {
        Bitmap sheet = Bitmap.createBitmap(1000, 1500, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(sheet);
        Paint paint = new Paint();
        paint.setShader(new LinearGradient(0, 0, 1000, 1500, 0xFF304A6E, 0xFF6E4A58,
                Shader.TileMode.CLAMP));
        canvas.drawPaint(paint);
        Bundle tinted = new Bundle();
        tinted.putString(Prefs.CONTROLS_COLOR.key(), MainColor.Use.MAIN.name());
        tinted.putString(Prefs.MAIN_COLOR.key(), MainColor.From.CUSTOM.name());
        tinted.putInt(Prefs.MAIN_HUE.key(), 25);
        Bundle lined = new Bundle(tinted);
        lined.putInt(Prefs.OUTLINE.key(), 1);
        lined.putInt(Prefs.PILL_CORNERS.key(), 50);
        List<Bundle> looks = List.of(Bundle.EMPTY, tinted, lined);
        float[] levels = {0.04f, 0.45f, 0.97f};
        canvas.translate(100, 40);
        for (int i = 0; i < 6; i++) {
            bar.setLook(Typeface.create("sans-serif", Typeface.BOLD), TileLook.of(
                    activity, looks.get(i % 3), i < 5), Motion.NATURAL, 1);
            bar.set(levels[i % 3]);
            // La mitad, a medio moverse.
            idle(i < 3 ? 3000 : 90);
            bar.draw(canvas);
            canvas.translate(0, 160);
        }
        for (int i = 0; i < 2; i++) {
            Bitmap art = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
            Paint colors = new Paint();
            colors.setShader(new LinearGradient(0, 0, 64, 64, i == 0 ? 0xFFFF7043 : 0xFFF5F5DC,
                    i == 0 ? 0xFF8E24AA : 0xFF26A69A, Shader.TileMode.CLAMP));
            new Canvas(art).drawPaint(colors);
            SongBack back = new SongBack(2.625f);
            back.setSettings(activity, i == 0 ? Bundle.EMPTY : lined);
            back.setBounds(0, 0, WIDTH, 220);
            back.setColors(SongBack.Colors.of(art), false);
            back.setPlaying(i == 0, false);
            back.draw(canvas);
            SongLine line = new SongLine(2.625f);
            line.setBounds(40, 150, WIDTH - 40, 190);
            line.setLevel(4000);
            line.draw(canvas);
            canvas.translate(0, 240);
        }
        File folder = new File("build/previews");
        folder.mkdirs();
        try (FileOutputStream out = new FileOutputStream(new File(folder, "light_bar.png"))) {
            sheet.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
    }

    private static Bitmap seen(View view) {
        Bitmap seen = Bitmap.createBitmap(view.getWidth(), view.getHeight(), Bitmap.Config.ARGB_8888);
        view.draw(new Canvas(seen));
        return seen;
    }

    private void touch(int action, float x, float y) {
        MotionEvent event = MotionEvent.obtain(SystemClock.uptimeMillis(),
                SystemClock.uptimeMillis(), action, x, y, 0);
        bar.dispatchTouchEvent(event);
        event.recycle();
    }

    private static void idle(long millis) {
        for (long t = 0; t < millis; t += 16) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16));
        }
    }
}
