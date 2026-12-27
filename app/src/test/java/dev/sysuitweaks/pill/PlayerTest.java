package dev.sysuitweaks.pill;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Looper;
import android.os.SystemClock;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import org.junit.Before;
import android.animation.ValueAnimator;
import android.view.accessibility.AccessibilityNodeInfo;
import org.junit.After;
import org.robolectric.RuntimeEnvironment;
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

import dev.sysuitweaks.Prefs;

/** El reproductor abierto y su letra, sin SystemUI alrededor. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "w411dp-h891dp-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class PlayerTest {
    private static final int WIDTH = 1080;
    private static final int HEIGHT = 2340;
    private static final int FRAME_MS = 16;

    private Activity activity;
    private PillView pill;
    private View fingerprint;
    private PlayerSheet sheet;
    private PlayerCard card;
    private Bitmap wallpaper;
    private final List<Long> seeks = new ArrayList<>();
    private final List<PillView.Action> actions = new ArrayList<>();

    @Before
    public void setUp() {
        ShadowChoreographer.setPaused(true);
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(FRAME_MS));
        activity = Robolectric.buildActivity(Activity.class).setup().get();
        wallpaper = Bitmap.createScaledBitmap(SurfaceTest.wallpaper(0), WIDTH, HEIGHT, true);
        FrameLayout root = new FrameLayout(activity);
        FrameLayout window = new FrameLayout(activity);
        pill = new PillView(activity);
        root.addView(pill, new FrameLayout.LayoutParams(600, 105));
        pill.setX(240);
        pill.setY(2100);
        fingerprint = new View(activity);
        FrameLayout.LayoutParams place = new FrameLayout.LayoutParams(190, 190);
        place.leftMargin = 445;
        place.topMargin = 1580;
        root.addView(fingerprint, place);
        window.addView(root);
        activity.setContentView(window);
        sheet = new PlayerSheet(root, null, new PlayerCard.Listener() {
            @Override
            public void onAction(PillView.Action action) {
                actions.add(action);
            }

            @Override
            public void onSeek(long position) {
                seeks.add(position);
            }

            @Override
            public void onClose() {}
        });
        card = (PlayerCard) window.getChildAt(1);
        sheet.setScenery(new Scenery(wallpaper, WIDTH, HEIGHT, 1f));
        run(50);
    }

    private void open(Track track) {
        pill.setTrack(track);
        sheet.setTrack(track);
        sheet.setOpen(true);
        run(1500);
    }

    private void run(int millis) {
        for (int t = 0; t < millis; t += FRAME_MS) {
            sheet.follow(1f, pill, fingerprint);
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(FRAME_MS));
        }
        sheet.follow(1f, pill, fingerprint);
    }

    private static Track track(String title, Bitmap art, boolean playing, long position) {
        return new Track(title, "Los Ejemplos", art, playing, position,
                SystemClock.elapsedRealtime(), playing ? 1f : 0f, 200_000, true);
    }

    private <T> T field(Object owner, String name) {
        return ReflectionHelpers.getField(owner, name);
    }

    private float glide(Object owner, String name) {
        return this.<Glide>field(owner, name).get();
    }

    private void touch(View view, int action, float x, float y) {
        long now = SystemClock.uptimeMillis();
        MotionEvent event = MotionEvent.obtain(now, now, action, x, y, 0);
        view.dispatchTouchEvent(event);
        event.recycle();
    }

    private void tap(View view, float x, float y) {
        touch(view, MotionEvent.ACTION_DOWN, x, y);
        run(60);
        touch(view, MotionEvent.ACTION_UP, x, y);
        run(60);
    }

    /** @return la última vibración desde que se preguntó, o -1 */
    static int felt(View view) {
        int last = Shadows.shadowOf(view).lastHapticFeedbackPerformed();
        ReflectionHelpers.setField(Shadows.shadowOf(view), "hapticFeedbackPerformed", -1);
        return last;
    }

    /** Una por cosa que pasa, y ninguna por mover el dedo. */
    @Test
    public void vibratesOnlyWhenSomethingCounts() {
        sheet.setTrack(track("Canción", SurfaceTest.art(0), true, 80_000));
        felt(card);
        sheet.grab();
        sheet.drag(-200);
        assertEquals("aún no se abriría", -1, felt(card));
        sheet.drag(-1200);
        assertEquals(HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE, felt(card));
        sheet.drag(-1300);
        assertEquals("solo al pasar", -1, felt(card));
        sheet.drag(-900);
        assertEquals("se arrepiente", HapticFeedbackConstants.GESTURE_THRESHOLD_DEACTIVATE,
                felt(card));
        sheet.drag(-1300);
        sheet.release(0);
        run(1500);
        felt(card);

        View line = field(card, "line");
        touch(line, MotionEvent.ACTION_DOWN, line.getWidth() / 2f, 20);
        touch(line, MotionEvent.ACTION_MOVE, line.getWidth() * 0.9f, 20);
        assertEquals(-1, felt(line));
        touch(line, MotionEvent.ACTION_MOVE, line.getWidth() + 30, 20);
        assertEquals("la punta", HapticFeedbackConstants.SEGMENT_TICK, felt(line));
        touch(line, MotionEvent.ACTION_MOVE, line.getWidth() + 60, 20);
        assertEquals(-1, felt(line));
        touch(line, MotionEvent.ACTION_CANCEL, 0, 20);

        assertTrue(card.isHapticFeedbackEnabled() && line.isHapticFeedbackEnabled());
        Bundle off = new Bundle();
        off.putInt(Prefs.HAPTICS.key(), 0);
        sheet.setSettings(off);
        assertFalse(card.isHapticFeedbackEnabled() || line.isHapticFeedbackEnabled());
    }

    private static Lyrics song() {
        StringBuilder lrc = new StringBuilder();
        String[] words = {"Vamos a la playa de noche", "que la luna no se apaga",
                "y si el mar nos lleva lejos", "ya vendremos otro día"};
        for (int s = 0; s < 200; s += 4) {
            lrc.append(String.format("[%02d:%02d.00]%s\n", s / 60, s % 60, words[s / 4 % 4]));
        }
        return Lyrics.parse(lrc.toString());
    }

    @Test
    public void pausingShrinksTheCover_andMorphsTheButton() {
        Bitmap art = SurfaceTest.art(0);
        open(track("Canción", art, true, 80_000));
        View cover = card.getChildAt(0);
        Object play = field(card, "play");
        float middle = cover.getTranslationX() + cover.getScaleX() * cover.getWidth() / 2f;
        assertEquals(1f, cover.getScaleX(), 0.001f);
        assertEquals("el de pausar", 0f, glide(play, "morph"), 0f);

        sheet.setTrack(track("Canción", art, false, 80_000));
        run(100);
        assertTrue("poco a poco", cover.getScaleX() < 0.999f && cover.getScaleX() > 0.85f);
        run(1200);
        assertEquals(0.84f, cover.getScaleX(), 0.002f);
        assertEquals("sigue centrada", middle,
                cover.getTranslationX() + cover.getScaleX() * cover.getWidth() / 2f, 1f);
        assertEquals("el de reanudar", 1f, glide(play, "morph"), 0f);

        sheet.setTrack(track("Canción", art, true, 80_000));
        float largest = 0f;
        for (int i = 0; i < 80; i++) {
            run(FRAME_MS);
            largest = Math.max(largest, cover.getScaleX());
        }
        assertTrue("al reanudar rebota un poco: " + largest, largest > 1.0005f && largest < 1.02f);
        assertEquals(1f, cover.getScaleX(), 0.002f);
    }

    @Test
    public void barGrowsUnderTheFinger_andSeeksWhereReleased() {
        open(track("Canción", SurfaceTest.art(0), true, 20_000));
        View line = field(card, "line");
        TextView elapsed = field(card, "elapsed");
        int resting = elapsed.getCurrentTextColor();
        float y = line.getHeight() / 2f;
        touch(line, MotionEvent.ACTION_DOWN, line.getWidth() * 0.5f, y);
        assertEquals("se desliza hasta el dedo", 0.1f, shown(line), 0.02f);
        run(400);
        assertEquals(0.5f, shown(line), 0.002f);
        assertEquals(1f, glide(line, "held"), 0.01f);
        assertTrue(Color.alpha(elapsed.getCurrentTextColor()) > Color.alpha(resting));
        assertEquals("01:40", elapsed.getText().toString());
        touch(line, MotionEvent.ACTION_MOVE, line.getWidth() * 0.75f, y);
        assertEquals("y luego va pegada a él", 0.75f, shown(line), 0.002f);
        assertEquals(List.of(), seeks);
        touch(line, MotionEvent.ACTION_UP, line.getWidth() * 0.75f, y);
        assertEquals(List.of(150_000L), seeks);
        run(600);
        assertEquals(0f, glide(line, "held"), 0f);
        assertEquals(resting, elapsed.getCurrentTextColor());
    }

    private float shown(View line) {
        return this.<Float>field(line, "value") + glide(line, "late");
    }

    @Test
    public void namesFadeOutBeforeChanging() {
        Bitmap art = SurfaceTest.art(0);
        open(track("Canción", art, true, 20_000));
        TextView title = field(card, "title");
        View names = field(card, "names");
        sheet.setTrack(track("Otra", art, true, 0));
        boolean wrote = false;
        for (int i = 0; i < 60; i++) {
            run(FRAME_MS);
            boolean now = "Otra".contentEquals(title.getText());
            if (now && !wrote) {
                assertTrue("cambia cuando no se ve: " + names.getAlpha(), names.getAlpha() < 0.1f);
            }
            wrote = now;
        }
        assertTrue(wrote);
        assertEquals(1f, names.getAlpha(), 0f);
        // Un aviso de lo mismo no los hace parpadear.
        sheet.setTrack(track("Otra", art, true, 500));
        run(50);
        assertEquals(1f, names.getAlpha(), 0f);
    }

    /** Las apps repiten la carátula en cada aviso, y al pasar de canción la mandan tarde. */
    @Test
    public void coverChangesOnlyIfItIsAnother_andWaitsForIt() {
        Bitmap art = SurfaceTest.art(0);
        open(track("Canción", art, true, 20_000));
        Artwork artwork = field(card, "artwork");
        int color = artwork.palette.main();
        sheet.setTrack(track("Canción", art.copy(Bitmap.Config.ARGB_8888, false), true, 21_000));
        assertFalse("es la misma", this.<Glide>field(artwork, "relay").isMoving());

        sheet.setTrack(track("Otra", null, true, 0));
        run(300);
        assertEquals("aún no enseña la nota", 1f, artwork.filled(), 0f);
        sheet.setTrack(track("Otra", SurfaceTest.art(3), true, 0));
        assertTrue("se funden", this.<Glide>field(artwork, "relay").isMoving());
        assertNotEquals(color, artwork.palette.main());
        run(900);
        assertEquals(1f, artwork.filled(), 0f);

        sheet.setTrack(track("Sin carátula", null, true, 0));
        run(1600);
        assertEquals("al final sí", 0f, artwork.filled(), 0f);
        assertEquals(Palette.NONE, artwork.palette);
    }

    @Test
    public void tappingALineJumpsToIt() {
        open(track("Canción", SurfaceTest.art(0), false, 80_000));
        sheet.setLyrics(song());
        run(600);
        LyricsView lyrics = field(card, "lyrics");
        float x = lyrics.getWidth() / 2f;
        float anchor = lyrics.getHeight() * 0.35f;
        float[] centers = field(lyrics, "centers");
        float apart = centers[1] - centers[0];
        tap(lyrics, x, anchor + 2 * apart);
        assertEquals("la segunda de debajo", List.of(88_000L), seeks);
        run(600);
        assertEquals("ya va hacia ella", 22, (int) this.<Integer>field(lyrics, "current"));

        sheet.setTrack(track("Canción", SurfaceTest.art(0), false, 88_000));
        run(1500);
        assertEquals(22, (int) this.<Integer>field(lyrics, "current"));
        touch(lyrics, MotionEvent.ACTION_DOWN, x, anchor);
        touch(lyrics, MotionEvent.ACTION_MOVE, x, anchor - 120);
        touch(lyrics, MotionEvent.ACTION_UP, x, anchor - 120);
        run(60);
        assertEquals("pasar el dedo no es tocar", 1, seeks.size());
        assertTrue(lyrics.performClick());
        assertEquals("con TalkBack, la que suena", List.of(88_000L, 88_000L), seeks);

        // Una app que no deja saltar.
        sheet.setTrack(new Track("Canción", "Los Ejemplos", null, false, 88_000, 0, 0f, 200_000,
                false));
        assertFalse(lyrics.isClickable());
    }

    @Test
    public void saysWhyThereAreNoLyrics() {
        open(track("Canción", SurfaceTest.art(0), true, 80_000));
        LyricsView lyrics = field(card, "lyrics");
        assertEquals("mientras busca no dice nada", null, lyrics.getContentDescription());
        for (Lyrics none : List.of(Lyrics.UNREACHABLE, Lyrics.MISSING)) {
            sheet.setLyrics(none);
            run(600);
            assertEquals(none.notice(), lyrics.getContentDescription());
            assertFalse(lyrics.isClickable());
        }
        sheet.setLyrics(song());
        run(600);
        assertNotEquals(Lyrics.MISSING.notice(), lyrics.getContentDescription());
    }

    /** Cuanto más lejos, más borrosa; y las de abajo salen un poco después. */
    @Test
    public void farLinesAreBlurrier_andStartLater() throws Exception {
        open(track("Canción", SurfaceTest.art(0), false, 80_000));
        sheet.setLyrics(song());
        run(800);
        LyricsView lyrics = field(card, "lyrics");
        float[] centers = field(lyrics, "centers");
        float apart = centers[1] - centers[0];
        float anchor = lyrics.getHeight() * 0.35f;
        Bitmap sharp = draw(lyrics);
        float now = sharpness(sharp, anchor, apart);
        float next = sharpness(sharp, anchor + apart, apart);
        float far = sharpness(sharp, anchor + 3 * apart, apart);
        assertTrue(now + " > " + next + " > " + far, now > 1.2f * next && next > 1.2f * far);

        Bundle settings = new Bundle();
        settings.putInt(Prefs.PLAYER_LYRICS_BLUR.key(), 0);
        sheet.setSettings(settings);
        run(800);
        float plain = sharpness(draw(lyrics), anchor + 3 * apart, apart);
        assertTrue("se puede quitar: " + plain + " > " + far, plain > 1.2f * far);

        sheet.setTrack(track("Canción", SurfaceTest.art(0), false, 84_000));
        run(130);
        long elapsed = ReflectionHelpers.callInstanceMethod(lyrics, "elapsed");
        float first = moved(lyrics, 21, elapsed);
        float third = moved(lyrics, 24, elapsed);
        assertTrue(first + " > " + third, first > third + 0.05f && third > 0f);
    }

    private static float moved(LyricsView lyrics, int line, long elapsed) {
        return ReflectionHelpers.callInstanceMethod(lyrics, "moved",
                ReflectionHelpers.ClassParameter.from(int.class, line),
                ReflectionHelpers.ClassParameter.from(long.class, elapsed));
    }

    private static Bitmap draw(View view) {
        return SurfaceTest.accelerated(view.getWidth(), view.getHeight(), canvas -> {
            canvas.drawColor(Color.BLACK);
            view.draw(canvas);
        });
    }

    /** El mayor salto entre dos píxeles seguidos, en proporción a lo más claro que haya. */
    private static float sharpness(Bitmap bitmap, float center, float height) {
        float step = 0f;
        float brightest = 1f;
        for (int y = (int) (center - height / 3); y < center + height / 3; y++) {
            for (int x = 1; x < bitmap.getWidth(); x++) {
                int value = Color.red(bitmap.getPixel(x, y));
                step = Math.max(step, Math.abs(value - Color.red(bitmap.getPixel(x - 1, y))));
                brightest = Math.max(brightest, value);
            }
        }
        return step / brightest;
    }

    private static void animations(float scale) {
        ReflectionHelpers.callStaticMethod(ValueAnimator.class, "setDurationScale",
                ReflectionHelpers.ClassParameter.from(float.class, scale));
    }

    @After
    public void tearDown() {
        animations(1f);
    }

    @Test
    public void talkBackDrivesThePlayer() {
        open(track("Mañana en la playa", SurfaceTest.art(0), true, 80_000));
        View line = field(card, "line");
        AccessibilityNodeInfo node = line.createAccessibilityNodeInfo();
        assertEquals("android.widget.SeekBar", node.getClassName());
        assertTrue(node.getStateDescription().toString(),
                node.getStateDescription().toString().matches("01:2[0-9] of 03:20"));
        assertEquals(40f, node.getRangeInfo().getCurrent(), 1f);
        assertTrue(line.performAccessibilityAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD, null));
        assertEquals("un cinco por ciento más", 91_500, seeks.get(0), 2000);
        Bundle to = new Bundle();
        to.putFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE, 75f);
        line.performAccessibilityAction(
                AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS.getId(), to);
        assertEquals(150_000, seeks.get(1), 1);
        View play = field(card, "play");
        assertEquals("Pause", play.getContentDescription());
        sheet.setTrack(track("Mañana en la playa", SurfaceTest.art(0), false, 80_000));
        assertEquals("Play", play.getContentDescription());
    }

    @Test
    public void withoutAnimations_itIsJustThere() {
        animations(0f);
        pill.setTrack(track("Una", SurfaceTest.art(0), true, 0));
        sheet.setTrack(track("Una", SurfaceTest.art(0), true, 0));
        sheet.setOpen(true);
        run(3 * FRAME_MS);
        assertEquals(1f, glide(sheet, "progress"), 0f);
        assertEquals(1f, card.getAlpha(), 0f);
        ReflectionHelpers.callInstanceMethod(card, "turn",
                ReflectionHelpers.ClassParameter.from(int.class, -1),
                ReflectionHelpers.ClassParameter.from(float.class, -2000f));
        assertEquals(List.of(PillView.Action.NEXT), actions);
        assertEquals("la carátula no se va", 0f, glide(card, "aside"), 0f);
        sheet.setTrack(track("Otra", SurfaceTest.art(1), true, 0));
        assertEquals("Otra", this.<TextView>field(card, "title").getText().toString());
        assertEquals(1f, glide(card, "naming"), 0f);
        sheet.setOpen(false);
        assertEquals(View.GONE, card.getVisibility());
    }

    /** Con la letra del sistema al doble, para revisarlo a ojo en app/build/previews. */
    @Test
    public void largeText_fits() throws Exception {
        RuntimeEnvironment.setFontScale(2f);
        setUp();
        Bundle big = new Bundle();
        big.putInt(Prefs.PILL_TEXT_SIZE.key(), Prefs.PILL_TEXT_SIZE.max());
        pill.setSettings(big);
        TextView text = field(pill, "text");
        assertTrue("la letra cabe en la píldora: " + text.getTextSize(),
                text.getTextSize() <= 0.71f * pill.heightPx());
        pill.setSettings(Bundle.EMPTY);
        Bitmap all = Bitmap.createBitmap(2 * WIDTH, HEIGHT, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(all);
        pill.setTrack(track("Mañana en la playa", SurfaceTest.art(0), true, 80_000));
        run(100);
        snap(canvas, 0);
        open(track("Mañana en la playa", SurfaceTest.art(0), true, 80_000));
        sheet.setLyrics(song());
        run(800);
        snap(canvas, 1);
        SurfaceTest.save(all, "player_large_text");
        View cover = field(card, "cover");
        assertTrue("a la carátula le queda sitio: " + cover.getHeight(), cover.getHeight() > WIDTH / 3);
    }

    /** Todo cuelga de la carátula, y nada asoma por debajo de ella ni fuera del panel mientras llega. */
    @Test
    public void opensInOnePiece() throws Exception {
        Bitmap all = Bitmap.createBitmap(8 * WIDTH / 2, HEIGHT / 2, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(all);
        canvas.scale(0.5f, 0.5f);
        pill.setTrack(track("Mañana en la playa", SurfaceTest.art(1), true, 80_000));
        sheet.setTrack(track("Mañana en la playa", SurfaceTest.art(1), true, 80_000));
        sheet.setLyrics(song());
        run(600);
        View names = field(card, "names");
        View cover = field(card, "cover");
        sheet.setOpen(true);
        float before = 0f;
        for (int i = 0; i < 8; i++) {
            run(3 * FRAME_MS);
            snap(canvas, i);
            float now = glide(sheet, "progress");
            assertTrue(now > before);
            before = now;
            if (names.getAlpha() == 0f) continue;
            float bottom = cover.getY() + cover.getHeight() * cover.getScaleY();
            assertTrue("debajo de la carátula", names.getY() > bottom - cover.getHeight() * 0.35f);
            assertTrue("más abajo que de la mitad", names.getAlpha() >= times().getAlpha());
        }
        SurfaceTest.save(all, "motion_player_opening");
        run(900);
        for (View view : new View[] {names, times(), cover, field(card, "buttons")}) {
            assertEquals(1f, view.getAlpha(), 0f);
            assertEquals(1f, view.getScaleX(), 0.0001f);
            assertEquals(0f, view.getTranslationY(), 0.01f);
        }
    }

    private View times() {
        return field(card, "times");
    }

    /** Los colores del fondo van y vienen solo mientras suena, y se pueden dejar quietos. */
    /** Al salir del plasma, que es opaco, por el camino no se transparenta más que ya abierto. */
    @Test
    public void growsOutOfThePlasmaWithoutSeeingThrough() throws Exception {
        Bundle settings = new Bundle();
        settings.putString(Prefs.PILL_SHAPE.key(), PillView.Shape.PLASMA.name());
        settings.putInt(Prefs.OUTLINE.key(), 1);
        pill.setSettings(settings);
        pill.setEdge(HEIGHT - pill.getY());
        sheet.setSettings(settings);
        pill.setTrack(track("Mañana en la playa", SurfaceTest.art(0), true, 80_000));
        sheet.setTrack(track("Mañana en la playa", SurfaceTest.art(0), true, 80_000));
        run(1200);
        sheet.setOpen(true);
        Bitmap film = Bitmap.createBitmap(6 * WIDTH / 2, 2 * HEIGHT / 2, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(film);
        canvas.scale(0.5f, 0.5f);
        float lightest = 0f;
        for (int i = 0; i < 12; i++) {
            run(i == 11 ? 1500 : 32);
            float left = sheet.pillAlpha();
            // Sobre blanco: lo que se transparente se ve claro.
            Bitmap seen = SurfaceTest.accelerated(WIDTH, HEIGHT, c -> {
                c.drawColor(Color.WHITE);
                c.saveLayerAlpha(0f, 0f, WIDTH, HEIGHT, Math.round(255 * left));
                c.translate(pill.getX(), pill.getY());
                pill.draw(c);
                c.restore();
                c.saveLayerAlpha(0f, 0f, WIDTH, HEIGHT, Math.round(255 * card.getAlpha()));
                card.draw(c);
                c.restore();
            });
            canvas.drawBitmap(seen, i % 6 * WIDTH, i / 6 * HEIGHT, null);
            // Abajo en el centro, por donde estaba el plasma y donde aún no hay botones.
            int color = seen.getPixel(WIDTH / 2, HEIGHT - 12);
            if (i == 11) SurfaceTest.save(film, "plasma_player");
            if (i < 11) lightest = Math.max(lightest, Color.luminance(color));
            else assertTrue(lightest + " " + Integer.toHexString(color),
                    lightest <= Color.luminance(color) + 0.02f);
        }
    }

    @Test
    public void theBackgroundDriftsWhilePlaying() throws Exception {
        Bitmap all = Bitmap.createBitmap(4 * WIDTH / 2, HEIGHT / 2, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(all);
        canvas.scale(0.5f, 0.5f);
        for (int art : new int[] {0, 1, 3}) {
            open(track("Canción", SurfaceTest.art(art), true, 80_000));
            run(600);
            for (int i = 0; i < 4; i++) {
                ReflectionHelpers.setField(card, "flow", 5f * i);
                card.invalidate();
                snap(canvas, i);
            }
            SurfaceTest.save(all, "motion_player_flow_" + art);
        }
        sheet.setTrack(track("Canción", SurfaceTest.art(1), true, 80_000));
        run(600);
        float before = this.<Float>field(card, "flow");
        for (int i = 0; i < 10; i++) {
            run(32);
            card.draw(new Canvas(Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888)));
        }
        float after = this.<Float>field(card, "flow");
        assertTrue(before + " → " + after, after > before + 0.2f);
        sheet.setTrack(track("Canción", SurfaceTest.art(1), false, 80_000));
        run(1500);
        card.draw(new Canvas(Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888)));
        after = this.<Float>field(card, "flow");
        run(300);
        card.draw(new Canvas(Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888)));
        assertEquals("en pausa, quietos", after, this.<Float>field(card, "flow"), 0.001f);
    }

    /** Una lámina para mirarla: sonando, con el dedo en la barra, a medio pausar y en pausa. */
    @Test
    public void sheetOfStates() throws Exception {
        Bitmap all = Bitmap.createBitmap(4 * WIDTH, HEIGHT, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(all);
        Bitmap art = SurfaceTest.art(0);
        open(track("Mañana en la playa", art, true, 80_000));
        sheet.setLyrics(song());
        run(800);
        snap(canvas, 0);
        View line = field(card, "line");
        touch(line, MotionEvent.ACTION_DOWN, line.getWidth() * 0.6f, line.getHeight() / 2f);
        run(400);
        snap(canvas, 1);
        touch(line, MotionEvent.ACTION_CANCEL, 0, 0);
        run(400);
        sheet.setTrack(track("Mañana en la playa", art, false, 84_000));
        run(110);
        snap(canvas, 2);
        run(1200);
        snap(canvas, 3);
        SurfaceTest.save(all, "player_states");
    }

    private void snap(Canvas canvas, int column) {
        View window = (View) card.getParent();
        Bitmap drawn = SurfaceTest.accelerated(WIDTH, HEIGHT, c -> {
            c.drawBitmap(wallpaper, 0f, 0f, null);
            window.draw(c);
        });
        canvas.drawBitmap(drawn, column * WIDTH, 0, null);
    }
}
