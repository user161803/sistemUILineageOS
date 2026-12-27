package dev.sysuitweaks;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.WallpaperManager;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Rect;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSession;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.Bundle;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.constraintlayout.widget.ConstraintLayout;
import androidx.constraintlayout.widget.ConstraintSet;

import com.android.systemui.keyguard.KeyguardIndicationRotateTextViewController;
import com.android.systemui.media.controls.domain.pipeline.MediaDataManager;
import com.android.systemui.media.controls.ui.controller.KeyguardMediaController;
import com.android.systemui.media.controls.ui.controller.MediaHierarchyManager;
import com.android.systemui.shade.NotificationPanelViewController;
import com.android.systemui.shade.NotificationShadeWindowView;

import org.json.JSONObject;
import org.junit.Before;
import android.view.accessibility.AccessibilityNodeInfo;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowChoreographer;
import org.robolectric.shadows.ShadowContentProvider;
import org.robolectric.util.ReflectionHelpers;

import java.io.File;
import java.io.FileOutputStream;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;
import dev.sysuitweaks.hook.Main;
import dev.sysuitweaks.pill.Glide;
import dev.sysuitweaks.pill.Linger;
import dev.sysuitweaks.pill.MainColor;
import dev.sysuitweaks.pill.PillView;
import dev.sysuitweaks.pill.PlayerCard;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "w411dp-h891dp-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class PillTest {
    /** En el rango de los ids de una app, que no chocan con View.generateViewId(). */
    private static final int ROOT = 0x7f000001;
    private static final int START = 0x7f000002;
    private static final int END = 0x7f000003;
    private static final int INDICATION = 0x7f000004;
    private static final int FINGERPRINT = 0x7f000005;
    private static final int SHARED = 0x7f000006;
    private static final Map<String, Integer> IDS = Map.of("keyguard_root_view", ROOT,
            "start_button", START, "end_button", END, "keyguard_indication_area", INDICATION,
            "device_entry_icon_view", FINGERPRINT, "shared_notification_container", SHARED);

    private Activity activity;
    private NotificationShadeWindowView window;
    private ConstraintLayout root;
    private View start;
    private View end;
    private View fingerprint;
    private TextView indication;
    private KeyguardMediaController media;
    private MediaController player;
    /** Lo que se le ha preguntado a internet, y la letra de cada título. */
    private final List<String> asked = Collections.synchronizedList(new ArrayList<>());
    private final Map<String, String> songs = new ConcurrentHashMap<>();

    @Before
    public void setUp() {
        LyricsSource.web = url -> {
            Uri uri = Uri.parse(url);
            String title = uri.getQueryParameter("track_name");
            if (!asked.contains(title)) asked.add(title);
            String lrc = songs.get(title);
            if (uri.getPath().endsWith("/search")) return "[]";
            return lrc == null ? null : "{\"syncedLyrics\":" + JSONObject.quote(lrc) + "}";
        };
        ShadowChoreographer.setPaused(true);
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16));
        XposedBridge.reset();
        XC_LoadPackage.LoadPackageParam lpp = new XC_LoadPackage.LoadPackageParam();
        lpp.packageName = lpp.processName = "com.android.systemui";
        lpp.classLoader = getClass().getClassLoader();
        new Main().handleLoadPackage(lpp);

        activity = Robolectric.buildActivity(Activity.class).setup().get();
        ShadowContentProvider app = Shadow.extract(activity.getContentResolver()
                .acquireContentProviderClient(SettingsProvider.URI).getLocalContentProvider());
        app.setCallingPackage(lpp.packageName);
        Context context = new SystemUiContext(activity);
        window = new NotificationShadeWindowView(context);
        window.setBackgroundColor(0xFF1F6F68);
        root = new ConstraintLayout(context);
        root.setId(ROOT);
        start = shortcut(context, START);
        end = shortcut(context, END);
        indication = new TextView(context);
        indication.setId(INDICATION);
        indication.setText("Cargando");
        root.addView(indication);
        fingerprint = shortcut(context, FINGERPRINT);
        FrameLayout shared = new FrameLayout(context);
        shared.setId(SHARED);
        constrain();
        window.addView(root);
        window.addView(shared);
        window.addView(new View(context)); // El PIN y lo demás van por delante.
        activity.setContentView(window);
        idle(50);
        media = new KeyguardMediaController();
        media.refreshMediaPosition("");
    }

    @Test
    public void offByDefault() {
        play("Canción", "Artista", PlaybackState.STATE_PLAYING);
        idle(400);
        assertNull(pill());
        assertTrue(media.visible);
        assertEquals(2, new MediaHierarchyManager().calculateLocation());
        assertNoErrors();
    }

    @Test
    public void sitsCenteredBetweenShortcutsAndReplacesPlayer() throws Exception {
        set(e -> e.putInt(Prefs.PILL_ENABLED.key(), 1));
        idle(50);
        assertEquals("sin música no se ve", View.GONE, pill().getVisibility());
        assertNull(indication.getClipBounds());

        play("Canción", "Artista", PlaybackState.STATE_PLAYING);
        idle(400);
        frame();
        PillView pill = pill();
        assertEquals("Canción · Artista", pill.getContentDescription());
        assertEquals(1f, pill.getTransitionAlpha(), 0f);
        assertTrue(pill.getLeft() >= start.getRight());
        assertTrue(pill.getRight() <= end.getLeft());
        assertEquals(root.getWidth() / 2f, (pill.getLeft() + pill.getRight()) / 2f, 1f);
        assertEquals((start.getTop() + start.getBottom()) / 2f,
                (pill.getTop() + pill.getBottom()) / 2f, 1f);
        assertNotNull("el texto de indicaciones no debe solaparse", indication.getClipBounds());
        save("pill_short", 120);

        MediaHierarchyManager hierarchy = new MediaHierarchyManager();
        media.refreshMediaPosition("");
        assertFalse(media.visible);
        assertTrue("el ajuste de SystemUI debe quedar como estaba",
                media.allowMediaPlayerOnLockScreen);
        assertEquals("donde ya estaba al bloquear", 1, hierarchy.calculateLocation());
        hierarchy.qsExpansion = 0.01f;
        assertEquals("se muda antes de que se vean", 0, hierarchy.calculateLocation());
        assertFalse("sin cruzar la pantalla", hierarchy.shouldAnimateTransition(0, 1));
        hierarchy.statusbarState = 0;
        assertTrue("fuera del bloqueo, como siempre", hierarchy.shouldAnimateTransition(0, 1));

        play("Una canción con un título larguísimo que no cabe", "Artista",
                PlaybackState.STATE_PLAYING);
        idle(400);
        frame();
        assertTrue(pill.getLeft() >= start.getRight());
        assertTrue(pill.getRight() <= end.getLeft());
        save("pill_long", 120);

        // SystemUI reaplica sus restricciones cada poco: la píldora debe seguir en su sitio.
        int top = pill.getTop();
        constrain();
        ConstraintSet copy = new ConstraintSet();
        copy.clone(root);
        copy.applyTo(root);
        idle(50);
        assertEquals(top, pill.getTop());

        set(e -> e.putInt(Prefs.PILL_WIDTH.key(), 40).putInt(Prefs.PILL_HEIGHT.key(), 28));
        idle(50);
        frame();
        idle(50);
        assertTrue(pill.getWidth() <= 0.4f * (end.getLeft() - start.getRight()));
        assertEquals(pill.heightPx(), pill.getHeight());

        set(e -> e.putInt(Prefs.PILL_ENABLED.key(), 0));
        idle(50);
        assertNull(pill());
        assertNull(indication.getClipBounds());
        media.refreshMediaPosition("");
        assertTrue(media.visible);
        assertNoErrors();
    }

    @Test
    public void musicShrinksClockOnlyIfPlayerIsShown() {
        MediaDataManager music = new MediaDataManager() {
            @Override
            public boolean hasActiveMedia() {
                return true;
            }

            @Override
            public boolean hasAnyMedia() {
                return true;
            }
        };
        NotificationPanelViewController panel = new NotificationPanelViewController(music);
        assertTrue("sin píldora, como siempre", panel.usesSmallClock());
        set(e -> e.putInt(Prefs.PILL_ENABLED.key(), 1));
        assertFalse(panel.usesSmallClock());
        assertTrue("lo demás no cambia", panel.hasAnyMedia());
        panel.hasNotifications = true;
        assertTrue("con notificaciones sí se encoge", panel.usesSmallClock());
        panel.hasNotifications = false;
        set(e -> e.putInt(Prefs.PILL_HIDE_PLAYER.key(), 0));
        assertTrue("con el reproductor a la vista también", panel.usesSmallClock());
        assertNoErrors();
    }

    @Test
    public void longPressOpensFullPlayer_tapPauses() throws Exception {
        set(e -> e.putInt(Prefs.PILL_ENABLED.key(), 1));
        play("Canción", "Artista", PlaybackState.STATE_PLAYING);
        idle(400);
        frame();
        PlayerCard card = card();
        PillView pill = pill();
        assertTrue("delante de las notificaciones", window.indexOfChild(card)
                > window.indexOfChild(window.findViewById(SHARED)));
        assertTrue("detrás del PIN", window.indexOfChild(card) < window.getChildCount() - 1);

        tap(pill.getLeft() + dp(20), centerY(pill));
        tap(pill.getRight() - dp(30), centerY(pill));
        assertEquals("tocarla no lo abre", View.GONE, card.getVisibility());

        // A medio camino: ni en el sitio de la píldora ni abierto del todo.
        assertTrue(pill.performLongClick());
        for (int i = 0; i < 4; i++) {
            idle(32);
            frame();
            save("player_opening_" + i, 891);
            assertTrue("la carátula se ve en el fotograma " + i, hasLightPixels(card));
        }
        settle();
        assertEquals(1f, card.getAlpha(), 0f);
        assertEquals("ocupa toda la pantalla", window.getWidth(), card.getWidth());
        assertEquals(window.getHeight(), card.getHeight());
        assertEquals("la píldora deja paso", 0f, pill.getTransitionAlpha(), 0f);
        assertEquals("los atajos no se transparentan", 0f, start.getTransitionAlpha(), 0f);
        assertEquals(0f, window.findViewById(SHARED).getTransitionAlpha(), 0f);
        assertEquals("se puede desbloquear", 1f, fingerprint.getTransitionAlpha(), 0f);
        for (int i = 0; i < card.getChildCount(); i++) {
            View child = card.getChildAt(i);
            if (child == lyrics()) continue;
            assertTrue("no tapa la huella", child.getBottom() <= fingerprint.getTop());
            assertTrue(child.getHeight() > 0);
        }
        save("player", 891);

        // Quieto no recoloca la ventana, y se sigue refrescando aun en pausa: ver Backdrop.
        int[] count = {0, 0};
        card.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> count[0]++);
        idle(1200);
        assertEquals("se recoloca sin motivo", 0, count[0]);
        change(PlaybackState.STATE_PAUSED);
        ReflectionHelpers.<TextView>getField(card, "elapsed").addTextChangedListener(
                new TextWatcher() {
                    @Override
                    public void beforeTextChanged(CharSequence s, int a, int b, int c) {}

                    @Override
                    public void onTextChanged(CharSequence s, int a, int b, int c) {
                        count[1]++;
                    }

                    @Override
                    public void afterTextChanged(Editable s) {}
                });
        idle(1200);
        assertTrue("en pausa no se refresca", count[1] >= 2);
        change(PlaybackState.STATE_PLAYING);

        // Un arrastre corto lo devuelve; uno largo lo cierra.
        drag(300, 300 + dp(60), 40);
        assertEquals(View.VISIBLE, card.getVisibility());
        assertEquals(1f, card.getAlpha(), 0f);
        drag(300, 300 + dp(420), 40);
        assertEquals(View.GONE, card.getVisibility());
        assertEquals(1f, pill.getTransitionAlpha(), 0f);
        assertEquals(1f, start.getTransitionAlpha(), 0f);

        openPlayer();
        tap(window.getWidth() / 2f, dp(200));
        assertEquals("tocar la carátula lo cierra", View.GONE, card.getVisibility());

        // Al apagar la pantalla o pedir el PIN no debe quedarse abierto.
        openPlayer();
        start.setAlpha(0f);
        end.setAlpha(0f);
        frame();
        assertEquals(View.GONE, card.getVisibility());
        start.setAlpha(1f);
        end.setAlpha(1f);
        frame();
        frame();
        assertEquals(1f, start.getTransitionAlpha(), 0f);

        openPlayer();
        set(e -> e.putInt(Prefs.PILL_ENABLED.key(), 0));
        assertNull("quitarla abierta también quita el reproductor", card());
        assertEquals(1f, start.getTransitionAlpha(), 0f);
        assertNoErrors();
    }

    @Test
    public void playerFollowsTheFinger() throws Exception {
        set(e -> e.putInt(Prefs.PILL_ENABLED.key(), 1));
        play("Canción", "Artista", PlaybackState.STATE_PLAYING);
        idle(400);
        frame();
        PlayerCard card = card();
        PillView pill = pill();
        float x = pill.getX() + pill.getWidth() / 2f;
        float y = centerY(pill);

        // Tirar de la píldora lo abre a la vez que sube el dedo.
        touch(MotionEvent.ACTION_DOWN, x, y);
        pull(x, y, y - dp(300), 20);
        assertEquals(View.VISIBLE, card.getVisibility());
        float half = progress();
        assertTrue("va con el dedo: " + half, half > 0.25f && half < 0.45f);
        save("player_pulled", 891);
        pull(x, y - dp(300), y - dp(150), 10);
        assertTrue("también hacia atrás", progress() < half);
        pull(x, y - dp(150), y - dp(500), 20);
        touch(MotionEvent.ACTION_UP, x, y - dp(500));
        settle();
        assertEquals(1f, progress(), 0f);
        assertEquals(0f, pill.getTransitionAlpha(), 0f);

        // Abierto y quieto no puede pedir un fotograma detrás de otro.
        assertTrue("al moverse sí", window.invalidations > 0);
        window.invalidations = 0;
        for (int i = 0; i < 10; i++) frame();
        assertEquals("se redibuja sin parar", 0, window.invalidations);

        // Si se está cerrando, basta con tocarlo para pararlo.
        press(window.getWidth() / 2f, dp(200));
        idle(64);
        frame();
        float caught = progress();
        assertTrue("a medias: " + caught, caught > 0f && caught < 1f);
        touch(MotionEvent.ACTION_DOWN, dp(12), dp(400));
        idle(200);
        assertEquals("se queda donde se ha cogido", caught, progress(), 0f);
        pull(dp(12), dp(400), dp(60), 10);
        assertTrue(progress() > caught);
        touch(MotionEvent.ACTION_UP, dp(12), dp(60));
        settle();
        assertEquals(1f, progress(), 0f);

        // Lanzado hacia abajo se cierra aunque se haya movido poco, y la píldora lo acusa.
        fling(dp(12), dp(300), dp(380));
        float smallest = 1f;
        for (int i = 0; i < 50; i++) {
            idle(16);
            frame();
            smallest = Math.min(smallest, pill.getScaleX());
        }
        assertEquals(View.GONE, card.getVisibility());
        assertTrue("encoge un poco: " + smallest, smallest < 1f && smallest >= 0.92f);
        assertEquals("y vuelve", 1f, pill.getScaleX(), 0f);

        // Un tirón corto y rápido abre; sin el ajuste, no hace nada.
        fling(x, y, y - dp(80));
        settle();
        assertEquals(1f, progress(), 0f);
        tap(window.getWidth() / 2f, dp(200));
        settle();
        set(e -> e.putInt(Prefs.PILL_SWIPE.key(), 0));
        fling(x, y, y - dp(80));
        settle();
        assertEquals(View.GONE, card.getVisibility());
        assertNoErrors();
    }

    @Test
    public void swipingTheCoverChangesSong() {
        set(e -> e.putInt(Prefs.PILL_ENABLED.key(), 1));
        play("Canción", "Artista", PlaybackState.STATE_PLAYING);
        idle(400);
        frame();
        openPlayer();
        View cover = card().getChildAt(0);
        float rest = cover.getTranslationX();
        float x = window.getWidth() / 2f;
        List<PillView.Action> actions = actions();

        touch(MotionEvent.ACTION_DOWN, x, dp(250));
        for (int i = 1; i <= 10; i++) {
            idle(16);
            touch(MotionEvent.ACTION_MOVE, x - i * dp(6), dp(250));
        }
        frame();
        assertTrue("la carátula va con el dedo", cover.getTranslationX() < rest - dp(30));
        idle(200);
        touch(MotionEvent.ACTION_MOVE, x - dp(61), dp(250));
        idle(200);
        touch(MotionEvent.ACTION_UP, x - dp(61), dp(250));
        settle();
        assertEquals("poco y sin impulso, vuelve", rest, cover.getTranslationX(), 0.5f);
        assertEquals(List.of(), actions);

        sideways(x, x - dp(200));
        assertEquals(List.of(PillView.Action.NEXT), actions);
        idle(100);
        skipTo("Otra");
        settle();
        assertEquals("la siguiente ocupa su sitio", rest, cover.getTranslationX(), 0.5f);
        assertEquals(1f, cover.getAlpha(), 0f);

        // Si la app no cambia de canción, vuelve la misma.
        sideways(x, x + dp(200));
        assertEquals(List.of(PillView.Action.NEXT, PillView.Action.PREVIOUS), actions);
        idle(500);
        frame();
        assertTrue(cover.getAlpha() < 0.5f);
        idle(500);
        settle();
        assertEquals(rest, cover.getTranslationX(), 0.5f);
        assertEquals(View.VISIBLE, card().getVisibility());
        assertNoErrors();
    }

    /** Lo que se le va pidiendo a la app que suena. */
    private List<PillView.Action> actions() {
        List<PillView.Action> actions = new ArrayList<>();
        var real = (PlayerCard.Listener) XposedHelpers.getObjectField(card(), "listener");
        XposedHelpers.setObjectField(card(), "listener", new PlayerCard.Listener() {
            @Override
            public void onAction(PillView.Action action) {
                actions.add(action);
                real.onAction(action);
            }

            @Override
            public void onSeek(long position) {
                real.onSeek(position);
            }

            @Override
            public void onClose() {
                real.onClose();
            }
        });
        return actions;
    }

    /** Sobre un fondo claro el texto blanco no se leería: hay que mirarlo, y volver a mirarlo. */
    @Test
    public void readsTheWallpaper_soTextIsReadable() throws Exception {
        wallpaper(Color.BLACK);
        set(e -> e.putInt(Prefs.PILL_ENABLED.key(), 1));
        play("Canción", "Artista", PlaybackState.STATE_PLAYING);
        idle(400);
        awaitWorker("SysuiTweaksWallpaper");
        frame();
        assertEquals("ya se lee: lo elegido", 0.35f, opacity(), 0.001f);

        wallpaper(Color.WHITE);
        set(e -> e.putInt(Prefs.PILL_ENABLED.key(), 0));
        set(e -> e.putInt(Prefs.PILL_ENABLED.key(), 1));
        idle(400);
        frame();
        awaitWorker("SysuiTweaksWallpaper");
        frame();
        float needed = opacity();
        assertTrue("hace falta tapar más: " + needed, needed > 0.5f && needed < 0.65f);
        window.invalidations = 0;
        for (int i = 0; i < 10; i++) frame();
        assertEquals("quieta no se redibuja", 0, window.invalidations);

        set(e -> e.putString(Prefs.PILL_MATERIAL.key(), "PLAIN"));
        frame();
        assertEquals("lisa, lo elegido y nada más", 0.35f, opacity(), 0.001f);
        assertNoErrors();
    }

    private float opacity() {
        return XposedHelpers.getFloatField(pill(), "opacity");
    }

    private void wallpaper(int color) throws Exception {
        Bitmap image = Bitmap.createBitmap(1296, 2909, Bitmap.Config.ARGB_8888);
        image.eraseColor(color);
        WallpaperManager.getInstance(activity).setBitmap(image);
    }

    private void sideways(float from, float to) {
        touch(MotionEvent.ACTION_DOWN, from, dp(250));
        for (int i = 1; i <= 8; i++) {
            idle(16);
            touch(MotionEvent.ACTION_MOVE, from + (to - from) * i / 8, dp(250));
        }
        touch(MotionEvent.ACTION_UP, to, dp(250));
    }

    private float progress() {
        Object sheet = XposedHelpers.getObjectField(card(), "drag");
        Object owner = XposedHelpers.getObjectField(sheet, "this$0");
        return ((Glide) XposedHelpers.getObjectField(owner, "progress")).get();
    }

    private long touchDown;

    private void touch(int action, float x, float y) {
        long now = SystemClock.uptimeMillis();
        if (action == MotionEvent.ACTION_DOWN) touchDown = now;
        MotionEvent event = MotionEvent.obtain(touchDown, now, action, x, y, 0);
        window.dispatchTouchEvent(event);
        event.recycle();
    }

    private void pull(float x, float fromY, float toY, int steps) {
        for (int i = 1; i <= steps; i++) {
            idle(16);
            touch(MotionEvent.ACTION_MOVE, x, fromY + (toY - fromY) * i / steps);
            frame();
        }
    }

    private void fling(float x, float fromY, float toY) {
        touch(MotionEvent.ACTION_DOWN, x, fromY);
        pull(x, fromY, toY, 4);
        touch(MotionEvent.ACTION_UP, x, toY);
    }

    /** Va por debajo de la huella, a su ritmo y sin preguntar por ella si no se está viendo. */
    @Test
    public void openPlayerFollowsLyrics() throws Exception {
        StringBuilder lrc = new StringBuilder();
        for (int s = 0; s < 200; s += 4) {
            lrc.append(String.format("[%02d:%02d.00]Esta es la línea del segundo %d\n",
                    s / 60, s % 60, s));
        }
        songs.put("Canción", lrc.toString());
        set(e -> e.putInt(Prefs.PILL_ENABLED.key(), 1));
        play("Canción", "Artista", PlaybackState.STATE_PLAYING);
        idle(400);
        frame();
        awaitLyrics();
        assertTrue("cerrado no busca nada", asked.isEmpty());

        openPlayer();
        awaitLyrics();
        settle();
        View lyrics = lyrics();
        assertEquals(1, asked.size());
        assertTrue("debajo de la huella", lyrics.getTop() >= fingerprint.getBottom());
        assertTrue(lyrics.getBottom() <= window.getHeight());
        assertTrue("caben varias líneas", lyrics.getHeight() > dp(120));
        long second = second(lyrics);
        assertTrue("va por el 80 y pico: " + second, second >= 80 && second <= 88);
        save("player_lyrics", 891);
        idle(4000);
        assertEquals("avanza sola", second + 4, second(lyrics));

        // Al saltar a otro punto o pausar, la app avisa del sitio nuevo.
        moveTo(PlaybackState.STATE_PAUSED, 20_000);
        assertEquals(20, second(lyrics));
        idle(9000);
        assertEquals("en pausa no avanza", 20, second(lyrics));

        set(e -> e.putInt(Prefs.PLAYER_LYRICS.key(), 0));
        assertEquals(View.GONE, lyrics.getVisibility());
        set(e -> e.putInt(Prefs.PLAYER_LYRICS.key(), 1).putInt(Prefs.PLAYER_LYRICS_SIZE.key(), 30));
        frame();
        settle();
        assertEquals(View.VISIBLE, lyrics.getVisibility());
        save("player_lyrics_large", 891);

        // Otra canción, que no la tiene.
        skipTo("Otra");
        frame();
        assertEquals("la anterior no se queda", 0, texts(lyrics));
        awaitLyrics();
        settle();
        assertEquals(0, texts(lyrics));
        int before = asked.size();
        skipTo("Canción");
        frame();
        assertTrue("ya la tenía", texts(lyrics) > 0);
        awaitLyrics();
        assertEquals(before, asked.size());
        assertNoErrors();
    }

    private View lyrics() {
        return (View) XposedHelpers.getObjectField(card(), "lyrics");
    }

    private static int texts(View lyrics) {
        return ((Object[]) XposedHelpers.getObjectField(lyrics, "texts")).length;
    }

    /** El de la línea que se está cantando. */
    private static long second(View lyrics) {
        String line = lyrics.getContentDescription().toString();
        return Long.parseLong(line.substring(line.lastIndexOf(' ') + 1));
    }

    /** La búsqueda va en otro hilo, con su propio reloj. */
    private void awaitLyrics() {
        awaitWorker("SysuiTweaksLyrics");
    }

    private void awaitWorker(String name) {
        for (Thread thread : Thread.getAllStackTraces().keySet()) {
            if (thread instanceof HandlerThread worker
                    && worker.getName().equals(name) && worker.isAlive()) {
                Shadows.shadowOf(worker.getLooper()).idleFor(Duration.ofMillis(400));
            }
        }
        await();
    }

    private void moveTo(int state, long position) {
        Shadows.shadowOf(player).setPlaybackState(new PlaybackState.Builder()
                .setState(state, position, 1f, SystemClock.elapsedRealtime()).build());
        for (var callback : Shadows.shadowOf(player).getCallbacks()) {
            callback.onPlaybackStateChanged(player.getPlaybackState());
        }
        idle(600);
    }

    /** La nota es blanca y el fondo, oscuro. Los textos aún no han aparecido. */
    private boolean hasLightPixels(View card) {
        Bitmap bitmap = Bitmap.createBitmap(
                card.getWidth(), card.getHeight(), Bitmap.Config.ARGB_8888);
        card.draw(new Canvas(bitmap));
        for (int y = 0; y < bitmap.getHeight(); y += 2) {
            for (int x = 0; x < bitmap.getWidth() / 2; x += 2) {
                if (Color.luminance(bitmap.getPixel(x, y)) > 0.8f) return true;
            }
        }
        return false;
    }

    private void openPlayer() {
        assertTrue(pill().performLongClick());
        settle();
        assertEquals(View.VISIBLE, card().getVisibility());
    }

    private void settle() {
        for (int i = 0; i < 4; i++) {
            idle(200);
            frame();
        }
    }

    /** Baja el dedo despacio, para que no cuente como impulso. */
    private void drag(float fromY, float toY, int steps) {
        float x = dp(12);
        long now = SystemClock.uptimeMillis();
        window.dispatchTouchEvent(
                MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, x, fromY, 0));
        for (int i = 1; i <= steps; i++) {
            float y = fromY + (toY - fromY) * i / steps;
            window.dispatchTouchEvent(
                    MotionEvent.obtain(now, now + 40L * i, MotionEvent.ACTION_MOVE, x, y, 0));
            frame();
        }
        window.dispatchTouchEvent(MotionEvent.obtain(
                now, now + 40L * steps + 400, MotionEvent.ACTION_UP, x, toY, 0));
        settle();
    }

    private static float centerY(View view) {
        return (view.getTop() + view.getBottom()) / 2f;
    }

    private void tap(float x, float y) {
        press(x, y);
        for (int i = 0; i < 3; i++) {
            idle(200);
            frame();
        }
    }

    private void press(float x, float y) {
        long now = SystemClock.uptimeMillis();
        window.dispatchTouchEvent(
                MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, x, y, 0));
        window.dispatchTouchEvent(
                MotionEvent.obtain(now, now + 20, MotionEvent.ACTION_UP, x, y, 0));
    }

    private PlayerCard card() {
        for (int i = 0; i < window.getChildCount(); i++) {
            if (window.getChildAt(i) instanceof PlayerCard card) return card;
        }
        return null;
    }

    @Test
    public void followsShortcutsAodAndWarnings() {
        set(e -> e.putInt(Prefs.PILL_ENABLED.key(), 1));
        play("Canción", "Artista", PlaybackState.STATE_PLAYING);
        idle(400);
        start.setAlpha(0.3f);
        end.setAlpha(0.3f);
        frame();
        assertEquals(0.3f, pill().getTransitionAlpha(), 0.01f);
        MotionEvent down = MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, 5, 5, 0);
        assertFalse("casi invisible no debe recibir toques", pill().dispatchTouchEvent(down));

        // En AOD los accesos rápidos desaparecen y vuelve el texto, salvo que se pida la píldora.
        start.setAlpha(0f);
        end.setAlpha(0f);
        media.statusBarStateController.mDozeAmount = 1f;
        frame();
        assertEquals(0f, pill().getTransitionAlpha(), 0f);
        assertNull(indication.getClipBounds());
        set(e -> e.putInt(Prefs.PILL_AOD.key(), 1));
        frame();
        assertEquals(1f, pill().getTransitionAlpha(), 0f);
        assertNotNull(indication.getClipBounds());

        media.statusBarStateController.mDozeAmount = 0f;
        start.setAlpha(1f);
        end.setAlpha(1f);
        frame();
        KeyguardIndicationRotateTextViewController texts =
                new KeyguardIndicationRotateTextViewController();
        texts.updateIndication(3, "Cargando", true);
        frame();
        idle(400);
        assertEquals(1f, pill().getTransitionAlpha(), 0f);
        texts.updateIndication(11, "Huella no reconocida", true);
        frame();
        idle(400);
        assertEquals(View.GONE, pill().getVisibility());
        assertNull(indication.getClipBounds());
        texts.updateIndication(11, null, true);
        frame();
        idle(400);
        frame();
        assertEquals(1f, pill().getTransitionAlpha(), 0f);
        assertNoErrors();
    }

    /** Con forma de plasma va más cerca del borde, llega hasta él y nadie lo recorta. */
    @Test
    public void plasmaReachesTheEdge() throws Exception {
        root.setClipChildren(true);
        set(e -> e.putInt(Prefs.PILL_ENABLED.key(), 1));
        play("Canción", "Artista", PlaybackState.STATE_PLAYING);
        idle(1500);
        frame();
        float floating = pill().getY();
        set(e -> e.putString(Prefs.PILL_SHAPE.key(), PillView.Shape.PLASMA.name()));
        idle(1500);
        frame();
        idle(50);
        PillView pill = pill();
        assertTrue("más abajo: " + pill.getY(), pill.getY() > floating);
        assertTrue("sin salirse", pill.getY() + pill.getHeight() < root.getHeight());
        assertFalse("sin recortarlo", root.getClipChildren());
        assertEquals(1f, pill.getTransitionAlpha(), 0f);
        save("pill_plasma", 160);

        openPlayer();
        assertEquals("el reproductor sale de él", 0f, pill.getTransitionAlpha(), 0.01f);

        set(e -> e.putInt(Prefs.PILL_ENABLED.key(), 0));
        idle(50);
        assertTrue("todo como estaba", root.getClipChildren());
        assertNoErrors();
    }

    @Test
    public void inAodItIsThereAtOnce() {
        set(e -> e.putInt(Prefs.PILL_ENABLED.key(), 1));
        set(e -> e.putInt(Prefs.PILL_AOD.key(), 1));
        media.statusBarStateController.mDozeAmount = 1f;
        frame();
        play("Canción", "Artista", PlaybackState.STATE_PLAYING);
        frame();
        assertEquals("sin fundido, que se quedaría a medias", 1f, pill().getTransitionAlpha(), 0f);
        assertNoErrors();
    }

    @Test
    public void talkBackCanDoWhatTheFingerDoes() {
        set(e -> e.putInt(Prefs.PILL_ENABLED.key(), 1));
        play("Canción", "Artista", PlaybackState.STATE_PLAYING);
        idle(400);
        frame();
        AccessibilityNodeInfo node = pill().createAccessibilityNodeInfo();
        assertEquals("Playing", node.getStateDescription());
        Map<Integer, String> told = new java.util.HashMap<>();
        for (AccessibilityNodeInfo.AccessibilityAction action : node.getActionList()) {
            told.put(action.getId(), String.valueOf(action.getLabel()));
        }
        assertEquals("Pause", told.get(AccessibilityNodeInfo.ACTION_CLICK));
        assertEquals("Open the player", told.get(AccessibilityNodeInfo.ACTION_LONG_CLICK));
        assertEquals("Open the player", told.get(AccessibilityNodeInfo.ACTION_EXPAND));
        assertTrue(pill().performAccessibilityAction(AccessibilityNodeInfo.ACTION_EXPAND, null));
        settle();
        assertEquals("se abre del todo", 1f, progress(), 0.001f);
        assertEquals("Player", card().getAccessibilityPaneTitle());
        assertNoErrors();
    }

    @Test
    public void pausedStaysAWhileThenLeaves() {
        set(e -> e.putInt(Prefs.PILL_ENABLED.key(), 1));
        play("Canción", "Artista", PlaybackState.STATE_PLAYING);
        idle(400);
        // Aunque llevara mucho sonando sin novedades, cuenta desde la pausa.
        minutes(25);
        change(PlaybackState.STATE_PAUSED);
        assertEquals(View.VISIBLE, pill().getVisibility());
        minutes(9);
        assertEquals(View.VISIBLE, pill().getVisibility());
        minutes(2);
        assertEquals(View.GONE, pill().getVisibility());

        linger(Linger.NONE);
        change(PlaybackState.STATE_PLAYING);
        assertEquals(View.VISIBLE, pill().getVisibility());
        change(PlaybackState.STATE_PAUSED);
        assertEquals(View.GONE, pill().getVisibility());

        // Aunque ya se hubiera ido, vuelve, y se queda hasta que se cierre la app.
        linger(Linger.ALWAYS);
        idle(400);
        assertEquals(View.VISIBLE, pill().getVisibility());
        minutes(130);
        assertEquals(View.VISIBLE, pill().getVisibility());
        Shadows.shadowOf(activity.getSystemService(MediaSessionManager.class)).clearControllers();
        set(e -> e.putInt(Prefs.PILL_ENABLED.key(), 0));
        set(e -> e.putInt(Prefs.PILL_ENABLED.key(), 1));
        idle(400);
        assertEquals(View.GONE, pill().getVisibility());
        assertNoErrors();
    }

    /** Lo que suena en una app que no debe salir en el bloqueo tampoco sale aquí. */
    @Test
    public void anAppCanBeKeptOutOfThePill() {
        set(e -> e.putInt(Prefs.PILL_ENABLED.key(), 1));
        play("Canción", "Artista", PlaybackState.STATE_PLAYING);
        Shadows.shadowOf(player).setPackageName("musica");
        idle(400);
        assertEquals(View.VISIBLE, pill().getVisibility());
        set(e -> new AppRule(AppRule.Where.UNLOCKED, 0).put(e, "musica"));
        idle(400);
        assertEquals(View.GONE, pill().getVisibility());
        set(e -> AppRule.NONE.put(e, "musica"));
        idle(400);
        assertEquals(View.VISIBLE, pill().getVisibility());
        assertNoErrors();
    }

    /** Al recolocar el bloqueo, SystemUI borra el sitio de todo y solo repone el de lo suyo. */
    @Test
    public void returnsToItsPlaceWhenLockscreenIsLaidOutAgain() {
        set(e -> e.putInt(Prefs.PILL_ENABLED.key(), 1));
        play("Canción", "Artista", PlaybackState.STATE_PLAYING);
        idle(400);
        frame();
        PillView pill = pill();
        Rect before = new Rect();
        pill.getHitRect(before);

        // Como KeyguardBlueprintViewBinder.
        ConstraintSet all = new ConstraintSet();
        all.clone(root);
        for (int id : all.getKnownIds()) {
            all.getConstraint(id).layout.copyFrom(new ConstraintSet.Layout());
        }
        all.applyTo(root);
        constrain();
        frame();
        assertEquals("no se ve fuera de su sitio", 0f, pill.getTransitionAlpha(), 0f);
        frame();
        Rect after = new Rect();
        pill.getHitRect(after);
        assertEquals(before, after);
        assertEquals(1f, pill.getTransitionAlpha(), 0f);
        assertNoErrors();
    }

    private void linger(Linger linger) {
        set(e -> e.putString(Prefs.PILL_LINGER.key(), linger.name()));
    }

    private void change(int state) {
        Shadows.shadowOf(player).setPlaybackState(state(state));
        for (var callback : Shadows.shadowOf(player).getCallbacks()) {
            callback.onPlaybackStateChanged(player.getPlaybackState());
        }
        idle(400);
    }

    private static void minutes(int minutes) {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(minutes));
        idle(400);
    }

    private PillView pill() {
        for (int i = 0; i < root.getChildCount(); i++) {
            if (root.getChildAt(i) instanceof PillView pill) return pill;
        }
        return null;
    }

    /** Con la carátula como color principal, otra canción solo repinta: no se aplica todo de nuevo. */
    @Test
    public void theMainColorFollowsTheCover() {
        set(e -> e.putInt(Prefs.PILL_ENABLED.key(), 1)
                .putString(Prefs.MAIN_COLOR.key(), "COVER")
                .putString(Prefs.PILL_BACKGROUND.key(), "ACCENT"));
        Bundle settings = Prefs.toBundle(SettingsProvider.prefs(activity));
        int wallpaper = 0xFF9CE5E8;
        play("Roja", "Artista", PlaybackState.STATE_PLAYING);
        idle(400);
        assertEquals("sin carátula, el del fondo", wallpaper, MainColor.light(settings, wallpaper));

        XposedBridge.LOG.clear();
        change(song("Roja", "Artista"), 0xFFE02010);
        int red = MainColor.light(settings, wallpaper);
        assertTrue(Color.red(red) > Color.blue(red) + 60);
        // Entre dos canciones no hay carátula un momento.
        change(song("Azul", "Artista"), 0);
        assertEquals(red, MainColor.light(settings, wallpaper));
        change(song("Azul", "Artista"), 0xFF1020E0);
        int blue = MainColor.light(settings, wallpaper);
        assertTrue(Color.blue(blue) > Color.red(blue) + 60);
        change(song("Sin carátula", "Artista"), 0);
        idle(700);
        assertEquals(wallpaper, MainColor.light(settings, wallpaper));
        assertTrue(XposedBridge.LOG.toString(), XposedBridge.LOG.isEmpty());

        change(song("Azul", "Artista"), 0xFF1020E0);
        set(e -> e.putString(Prefs.MAIN_COLOR.key(), "WALLPAPER"));
        assertFalse("ya no hace falta", MainColor.setCover(null));
        assertNoErrors();
    }

    private void change(MediaMetadata song, int cover) {
        MediaMetadata.Builder next = new MediaMetadata.Builder(song);
        if (cover != 0) {
            Bitmap art = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888);
            art.eraseColor(cover);
            next.putBitmap(MediaMetadata.METADATA_KEY_ART, art);
        }
        Shadows.shadowOf(player).setMetadata(next.build());
        for (var callback : Shadows.shadowOf(player).getCallbacks()) {
            callback.onMetadataChanged(player.getMetadata());
        }
        idle(100);
    }

    private void play(String title, String artist, int state) {
        player = new MediaSession(activity, title).getController();
        Shadows.shadowOf(player).setPackageName("musica");
        Shadows.shadowOf(player).setMetadata(song(title, artist));
        Shadows.shadowOf(player).setPlaybackState(state(state));
        var manager = Shadows.shadowOf(activity.getSystemService(MediaSessionManager.class));
        manager.clearControllers();
        manager.addController(player);
    }

    private static MediaMetadata song(String title, String artist) {
        return new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, artist)
                .putLong(MediaMetadata.METADATA_KEY_DURATION, 200_000).build();
    }

    /** La app pasa de canción: la sesión es la misma. */
    private void skipTo(String title) {
        Shadows.shadowOf(player).setMetadata(song(title, "Artista"));
        for (var callback : Shadows.shadowOf(player).getCallbacks()) {
            callback.onMetadataChanged(player.getMetadata());
        }
        idle(100);
    }

    private static PlaybackState state(int state) {
        return new PlaybackState.Builder()
                .setState(state, 80_000, 1f, SystemClock.elapsedRealtime())
                .setActions(PlaybackState.ACTION_SEEK_TO).build();
    }

    private View shortcut(Context context, int id) {
        View view = new View(context);
        view.setId(id);
        view.setBackgroundColor(0x59FFFFFF);
        root.addView(view);
        return view;
    }

    /** Como DefaultShortcutsSection y DefaultIndicationAreaSection. */
    private void constrain() {
        int size = dp(48);
        ConstraintSet set = new ConstraintSet();
        for (int id : new int[] {START, END}) {
            set.constrainWidth(id, size);
            set.constrainHeight(id, size);
            set.connect(id, ConstraintSet.BOTTOM, 0, ConstraintSet.BOTTOM, dp(32));
        }
        set.connect(START, ConstraintSet.LEFT, 0, ConstraintSet.LEFT, dp(16));
        set.connect(END, ConstraintSet.RIGHT, 0, ConstraintSet.RIGHT, dp(16));
        set.constrainWidth(INDICATION, ConstraintSet.MATCH_CONSTRAINT);
        set.constrainHeight(INDICATION, ConstraintSet.WRAP_CONTENT);
        set.connect(INDICATION, ConstraintSet.BOTTOM, 0, ConstraintSet.BOTTOM, dp(32));
        set.connect(INDICATION, ConstraintSet.START, 0, ConstraintSet.START);
        set.connect(INDICATION, ConstraintSet.END, 0, ConstraintSet.END);
        // Como en un móvil con la huella bajo la pantalla.
        set.constrainWidth(FINGERPRINT, dp(72));
        set.constrainHeight(FINGERPRINT, dp(72));
        set.connect(FINGERPRINT, ConstraintSet.BOTTOM, 0, ConstraintSet.BOTTOM, dp(217));
        set.connect(FINGERPRINT, ConstraintSet.START, 0, ConstraintSet.START);
        set.connect(FINGERPRINT, ConstraintSet.END, 0, ConstraintSet.END);
        set.applyTo(root);
    }

    private int dp(int value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }

    /** Cambia ajustes y espera a que SystemUI tenga justo esos, no una lectura anterior. */
    private void set(Consumer<SharedPreferences.Editor> change) {
        SharedPreferences prefs = SettingsProvider.prefs(activity);
        int serial = prefs.getInt("serial", 0) + 1;
        SharedPreferences.Editor edit = prefs.edit().putInt("serial", serial);
        change.accept(edit);
        edit.apply();
        SettingsProvider.notifyChanged(activity);
        for (int i = 0; i < 200; i++) {
            if (loadedSerial() == serial) {
                // El aviso al hilo principal se envía justo después de guardarlos.
                await();
                return;
            }
            await();
        }
        throw new AssertionError("no llegaron los ajustes: " + XposedBridge.LOG);
    }

    private static int loadedSerial() {
        try {
            var field = Main.class.getDeclaredField("settings");
            field.setAccessible(true);
            Bundle current = (Bundle) XposedHelpers.getObjectField(field.get(null), "current");
            return current.getInt("serial");
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static void await() {
        try {
            Thread.sleep(20);
        } catch (InterruptedException e) {
            throw new AssertionError(e);
        }
        // Con un fotograma pendiente, los demás mensajes esperan a que pase.
        idle(32);
    }

    private void frame() {
        window.getViewTreeObserver().dispatchOnPreDraw();
    }

    private static void idle(long millis) {
        for (long t = 0; t < millis; t += 16) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16));
        }
    }

    private void save(String name, int heightDp) throws Exception {
        Bitmap bitmap = Bitmap.createBitmap(
                window.getWidth(), window.getHeight(), Bitmap.Config.ARGB_8888);
        window.draw(new Canvas(bitmap));
        File dir = new File("build/previews");
        dir.mkdirs();
        int top = Math.max(0, window.getHeight() - dp(heightDp));
        try (FileOutputStream out = new FileOutputStream(new File(dir, name + ".png"))) {
            Bitmap.createBitmap(bitmap, 0, top, bitmap.getWidth(), bitmap.getHeight() - top)
                    .compress(Bitmap.CompressFormat.PNG, 100, out);
        }
    }

    private static void assertNoErrors() {
        assertTrue(XposedBridge.LOG.toString(), XposedBridge.LOG.stream().allMatch(
                l -> l.contains(": active: ") || l.contains("settings read")));
    }

    /** Resuelve los ids de SystemUI, que no existen en los recursos del módulo. */
    private static final class SystemUiContext extends ContextWrapper {
        private final Resources resources;

        @SuppressWarnings("deprecation")
        SystemUiContext(Context base) {
            super(base);
            Resources r = base.getResources();
            resources = new Resources(r.getAssets(), r.getDisplayMetrics(), r.getConfiguration()) {
                @Override
                public int getIdentifier(String name, String type, String pkg) {
                    return IDS.getOrDefault(name, 0);
                }
            };
        }

        @Override
        public Resources getResources() {
            return resources;
        }
    }
}
