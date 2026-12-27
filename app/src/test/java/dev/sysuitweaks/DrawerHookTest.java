package dev.sysuitweaks;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.animation.ValueAnimator;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.DrawableWrapper;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;

import com.android.launcher3.Launcher;
import com.android.launcher3.allapps.ActivityAllAppsContainerView;
import com.android.launcher3.views.ScrimView;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import de.robv.android.xposed.XposedHelpers;
import dev.sysuitweaks.pill.Glide;
import dev.sysuitweaks.pill.Material;
import dev.sysuitweaks.pill.SearchField;

/** El cajón de apps y su buscador, con lo que hace el launcher con ellos imitado aquí. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "w411dp-h891dp-night-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class DrawerHookTest extends InSystemUi {
    private static final int KEY = 0x5E000001;

    private Launcher launcher;
    private FrameLayout layer;
    private ScrimView scrim;
    private ActivityAllAppsContainerView drawer;
    private EditText field;
    private Drawable stock;

    @Before
    public void setUp() {
        load("com.android.launcher3", Launcher.class);
        launcher = (Launcher) activity;
        layer = new FrameLayout(launcher);
        launcher.setContentView(layer);
        field = ActivityAllAppsContainerView.field(launcher);
        drawer = drawer(launcher, field);
        stock = field.getBackground();
        idle(64);
    }

    private ActivityAllAppsContainerView drawer(Object owner, View search) {
        ActivityAllAppsContainerView made =
                new ActivityAllAppsContainerView(launcher, owner, search);
        layer.removeAllViews();
        scrim = new ScrimView(launcher);
        scrim.drawer = made;
        made.mScrimView = scrim;
        layer.addView(scrim);
        layer.addView(made);
        made.onFinishInflate();
        return made;
    }

    private void on() {
        set(p -> p.putInt("drawer_enabled", 1));
    }

    /** Lo último que se ha pintado, con lo que se sale por los lados. */
    private RectF shape() {
        return (RectF) XposedHelpers.getObjectField(
                XposedHelpers.getObjectField(drawer.getTag(KEY), "card"), "shape");
    }

    private float lit() {
        return ((Glide) XposedHelpers.getObjectField(
                field.getBackground(), "focus")).get();
    }

    @Test
    public void offByDefault() {
        Bitmap image = shot(layer, 0f, "cajon-android");
        assertEquals(1, drawer.stockDrawn);
        assertEquals(ActivityAllAppsContainerView.SHEET, image.getPixel(540, 1500));
        assertSame(stock, field.getBackground());
        assertNull(drawer.getTag(KEY));
        assertNull(drawer.handle.getBackgroundTintList());
        assertNoErrors();
    }

    @Test
    public void wearsTheStyle() {
        int padding = field.getPaddingLeft();
        on();
        Bitmap image = shot(layer, 0f, "cajon-abierto");
        assertEquals("solo el nuestro", 0, drawer.stockDrawn);
        assertNotEquals(ActivityAllAppsContainerView.SHEET, image.getPixel(540, 1500));
        assertTrue(field.getBackground() instanceof SearchField);
        assertEquals(Color.WHITE, field.getCurrentTextColor());
        assertNotEquals(Color.MAGENTA, field.getCurrentHintTextColor());
        assertNotNull(drawer.handle.getBackgroundTintList());
        assertEquals("lo que se escribe no se mueve", padding, field.getPaddingLeft());
        assertNoErrors();
    }

    /** Las líneas de los lados y de abajo quedan fuera de la pantalla. */
    @Test
    public void onlyTheTopCornersShow() {
        on();
        shot(layer, 0f, "cajon-abierto");
        RectF shape = shape();
        assertEquals(ActivityAllAppsContainerView.TOP, shape.top, 0f);
        assertTrue(shape.left < -1.5f * launcher.getResources().getDisplayMetrics().density);
        assertTrue(shape.right > layer.getWidth());
        assertTrue(shape.bottom >= layer.getHeight() + dp(12));
    }

    /** El sitio lo dice el launcher: sube con el dedo y encoge con el gesto de volver. */
    @Test
    public void goesWhereTheLauncherSays() {
        on();
        drawer.setTranslationY(600f);
        shot(layer, 0f, "cajon-subiendo");
        assertEquals(ActivityAllAppsContainerView.TOP + 600f, shape().top, 0f);
        drawer.setTranslationY(0f);
        scrim.scale = 0.9f;
        shot(layer, 0f, "cajon-volviendo");
        View sheet = drawer.mBottomSheetBackground;
        assertEquals(sheet.getTop() + 0.1f * (sheet.getHeight() - drawer.getHeight() / 2),
                shape().top, 0.5f);
        assertEquals(0.05f * sheet.getWidth() - dp(2), shape().left, 1f);
        assertEquals(0.95f * sheet.getWidth() + dp(2), shape().right, 1f);
    }

    /** Uno entero: aquí las ventanas no se dibujan solas. */
    private void frame(float y) {
        idle(16);
        drawer.setTranslationY(y);
        layer.getViewTreeObserver().dispatchOnPreDraw();
    }

    /** Lo abre el launcher, a esa velocidad, y se para de golpe. */
    private void rise(int frames) {
        for (int i = 1; i <= frames; i++) frame(1800f * (1f - (float) i / frames));
    }

    /** Los píxeles que se queda atrás. */
    private static float behind(View view) {
        Matrix matrix = view.getAnimationMatrix();
        if (matrix == null) return 0f;
        float[] middle = {view.getWidth() / 2f, view.getHeight() / 2f};
        matrix.mapPoints(middle);
        return middle[1] - view.getHeight() / 2f;
    }

    private View app(int row) {
        return drawer.list.getChildAt(4 * row);
    }

    /** Lo de abajo va más rezagado, y todo acaba en su sitio. */
    @Test
    public void theAppsTrailBehindTheSheet() {
        on();
        frame(1800f);
        rise(14);
        shot(layer, 0f, "cajon-llegando");
        float last = 0f;
        for (int row = 0; row < 6; row++) {
            float behind = behind(app(row));
            assertTrue("fila " + row + ": " + behind + " tras " + last, behind > last);
            last = behind;
        }
        assertTrue("se nota: " + last, last > dp(25));
        assertTrue("sin exagerar: " + last, last < dp(150));
        assertTrue(behind(field) > 0f && behind(field) < behind(app(0)));
        assertTrue("la barrita sube con el borde", behind(drawer.handle) < 0f);
        for (int i = 0; i < 90; i++) frame(0f);
        for (int i = 0; i < 24; i++) assertNull(drawer.list.getChildAt(i).getAnimationMatrix());
        for (View view : new View[] {field, drawer.mHeader, drawer.handle}) {
            assertNull(view.getAnimationMatrix());
        }
        assertNoErrors();
    }

    /** Al cerrarlo lo de dentro se queda arriba, y fuera de la pantalla ya no hay nada que mover. */
    @Test
    public void closingLeavesNothingMoved() {
        on();
        for (int i = 1; i <= 8; i++) frame(150f * i);
        assertTrue(behind(app(4)) < behind(app(1)) && behind(app(1)) < 0f);
        assertEquals("la primera se cortaría", 0f, behind(app(0)), 0f);
        assertEquals(0f, behind(field), 0f);
        assertTrue("sin montarse", behind(app(4)) - behind(app(3)) > -60f);
        shot(layer, 0f, "cajon-cerrando");
        frame(layer.getRootView().getHeight());
        assertNull(app(4).getAnimationMatrix());
        assertNoErrors();
    }

    /** P. ej. al volver de una app con el cajón abierto: el launcher lo pone ya arriba. */
    @Test
    public void aJumpIsNotAMovement() {
        on();
        frame(1800f);
        frame(0f);
        assertNull(app(5).getAnimationMatrix());
    }

    @Test
    public void withoutAnimationsNothingTrails() {
        on();
        XposedHelpers.callStaticMethod(ValueAnimator.class, "setDurationScale", 0f);
        try {
            frame(1800f);
            rise(14);
            assertNull(app(5).getAnimationMatrix());
        } finally {
            XposedHelpers.callStaticMethod(ValueAnimator.class, "setDurationScale", 1f);
        }
    }

    /** Combado, mide y pinta lo mismo por los lados: no hay junta ni salto al enderezarse. */
    @Test
    public void theEdgeBendsAndStraightens() {
        on();
        frame(1800f);
        rise(14);
        Bitmap image = shot(layer, 0f, "cajon-llegando");
        int above = ActivityAllAppsContainerView.TOP - dp(4);
        assertNotEquals("sube por el medio",
                wallpaper(image.getWidth(), image.getHeight()).getPixel(540, above),
                image.getPixel(540, above));
        for (int y = 200; y < 420; y++) {
            int step = Math.abs(Color.green(image.getPixel(20, y)) - Color.green(image.getPixel(20, y - 1)));
            assertTrue("junta en " + y, y < 270 || step < 6);
        }
        for (int i = 0; i < 90; i++) frame(0f);
        image = shot(layer, 0f, "cajon-quieto");
        assertEquals(wallpaper(image.getWidth(), image.getHeight()).getPixel(540, above),
                image.getPixel(540, above));
    }

    @Test
    public void turningItOffMidwayLeavesNothingMoved() {
        on();
        frame(1800f);
        rise(14);
        set(p -> p.putInt("drawer_enabled", 0));
        assertNull(app(5).getAnimationMatrix());
        rise(14);
        assertNull(app(5).getAnimationMatrix());
        assertNoErrors();
    }

    /** Si Android quita el desenfoque, p. ej. al ahorrar batería, que no se lean los iconos de detrás. */
    @Test
    public void withoutBlurItCoversMore() {
        set(p -> p.putInt("drawer_enabled", 1).putInt("panel_opacity", 40));
        int clear = Color.red(shot(layer, 0f, "cajon-translucido").getPixel(540, 1500));
        drawer.blurred = false;
        int solid = Color.red(shot(layer, 0f, "cajon-sin-desenfoque").getPixel(540, 1500));
        assertTrue(clear + " y " + solid, clear > 40 && solid < 20);
    }

    /** El launcher repone el fondo del buscador con cada desplazamiento. */
    @Test
    public void theFieldStaysWhileScrolling() {
        on();
        Drawable mine = field.getBackground();
        for (int y = 0; y < 400; y += 20) {
            drawer.updateHeaderScroll(y);
            assertSame(mine, field.getBackground());
        }
        assertNoErrors();
    }

    /** Otro módulo envuelve el fondo del buscador en uno suyo: no hay que pelearse con él. */
    @Test
    public void livesWithAnotherModulesWrapper() {
        layer.removeAllViews();
        int[] wrapped = {0};
        field = new EditText(launcher) {
            @Override
            public void setBackgroundDrawable(Drawable background) {
                if (background != null && !(background instanceof DrawableWrapper)) {
                    wrapped[0]++;
                    background = new DrawableWrapper(background) {};
                }
                super.setBackgroundDrawable(background);
            }
        };
        drawer = drawer(launcher, field);
        on();
        Drawable wrapper = field.getBackground();
        assertTrue(((DrawableWrapper) wrapper).getDrawable() instanceof SearchField);
        int before = wrapped[0];
        for (int y = 0; y < 400; y += 20) drawer.updateHeaderScroll(y);
        assertSame(wrapper, field.getBackground());
        assertEquals(before, wrapped[0]);
        assertNoErrors();
    }

    @Test
    public void lightsUpWhileWriting() {
        on();
        set(p -> p.putInt("island_outline", 1));
        field.setFocusableInTouchMode(true);
        View other = new View(launcher);
        other.setFocusableInTouchMode(true);
        layer.addView(other, 1, 1);
        other.requestFocus();
        idle(600);
        assertEquals(0f, lit(), 0.01f);
        shot(layer, 0f, "cajon-buscador");
        field.requestFocus();
        idle(80);
        assertTrue("poco a poco", lit() > 0f && lit() < 0.95f);
        idle(900);
        assertEquals(1f, lit(), 0.01f);
        Bitmap image = shot(layer, 0f, "cajon-escribiendo");
        int inside = image.getPixel(540, field.getTop() + 40);
        for (int y : new int[] {field.getTop() + 2, field.getBottom() - 3}) {
            assertTrue("la línea no se corta", Color.blue(image.getPixel(540, y)) > Color.blue(inside) + 60);
        }
        other.requestFocus();
        idle(900);
        assertEquals(0f, lit(), 0.01f);
    }

    @Test
    public void turningItOffBringsAndroidsBack() {
        on();
        shot(layer, 0f, "cajon-abierto");
        set(p -> p.putInt("drawer_enabled", 0));
        Bitmap image = shot(layer, 0f, "cajon-apagado");
        assertEquals(ActivityAllAppsContainerView.SHEET, image.getPixel(540, 1500));
        assertSame(stock, field.getBackground());
        assertEquals(Color.CYAN, field.getCurrentTextColor());
        assertEquals(Color.MAGENTA, field.getCurrentHintTextColor());
        assertNull(field.getCompoundDrawableTintList());
        assertNull(drawer.handle.getBackgroundTintList());
        drawer.updateHeaderScroll(30);
        assertNotSame("y ya no se toca", SearchField.class, field.getBackground().getClass());
        assertNoErrors();
    }

    /** Uno nuevo, p. ej. al cambiar al tema claro, ya sale vestido. */
    @Test
    public void aNewDrawerComesDressed() {
        on();
        field = ActivityAllAppsContainerView.field(launcher);
        drawer = drawer(launcher, field);
        assertNotNull(drawer.getTag(KEY));
        assertTrue(field.getBackground() instanceof SearchField);
    }

    /** La barra de tareas de las pantallas grandes tiene un cajón propio. */
    @Test
    public void onlyTheLaunchersOwn() {
        drawer = drawer(new Object(), ActivityAllAppsContainerView.field(launcher));
        on();
        idle(64);
        shot(layer, 0f, "cajon-otro");
        assertNull(drawer.getTag(KEY));
        assertEquals(1, drawer.stockDrawn);
        assertNoErrors();
    }

    /** Hay quien quita el buscador. */
    @Test
    public void withoutASearchFieldTheSheetIsStillOurs() {
        drawer = drawer(launcher, new View(launcher));
        on();
        idle(64);
        shot(layer, 0f, "cajon-sin-buscador");
        drawer.updateHeaderScroll(40);
        assertEquals(0, drawer.stockDrawn);
        assertNoErrors();
    }

    @Test
    public void everyMaterialDraws() {
        for (Material material : Material.values()) {
            set(p -> p.putInt("drawer_enabled", 1).putString("pill_material", material.name()));
            shot(layer, 0f, "cajon-" + material.name().toLowerCase());
        }
        assertEquals(0, drawer.stockDrawn);
        assertNoErrors();
    }

    @Test
    public void aFailureBringsAndroidsBack() {
        on();
        XposedHelpers.setObjectField(drawer.getTag(KEY), "card", null);
        shot(layer, 0f, "cajon-falla");
        assertTrue(logged("the app drawer has failed"));
        assertEquals("en ese mismo fotograma", 1, drawer.stockDrawn);
        assertSame(stock, field.getBackground());
        assertNull(drawer.getTag(KEY));
    }
}
