package dev.sysuitweaks.pill;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.HardwareRenderer;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.RenderNode;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.media.Image;
import android.media.ImageReader;
import android.os.Bundle;
import android.os.Looper;
import android.view.View;
import android.widget.FrameLayout;

import dev.sysuitweaks.Prefs;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;
import java.io.FileOutputStream;
import java.time.Duration;
import java.util.List;
import java.util.Random;
import java.util.function.Consumer;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "w411dp-h891dp-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class SurfaceTest {
    private static final int WIDTH = 1080;
    private static final int HEIGHT = 520;

    private Activity activity;

    @Before
    public void setUp() {
        activity = Robolectric.buildActivity(Activity.class).setup().get();
    }

    /** Una lámina para mirarla: cada fila un fondo, cada columna un material. */
    @Test
    public void materials() throws Exception {
        Bitmap sheet = Bitmap.createBitmap(3 * WIDTH, 3 * HEIGHT, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(sheet);
        for (int row = 0; row < 3; row++) {
            Bitmap wallpaper = wallpaper(row);
            for (Material material : Material.values()) {
                FrameLayout scene = scene(material, wallpaper);
                Bitmap drawn = accelerated(WIDTH, HEIGHT, c -> {
                    c.drawBitmap(wallpaper, 0f, 0f, null);
                    scene.draw(c);
                });
                canvas.drawBitmap(drawn, material.ordinal() * WIDTH, row * HEIGHT, null);
            }
        }
        save(sheet, "materials");
    }

    @Test
    public void shadowStaysOutside_andVanishesWhenAmbient() {
        View view = new View(activity);
        view.layout(0, 0, 400, 200);
        Surface surface = new Surface(view);
        surface.setSettings(new Bundle());
        RectF shape = new RectF(100, 60, 300, 140);
        Bitmap bitmap = Bitmap.createBitmap(400, 200, Bitmap.Config.ARGB_8888);
        surface.shadow(new Canvas(bitmap), shape, 40f, 1f);
        assertEquals("dentro se vería sucia", 0, bitmap.getPixel(200, 100));
        assertTrue("debajo", Color.alpha(bitmap.getPixel(200, 146)) > 20);
        bitmap.eraseColor(0);
        surface.draw(new Canvas(bitmap), shape, 40f, Color.BLACK, 1f, 0f);
        assertEquals("en la pantalla siempre activa no enciende nada", 0,
                bitmap.getPixel(200, 100));

        bitmap.eraseColor(0);
        Bundle plain = new Bundle();
        plain.putString(Prefs.PILL_MATERIAL.key(), Material.PLAIN.name());
        surface.setSettings(plain);
        surface.draw(new Canvas(bitmap), shape, 40f, Color.BLACK, 0.35f, 1f);
        assertEquals("liso, como antes", 0, bitmap.getPixel(200, 146));
        assertEquals(PillView.withAlpha(Color.BLACK, 0.35f), bitmap.getPixel(200, 61));
    }

    /** En el centro el cristal enseña lo que hay detrás; junto al borde, otra cosa. */
    @Test
    public void glassBendsOnlyItsEdges() {
        Bitmap stripes = Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(stripes);
        Paint paint = new Paint();
        paint.setShader(new LinearGradient(0, 0, 0, 400, Color.BLACK, Color.WHITE,
                Shader.TileMode.CLAMP));
        canvas.drawPaint(paint);
        View view = new View(activity);
        view.layout(0, 0, 400, 400);
        Surface surface = new Surface(view);
        Bundle glass = new Bundle();
        glass.putString(Prefs.PILL_MATERIAL.key(), Material.GLASS.name());
        surface.setSettings(glass);
        surface.setScenery(new Scenery(stripes, 400, 400, 1f));
        RectF shape = new RectF(50, 100, 350, 300);
        surface.draw(new Canvas(stripes.copy(Bitmap.Config.ARGB_8888, true)), shape, 60f,
                Color.BLACK, 0f, 1f); // Sin GPU no hay cristal, pero tampoco puede fallar.
        Bitmap bitmap = accelerated(400, 400,
                c -> surface.draw(c, shape, 60f, Color.BLACK, 0f, 1f));
        assertEquals(Color.red(stripes.getPixel(200, 200)),
                Color.red(bitmap.getPixel(200, 200)), 4);
        assertNotEquals(Color.red(stripes.getPixel(200, 106)),
                Color.red(bitmap.getPixel(200, 106)), 20);
        assertEquals("fuera no pinta más que la sombra", 0,
                Color.red(bitmap.getPixel(20, 200)));
    }

    /** El reproductor abierto con cuatro carátulas, sobre un fondo claro: el peor caso. */
    @Test
    public void playerTints() throws Exception {
        Bitmap wallpaper = Bitmap.createScaledBitmap(wallpaper(1), WIDTH, 2340, true);
        Bitmap sheet = Bitmap.createBitmap(4 * WIDTH, 2340, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(sheet);
        for (int i = 0; i < 4; i++) {
            FrameLayout root = new FrameLayout(activity);
            FrameLayout window = new FrameLayout(activity);
            PillView pill = new PillView(activity);
            Track track = new Track("Mañana en la playa", "Los Ejemplos", art(i), true, 80_000, 0,
                    1f, 200_000, true);
            pill.setTrack(track);
            root.addView(pill, new FrameLayout.LayoutParams(600, 105));
            pill.setY(2100);
            pill.setX(240);
            window.addView(root);
            activity.setContentView(window);
            PlayerSheet sheetView = new PlayerSheet(root, null, new PlayerCard.Listener() {
                @Override public void onAction(PillView.Action action) {}
                @Override public void onSeek(long position) {}
                @Override public void onClose() {}
            });
            sheetView.setScenery(new Scenery(wallpaper, WIDTH, 2340, 1f));
            sheetView.setTrack(track);
            sheetView.setOpen(true);
            for (int step = 0; step < 60; step++) {
                sheetView.follow(1f, pill, null);
                Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16));
            }
            View card = ((android.view.ViewGroup) window).getChildAt(1);
            canvas.save();
            canvas.translate(i * WIDTH, 0);
            canvas.drawBitmap(wallpaper, 0, 0, null);
            card.draw(canvas);
            canvas.restore();
        }
        save(sheet, "player_tints");
    }

    private FrameLayout scene(Material material, Bitmap wallpaper) {
        Bundle settings = new Bundle();
        settings.putString(Prefs.PILL_MATERIAL.key(), material.name());
        Scenery scenery = new Scenery(wallpaper, WIDTH, HEIGHT, 1f);
        FrameLayout root = new FrameLayout(activity);
        root.setClipChildren(false);
        PillView pill = new PillView(activity);
        pill.setSettings(settings);
        pill.setTrack(new Track("Mañana en la playa", "Los Ejemplos", art(0), true, 80_000, 0, 1f,
                200_000, true));
        root.addView(pill, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, pill.heightPx()));
        BubbleView bubble = new BubbleView(activity, new BubbleView.Listener() {
            @Override public void onTap() {}
            @Override public void onDrag(float up) {}
            @Override public void onRelease(float velocity) {}
        });
        bubble.setSettings(settings);
        bubble.setContent(List.of(dot(0xFF25D366), dot(0xFF4285F4), dot(0xFFEA4335)), 9);
        root.addView(bubble, new FrameLayout.LayoutParams(WIDTH, bubble.heightPx()));
        activity.setContentView(root, new FrameLayout.LayoutParams(WIDTH, HEIGHT));
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500));
        pill.offsetLeftAndRight((WIDTH - pill.getWidth()) / 2);
        pill.offsetTopAndBottom(300);
        bubble.offsetTopAndBottom(150);
        root.draw(new Canvas(Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)));
        int[] place = new int[2];
        root.getLocationOnScreen(place);
        scenery.startAt(place[0], place[1]);
        pill.setScenery(scenery);
        bubble.setScenery(scenery);
        return root;
    }

    private static Drawable dot(int color) {
        GradientDrawable dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        dot.setColor(color);
        return dot;
    }

    /** Oscuro con luces, claro, y con mucho detalle. */
    static Bitmap wallpaper(int kind) {
        Bitmap image = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(image);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        int[][] skies = {{0xFF07131F, 0xFF1F6F68}, {0xFFFDF3E3, 0xFFBFD9F2},
                {0xFFE0592A, 0xFF2B2D7A}};
        paint.setShader(new LinearGradient(0, 0, WIDTH, HEIGHT, skies[kind], null,
                Shader.TileMode.CLAMP));
        canvas.drawPaint(paint);
        paint.setShader(null);
        Random random = new Random(kind);
        int[][] spots = {{0xFFFFC36B, 0xFF52D6C4}, {0xFFFFFFFF, 0xFFE9A9B5},
                {0xFFFFE14D, 0xFF101030}};
        for (int i = 0; i < 40; i++) {
            paint.setColor(PillView.withAlpha(spots[kind][i % 2], 0.6f));
            canvas.drawCircle(random.nextInt(WIDTH), random.nextInt(HEIGHT),
                    10 + random.nextInt(60), paint);
        }
        return image;
    }

    static Bitmap art(int kind) {
        Bitmap art = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(art);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        int[][] colors = {{0xFFFF7043, 0xFF8E24AA}, {0xFFF6E27F, 0xFF2E9E6B},
                {0xFFE8E8E8, 0xFF9A9A9A}, {0xFF101418, 0xFF2A6FDB}};
        paint.setShader(new LinearGradient(0, 0, 300, 300, colors[kind], null,
                Shader.TileMode.CLAMP));
        canvas.drawPaint(paint);
        return art;
    }

    /** Como en el móvil: lo que se dibuja pasa por el motor de la GPU, que aquí es simulado. */
    static Bitmap accelerated(int width, int height, Consumer<Canvas> drawing) {
        RenderNode node = new RenderNode("prueba");
        node.setPosition(0, 0, width, height);
        drawing.accept(node.beginRecording());
        node.endRecording();
        try (ImageReader reader = ImageReader.newInstance(
                width, height, PixelFormat.RGBA_8888, 1)) {
            HardwareRenderer renderer = new HardwareRenderer();
            renderer.setSurface(reader.getSurface());
            renderer.setContentRoot(node);
            renderer.setOpaque(false);
            renderer.createRenderRequest().syncAndDraw();
            try (Image image = reader.acquireNextImage()) {
                Image.Plane plane = image.getPlanes()[0];
                Bitmap wide = Bitmap.createBitmap(plane.getRowStride() / 4, height,
                        Bitmap.Config.ARGB_8888);
                wide.copyPixelsFromBuffer(plane.getBuffer());
                return Bitmap.createBitmap(wide, 0, 0, width, height);
            } finally {
                renderer.destroy();
            }
        }
    }

    static void save(Bitmap bitmap, String name) throws Exception {
        File dir = new File("build/previews");
        dir.mkdirs();
        try (FileOutputStream out = new FileOutputStream(new File(dir, name + ".png"))) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
    }
}
