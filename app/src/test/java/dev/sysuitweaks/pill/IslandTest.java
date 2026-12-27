package dev.sysuitweaks.pill;

import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import android.animation.ValueAnimator;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import org.junit.After;
import android.app.Activity;
import android.app.PendingIntent;
import android.app.RemoteInput;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Region;
import android.graphics.RenderNode;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Looper;
import android.os.SystemClock;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.EditText;
import android.widget.FrameLayout;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowChoreographer;
import org.robolectric.util.ReflectionHelpers;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import dev.sysuitweaks.pill.Happening.Clock;
import dev.sysuitweaks.pill.Happening.Deed;
import dev.sysuitweaks.pill.Happening.Kind;
import dev.sysuitweaks.Prefs;
import dev.sysuitweaks.anim.Motion;

/** La isla, sin SystemUI alrededor. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "w411dp-h891dp-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class IslandTest {
    private static final int WIDTH = 1080;
    private static final int FRAME_MS = 16;
    /** La cámara de un Pixel 9a. */
    private static final RectF HOLE = new RectF(498.5f, 44.5f, 581.5f, 127.5f);

    private Activity activity;
    private IslandView island;
    private Region touchable = new Region();
    private int width;
    private final List<Integer> growth = new ArrayList<>();
    private boolean dirty;
    /** Cuántas veces se ha pintado. */
    private int drawn;
    private final List<Happening> opened = new ArrayList<>();
    private final List<Deed> deeds = new ArrayList<>();
    private final List<Happening> dismissed = new ArrayList<>();
    private final List<String> replies = new ArrayList<>();
    private final List<Boolean> writing = new ArrayList<>();
    private final List<Float> levels = new ArrayList<>();
    private final List<PillView.Action> actions = new ArrayList<>();
    private final List<Integer> pulled = new ArrayList<>();

    @Before
    public void setUp() {
        ShadowChoreographer.setPaused(true);
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(FRAME_MS));
        activity = Robolectric.buildActivity(Activity.class).setup().get();
        island = new IslandView(activity, new IslandView.Listener() {
            @Override
            public void onOpen(Happening what) {
                opened.add(what);
            }

            @Override
            public void onDeed(Happening what, Deed deed) {
                deeds.add(deed);
            }

            @Override
            public void onReply(Happening what, Deed deed, String text) {
                replies.add(what.key() + ": " + text);
            }

            @Override
            public void onWriting(boolean now) {
                writing.add(now);
            }

            @Override
            public void onLevel(float level) {
                levels.add(level);
            }

            @Override
            public void onDismiss(Happening what) {
                dismissed.add(what);
            }

            @Override
            public void onAction(PillView.Action action) {
                actions.add(action);
            }

            @Override
            public void onSeek(long position) {}

            @Override
            public void onPull(MotionEvent event) {
                pulled.add(event.getActionMasked());
            }

            @Override
            public void onSpace(Region region, int taken) {
                touchable = region;
                width = taken;
            }

            @Override
            public void onGrow(int beyond) {
                growth.add(beyond);
            }

            @Override
            public void onScreenChange() {}
        });
        FrameLayout root = new FrameLayout(activity) {
            @Override
            public void onDescendantInvalidated(View child, View target) {
                dirty = true;
                super.onDescendantInvalidated(child, target);
            }
        };
        root.addView(island, new FrameLayout.LayoutParams(WIDTH, height()));
        activity.setContentView(root);
        island.setHole(HOLE);
        run(50);
    }

    private int height() {
        return Math.round(IslandView.HEIGHT_DP * activity.getResources().getDisplayMetrics().density);
    }

    private void run(int millis) {
        for (int t = 0; t < millis; t += FRAME_MS) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(FRAME_MS));
            if (!dirty || island.getVisibility() != View.VISIBLE) continue;
            // Aquí no hay pantalla que lo pinte: como mucho una vez por fotograma.
            dirty = false;
            drawn++;
            RenderNode node = new RenderNode("prueba");
            node.setPosition(0, 0, WIDTH, height());
            island.draw(node.beginRecording());
            node.endRecording();
        }
    }

    private Happening music(boolean playing) {
        return Happening.music("musica", new Track("Una canción de nombre muy largo", "Los Ejemplos",
                SurfaceTest.art(0), playing, 80_000, SystemClock.elapsedRealtime(),
                playing ? 1f : 0f, 200_000, true), null);
    }

    private Drawable icon(int color) {
        GradientDrawable icon = new GradientDrawable();
        icon.setShape(GradientDrawable.OVAL);
        icon.setColor(color);
        return icon;
    }

    private Deed deed(String label, boolean ends) {
        return new Deed(label, PendingIntent.getActivity(activity, label.hashCode(),
                new Intent(label), PendingIntent.FLAG_IMMUTABLE), ends);
    }

    private Happening timer(long left) {
        return new Happening(Kind.TIMER, "timer", "reloj", "Pasta", "Temporizador",
                icon(Color.WHITE), new Clock(SystemClock.elapsedRealtime() + left, true, null), -1f,
                null, List.of(deed("Pausar", false), deed("+1 min", false)), null);
    }

    private Happening call() {
        return new Happening(Kind.CALL, "call", "telefono", "Ana", "Llamada en curso",
                icon(Color.WHITE), new Clock(SystemClock.elapsedRealtime() - 754_000, false, null),
                -1f, null, List.of(deed("Colgar", true), deed("Altavoz", false)), null);
    }

    private Happening download(float progress) {
        return new Happening(Kind.PROGRESS, "download", "tienda", "Descargando mapas", "24 de 38 MB",
                icon(0xFF4285F4), null, progress, null, List.of(deed("Cancelar", false)), null);
    }

    private Happening recording() {
        return new Happening(Kind.RECORDING, "rec", "com.android.systemui", "Grabando pantalla", "",
                null, new Clock(SystemClock.elapsedRealtime() - 12_000, false, null), -1f, null,
                List.of(deed("Detener", false)), null);
    }

    private Happening note(String key, String text) {
        Deed reply = new Deed("Responder", deed("Responder", false).intent(), false, false,
                new RemoteInput[] {new RemoteInput.Builder("texto").setLabel("Mensaje").build()}, null);
        return new Happening(Kind.NOTE, key, "mensajes", "Ana", text, Faces.of(activity,
                new BitmapDrawable(activity.getResources(), SurfaceTest.art(1)), icon(0xFF25D366)),
                null, -1f, null, List.of(reply, deed("Marcar como leído", false)), null, 0xFF25D366);
    }

    private Happening ringing() {
        return new Happening(Kind.RINGING, "call", "telefono", "Ana", "Incoming call",
                icon(Color.WHITE), null, -1f, null, List.of(deed("Rechazar", true),
                new Deed("Contestar", deed("Contestar", false).intent(), false, true, null, null)),
                null);
    }

    private Happening torch(float level) {
        return Happening.torch(level, icon(Color.WHITE), () -> { });
    }

    private View handle() {
        return ReflectionHelpers.getField(island, "handle");
    }

    private AccessibilityNodeInfo node(View view) {
        return view.createAccessibilityNodeInfo();
    }

    /** @return qué dice TalkBack que pasa con eso, o null si no se puede hacer */
    private static String told(AccessibilityNodeInfo node, int action) {
        for (AccessibilityNodeInfo.AccessibilityAction one : node.getActionList()) {
            if (one.getId() == action) return String.valueOf(one.getLabel());
        }
        return null;
    }

    private static void animations(float scale) {
        ReflectionHelpers.callStaticMethod(ValueAnimator.class, "setDurationScale",
                ReflectionHelpers.ClassParameter.from(float.class, scale));
    }

    @After
    public void tearDown() {
        animations(1f);
    }

    private View find(String label) {
        ArrayList<View> found = new ArrayList<>();
        island.findViewsWithText(found, label, View.FIND_VIEWS_WITH_TEXT);
        return found.isEmpty() ? null : found.get(0);
    }

    private void show(Happening... items) {
        island.setItems(List.of(items));
        run(1500);
    }

    private float glide(String name) {
        return ReflectionHelpers.<Glide>getField(island, name).get();
    }

    private RectF shape() {
        draw();
        return new RectF(ReflectionHelpers.<RectF>getField(
                island, island.isOpen() ? "shape" : "compact"));
    }

    private Bitmap draw() {
        return SurfaceTest.accelerated(WIDTH, height(), island::draw);
    }

    private void touch(int action, float x, float y) {
        long now = SystemClock.uptimeMillis();
        MotionEvent event = MotionEvent.obtain(now, now, action, x, y, 0);
        island.dispatchTouchEvent(event);
        event.recycle();
    }

    private void tap(float x, float y) {
        touch(MotionEvent.ACTION_DOWN, x, y);
        run(50);
        touch(MotionEvent.ACTION_UP, x, y);
        run(1500);
    }

    private void hold(float x, float y) {
        touch(MotionEvent.ACTION_DOWN, x, y);
        run(ViewConfiguration.getLongPressTimeout() + 50);
        touch(MotionEvent.ACTION_UP, x, y);
        run(1500);
    }

    private void drag(float x, float from, float to) {
        touch(MotionEvent.ACTION_DOWN, x, from);
        for (int i = 1; i <= 10; i++) {
            run(FRAME_MS);
            touch(MotionEvent.ACTION_MOVE, x, from + (to - from) * i / 10f);
        }
        touch(MotionEvent.ACTION_UP, x, to);
        run(1500);
    }

    @Test
    public void comesOutOfTheCamera_andGoesBackIn() {
        assertEquals("sin nada que contar no hay ventana", View.GONE, island.getVisibility());
        assertTrue(touchable.isEmpty());

        island.setItems(List.of(music(true)));
        run(2 * FRAME_MS);
        assertEquals(View.VISIBLE, island.getVisibility());
        RectF early = shape();
        assertTrue("sale del agujero: " + early, early.width() < 1.6f * HOLE.width());
        float widest = 0f;
        for (int i = 0; i < 90; i++) {
            run(FRAME_MS);
            widest = Math.max(widest, shape().width());
        }
        RectF still = shape();
        assertTrue("se pasa un poco y vuelve", widest > still.width() + 2f);
        assertTrue("pero muy poco", widest < 1.1f * still.width());
        assertEquals("centrada en la cámara", HOLE.centerX(), still.centerX(), 0.5f);
        assertEquals(HOLE.centerY(), still.centerY(), 0.5f);
        assertTrue("la cubre entera", still.contains(HOLE));
        float brackets = 2 * 9 * activity.getResources().getDisplayMetrics().density;
        assertEquals("la barra de estado le deja sitio, con sus paréntesis",
                still.width() + brackets, width, 2.5f);
        assertTrue(touchable.contains(540, 86));
        assertTrue("fuera de ella, los toques son de lo de debajo", !touchable.contains(100, 86));

        island.setItems(List.of());
        assertTrue("deja de atender en cuanto se va", touchable.isEmpty());
        assertEquals(0, width);
        run(100);
        assertEquals("pero se encoge a la vista", View.VISIBLE, island.getVisibility());
        run(1500);
        assertEquals(View.GONE, island.getVisibility());
    }

    @Test
    public void tellsHowFarItReaches_frameByFrame() {
        island.setItems(List.of(music(true)));
        run(1500);
        int grown = growth.get(growth.size() - 1);
        assertEquals("acaba en lo que dijo que ocuparía", width - HOLE.width(), grown, 2f);
        island.setItems(List.of());
        run(1500);
        assertEquals("y vuelve a la cámara", 0, (int) growth.get(growth.size() - 1));
        assertTrue("sin repetirse: " + growth.size(), growth.size() > 20 && growth.size() < 160);
        int before = 0;
        for (int now : growth) {
            assertTrue("de golpe, de " + before + " a " + now, Math.abs(now - before) < 0.4f * grown);
            before = now;
        }
    }

    @Test
    public void tucked_hidesIt() {
        show(music(true));
        island.setTucked(true);
        run(1500);
        assertEquals(View.GONE, island.getVisibility());
        island.setTucked(false);
        run(1500);
        assertEquals(View.VISIBLE, island.getVisibility());
    }

    @Test
    public void mostImportantFirst_andTheOtherInItsOwnCircle() {
        show(music(true));
        int alone = width;
        assertEquals(0f, glide("apart"), 0f);
        show(timer(300_000), music(true));
        assertEquals(1f, glide("apart"), 0f);
        assertTrue(width > alone);
        assertEquals("Pasta, Temporizador, 05:00", handle().getContentDescription().toString()
                .replace("04:59", "05:00"));
        // El círculo de la derecha es la música.
        RectF main = shape();
        hold(main.right + 40, 86);
        assertEquals(Kind.MUSIC, opened.get(0).kind());
        hold(main.centerX(), 86);
        assertEquals(Kind.TIMER, opened.get(1).kind());
        assertFalse(island.isOpen());

        // Al tocarlo se abre él, y al cerrarse vuelve a mandar el temporizador.
        tap(main.right + 40, 86);
        assertTrue(island.isOpen());
        assertTrue(handle().getContentDescription().toString().startsWith("Una canción"));
        island.setOpen(false);
        run(1500);
        assertTrue(handle().getContentDescription().toString().startsWith("Pasta"));

        show(music(true));
        assertEquals("ya no hay segunda", 0f, glide("apart"), 0f);
    }

    private void swipe(float by) {
        touch(MotionEvent.ACTION_DOWN, 540, 86);
        for (int i = 1; i <= 8; i++) {
            run(FRAME_MS);
            touch(MotionEvent.ACTION_MOVE, 540 + by * i / 8f, 88);
        }
        touch(MotionEvent.ACTION_UP, 540 + by, 88);
    }

    private String told() {
        return handle().getContentDescription().toString().split(",")[0].split(" ")[0];
    }

    /** P. ej. al desbloquear con música y un temporizador en marcha. */
    @Test
    public void twoAtOnce_bothShowFromTheStart() {
        show(timer(60_000), music(true));
        assertEquals("Una canción de nombre muy largo", ReflectionHelpers
                .<Happening>getField(island, "second").title());
        assertEquals(1f, glide("apart"), 0f);
    }

    @Test
    public void swipingSideways_bringsTheNextOneForward() {
        show(timer(300_000), music(true), download(0.5f));
        assertEquals("Pasta", told());
        int taken = width;
        PlayerTest.felt(island);
        swipe(-140);
        assertEquals(HapticFeedbackConstants.CONTEXT_CLICK, PlayerTest.felt(island));
        assertTrue("sigue al dedo", glide("tug") < -5f);
        run(200);
        assertTrue("la segunda se mete: " + glide("apart"), glide("apart") < 0.05f);
        assertEquals("y solo entonces cambia", "Pasta", told());
        run(1500);
        assertEquals("Una", told());
        assertEquals("vuelve a haber dos", 1f, glide("apart"), 0f);
        assertEquals(0f, glide("tug"), 0f);
        assertNotEquals("la barra de estado se ajusta a lo nuevo", taken, width);
        assertTrue("no abre nada", !island.isOpen() && opened.isEmpty() && pulled.isEmpty());

        swipe(-140);
        run(1500);
        assertEquals("Descargando", told());
        swipe(-140);
        run(1500);
        assertEquals("da la vuelta", "Pasta", told());
        swipe(140);
        run(1500);
        assertEquals("y hacia atrás", "Descargando", told());
        swipe(30);
        run(1500);
        assertEquals("un roce no cambia nada", "Descargando", told());
    }

    @Test
    public void whatWasSwipedStays_untilSomethingMoreImportant() {
        show(timer(300_000), music(true));
        swipe(-140);
        run(1500);
        show(timer(290_000), music(true));
        assertEquals("sigue aunque cambien los datos", "Una", told());
        show(Happening.notice("Ringer", "Vibrate", icon(Color.WHITE), 0), timer(280_000), music(true));
        assertEquals("un aviso se ve igual", "Ringer", told());
        show(timer(280_000), music(true));
        assertEquals("y al irse vuelve", "Una", told());

        // Se toca la segunda, se cierra, y sigue mandando la elegida.
        island.setOpen(true);
        run(1500);
        assertEquals("Una", told());
        island.setOpen(false);
        run(1500);
        assertEquals("Una", told());

        show(call(), timer(280_000), music(true));
        assertEquals("una llamada pasa delante", "Ana", told());
        swipe(140);
        run(1500);
        assertEquals("pero también se puede apartar", "Una", told());
        show(timer(280_000));
        assertEquals("si se acaba, la que quede", "Pasta", told());
    }

    @Test
    public void swipingWithNothingElse_justBouncesBack() {
        show(music(true));
        PlayerTest.felt(island);
        swipe(-140);
        run(1500);
        assertEquals("Una", told());
        assertEquals(0f, glide("tug"), 0f);
        assertNotEquals("ni vibra", HapticFeedbackConstants.CONTEXT_CLICK, PlayerTest.felt(island));
        show(timer(300_000), music(true));
        touch(MotionEvent.ACTION_DOWN, 540, 86);
        touch(MotionEvent.ACTION_MOVE, 400, 86);
        touch(MotionEvent.ACTION_CANCEL, 400, 86);
        run(1500);
        assertEquals("si Android se queda el gesto, no cuenta", "Pasta", told());
    }

    @Test
    public void clocks_countBothWays() {
        long now = SystemClock.elapsedRealtime();
        assertEquals("01:30", new Clock(now + 90_000, true, null).text());
        assertEquals("00:01", new Clock(now + 1, true, null).text());
        assertEquals("al acabar no sigue en negativo", "00:00",
                new Clock(now - 5_000, true, null).text());
        assertEquals("01:30", new Clock(now - 90_400, false, null).text());
        assertEquals(600, new Clock(now - 90_400, false, null).untilNext());
        assertEquals("parado", new Clock(now, true, "parado").text());

        show(timer(3_000));
        run(1000);
        assertNotEquals("anda solo", 0, width);
    }

    /** Repintar es lo que gasta: quieta, solo lo justo para el ecualizador o los segundos. */
    @Test
    public void restsBetweenBeats() {
        show(music(true));
        drawn = 0;
        run(1000);
        assertTrue("el ecualizador va a unos 20 por segundo: " + drawn,
                drawn >= 10 && drawn <= 22);
        show(music(false));
        drawn = 0;
        run(1000);
        assertEquals("en pausa no se repinta", 0, drawn);
        show(timer(300_000));
        drawn = 0;
        run(3000);
        assertTrue("una vez por segundo: " + drawn, drawn >= 2 && drawn <= 5);
        island.setTucked(true);
        run(1500);
        drawn = 0;
        run(3000);
        assertEquals("escondida, nada", 0, drawn);
    }

    @Test
    public void tapOpensIt_holdGoesToTheApp() {
        show(music(true));
        PlayerTest.felt(island);
        hold(540, 86);
        assertFalse("mantener no pasa por la tarjeta", island.isOpen());
        assertEquals(HapticFeedbackConstants.LONG_PRESS, PlayerTest.felt(island));
        assertEquals("ni cuenta dos veces", 1, opened.size());

        tap(540, 86);
        assertTrue(island.isOpen());
        assertEquals(HapticFeedbackConstants.CONTEXT_CLICK, PlayerTest.felt(island));
        assertEquals("tocarla no abre la app", 1, opened.size());
        tap(300, 230);
        assertFalse(island.isOpen());
        assertEquals("tocar la tarjeta, sí", 2, opened.size());
    }

    private void set(Object... keysAndValues) {
        Bundle settings = new Bundle();
        for (int i = 0; i < keysAndValues.length; i += 2) {
            String key = ((Prefs.Setting) keysAndValues[i]).key();
            if (keysAndValues[i + 1] instanceof Integer number) settings.putInt(key, number);
            else settings.putString(key, String.valueOf(keysAndValues[i + 1]));
        }
        island.setSettings(settings);
        run(50);
    }

    @Test
    public void gesturesCanBeChosen() {
        set(Prefs.ISLAND_TAP, IslandView.Gesture.PLAY_PAUSE,
                Prefs.ISLAND_HOLD, IslandView.Gesture.CARD);
        show(music(true));
        PlayerTest.felt(island);
        assertEquals("Pause", told(node(handle()), AccessibilityNodeInfo.ACTION_CLICK));
        assertEquals("Show more", told(node(handle()), AccessibilityNodeInfo.ACTION_LONG_CLICK));
        tap(540, 86);
        assertEquals(List.of(PillView.Action.PLAY_PAUSE), actions);
        assertFalse(island.isOpen());
        assertEquals(HapticFeedbackConstants.CONTEXT_CLICK, PlayerTest.felt(island));
        hold(540, 86);
        assertTrue(island.isOpen());
        assertEquals("vibra una sola vez", HapticFeedbackConstants.LONG_PRESS,
                PlayerTest.felt(island));
        assertTrue(opened.isEmpty());
        island.setOpen(false);
        run(1500);

        show(timer(60_000));
        tap(540, 86);
        assertTrue("sin música que parar, la tarjeta", island.isOpen());
        assertEquals(1, actions.size());
        island.setOpen(false);
        run(1500);

        set(Prefs.ISLAND_TAP, IslandView.Gesture.APP, Prefs.ISLAND_HOLD, IslandView.Gesture.NOTHING);
        tap(540, 86);
        assertEquals("timer", opened.get(0).key());
        assertFalse(island.isOpen());
        hold(540, 86);
        assertEquals("mantener no hace nada, ni cuenta como toque", 1, opened.size());
        assertNull(told(node(handle()), AccessibilityNodeInfo.ACTION_LONG_CLICK));
        show(torch(0.5f));
        tap(540, 86);
        assertTrue("la linterna no tiene app: su tarjeta", island.isOpen());
        island.setOpen(false);
        run(1500);

        set(Prefs.ISLAND_TAP, IslandView.Gesture.NOTHING,
                Prefs.ISLAND_HOLD, IslandView.Gesture.NOTHING);
        tap(540, 86);
        assertFalse(island.isOpen());
        handle().performAccessibilityAction(AccessibilityNodeInfo.ACTION_EXPAND, null);
        assertTrue("con TalkBack siempre se puede abrir", island.isOpen());
    }

    @Test
    public void swipingCanChangeSongs() {
        set(Prefs.ISLAND_SWIPE, IslandView.Swipe.SONG);
        show(music(true), torch(0.5f));
        swipe(560, 460);
        swipe(520, 620);
        assertEquals(List.of(PillView.Action.NEXT, PillView.Action.PREVIOUS), actions);
        assertEquals("sigue la música", Kind.MUSIC, main().kind());
        assertEquals(0f, glide("tug"), 0f);

        show(timer(60_000), torch(0.5f));
        swipe(560, 460);
        assertEquals("sin música, cambia de actividad", Kind.TORCH, main().kind());
        assertEquals(2, actions.size());

        set(Prefs.ISLAND_SWIPE, IslandView.Swipe.NOTHING);
        swipe(560, 460);
        assertEquals(Kind.TORCH, main().kind());
        assertEquals(2, actions.size());
    }

    private Happening main() {
        return ReflectionHelpers.getField(island, "main");
    }

    private void swipe(float from, float to) {
        touch(MotionEvent.ACTION_DOWN, from, 86);
        for (int i = 1; i <= 10; i++) {
            run(FRAME_MS);
            touch(MotionEvent.ACTION_MOVE, from + (to - from) * i / 10f, 86);
        }
        touch(MotionEvent.ACTION_UP, to, 86);
        run(1500);
    }

    /** Más alta sin salirse de la pantalla, y con la tarjeta siempre debajo de la cámara. */
    @Test
    public void sizeAndRoundnessCanBeChosen() {
        show(music(true));
        RectF usual = shape();
        island.setOpen(true);
        run(1500);
        RectF card = shape();
        island.setOpen(false);
        run(1500);
        for (int size : new int[] {Prefs.ISLAND_SIZE.min(), Prefs.ISLAND_SIZE.max()}) {
            set(Prefs.ISLAND_SIZE, size, Prefs.PILL_CORNERS, 0);
            run(1500);
            RectF now = shape();
            assertEquals(size > 3, now.height() > usual.height());
            assertTrue("cubre la cámara: " + now, now.contains(HOLE) || size == 0);
            assertTrue("no se sale: " + now, now.top >= 0f);
            assertEquals(HOLE.centerY(), now.centerY(), 0.6f);
            island.setOpen(true);
            run(1500);
            assertEquals("la tarjeta no se mueve", card, shape());
            assertNotEquals("esquinas rectas", 0,
                    Color.alpha(draw().getPixel(Math.round(card.left) + 3, Math.round(card.top) + 3)));
            island.setOpen(false);
            run(1500);
        }
    }

    @Test
    public void outlineTakesTheChosenColor() {
        show(timer(60_000));
        RectF at = shape();
        int x = Math.round(at.centerX());
        int y = Math.round(at.bottom) - 2;
        assertEquals("sin borde es negra", Color.BLACK, draw().getPixel(x, y));

        set(Prefs.OUTLINE, 1);
        int own = draw().getPixel(x, y);
        assertTrue("el naranja de los temporizadores: " + Integer.toHexString(own),
                Color.red(own) > 180 && Color.blue(own) < 90);
        set(Prefs.OUTLINE, 1, Prefs.ISLAND_TINT, IslandView.Tint.ACCENT);
        int accent = draw().getPixel(x, y);
        assertNotEquals(own, accent);
        set(Prefs.OUTLINE, 1, Prefs.ISLAND_TINT, IslandView.Tint.BLACK);
        int gray = draw().getPixel(x, y);
        assertEquals(Color.red(gray), Color.blue(gray), 3);
        assertTrue(Color.red(gray) > 60);
    }

    /** Las notificaciones, el de su app: el suyo si lo traen o, si no, el que más destaca del icono. */
    @Test
    public void outlineOfANotificationTakesTheColorOfItsApp() {
        set(Prefs.OUTLINE, 1);
        for (int tint : new int[] {0, 0xFF0A84FF}) {
            show(new Happening(Happening.Kind.NOTE, "note" + tint, "app", "Ana", "Hola",
                    new ColorDrawable(0xFFFF453A), null, -1f, null, List.of(), null, tint));
            RectF at = shape();
            int line = draw().getPixel(Math.round(at.centerX()), Math.round(at.bottom) - 2);
            boolean blue = Color.blue(line) > Color.red(line);
            assertEquals(Integer.toHexString(line), tint != 0, blue);
            assertTrue(Integer.toHexString(line),
                    Math.abs(Color.blue(line) - Color.red(line)) > 60);
        }
    }

    /** El color que se le ha puesto a una app manda sobre el suyo y sobre el del estilo. */
    @Test
    public void anAppCanHaveItsOwnColor() {
        Bundle settings = new Bundle();
        settings.putInt(Prefs.OUTLINE.key(), 1);
        settings.putString("app:" + timer(60_000).app(), "EVERYWHERE ff0a84ff");
        for (IslandView.Tint tint : IslandView.Tint.values()) {
            settings.putString(Prefs.ISLAND_TINT.key(), tint.name());
            island.setSettings(settings);
            show(timer(60_000));
            RectF at = shape();
            int edge = draw().getPixel(Math.round(at.centerX()), Math.round(at.bottom) - 2);
            assertTrue(tint + ": " + Integer.toHexString(edge),
                    Color.blue(edge) > Color.red(edge) + 60);
        }
    }

    /** Ni pasándose sale de la pantalla, con cualquier carácter; y acaba en el mismo sitio. */
    @Test
    public void everyMotion_endsInTheSamePlace() {
        show(music(true));
        RectF closed = shape();
        RectF card = null;
        for (Motion motion : Motion.values()) {
            set(Prefs.MOTION, motion);
            island.setOpen(true);
            float widest = 0f;
            for (int i = 0; i < 90; i++) {
                run(FRAME_MS);
                RectF now = ReflectionHelpers.getField(island, "shape");
                widest = Math.max(widest, now.width());
                assertTrue(motion + " " + now, now.left >= 0f && now.right <= WIDTH);
            }
            run(1500);
            if (card == null) card = shape();
            assertEquals(motion.name(), card, shape());
            assertEquals(motion.name(), motion == Motion.CALM, widest <= card.width() + 0.5f);
            island.setOpen(false);
            run(2500);
            assertEquals(motion.name(), closed, shape());
        }
    }

    /** La isla se mete en la cámara, y de ella cae una gota que se abre debajo. */
    @Test
    public void theCardDropsOutOfTheCamera() {
        show(music(true));
        island.setOpen(true);
        run(4 * FRAME_MS);
        assertEquals("primero cae", 0f, glide("open"), 0f);
        assertTrue(glide("drop") > 0f);
        float widest = 0f;
        for (int i = 0; i < 90; i++) {
            run(FRAME_MS);
            widest = Math.max(widest, shape().width());
        }
        RectF card = shape();
        assertTrue("" + card, card.width() > 0.9f * WIDTH && card.height() > 300);
        assertTrue("se pasa un poco", widest > card.width() + 2f);
        assertTrue("sin salirse de la pantalla", widest < WIDTH);
        assertTrue("deja la cámara a la vista: " + card, card.top > HOLE.bottom + 10);
        assertTrue("cabe en su ventana", card.bottom + 80 < height());
        assertEquals("la isla está dentro de la cámara", 0f, glide("grown"), 0f);

        island.setOpen(false);
        run(300);
        assertEquals("se cierra más rápido de lo que se abre", 0f, glide("open"), 0f);
        assertTrue("y la isla ya vuelve a salir", glide("grown") > 0.5f);
        run(1500);
        assertEquals(1f, glide("grown"), 0f);
        assertEquals("todo quieto", 0f, glide("flare"), 0f);
        assertEquals("y nítido", 0f, glide("haze"), 0f);
    }

    @Test
    public void nextSong_flipsTheCover() {
        show(music(true));
        island.setOpen(true);
        run(1500);
        island.setItems(List.of(Happening.music("musica", new Track("Otra", "Los Ejemplos",
                SurfaceTest.art(1), true, 0, SystemClock.elapsedRealtime(), 1f, 200_000, true),
                null)));
        run(200);
        assertTrue(glide("flip") > 360f);
        run(1500);
        assertEquals("acaba de frente", 0f, glide("flip"), 0f);
        assertTrue("sigue abierta", island.isOpen());
    }

    @Test
    public void swipeUpOrOutsideClosesIt() {
        show(music(true));
        tap(540, 86);
        assertTrue(touchable.contains(100, 300));
        assertFalse("la barra de estado sigue atendiendo", touchable.contains(100, 86));
        PlayerTest.felt(island);

        drag(300, 330, 130);
        assertEquals(HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE, PlayerTest.felt(island));
        assertFalse(island.isOpen());
        assertEquals(0f, glide("open"), 0.001f);

        tap(540, 86);
        drag(300, 300, 360);
        assertTrue("hacia abajo no se cierra", island.isOpen());
        touch(MotionEvent.ACTION_OUTSIDE, 0, 0);
        run(1500);
        assertFalse(island.isOpen());
        assertTrue(opened.isEmpty());
        assertTrue(pulled.isEmpty());
    }

    @Test
    public void pullingDownFromIt_stillOpensThePanel() {
        show(music(true));
        drag(540, 86, 600);
        assertFalse(island.isOpen());
        assertTrue(opened.isEmpty());
        assertEquals("el gesto llega entero", MotionEvent.ACTION_DOWN, (int) pulled.get(0));
        assertEquals(MotionEvent.ACTION_UP, (int) pulled.get(pulled.size() - 1));
        assertTrue(pulled.size() > 5);
    }

    @Test
    public void openCardHasWorkingButtons() {
        show(call());
        tap(540, 86);
        ArrayList<View> found = new ArrayList<>();
        island.findViewsWithText(found, "Colgar", View.FIND_VIEWS_WITH_TEXT);
        found.get(0).performClick();
        assertEquals(1, deeds.size());

        show(music(true));
        assertFalse("al cambiar de una a otra se cierra", island.isOpen());
        tap(540, 86);
        found.clear();
        island.findViewsWithText(found, "Pause",
                View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
        found.get(0).performClick();
        assertEquals(List.of(PillView.Action.PLAY_PAUSE), actions);
    }

    @Test
    public void aNotificationFallsByItself_andTheMusicComesBack() {
        show(music(true));
        int before = width;
        island.setItems(List.of(note("a", "¿Vienes?"), music(true)));
        run(4 * FRAME_MS);
        assertTrue("sin tocar nada", island.isOpen());
        assertTrue("cae de la cámara", glide("drop") > 0f);
        run(1500);
        assertEquals("la barra de estado no se mueve", before, width);
        assertEquals(0f, glide("grown"), 0f);
        assertTrue(find("¿Vienes?").isShown());
        touch(MotionEvent.ACTION_OUTSIDE, 0, 0);
        run(500);
        assertTrue("se puede seguir usando el móvil", island.isOpen());

        island.setItems(List.of(note("a", "¿Vienes?"), music(true)));
        island.setItems(List.of(note("a", "¿O no?"), music(true)));
        run(500);
        assertTrue(island.isOpen());
        assertTrue("se pone al día", find("¿O no?").isShown());

        island.setItems(List.of(music(true)));
        run(1500);
        assertFalse(island.isOpen());
        assertEquals("vuelve la música", 1f, glide("grown"), 0f);
        assertTrue(handle().getContentDescription().toString().startsWith("Una canción"));

        show(note("a", "Otra vez"), music(true));
        assertTrue("una nueva vuelve a caer", island.isOpen());
        assertTrue(dismissed.isEmpty());
        drag(300, 330, 130);
        assertFalse(island.isOpen());
        assertEquals("subirla la quita", 1, dismissed.size());
        assertTrue(opened.isEmpty());
    }

    @Test
    public void tappingTheNotificationOpensIt() {
        show(note("a", "Hola"));
        tap(300, 230);
        assertEquals("a", opened.get(0).key());
        assertFalse(island.isOpen());
    }

    @Test
    public void aCallStays_evenPutAside() {
        show(ringing());
        assertTrue(island.isOpen());
        drag(300, 330, 130);
        assertFalse(island.isOpen());
        assertTrue("recogerla no la rechaza", dismissed.isEmpty() && deeds.isEmpty());
        assertEquals("sigue en la isla", 1f, glide("grown"), 0f);
        show(ringing());
        assertFalse("y no vuelve a caer", island.isOpen());
        tap(540, 86);
        find("Contestar").performClick();
        assertTrue(deeds.get(0).starts());
    }

    @Test
    public void repliesWithoutLeaving() {
        show(note("a", "¿Vienes?"));
        assertFalse(island.isBusy());
        find("Responder").performClick();
        assertTrue(island.isWriting() && island.isBusy());
        assertEquals(List.of(true), writing);
        assertNull("los botones dejan sitio", find("Marcar como leído"));
        EditText field = ReflectionHelpers.getField(island, "field");
        assertTrue(field.isShown());
        assertEquals("Mensaje", field.getHint().toString());
        find("Send").performClick();
        assertTrue("vacía no se manda", replies.isEmpty());
        field.setText(" Ya voy ");
        island.setItems(List.of(note("a", "¿Vienes ya?")));
        assertEquals("un mensaje nuevo no borra lo escrito", " Ya voy ", field.getText().toString());
        assertNull(find("Marcar como leído"));
        find("Send").performClick();
        assertEquals(List.of("a: Ya voy"), replies);
        assertEquals("devuelve el teclado", List.of(true, false), writing);
        assertFalse(island.isWriting());

        find("Responder").performClick();
        island.setItems(List.of());
        assertFalse("si se va, se deja de escribir", island.isWriting());
        assertFalse("ni se oscurece al recuperar el foco", island.getDefaultFocusHighlightEnabled());
    }

    @Test
    public void torchLevelFollowsTheFinger() {
        show(torch(0.5f));
        assertFalse("no cae sola", island.isOpen());
        tap(540, 86);
        LevelBar bar = ReflectionHelpers.getField(island, "level");
        assertTrue(bar.isShown());
        float y = bar.getTop() + ((View) bar.getParent()).getTop() + bar.getHeight() / 2f;
        drag(400, y, y);
        assertTrue("sin moverlo no cambia", levels.isEmpty());
        touch(MotionEvent.ACTION_DOWN, 400, y);
        touch(MotionEvent.ACTION_MOVE, 600, y);
        assertTrue("" + levels, levels.get(0) > 0.6f && levels.get(0) < 0.8f);
        touch(MotionEvent.ACTION_MOVE, -2000, y - 400);
        assertTrue("nunca se apaga arrastrando", levels.get(levels.size() - 1) > 0f);
        touch(MotionEvent.ACTION_UP, -2000, y - 400);
        run(500);
        assertTrue("ni se cierra", island.isOpen());
        assertFalse(island.isBusy());
        show(torch(-1f));
        assertFalse("sin niveles no hay barra", bar.isShown());
    }

    @Test
    public void aNoticeIsReadInTheIsland() {
        show(music(true));
        Happening bell = Happening.notice("Ringer", "Vibrate", icon(Color.WHITE), 0xFFFFFFFF);
        island.setItems(List.of(bell, music(true)));
        run(3 * FRAME_MS);
        assertNotEquals("el icono se menea", 0f, glide("shake"), 0f);
        run(1500);
        assertEquals(0f, glide("shake"), 0f);
        assertFalse(island.isOpen());
        assertEquals("Ringer, Vibrate", handle().getContentDescription());
    }

    @Test
    public void withoutAnimations_nothingMoves() {
        animations(0f);
        island.setItems(List.of(timer(272_000), music(true)));
        run(FRAME_MS);
        assertEquals("ya está fuera", 1f, glide("grown"), 0f);
        assertEquals("y la segunda, separada", 1f, glide("apart"), 0f);
        assertEquals(0f, glide("recoil"), 0f);
        swipe(-140);
        assertEquals("cambia sin esperar", "Una", told());
        assertEquals(1f, glide("apart"), 0f);
        assertEquals(0f, glide("tug"), 0f);
        run(500);
        int before = drawn;
        run(900);
        assertEquals("el ecualizador está quieto", before, drawn);
        island.setOpen(true);
        assertEquals("la tarjeta sale entera", 1f, glide("open"), 0f);
        assertEquals(1f, glide("drop"), 0f);
        island.setOpen(false);
        assertEquals(0f, glide("open"), 0f);
        show(recording());
        before = drawn;
        run(900);
        assertTrue("el punto de grabar no late", drawn - before <= 1);
        show();
        assertEquals(View.GONE, island.getVisibility());
    }

    @Test
    public void talkBackReadsAndDrivesIt() {
        show(timer(272_000), music(true));
        assertFalse("ocupa mucho más de lo que se ve", island.isImportantForAccessibility());
        AccessibilityNodeInfo node = node(handle());
        assertEquals("android.widget.Button", node.getClassName());
        assertEquals("Show more", told(node, AccessibilityNodeInfo.ACTION_CLICK));
        String before = node.getContentDescription().toString();
        run(3000);
        assertNotEquals("lee la hora de ahora", before, node(handle()).getContentDescription().toString());
        assertEquals("Open the app", told(node, AccessibilityNodeInfo.ACTION_LONG_CLICK));
        RectF seen = shape();
        assertEquals("está donde la isla", seen.left, handle().getLeft(), 2f);
        assertEquals(seen.right, handle().getRight(), 2f);
        assertEquals(seen.bottom, handle().getBottom(), 2f);

        int next = 0x7e000001;
        assertEquals("Switch to Una canción de nombre muy largo", told(node, next));
        assertTrue(handle().performAccessibilityAction(next, null));
        run(1500);
        assertEquals("Una", told());

        assertTrue(handle().performAccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK, null));
        run(1500);
        assertTrue(island.isOpen());
        node = node(handle());
        assertEquals("Open the app", told(node, AccessibilityNodeInfo.ACTION_CLICK));
        assertEquals("Close", told(node, AccessibilityNodeInfo.ACTION_COLLAPSE));
        assertNull("abierta no se cambia", told(node, next));
        assertTrue("va encima del título", handle().getTop() > HOLE.bottom);
        assertEquals("Pause", ReflectionHelpers.<View>getField(island, "play").getContentDescription());
        tap(HOLE.centerX(), handle().getTop() + 40);
        assertEquals("no le quita los toques a la tarjeta", 1, opened.size());

        island.setOpen(true);
        run(1500);
        handle().performAccessibilityAction(AccessibilityNodeInfo.ACTION_COLLAPSE, null);
        run(1500);
        assertFalse(island.isOpen());

        show(note("a", "¿Vienes?"));
        island.onRequestSendAccessibilityEvent(handle(), // Sin TalkBack, Android no lo manda.
                AccessibilityEvent.obtain(AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED));
        assertTrue("mientras la lee no se la quita", island.isBusy());
        handle().performAccessibilityAction(AccessibilityNodeInfo.ACTION_DISMISS, null);
        assertEquals(1, dismissed.size());
        assertFalse(island.isBusy());
    }

    @Test
    public void talkBackMovesTheTorch() {
        show(torch(0.5f));
        island.setOpen(true);
        run(1500);
        View bar = ReflectionHelpers.getField(island, "level");
        AccessibilityNodeInfo node = node(bar);
        assertEquals("android.widget.SeekBar", node.getClassName());
        assertEquals(50f, node.getRangeInfo().getCurrent(), 0.1f);
        assertEquals("50%", node.getStateDescription());
        assertNull("no hay ninguna app detrás",
                told(node(handle()), AccessibilityNodeInfo.ACTION_LONG_CLICK));
        assertTrue(bar.performAccessibilityAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD, null));
        assertEquals(0.55f, levels.get(levels.size() - 1), 0.001f);
        for (int i = 0; i < 30; i++) {
            bar.performAccessibilityAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD, null);
        }
        assertEquals("nunca se apaga del todo", 0.02f, levels.get(levels.size() - 1), 0.001f);
    }

    /** Con la letra del sistema al doble, para revisarlo a ojo en app/build/previews. */
    @Test
    public void largeText_fits() throws Exception {
        RuntimeEnvironment.setFontScale(2f);
        setUp();
        Happening[] states = {timer(4_000_000), music(true), note("b", "¿Al final quedamos a las nueve en "
                + "la puerta del cine o prefieres que pase yo a buscarte un poco antes?"), ringing(),
                torch(0.6f), download(1f),
                Happening.notice("Headphones", "Disconnected", icon(Color.WHITE), 0xFF5AA9FF), call()};
        int tall = height();
        Bitmap sheet = Bitmap.createBitmap(2 * WIDTH, states.length * tall, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(sheet);
        canvas.drawColor(0xFFE9E4DC);
        Paint black = new Paint(Paint.ANTI_ALIAS_FLAG);
        for (int i = 0; i < states.length; i++) {
            for (int side = 0; side < 2; side++) {
                show();
                show(states[i]);
                island.setOpen(side == 1);
                run(1500);
                canvas.drawOval(side * WIDTH + HOLE.left, i * tall + HOLE.top, side * WIDTH + HOLE.right,
                        i * tall + HOLE.bottom, black);
                canvas.drawBitmap(draw(), side * WIDTH, i * tall, null);
                if (side == 0 && states[i].kind() != Kind.NOTE) {
                    RectF compact = shape();
                    assertTrue(states[i].kind() + " deja sitio a la hora: " + compact,
                            compact.left > 0.12f * WIDTH && compact.right < 0.88f * WIDTH);
                } else {
                    assertTrue(states[i].kind() + " cabe en su ventana", shape().bottom < tall);
                }
            }
            View names = ReflectionHelpers.getField(island, "names");
            View title = ReflectionHelpers.getField(island, "title");
            assertTrue(states[i].kind() + ": queda sitio para el título: " + title.getWidth(),
                    title.getWidth() > 0.3f * names.getWidth());
        }
        SurfaceTest.save(sheet, "island_large_text");
    }

    /** Lo que se va a ver en el móvil, para revisarlo a ojo en app/build/previews. */
    @Test
    public void renderArrivals() throws Exception {
        Happening off = Happening.notice("Do Not Disturb", "Off", icon(Color.WHITE), 0xFFB4B4BA);
        String talk = "¿Al final quedamos a las nueve en la puerta del cine o prefieres que pase yo "
                + "a buscarte un poco antes? Dímelo con tiempo, que tengo que aparcar.";
        Runnable[] states = {() -> show(note("a", "¿Vienes?")), () -> show(note("b", talk)),
                () -> {
                    show(note("c", "¿Vienes?"));
                    find("Responder").performClick();
                    ReflectionHelpers.<EditText>getField(island, "field").setText("Ya voy");
                },
                () -> show(ringing()), () -> {
                    show(ringing());
                    island.setOpen(false);
                },
                () -> show(torch(0.6f)), () -> {
                    show(torch(0.6f));
                    island.setOpen(true);
                },
                () -> show(Happening.notice("Ringer", "Vibrate", icon(Color.WHITE), 0xFFFFFFFF),
                        music(true)),
                () -> show(Happening.notice("Headphones", "Connected", icon(Color.WHITE), 0xFF5AA9FF)),
                () -> show(off)};
        int tall = height();
        Bitmap sheet = Bitmap.createBitmap(
                2 * WIDTH, (states.length + 1) / 2 * tall, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(sheet);
        Bitmap wallpaper = Bitmap.createScaledBitmap(SurfaceTest.wallpaper(0), WIDTH, tall, true);
        Paint black = new Paint(Paint.ANTI_ALIAS_FLAG);
        for (int i = 0; i < states.length; i++) {
            show();
            states[i].run();
            run(1500);
            float x = i % 2 * WIDTH;
            float y = i / 2 * tall;
            canvas.drawBitmap(wallpaper, x, y, null);
            canvas.drawOval(x + HOLE.left, y + HOLE.top, x + HOLE.right, y + HOLE.bottom, black);
            canvas.drawBitmap(draw(), x, y, null);
        }
        SurfaceTest.save(sheet, "island_arrivals");
    }

    /** Lo que se va a ver en el móvil, para revisarlo a ojo en app/build/previews. */
    /** La isla con cada estilo listo, y la segunda separándose con el borde de color. */
    @Test
    public void renderLooks() throws Exception {
        int looks = Prefs.LOOKS.size();
        int tall = height();
        Bitmap sheet = Bitmap.createBitmap(2 * WIDTH, looks * tall, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(sheet);
        canvas.drawColor(0xFF4A5A6A);
        Paint black = new Paint(Paint.ANTI_ALIAS_FLAG);
        var prefs = activity.getSharedPreferences("aspectos", 0);
        for (int row = 0; row < looks; row++) {
            var edit = prefs.edit();
            Prefs.LOOKS.get(row).put(edit);
            edit.commit();
            island.setSettings(Prefs.toBundle(prefs));
            for (int side = 0; side < 2; side++) {
                show(timer(272_000), music(true));
                if (side == 1) show(music(true));
                island.setOpen(side == 1);
                run(1500);
                canvas.drawOval(side * WIDTH + HOLE.left, row * tall + HOLE.top,
                        side * WIDTH + HOLE.right, row * tall + HOLE.bottom, black);
                canvas.drawBitmap(draw(), side * WIDTH, row * tall, null);
                island.setOpen(false);
                run(1500);
            }
        }
        SurfaceTest.save(sheet, "island_looks");

        set(Prefs.OUTLINE, 1);
        show(music(true));
        int strip = Math.round(HOLE.bottom + 50);
        Bitmap path = Bitmap.createBitmap(WIDTH, 12 * strip, Bitmap.Config.ARGB_8888);
        canvas = new Canvas(path);
        canvas.drawColor(0xFF4A5A6A);
        island.setItems(List.of(timer(272_000), music(true)));
        for (int i = 0; i < 12; i++) {
            run(3 * FRAME_MS);
            canvas.save();
            canvas.clipRect(0, i * strip, WIDTH, (i + 1) * strip);
            canvas.drawBitmap(draw(), 0, i * strip, null);
            canvas.restore();
        }
        SurfaceTest.save(path, "island_outline");
    }

    /** Buscando, y las dos formas de acabar, fotograma a fotograma. */
    @Test
    public void renderFace() throws Exception {
        int steps = 14;
        int strip = Math.round(HOLE.bottom + 24);
        Paint black = new Paint(Paint.ANTI_ALIAS_FLAG);
        Bitmap sheet = Bitmap.createBitmap(WIDTH, steps * strip, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(sheet);
        canvas.drawBitmap(SurfaceTest.wallpaper(0), null, new RectF(0, 0, WIDTH, steps * strip), null);
        for (int end = 0; end < 2; end++) {
            show();
            island.setItems(List.of(Happening.face(Happening.Look.LOOKING)));
            for (int i = 0; i < steps; i++) {
                if (i == 7) {
                    island.setItems(List.of(Happening.face(end == 0 ? Happening.Look.KNOWN
                            : Happening.Look.UNKNOWN)));
                }
                run(i < 7 ? 144 : 5 * FRAME_MS);
                canvas.save();
                canvas.translate((end == 0 ? -1 : 1) * WIDTH / 4f, i * strip);
                canvas.drawOval(HOLE, black);
                canvas.clipRect(0, 0, WIDTH, strip);
                canvas.drawBitmap(draw(), 0, 0, null);
                canvas.restore();
            }
        }
        SurfaceTest.save(sheet, "island_face");
    }

    @Test
    public void renderStates() throws Exception {
        Happening[][] states = {{music(true)}, {timer(272_000), music(true)}, {call()},
                {recording(), timer(4_000_000)}, {download(0.63f)},
                {Happening.charging(0.83f, "Battery at 83%")}};
        int rows = states.length;
        int tall = height();
        Bitmap sheet = Bitmap.createBitmap(2 * WIDTH, rows * tall, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(sheet);
        Bitmap wallpaper = Bitmap.createScaledBitmap(
                SurfaceTest.wallpaper(0), WIDTH, tall, true);
        Paint black = new Paint(Paint.ANTI_ALIAS_FLAG);
        for (int row = 0; row < rows; row++) {
            for (int side = 0; side < 2; side++) {
                show(states[row]);
                if (side == 1) island.setOpen(true);
                run(1500);
                float x = side * WIDTH;
                float y = row * tall;
                canvas.drawBitmap(wallpaper, x, y, null);
                canvas.drawOval(x + HOLE.left, y + HOLE.top, x + HOLE.right, y + HOLE.bottom, black);
                canvas.drawBitmap(draw(), x, y, null);
                island.setOpen(false);
                run(1500);
            }
        }
        SurfaceTest.save(sheet, "island_states");

        // El camino de la barra de estado a la tarjeta, y vuelta.
        show(timer(272_000), music(true));
        int steps = 9;
        Bitmap path = Bitmap.createBitmap(2 * WIDTH, steps * tall, Bitmap.Config.ARGB_8888);
        canvas = new Canvas(path);
        canvas.drawColor(0xFFE9E4DC);
        for (int way = 0; way < 2; way++) {
            island.setOpen(way == 0);
            for (int i = 0; i < steps; i++) {
                run((i < 5 ? 2 : 4) * FRAME_MS);
                float y = i * tall;
                canvas.drawOval(way * WIDTH + HOLE.left, y + HOLE.top, way * WIDTH + HOLE.right,
                        y + HOLE.bottom, black);
                canvas.drawBitmap(draw(), way * WIDTH, y, null);
            }
        }
        SurfaceTest.save(path, "island_opening");

        // Deslizar hacia la izquierda, fotograma a fotograma.
        island.setOpen(false);
        run(1500);
        int strip = Math.round(HOLE.bottom + 50);
        Bitmap swipe = Bitmap.createBitmap(WIDTH, 16 * strip, Bitmap.Config.ARGB_8888);
        canvas = new Canvas(swipe);
        canvas.drawColor(0xFFE9E4DC);
        swipe(-140);
        for (int i = 0; i < 16; i++) {
            canvas.save();
            canvas.clipRect(0, i * strip, WIDTH, (i + 1) * strip);
            canvas.drawOval(HOLE.left, i * strip + HOLE.top, HOLE.right, i * strip + HOLE.bottom, black);
            canvas.drawBitmap(draw(), 0, i * strip, null);
            canvas.restore();
            run(3 * FRAME_MS);
        }
        SurfaceTest.save(swipe, "island_swipe");
    }
}
