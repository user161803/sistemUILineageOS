package dev.sysuitweaks;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.widget.FrameLayout;

import com.android.launcher3.BubbleTextView;
import com.android.launcher3.Launcher;
import com.android.launcher3.folder.FolderIcon;
import com.android.launcher3.icons.ClockDrawableWrapper;
import com.android.launcher3.icons.FastBitmapDrawable;
import com.android.launcher3.icons.mono.ThemedIconDelegate;
import com.android.launcher3.icons.mono.ThemedIconInfo;
import com.android.launcher3.pageindicators.PageIndicatorDots;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import de.robv.android.xposed.XposedHelpers;

/** Los puntos de las páginas y los iconos, con lo que hace el launcher con ellos imitado aquí. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "w411dp-h891dp-night-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class DeskHookTest extends InSystemUi {
    private static final int[] DOWN = {android.R.attr.state_enabled, android.R.attr.state_pressed};
    private static final int[] UP = {android.R.attr.state_enabled};
    /** El centro de los puntos en la lámina, y de cada uno. */
    private static final int Y = 60;
    private static final int X = 270;
    private static final int PITCH = 26;

    private FrameLayout layer;
    private PageIndicatorDots dots;
    private View touched;
    private FastBitmapDrawable icon;

    @Before
    public void setUp() {
        load("com.android.launcher3", Launcher.class);
        layer = new FrameLayout(activity);
        activity.setContentView(layer);
        dots = new PageIndicatorDots(activity);
        layer.addView(dots, new FrameLayout.LayoutParams(2 * X, 2 * Y));
        touched = new View(activity);
        icon = new FastBitmapDrawable(Color.RED);
        touched.setBackground(icon);
        layer.addView(touched, new FrameLayout.LayoutParams(150, 150));
        idle(64);
    }

    private void on() {
        set(p -> p.putInt("desk_enabled", 1).putInt("island_outline", 0));
    }

    // --- puntos ---

    private Bitmap at(float page, String name) {
        dots.mCurrentPosition = page;
        dots.invalidate();
        return shot(dots, 0f, name);
    }

    /** Los píxeles pintados de ese color en la fila del medio. */
    private static int[] span(Bitmap image) {
        int from = -1;
        int to = -1;
        for (int x = 0; x < image.getWidth(); x++) {
            if (image.getPixel(x, Y) != PageIndicatorDots.STOCK) continue;
            if (from < 0) from = x;
            to = x;
        }
        return new int[] {from, to};
    }

    /** Lo gruesa que es ahí. */
    private static int tall(Bitmap image, int x) {
        int count = 0;
        for (int y = 0; y < image.getHeight(); y++) {
            if (image.getPixel(x, y) == PageIndicatorDots.STOCK) count++;
        }
        return count;
    }

    @Test
    public void offByDefault() {
        at(0f, "puntos-android");
        assertEquals(1, dots.stockDrawn);
        touched.setPressed(true);
        idle(300);
        assertEquals(1, icon.stockPresses);
        assertEquals(1.1f, icon.scale, 0f);
        assertEquals(ThemedIconDelegate.BACK, ThemedIconDelegate.icon(activity).paint.getColor());
        assertNoErrors();
    }

    /** Quieta es un punto más grande que los demás, en su sitio. */
    @Test
    public void theDropRestsOnItsPage() {
        on();
        for (int page = 0; page < 3; page++) {
            idle(800);
            int[] span = span(at(page, "puntos-" + page));
            int middle = X + (page - 1) * PITCH;
            assertEquals(middle, (span[0] + span[1]) / 2f, 1f);
            assertTrue(span[1] - span[0] > 16 && span[1] - span[0] < 30);
        }
        assertEquals("solo los nuestros", 0, dots.stockDrawn);
        assertNoErrors();
    }

    /** A medio camino llega a los dos, y por el medio es más fina que por las puntas. */
    @Test
    public void itStretchesBetweenPages() {
        on();
        at(0f, "puntos-0");
        Bitmap image = at(0.5f, "puntos-medio");
        int[] span = span(image);
        assertTrue(span[0] < X - PITCH + 8 && span[1] > X - 8);
        assertTrue(tall(image, X - PITCH / 2) < tall(image, X - 3));
        assertTrue(tall(image, X - PITCH / 2) > 3);
        // La punta sale antes que la cola.
        int[] early = span(at(0.25f, "puntos-saliendo"));
        int[] rest = span(at(0f, "puntos-0"));
        assertEquals(rest[0], early[0], 5f);
        assertTrue(early[1] > rest[1] + 5);
    }

    /** Sin muescas: de una columna a la siguiente el grosor no da saltos, salga como salga. */
    @Test
    public void itsOutlineIsSmooth() {
        on();
        for (float page = 0.1f; page < 0.95f; page += 0.1f) {
            Bitmap image = at(page, "puntos-camino-" + Math.round(page * 10));
            int[] span = span(image);
            for (int x = span[0] + 7; x < span[1] - 7; x++) {
                int step = Math.abs(tall(image, x + 1) - tall(image, x));
                assertTrue("en " + page + ", " + x + ": " + step, step <= 3);
            }
        }
    }

    @Test
    public void itCanGoPastTheEnds() {
        on();
        for (float page : new float[] {-0.2f, 2.2f, 5f}) at(page, "puntos-pasados");
        assertEquals(0, dots.stockDrawn);
        assertNoErrors();
    }

    /** Con una sola página o escondidos no hay nada que pintar, y lo lleva Android. */
    @Test
    public void androidHidesThem() {
        on();
        dots.mNumPages = 1;
        at(0f, "puntos-uno");
        dots.mNumPages = 3;
        dots.mShouldAutoHide = true;
        at(0f, "puntos-escondidos");
        assertEquals(2, dots.stockDrawn);
        dots.mTotalScroll = 900;
        dots.mPaginationPaint.setAlpha(0);
        assertEquals("se desvanecen con los suyos", -1, span(at(0f, "puntos-escondidos"))[0]);
        assertEquals(2, dots.stockDrawn);
    }

    @Test
    public void rightToLeft() {
        on();
        dots.mIsRtl = true;
        int[] span = span(at(0f, "puntos-derecha"));
        assertEquals(X + PITCH, (span[0] + span[1]) / 2f, 1f);
    }

    /** Aparecen uno a uno al entrar. */
    @Test
    public void entering() {
        on();
        dots.mEntryAnimationRadiusFactors = new float[] {0f, 0f, 0f};
        assertEquals(-1, span(at(0f, "puntos-entrando"))[0]);
        dots.mEntryAnimationRadiusFactors = new float[] {1f, 0.5f, 0f};
        assertTrue(span(at(0f, "puntos-entrando"))[0] > 0);
        assertNoErrors();
    }

    @Test
    public void withTheOutlineTheDropHasItsColor() {
        set(p -> p.putInt("desk_enabled", 1).putInt("island_outline", 1));
        Bitmap image = at(1f, "puntos-color");
        assertNotEquals(PageIndicatorDots.STOCK, image.getPixel(X, Y));
        assertNoErrors();
    }

    @Test
    public void eachThingHasItsSwitch() {
        set(p -> p.putInt("desk_enabled", 1).putInt("desk_dots", 0).putInt("desk_press", 0)
                .putInt("desk_themed", 0));
        at(0f, "puntos-android");
        assertEquals(1, dots.stockDrawn);
        touched.setPressed(true);
        assertEquals(1, icon.stockPresses);
        assertEquals(ThemedIconDelegate.BACK, ThemedIconDelegate.icon(activity).paint.getColor());
        assertNoErrors();
    }

    // --- al tocarlos ---

    @Test
    public void anIconSinksAndSpringsBack() {
        on();
        touched.setPressed(true);
        idle(48);
        float soon = icon.scale;
        assertTrue("poco a poco: " + soon, soon < 1f && soon > 0.88f);
        idle(500);
        assertEquals(0.88f, icon.scale, 0.002f);
        assertTrue(icon.isPressed);
        touched.setPressed(false);
        float most = 0f;
        for (int i = 0; i < 60; i++) {
            idle(16);
            most = Math.max(most, icon.scale);
        }
        assertTrue("se pasa un poco: " + most, most > 1.005f && most < 1.06f);
        assertEquals(1f, icon.scale, 0f);
        assertEquals(0, icon.stockPresses);
        assertNoErrors();
    }

    /** Al cogerlo para arrastrarlo, el launcher lo deja de su tamaño y manda él. */
    @Test
    public void draggingTakesOver() {
        on();
        touched.setPressed(true);
        idle(400);
        assertEquals("de ahí sale", 0.88f, icon.getAnimatedScale(), 0.002f);
        touched.setPressed(false);
        idle(32);
        icon.resetScale();
        idle(400);
        assertEquals(1f, icon.scale, 0f);
        assertNull(icon.scaleAnimation);
        assertNoErrors();
    }

    /** Un toque muy corto no da tirones. */
    @Test
    public void aQuickTapIsSmooth() {
        on();
        float last = 1f;
        for (int i = 0; i < 40; i++) {
            if (i == 0) touched.setPressed(true);
            if (i == 4) touched.setPressed(false);
            idle(16);
            assertTrue("salto en " + i, Math.abs(icon.scale - last) < 0.045f);
            last = icon.scale;
        }
    }

    private FolderIcon folder() {
        FolderIcon folder = new FolderIcon(activity);
        folder.mBackground.setInvalidateDelegate(folder);
        folder.mFolderName = new BubbleTextView(activity);
        folder.mFolderName.setText("Games");
        FrameLayout.LayoutParams name = new FrameLayout.LayoutParams(200, 60);
        name.topMargin = 170;
        folder.addView(folder.mFolderName, name);
        layer.addView(folder, new FrameLayout.LayoutParams(200, 240));
        idle(64);
        return folder;
    }

    /** La carpeta se hunde entera menos el nombre, que se queda donde estaba. */
    @Test
    public void aFolderSinksButNotItsName() {
        FolderIcon folder = folder();
        on();
        assertNotNull(folder.getStateListAnimator());
        folder.setPressed(true);
        idle(500);
        Matrix sunk = folder.getAnimationMatrix();
        float[] values = new float[9];
        sunk.getValues(values);
        assertEquals(0.88f, values[Matrix.MSCALE_X], 0.002f);
        float[] corner = {0f, 0f};
        folder.mFolderName.getAnimationMatrix().mapPoints(corner);
        corner[0] += folder.mFolderName.getLeft();
        corner[1] += folder.mFolderName.getTop();
        sunk.mapPoints(corner);
        assertEquals(folder.mFolderName.getLeft(), corner[0], 0.01f);
        assertEquals(folder.mFolderName.getTop(), corner[1], 0.01f);
        folder.setPressed(false);
        idle(1500);
        assertNull(folder.getAnimationMatrix());
        assertNull(folder.mFolderName.getAnimationMatrix());
        assertNoErrors();
    }

    @Test
    public void turningItOffLetsTheFolderGo() {
        on();
        FolderIcon folder = folder();
        assertNotNull("una nueva también", folder.getStateListAnimator());
        folder.setPressed(true);
        idle(300);
        set(p -> p.putInt("desk_press", 0));
        assertNull(folder.getStateListAnimator());
        assertNull(folder.getAnimationMatrix());
        assertNoErrors();
    }

    // --- temáticos ---

    private static int back(Drawable icon) {
        return ((FastBitmapDrawable) icon).paint.getColor();
    }

    private static int front(Drawable icon) {
        return XposedHelpers.getIntField(((FastBitmapDrawable) icon).delegate, "colorFg");
    }

    private void own(int hue) {
        set(p -> p.putInt("desk_enabled", 1).putString("main_color", "CUSTOM").putInt("main_hue", hue));
    }

    /** Los que ya estaban puestos cambian solos, y los nuevos salen ya así. */
    @Test
    public void themedIconsFollowTheMainColor() {
        FastBitmapDrawable old = ThemedIconDelegate.icon(activity);
        old.setBounds(0, 0, 150, 150);
        own(0);
        int red = back(old);
        assertNotEquals(ThemedIconDelegate.BACK, red);
        assertTrue(Color.red(red) > Color.blue(red));
        assertTrue("se distingue", Color.luminance(front(old)) > 0.4f && Color.luminance(red) < 0.06f);
        FastBitmapDrawable made = ThemedIconDelegate.icon(activity);
        assertEquals(red, back(made));
        assertEquals(front(old), front(made));
        ThemedIconInfo copies = (ThemedIconInfo) old.delegateFactory;
        assertEquals("y sus copias", red, XposedHelpers.getIntField(copies, "colorBg"));

        own(240);
        int blue = back(old);
        assertTrue(Color.blue(blue) > Color.red(blue));
        assertEquals(blue, back(made));
        assertNoErrors();
    }

    @Test
    public void turningItOffBringsAndroidsColorsBack() {
        own(0);
        FastBitmapDrawable themed = ThemedIconDelegate.icon(activity);
        assertNotEquals(ThemedIconDelegate.BACK, back(themed));
        set(p -> p.putInt("desk_themed", 0));
        assertEquals(ThemedIconDelegate.BACK, back(themed));
        assertEquals(ThemedIconDelegate.FRONT, front(themed));
        assertEquals(ThemedIconDelegate.BACK, back(ThemedIconDelegate.icon(activity)));
        assertNoErrors();
    }

    /** El launcher los carga en otro hilo: uno puede nacer con los colores de antes. */
    @Test
    public void oneMadeWhileTheColorChangesCatchesUp() {
        ThemedIconDelegate.icon(activity);
        own(0);
        FastBitmapDrawable late = new FastBitmapDrawable(
                new ThemedIconInfo(ThemedIconDelegate.BACK, ThemedIconDelegate.FRONT));
        assertEquals(back(ThemedIconDelegate.icon(activity)), back(late));
        assertNoErrors();
    }

    private void readable() {
        for (int hue = 0; hue < 360; hue += 30) {
            own(hue);
            FastBitmapDrawable themed = ThemedIconDelegate.icon(activity);
            float one = Color.luminance(back(themed)) + 0.05f;
            float other = Color.luminance(front(themed)) + 0.05f;
            float contrast = Math.max(one, other) / Math.min(one, other);
            assertTrue(hue + ": " + contrast, contrast > 4.5f);
        }
        assertNoErrors();
    }

    @Test
    public void everyColorCanBeSeen() {
        readable();
    }

    @Test
    @Config(qualifiers = "w411dp-h891dp-notnight-420dpi")
    public void everyColorCanBeSeenInTheLightTheme() {
        readable();
        FastBitmapDrawable themed = ThemedIconDelegate.icon(activity);
        assertTrue("claro por fuera", Color.luminance(back(themed)) > 0.6f);
    }

    /** Los normales no se tocan. */
    @Test
    public void otherIconsKeepTheirColors() {
        ThemedIconDelegate.icon(activity);
        own(0);
        assertEquals(Color.RED, shot(touched, 0f, "icono-normal").getPixel(75, 75));
    }

    /** El del reloj se pinta de otra manera. */
    @Test
    public void theClockFollowsToo() {
        ThemedIconDelegate.icon(activity);
        Shader stock = new LinearGradient(0, 0, 1, 1, 1, 1, Shader.TileMode.CLAMP);
        ClockDrawableWrapper.ClockAnimationInfo info =
                new ClockDrawableWrapper.ClockAnimationInfo(ThemedIconDelegate.FRONT, stock);
        FastBitmapDrawable clock = new FastBitmapDrawable(info);
        ClockDrawableWrapper.ClockAnimationInfo normal =
                new ClockDrawableWrapper.ClockAnimationInfo(0, stock);
        new FastBitmapDrawable(normal);
        own(0);
        int painted = ((ClockDrawableWrapper.ClockDrawableDelegate) clock.delegate).painted;
        assertEquals(front(ThemedIconDelegate.icon(activity)), painted);
        assertNotEquals(stock, XposedHelpers.getObjectField(info, "shader"));
        assertSame("sin tema, el suyo", stock, XposedHelpers.getObjectField(normal, "shader"));
        assertNoErrors();
    }

    @Test
    public void aFailureBringsAndroidsBack() {
        on();
        at(0f, "puntos-0");
        XposedHelpers.setObjectField(dots.getTag(0x5E000001), "paint", null);
        at(0f, "puntos-falla");
        assertTrue(logged("the page dots have failed"));
        assertEquals("en ese mismo fotograma", 1, dots.stockDrawn);
        touched.setPressed(true);
        idle(400);
        assertEquals("lo demás sigue", 0.88f, icon.scale, 0.002f);
    }
}
