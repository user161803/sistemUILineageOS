package dev.sysuitweaks;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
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
import android.os.Bundle;
import android.os.Looper;
import android.os.SystemClock;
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
import java.time.Duration;
import java.util.Map;
import java.util.function.Consumer;

import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;
import dev.sysuitweaks.hook.Main;
import dev.sysuitweaks.pill.Linger;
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

    @Before
    public void setUp() {
        ShadowChoreographer.setPaused(true);
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16));
        XposedBridge.reset();
        XC_LoadPackage.LoadPackageParam lpp = new XC_LoadPackage.LoadPackageParam();
        lpp.packageName = lpp.processName = "com.android.systemui";
        lpp.classLoader = getClass().getClassLoader();
        new Main().handleLoadPackage(lpp);

        activity = Robolectric.buildActivity(Activity.class).setup().get();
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
        assertEquals(1, hierarchy.calculateLocation());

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
    public void coverOpensControls_textDoesNot() throws Exception {
        set(e -> e.putInt(Prefs.PILL_ENABLED.key(), 1));
        play("Canción", "Artista", PlaybackState.STATE_PLAYING);
        idle(400);
        frame();
        PlayerCard card = card();
        PillView pill = pill();
        assertTrue("delante de las notificaciones", window.indexOfChild(card)
                > window.indexOfChild(window.findViewById(SHARED)));
        assertTrue("detrás del PIN", window.indexOfChild(card) < window.getChildCount() - 1);

        tap(pill.getRight() - dp(30), centerY(pill));
        assertEquals("el texto no los abre", View.GONE, card.getVisibility());

        // A medio camino: ni en el sitio de la píldora ni abierto del todo.
        press(pill.getLeft() + dp(20), centerY(pill));
        for (int i = 0; i < 4; i++) {
            idle(16);
            frame();
            save("card_opening_" + i, 320);
            assertTrue("la carátula se ve en el fotograma " + i, hasLightPixels(card));
        }
        for (int i = 0; i < 3; i++) {
            idle(200);
            frame();
        }
        assertEquals(1f, card.getAlpha(), 0f);
        assertEquals("la píldora deja paso", 0f, pill.getTransitionAlpha(), 0f);
        Rect bounds = new Rect();
        card.getHitRect(bounds);
        assertTrue(bounds + " tapa la huella en " + fingerprint.getBottom(),
                bounds.top >= fingerprint.getBottom());
        assertTrue(bounds.top < start.getTop() && bounds.bottom > start.getBottom());
        assertTrue(bounds.bottom < window.getHeight());
        assertEquals("los atajos no se transparentan", 0f, start.getTransitionAlpha(), 0f);
        assertEquals(0f, end.getTransitionAlpha(), 0f);
        assertTrue(bounds.height() > dp(120));
        assertTrue(bounds.left >= dp(11) && bounds.right <= window.getWidth() - dp(11));
        save("card", 320);

        tap(bounds.centerX(), bounds.top + dp(8));
        assertEquals("tocar dentro no los cierra", 1f, card.getAlpha(), 0f);
        tap(bounds.centerX(), bounds.top - dp(60));
        assertEquals("tocar fuera sí", View.GONE, card.getVisibility());
        assertEquals(1f, pill.getTransitionAlpha(), 0f);
        assertEquals(1f, start.getTransitionAlpha(), 0f);

        openControls();
        card.getHitRect(bounds);
        tap(bounds.left + dp(40), bounds.top + dp(40));
        assertEquals("y tocar su carátula", View.GONE, card.getVisibility());

        // Al apagar la pantalla o pedir el PIN no debe quedarse abierto.
        openControls();
        start.setAlpha(0f);
        end.setAlpha(0f);
        frame();
        assertEquals(View.GONE, card.getVisibility());
        assertEquals(1f, start.getTransitionAlpha(), 0f);
        start.setAlpha(1f);
        end.setAlpha(1f);
        frame();

        // Con la huella muy abajo no cabe debajo: encima, y los atajos se quedan.
        ViewGroup.MarginLayoutParams low =
                (ViewGroup.MarginLayoutParams) fingerprint.getLayoutParams();
        low.bottomMargin = dp(90);
        fingerprint.setLayoutParams(low);
        frame();
        openControls();
        card.getHitRect(bounds);
        assertTrue(bounds.bottom <= fingerprint.getTop());
        assertEquals(1f, start.getTransitionAlpha(), 0f);
        tap(bounds.centerX(), bounds.top - dp(60));
        assertEquals(View.GONE, card.getVisibility());
        openControls();
        set(e -> e.putInt(Prefs.PILL_ENABLED.key(), 0));
        assertNull("quitarla abierta también quita el panel", card());
        set(e -> e.putInt(Prefs.PILL_ENABLED.key(), 1));
        idle(400);
        frame();
        card = card();
        pill = pill();

        set(e -> e.putInt(Prefs.PILL_EXPAND.key(), 0));
        frame();
        tap(pill.getLeft() + dp(20), centerY(pill));
        assertEquals("desactivado, es como el texto", View.GONE, card.getVisibility());
        set(e -> e.putInt(Prefs.PILL_ENABLED.key(), 0));
        assertNull(card());
        assertNoErrors();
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

    @Test
    public void controlsFollowTheirSettings() throws Exception {
        set(e -> e.putInt(Prefs.PILL_ENABLED.key(), 1));
        play("Canción", "Artista", PlaybackState.STATE_PLAYING);
        idle(400);
        frame();
        PlayerCard card = card();
        openControls();
        int width = card.getWidth();
        int height = card.getHeight();
        // Con los controles abiertos cambian al momento.
        set(e -> e.putInt(Prefs.PILL_CARD_SIZE.key(), 70).putInt(Prefs.PILL_CARD_WIDTH.key(), 80)
                .putInt(Prefs.PILL_CARD_CORNERS.key(), 0)
                .putInt(Prefs.PILL_CARD_DURATION.key(), 1500));
        frame();
        frame();
        assertEquals(0.8f * width, card.getWidth(), 1f);
        assertEquals(0.7f * height, card.getHeight(), dp(4));
        assertEquals(window.getWidth() / 2f, card.getX() + card.getWidth() / 2f, 1f);
        save("small_card", 320);
        tap(dp(5), dp(5));
        assertEquals("600 ms no bastan para cerrarse", View.VISIBLE, card.getVisibility());
        idle(1000);
        frame();
        assertEquals(View.GONE, card.getVisibility());

        // Lo más grande no cabe debajo de la huella, pero sí entero encima.
        set(e -> e.putInt(Prefs.PILL_CARD_SIZE.key(), 150).putInt(Prefs.PILL_CARD_WIDTH.key(), 70)
                .putInt(Prefs.PILL_CARD_CORNERS.key(), 60)
                .putInt(Prefs.PILL_CARD_DURATION.key(), 50));
        openControls();
        Rect bounds = new Rect();
        card.getHitRect(bounds);
        assertTrue(bounds.toString(), bounds.top > 0 && bounds.bottom <= fingerprint.getTop());
        save("big_card", 600);
        assertNoErrors();
    }

    private void openControls() {
        tap(pill().getLeft() + dp(20), centerY(pill()));
        assertEquals(View.VISIBLE, card().getVisibility());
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

    private void play(String title, String artist, int state) {
        player = new MediaSession(activity, title).getController();
        Shadows.shadowOf(player).setPackageName("musica");
        Shadows.shadowOf(player).setMetadata(new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, artist)
                .putLong(MediaMetadata.METADATA_KEY_DURATION, 200_000).build());
        Shadows.shadowOf(player).setPlaybackState(state(state));
        var manager = Shadows.shadowOf(activity.getSystemService(MediaSessionManager.class));
        manager.clearControllers();
        manager.addController(player);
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
        int top = window.getHeight() - dp(heightDp);
        try (FileOutputStream out = new FileOutputStream(new File(dir, name + ".png"))) {
            Bitmap.createBitmap(bitmap, 0, top, bitmap.getWidth(), dp(heightDp))
                    .compress(Bitmap.CompressFormat.PNG, 100, out);
        }
    }

    private static void assertNoErrors() {
        assertTrue(XposedBridge.LOG.toString(), XposedBridge.LOG.stream().allMatch(
                l -> l.contains(": activo: ") || l.contains("ajustes leídos")));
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
