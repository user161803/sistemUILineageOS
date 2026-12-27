package dev.sysuitweaks.pill;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import org.robolectric.RuntimeEnvironment;
import android.os.Bundle;
import android.view.View;
import android.widget.FrameLayout;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import dev.sysuitweaks.Prefs;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "w411dp-h891dp-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class NoteCardTest {
    private static final int WIDTH = 1080;
    private static final int HEIGHT = 900;
    private static final int GREEN = 0xFF25D366;
    /** Los dos que da Android: con el panel desenfocado detrás y sin él. */
    private static final int CLEAR = 0x991B1B1F;
    private static final int SOLID = 0xFF1B1B1F;

    private Activity activity;

    @Before
    public void setUp() {
        activity = Robolectric.buildActivity(Activity.class).setup().get();
    }

    /** Una lámina para mirarla: en el bloqueo, cada columna un fondo de pantalla. */
    @Test
    public void onTheWallpaper() throws Exception {
        Bitmap sheet = Bitmap.createBitmap(3 * WIDTH, 2 * HEIGHT, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(sheet);
        int[] apps = {GREEN, 0xFF4285F4, 0xFFEA4335, 0};
        for (int row = 0; row < 2; row++) {
            Bundle settings = new Bundle();
            settings.putInt(Prefs.OUTLINE.key(), row);
            for (int column = 0; column < 3; column++) {
                Bitmap wallpaper = SurfaceTest.wallpaper(column);
                Bitmap behind = Bitmap.createScaledBitmap(wallpaper, WIDTH, HEIGHT, true);
                Scenery scenery = new Scenery(behind, WIDTH, HEIGHT, 1f);
                FrameLayout scene = new FrameLayout(activity);
                for (int i = 0; i < apps.length; i++) {
                    View view = new View(activity);
                    NoteCard card = card(view, SOLID, settings);
                    card.setApp(apps[i], false, false);
                    card.setScenery(scenery);
                    FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(996, 190);
                    params.leftMargin = 42;
                    params.topMargin = 30 + i * 211;
                    scene.addView(view, params);
                }
                activity.setContentView(scene, new FrameLayout.LayoutParams(WIDTH, HEIGHT));
                scene.measure(View.MeasureSpec.makeMeasureSpec(WIDTH, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(HEIGHT, View.MeasureSpec.EXACTLY));
                scene.layout(0, 0, WIDTH, HEIGHT);
                canvas.drawBitmap(SurfaceTest.accelerated(WIDTH, HEIGHT, c -> {
                    c.drawBitmap(behind, 0f, 0f, null);
                    scene.draw(c);
                }), column * WIDTH, row * HEIGHT, null);
            }
        }
        SurfaceTest.save(sheet, "panel_cards");
    }

    @Test
    public void theColorOfTheStyle() {
        View view = new View(activity);
        Bundle settings = new Bundle();
        NoteCard card = card(view, CLEAR, settings);
        card.setApp(GREEN, false, false);
        int content = card.getColors()[2];
        assertEquals(IslandView.TINT_LUMINANCE, Color.luminance(content | 0xFF000000), 0.02f);
        assertEquals(65, Math.round(Color.alpha(content) / 2.55f));

        Bundle black = new Bundle();
        black.putString(Prefs.ISLAND_TINT.key(), "BLACK");
        card.setSettings(black);
        assertEquals(0, card.getColors()[2] & 0xFFFFFF);
        card.setApp(GREEN, true, false);
        assertEquals("el elegido por el usuario manda", content, card.getColors()[2]);

        Bundle plain = new Bundle();
        plain.putString(Prefs.PILL_MATERIAL.key(), Material.PLAIN.name());
        card.setSettings(plain);
        assertEquals("lisa, no deja ver nada", 255, Color.alpha(card.getColors()[0]));
    }

    /** En claro el texto es negro. */
    @Test
    public void onALightTheme() {
        NoteCard card = card(new View(activity), 0x99F4F4F8, new Bundle());
        card.setApp(GREEN, false, false);
        for (int color : card.getColors()) {
            assertTrue(Color.luminance(color | 0xFF000000) > 0.6f);
        }
    }

    @Test
    public void theOneOfTheNotificationIsKept() {
        NoteCard card = card(new View(activity), SOLID, new Bundle());
        card.setApp(GREEN, false, true);
        card.setColor(0xFF804020);
        assertNull(card.getColors());
        assertEquals(0xFF804020, card.getColor().getDefaultColor());
        card.setApp(GREEN, false, false);
        assertEquals(3, card.getColors().length);
    }

    /** En la pantalla siempre activa no puede encender el fondo de pantalla. */
    @Test
    public void darkWhenAmbient() {
        Bitmap white = Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888);
        white.eraseColor(0xFFB0B0FF);
        View view = new View(activity);
        view.layout(0, 0, 400, 200);
        Bundle settings = new Bundle();
        settings.putInt(Prefs.OUTLINE.key(), 1);
        settings.putInt(Prefs.PANEL_OPACITY.key(), 40);
        NoteCard card = card(view, SOLID, settings);
        card.setApp(GREEN, false, false);
        card.setBounds(0, 0, 400, 200);
        card.setScenery(new Scenery(white, 400, 400, 1f));
        Bitmap awake = SurfaceTest.accelerated(400, 200, card::draw);
        assertTrue(Color.blue(awake.getPixel(200, 100)) > 20);
        card.setAwake(0f);
        Bitmap ambient = SurfaceTest.accelerated(400, 200, card::draw);
        for (int y : new int[] {1, 100, 180, 198}) {
            assertEquals(0, ambient.getPixel(200, y) & 0xFFFFFF);
        }
    }

    @Test
    public void itsPoseWhileArriving() {
        View view = new View(activity);
        view.layout(42, 0, 1038, 190);
        view.setTranslationY(500f);
        Matrix pose = new Matrix();
        assertFalse(NoteCard.pose(pose, view, 1f, 3, 0f));
        assertTrue(pose.isIdentity());
        assertTrue(NoteCard.pose(pose, view, 1f, 0, 1f));
        // Android la aplica después de poner la vista en su sitio, pero antes de moverla.
        float[] center = {498f, 595f};
        pose.mapPoints(center);
        assertArrayEquals("pulsada se hunde por el centro", new float[] {498f, 595f}, center, 0.01f);
        float before = 0f;
        for (float open = 0f; open <= 1f; open += 0.05f) {
            NoteCard.pose(pose, view, open, 2, 0f);
            float width = pose.mapRadius(1f);
            assertTrue("siempre a más, sin dar la vuelta", width >= before);
            before = width;
        }
    }

    /** Android aplasta hasta dejar en nada a la que ya no cabe: que no quede su línea, como una raya. */
    @Test
    public void whatHasNoRoomIsNotSeen() {
        Bundle settings = new Bundle();
        View view = new View(RuntimeEnvironment.getApplication());
        NoteCard card = card(view, 0xFF1B1B1F, settings);
        float density = view.getResources().getDisplayMetrics().density;
        int before = -1;
        for (int height : new int[] {4, 11, 20, 28, 36, 72}) {
            int tall = Math.round(height * density);
            Bitmap seen = Bitmap.createBitmap(400, tall, Bitmap.Config.ARGB_8888);
            card.setBounds(0, 0, 400, tall);
            card.draw(new Canvas(seen));
            int alpha = Color.alpha(seen.getPixel(200, tall / 2));
            if (height < 12) assertEquals(0, alpha);
            else if (height <= 36) assertTrue(height + ": " + alpha, alpha > before);
            else assertEquals(before, alpha);
            before = alpha;
        }
    }

    private static NoteCard card(View view, int color, Bundle settings) {
        NoteCard card = new NoteCard(view, null);
        view.setBackground(card);
        card.setColor(color);
        card.setSettings(settings);
        float[] radii = new float[8];
        java.util.Arrays.fill(radii, 74f);
        card.setCornerRadii(radii);
        return card;
    }
}
