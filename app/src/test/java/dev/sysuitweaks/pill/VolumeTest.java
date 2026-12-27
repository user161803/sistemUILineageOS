package dev.sysuitweaks.pill;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Region;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;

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

import java.io.File;
import java.io.FileOutputStream;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/** El volumen al lado de los botones, sin SystemUI alrededor. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "w411dp-h923dp-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class VolumeTest {
    private static final int SCREEN_WIDTH = 1080;
    private static final int SCREEN_HEIGHT = 2424;

    private Activity activity;
    private VolumeView view;
    private Region touchable = new Region();
    private final List<String> asked = new ArrayList<>();

    @Before
    public void setUp() {
        ShadowChoreographer.setPaused(true);
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16));
        activity = Robolectric.buildActivity(Activity.class).setup().get();
        view = new VolumeView(activity, new VolumeView.Listener() {
            @Override
            public void onLevel(Loudness what, int level) {
                asked.add(what.name() + " " + level);
            }

            @Override
            public void onRinger(int mode) {
                asked.add("ringer " + mode);
            }

            @Override
            public void onSpace(Region region) {
                touchable = region;
            }
        });
        FrameLayout screen = new FrameLayout(activity);
        screen.addView(view, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT));
        activity.setContentView(screen);
        idle(50);
    }

    @After
    public void tearDown() {
        ReflectionHelpers.callStaticMethod(ValueAnimator.class, "setDurationScale",
                ReflectionHelpers.ClassParameter.from(float.class, 1f));
    }

    private Loudness.Mix mix(int level) {
        Loudness main = new Loudness(3, "Media", null, level, 0, 25);
        return new Loudness.Mix(main, List.of(main, new Loudness(2, "Ring", icon("ic_audio_ring_notif"), 5, 0, 7),
                new Loudness(5, "Notifications", icon("ic_audio_notification"), 3, 0, 7),
                new Loudness(4, "Alarms", icon("ic_audio_alarm"), 6, 1, 7)), 2);
    }

    private Drawable icon(String name) {
        int id = Resources.getSystem().getIdentifier(name, "drawable", "android");
        return id == 0 ? null : activity.getDrawable(id).mutate();
    }

    @Test
    public void flowsOutOfTheEdgeAndBack() {
        assertEquals(View.GONE, view.getVisibility());
        view.update(mix(12));
        idle(100);
        assertEquals("un cambio que nadie ha pedido no sale", View.GONE, view.getVisibility());
        assertTrue(touchable.isEmpty());

        view.show(mix(10));
        idle(60);
        int early = depth();
        idle(900);
        assertTrue(early + " → " + depth(), early > 0 && early < depth());
        assertEquals("pegado al borde", Color.BLACK, pixel(1, middle()));
        assertEquals("lo que ocupa, y nada más", 52 * 2.625f, depth(), 4f);
        assertTrue(touchable.contains(view.getWidth() - 10, middle()));
        assertFalse("lo de al lado sigue siendo de la app",
                touchable.contains(view.getWidth() / 2, middle()));
        assertEquals("tirar de él no es volver atrás", 1, view.getSystemGestureExclusionRects().size());

        // Cada pulsación vuelve a empezar la cuenta.
        for (int i = 0; i < 4; i++) {
            view.show(mix(11 + i));
            idle(1000);
        }
        assertTrue(view.isOut());
        idle(3000);
        assertFalse(view.isOut());
        assertTrue(touchable.isEmpty());
        assertTrue(view.getSystemGestureExclusionRects().isEmpty());
        assertEquals("su ventana desaparece", View.GONE, view.getVisibility());
    }

    @Test
    public void onTheLeftItIsTheSameInReverse() {
        view.show(mix(10));
        idle(1200);
        Bitmap right = draw();
        view.setSide(VolumeView.Side.LEFT);
        idle(50);
        Bitmap left = draw();
        assertEquals(Color.BLACK, left.getPixel(1, middle()));
        for (int y = 0; y < right.getHeight(); y += 7) {
            int across = 0;
            int back = 0;
            for (int x = 0; x < right.getWidth(); x++) {
                if (Color.alpha(right.getPixel(right.getWidth() - 1 - x, y)) > 200) across++;
                if (Color.alpha(left.getPixel(x, y)) > 200) back++;
            }
            assertEquals("a la altura " + y, across, back, 2);
        }
        assertTrue(touchable.contains(10, middle()));
        press(60, middle());
        move(200, middle());
        move(460, middle());
        release(460, middle());
        assertTrue("se tira hacia el otro lado", view.isOpen());
        idle(900);
        assertTrue("" + view.isOut(), view.isOpen());
    }

    @Test
    public void theLiquidRisesAndSettles() {
        view.show(mix(5));
        idle(2500);
        view.show(mix(5));
        idle(400);
        assertEquals(0.2f, tube(0).level(), 0.01f);
        view.show(mix(15));
        idle(100);
        assertTrue(tube(0).level() > 0.2f && tube(0).level() < 0.6f);
        idle(500);
        assertEquals(0.6f, tube(0).level(), 0.01f);
        assertTrue("sigue balanceándose", tube(0).isMoving());
        view.show(mix(15));
        idle(1700);
        view.show(mix(15));
        idle(1700);
        assertFalse("y se queda quieto", tube(0).isMoving());
    }

    /** Sin nada más que subir se estira hacia ese lado y vuelve. */
    @Test
    public void atTheEndItStretches() {
        view.show(mix(24));
        idle(1200);
        view.show(mix(25));
        idle(1200);
        RectF still = body();
        view.show(mix(25));
        idle(96);
        assertTrue(still + " → " + body(), body().top < still.top - 4f);
        assertEquals(still.bottom, body().bottom, 1.5f);
        idle(1500);
        assertEquals(still.top, body().top, 1f);

        view.vanish();
        view.show(mix(0));
        idle(1200);
        still = body();
        view.show(mix(0));
        idle(96);
        assertTrue(still + " → " + body(), body().bottom > still.bottom + 4f);
    }

    @Test
    public void slidingAlongItSetsTheLevel() {
        view.show(mix(10));
        idle(1200);
        press(view.getWidth() - 60, middle());
        move(view.getWidth() - 60, middle() - 10); // Aún puede ser un toque.
        assertEquals(List.of(), asked);
        move(view.getWidth() - 60, middle() - 50);
        int height = tube(0).getHeight();
        move(view.getWidth() - 60, middle() - 50 - height / 5);
        assertEquals("Media 15", asked.get(asked.size() - 1));
        // El dedo manda, aunque Android conteste tarde con otra cosa.
        view.update(mix(11));
        idle(300);
        assertEquals(0.6f, tube(0).level(), 0.02f);
        move(view.getWidth() - 60, middle() - 2000);
        assertEquals("Media 25", asked.get(asked.size() - 1));
        idle(4000);
        assertTrue("con el dedo puesto no se va", view.isOut());
        view.update(mix(18)); // Lo ha dejado en lo que es seguro para el oído.
        release(view.getWidth() - 60, middle() - 2000);
        idle(1000);
        assertEquals(0.72f, tube(0).level(), 0.01f);
        assertFalse(view.isOpen());
    }

    @Test
    public void pullingItBringsOutTheRest() {
        view.show(mix(10));
        idle(1200);
        int narrow = depth();
        press(view.getWidth() - 60, middle());
        move(view.getWidth() - 110, middle());
        move(view.getWidth() - 200, middle());
        assertTrue("sigue al dedo", depth() > narrow + 60);
        assertFalse(view.isOpen());
        move(view.getWidth() - 140, middle());
        idle(200);
        move(view.getWidth() - 100, middle());
        release(view.getWidth() - 100, middle());
        idle(1200);
        assertFalse("si no se ha tirado bastante, vuelve", view.isOpen());
        assertEquals(narrow, depth(), 4f);

        press(view.getWidth() - 60, middle());
        move(view.getWidth() - 110, middle());
        move(view.getWidth() - 300, middle());
        release(view.getWidth() - 300, middle());
        idle(1500);
        assertTrue(view.isOpen());
        assertEquals(204 * 2.625f, depth(), 6f);
        assertTrue(touchable.contains(view.getWidth() - 400, middle()));

        // El último, el de las alarmas, hasta abajo del todo.
        assertEquals("Alarms", tube(3).what().name());
        float x = tube(3).getX() + 40;
        press(x, middle());
        move(x, middle() + 50);
        move(x, middle() + 2000);
        release(x, middle() + 2000);
        assertEquals("nunca calladas del todo", "Alarms 1", asked.get(asked.size() - 1));
        assertEquals("Alarms", ReflectionHelpers.getField(view, "title"));

        // Lo que mueven los botones cambia, pero nada salta de sitio.
        view.show(new Loudness.Mix(mix(10).all().get(1), mix(10).all(), 2));
        assertEquals("Media", tube(0).what().name());

        asked.clear();
        View ringer = ReflectionHelpers.getField(view, "ringer");
        tap(ringer.getX() + ringer.getWidth() / 2f, ringer.getY() + 40);
        assertEquals(List.of("ringer 1"), asked);

        press(view.getWidth() - 300, middle());
        move(view.getWidth() - 240, middle());
        move(view.getWidth() - 100, middle());
        release(view.getWidth() - 100, middle());
        idle(1500);
        assertFalse("de vuelta al borde", view.isOut());
        assertEquals(View.GONE, view.getVisibility());
    }

    @Test
    public void aTapOpensIt_andOutsideClosesIt() {
        view.show(mix(10));
        idle(900);
        tap(view.getWidth() - 60, middle());
        idle(900);
        assertTrue(view.isOpen());
        MotionEvent outside = MotionEvent.obtain(0, SystemClock.uptimeMillis(),
                MotionEvent.ACTION_OUTSIDE, 0, 0, 0);
        view.dispatchTouchEvent(outside);
        idle(1500);
        assertFalse(view.isOut());
        assertEquals(View.GONE, view.getVisibility());
        // Vuelve a salir con normalidad, y aunque se pulse mientras se va.
        view.show(mix(11));
        idle(1000);
        view.hide();
        idle(100);
        view.show(mix(12));
        idle(1200);
        assertTrue(view.isOut());
        assertEquals(52 * 2.625f, depth(), 4f);
    }

    @Test
    public void withoutAnimationsItIsJustThere() {
        ReflectionHelpers.callStaticMethod(ValueAnimator.class, "setDurationScale",
                ReflectionHelpers.ClassParameter.from(float.class, 0f));
        view.show(mix(10));
        idle(100);
        assertEquals(0.4f, tube(0).level(), 0.01f);
        assertEquals(52 * 2.625f, depth(), 4f);
        view.vanish();
        assertEquals(View.GONE, view.getVisibility());
    }

    @Test
    public void itsWindowStaysOnTheScreen() {
        Bundle b = new Bundle();
        view.show(mix(10));
        idle(50);
        int height = VolumeView.height(activity, b);
        for (int percent : new int[] {15, 44, 85}) {
            int top = VolumeView.top(activity, b, SCREEN_HEIGHT, percent / 100f);
            assertTrue(percent + ": " + top, top >= 0 && top + height <= SCREEN_HEIGHT);
        }
        int top = VolumeView.top(activity, b, SCREEN_HEIGHT, 0.44f);
        assertEquals("centrado donde se pide", 0.44f * SCREEN_HEIGHT, top + middle(), 2f);
    }

    /** Para verlo sobre el bloqueo: sale, se llena, se tira de él y se va. */
    @Test
    public void renderPreviews() throws Exception {
        view.show(mix(10));
        for (int i = 0; i < 6; i++) {
            idle(48);
            lockscreen("volume_out_" + i);
        }
        idle(800);
        view.show(mix(13));
        idle(100);
        lockscreen("volume_rising");
        idle(900);
        lockscreen("volume_bar");
        press(view.getWidth() - 60, middle() - 60);
        move(view.getWidth() - 110, middle() - 60);
        move(view.getWidth() - 230, middle() - 60);
        lockscreen("volume_pulled");
        move(view.getWidth() - 300, middle() - 60);
        release(view.getWidth() - 300, middle() - 60);
        idle(64);
        lockscreen("volume_opening");
        idle(1200);
        lockscreen("volume_all");
        view.hide();
        for (int i = 0; i < 4; i++) {
            idle(80);
            lockscreen("volume_back_" + i);
        }
    }

    private void lockscreen(String name) throws Exception {
        Bitmap bitmap = Bitmap.createBitmap(
                SCREEN_WIDTH, SCREEN_HEIGHT, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setShader(new LinearGradient(0, 0, SCREEN_WIDTH, SCREEN_HEIGHT, 0xFF24506B, 0xFFB56576,
                Shader.TileMode.CLAMP));
        canvas.drawPaint(paint);
        paint.setShader(null);
        paint.setColor(Color.WHITE);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        paint.setTextSize(52);
        canvas.drawText("Sunday 27 December", 540, 330, paint);
        paint.setTextSize(300);
        canvas.drawText("12:45", 540, 600, paint);
        paint.setColor(Color.BLACK);
        canvas.drawCircle(540, 86, 41, paint);
        canvas.translate(SCREEN_WIDTH - view.getWidth(),
                VolumeView.top(activity, new Bundle(), SCREEN_HEIGHT, 0.44f));
        view.draw(canvas);
        File file = new File("build/previews/" + name + ".png");
        file.getParentFile().mkdirs();
        try (FileOutputStream out = new FileOutputStream(file)) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
    }

    private Tube tube(int which) {
        return ReflectionHelpers.<List<Tube>>getField(view, "tubes").get(which);
    }

    private int middle() {
        return tube(0).getTop() + tube(0).getHeight() / 2;
    }

    private RectF body() {
        draw();
        return new RectF(ReflectionHelpers.<Plasma>getField(view, "plasma").body);
    }

    /** Lo que se mete en la pantalla. */
    private int depth() {
        return Math.round(body().width());
    }

    /** @param depth px desde el borde derecho */
    private int pixel(int depth, int y) {
        return draw().getPixel(view.getWidth() - depth, y);
    }

    private Bitmap draw() {
        Bitmap bitmap = Bitmap.createBitmap(
                view.getWidth(), view.getHeight(), Bitmap.Config.ARGB_8888);
        view.draw(new Canvas(bitmap));
        return bitmap;
    }

    private void tap(float x, float y) {
        press(x, y);
        release(x, y);
    }

    private long down;

    private void press(float x, float y) {
        down = SystemClock.uptimeMillis();
        touch(MotionEvent.ACTION_DOWN, x, y);
    }

    private void move(float x, float y) {
        touch(MotionEvent.ACTION_MOVE, x, y);
    }

    private void release(float x, float y) {
        touch(MotionEvent.ACTION_UP, x, y);
    }

    private void touch(int action, float x, float y) {
        MotionEvent event = MotionEvent.obtain(
                down, SystemClock.uptimeMillis(), action, x, y, 0);
        view.dispatchTouchEvent(event);
        event.recycle();
        idle(16);
    }

    private static void idle(int millis) {
        for (int i = 0; i < Math.max(1, millis / 16); i++) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16));
        }
    }
}
