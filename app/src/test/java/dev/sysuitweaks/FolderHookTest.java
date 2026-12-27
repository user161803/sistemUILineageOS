package dev.sysuitweaks;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.TextView;

import com.android.launcher3.BubbleTextView;
import com.android.launcher3.CellLayout;
import com.android.launcher3.Launcher;
import com.android.launcher3.Workspace;
import com.android.launcher3.folder.Folder;
import com.android.launcher3.folder.FolderAnimationSpringBuilderManager;
import com.android.launcher3.folder.FolderIcon;
import com.android.launcher3.folder.PreviewBackground;
import com.android.launcher3.graphics.PathWrapper;
import com.android.launcher3.pageindicators.PageIndicatorDots;
import com.android.launcher3.views.BaseDragLayer;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.lang.reflect.Proxy;
import java.util.List;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import dev.sysuitweaks.anim.Motion;

/** Las carpetas del launcher, con lo que él hace con ellas imitado aquí. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "w411dp-h891dp-night-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class FolderHookTest extends InSystemUi {
    private static final List<String> APPS = List.of("uno", "dos", "tres", "cuatro", "cinco");
    private static final int ICON = 150;

    /** Uno con el desenfoque entre ventanas encendido. */
    public static final class Blurring extends Launcher {
        @Override
        public Object getSystemService(String name) {
            Object service = super.getSystemService(name);
            if (!WINDOW_SERVICE.equals(name)) return service;
            return Proxy.newProxyInstance(getClass().getClassLoader(),
                    new Class<?>[] {WindowManager.class}, (proxy, method, args) ->
                            method.getName().equals("isCrossWindowBlurEnabled") ? (Object) true
                                    : method.invoke(service, args));
        }
    }

    private Launcher launcher;
    private BaseDragLayer layer;
    private CellLayout first;
    private FolderIcon icon;
    private Folder folder;

    @Before
    public void setUp() {
        load("com.android.launcher3", Blurring.class);
        launcher = (Launcher) activity;
        layer = new BaseDragLayer(launcher);
        View dots = new View(launcher);
        Workspace workspace = new Blurred(launcher, dots);
        first = new CellLayout(launcher);
        workspace.addView(first);
        layer.addView(workspace);
        launcher.workspace = workspace;
        launcher.hotseat = new Blurred(launcher, null);
        launcher.setContentView(layer);
        icon = icon(first, 600, 1200);
        folder = new Folder(launcher, layer, icon);
        folder.place(260, 900, 700, 800);
        idle(64);
    }

    private FolderIcon icon(CellLayout page, int x, int y) {
        FolderIcon made = new FolderIcon(launcher);
        made.mBackground.size = ICON;
        made.mBackground.x = made.mBackground.y = 20;
        FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(190, 260);
        at.leftMargin = x;
        at.topMargin = y;
        page.addView(made, at);
        return made;
    }

    private void open() {
        folder.animateOpen(APPS, 0);
        clip(0f);
        frame();
    }

    /** Uno entero: aquí las ventanas no se dibujan solas. */
    private void frame() {
        idle(16);
        folder.getViewTreeObserver().dispatchOnPreDraw();
        idle(16);
    }

    /** Hasta dónde la ha destapado Android; 1 y luego nada, como hace él. */
    private void clip(float part) {
        PathWrapper path = new PathWrapper();
        RectF from = new RectF(360, 320, 360 + ICON, 320 + ICON);
        // Android la mueve y la destapa a la vez: medido desde ella, su esquina no se mueve.
        path.set(0, 0, from.width() + (700 - from.width()) * part,
                from.height() + (800 - from.height()) * part, 75f + (corner() - 75f) * part);
        folder.setClipPath(path);
    }

    private float corner() {
        return folder.mBackground.getCornerRadius();
    }

    private RectF shape() {
        Object card = XposedHelpers.getObjectField(
                XposedHelpers.getObjectField(folder.getTag(0x5E000001), "card"), "drop");
        return (RectF) XposedHelpers.getObjectField(card, "shape");
    }

    @Test
    public void offByDefault() {
        shot(layer, 0f, "carpeta-cerrada-android");
        assertTrue(icon.mBackground.stockDrawn > 0);
        open();
        assertEquals(255, folder.mBackground.getAlpha());
        assertEquals(Folder.STOCK_CORNER, corner(), 0f);
        assertEquals(0.8f, folder.springs.shape.damping, 0f);
        assertEquals(BubbleTextView.STOCK, label().getCurrentTextColor());
        assertEquals(0f, launcher.depth.widgetDepth.value, 0f);
        assertNoErrors();
    }

    /** Se nota al momento, en las que ya se veían, y también al quitarlo. */
    @Test
    public void closed_takesThePillsMaterial() {
        shot(layer, 0f, "carpeta-cerrada-android");
        set(p -> p.putInt("folders_enabled", 1));
        icon.mBackground.stockDrawn = 0;
        Bitmap image = shot(layer, 0f, "carpeta-cerrada");
        assertEquals(0, icon.mBackground.stockDrawn);
        assertNotEquals(PreviewBackground.STOCK, image.getPixel(695, 1295));
        assertNotEquals("algo hay", wallpaper(image.getWidth(), image.getHeight()).getPixel(695, 1295),
                image.getPixel(695, 1295));
        set(p -> p.putInt("folders_enabled", 0));
        shot(layer, 0f, "carpeta-cerrada-android");
        assertTrue(icon.mBackground.stockDrawn > 0);
        assertNoErrors();
    }

    /** Con otra forma de icono elegida en los ajustes del launcher. */
    @Test
    public void closed_keepsTheChosenShape() {
        Path cookie = new Path();
        for (int i = 0; i < 8; i++) {
            double angle = Math.PI * i / 4;
            Path bite = new Path();
            bite.addCircle(95 + (float) Math.cos(angle) * 48, 95 + (float) Math.sin(angle) * 48, 27,
                    Path.Direction.CW);
            cookie.op(bite, Path.Op.UNION);
        }
        Path middle = new Path();
        middle.addCircle(95, 95, 50, Path.Direction.CW);
        cookie.op(middle, Path.Op.UNION);
        icon.mBackground.strange = cookie;
        set(p -> p.putInt("folders_enabled", 1));
        icon.mBackground.stockDrawn = 0;
        Bitmap image = shot(layer, 0f, "carpeta-cerrada-galleta");
        assertEquals(0, icon.mBackground.stockDrawn);
        assertNotEquals(PreviewBackground.STOCK, image.getPixel(695, 1295));
        assertNoErrors();
    }

    /** Al soltar una app encima de otra, la dibuja la página, que todavía no tiene carpeta. */
    @Test
    public void closed_alsoWhileItIsBeingMade() {
        set(p -> p.putInt("folders_enabled", 1));
        PreviewBackground coming = new PreviewBackground();
        coming.size = ICON;
        coming.delegateDrawing(first, 1, 2);
        Bitmap image = shot(layer, 0f, "carpeta-naciendo");
        assertEquals(0, coming.stockDrawn);
        assertNotEquals(PreviewBackground.STOCK, image.getPixel(275, 475));
        assertNoErrors();
    }

    /** Al pasar de página no se vuelve a pintar: enseña lo que tendrá detrás al pararse. */
    @Test
    public void closed_looksThroughAsIfItsPageWereStill() {
        set(p -> p.putInt("folders_enabled", 1));
        CellLayout second = new CellLayout(launcher);
        launcher.workspace.addView(second);
        FolderIcon other = icon(second, 600, 1200);
        idle(64);
        launcher.workspace.scrollTo(400, 0);
        shot(layer, 0f, "carpeta-pasando-pagina");
        assertEquals(600, origin(icon)[0]);
        assertEquals(600, origin(other)[0]);
        assertEquals(origin(icon)[1], origin(other)[1]);
        assertNoErrors();
    }

    private static int[] origin(View view) {
        Object pane = XposedHelpers.getObjectField(view.getTag(0x5E000001), "pane");
        return (int[]) XposedHelpers.getObjectField(
                XposedHelpers.getObjectField(pane, "surface"), "origin");
    }

    private TextView label() {
        return (TextView) ((CellLayout) folder.mContent.getChildAt(0)).getChildAt(0);
    }

    @Test
    public void open_hidesAndroidsAndWritesInItsOwnColor() {
        set(p -> p.putInt("folders_enabled", 1));
        open();
        assertEquals(0, folder.mBackground.getAlpha());
        assertNotEquals(Folder.STOCK_CORNER, corner(), 1f);
        int ink = label().getCurrentTextColor();
        assertNotEquals(BubbleTextView.STOCK, ink);
        assertEquals(ink, folder.mFolderName.getCurrentTextColor());
        assertEquals(ink, folder.mPageIndicator.color());
        assertEquals(ink, folder.mLeftArrow.getForegroundTintList().getDefaultColor());
        assertEquals("al soltar otra dentro", ink,
                ((TextView) folder.mContent.createNewView(null)).getCurrentTextColor());

        // Al apagarlo con ella abierta, todo como estaba.
        set(p -> p.putInt("folders_enabled", 0));
        assertEquals(255, folder.mBackground.getAlpha());
        assertEquals(Folder.STOCK_CORNER, corner(), 0f);
        assertEquals(BubbleTextView.STOCK, label().getCurrentTextColor());
        assertEquals(PageIndicatorDots.STOCK, folder.mPageIndicator.color());
        assertNull(folder.mLeftArrow.getForegroundTintList());
        assertEquals(BubbleTextView.STOCK,
                ((TextView) folder.mContent.createNewView(null)).getCurrentTextColor());
        assertNoErrors();
    }

    /** Sale justo de su icono, a mitad de camino el lado que más viaja va por delante, y llega entera. */
    @Test
    public void open_comesOutLikeADrop() {
        set(p -> p.putInt("folders_enabled", 1));
        open();
        shot(layer, 0f, "carpeta-abre-0");
        assertEquals(new RectF(0, 0, ICON, ICON), rounded(shape()));
        clip(0.4f);
        frame();
        Bitmap image = shot(layer, 0f, "carpeta-abre-40");
        assertNotEquals(Folder.STOCK, image.getPixel(260 + 60, 900 + 60));
        RectF half = new RectF(shape());
        assertTrue("arriba, que viaja más, se adelanta: " + half, half.top < 0f || half.left < 0f);
        assertTrue(half.width() > ICON && half.width() < 700 * 1.2f);
        clip(1f);
        frame();
        assertEquals(new RectF(0, 0, 700, 800), rounded(shape()));
        folder.setClipPath(null);
        frame();
        assertEquals(new RectF(0, 0, 700, 800), shape());
        image = shot(layer, 0f, "carpeta-abierta");
        assertNotEquals(Folder.STOCK, image.getPixel(600, 1300));
        assertNoErrors();
    }

    private static RectF rounded(RectF one) {
        return new RectF(Math.round(one.left), Math.round(one.top),
                Math.round(one.right), Math.round(one.bottom));
    }

    /** Se mueve con el carácter elegido en Style, y lo que solo se funde no rebota. */
    @Test
    public void moves_likeEverythingElse() {
        set(p -> p.putInt("folders_enabled", 1).putString("motion", Motion.values()[0].name()));
        for (Motion motion : Motion.values()) {
            set(p -> p.putString("motion", motion.name()));
            folder.springs.createAnimatorSet(true);
            float opens = folder.springs.shape.damping;
            float pace = motion.pace() * motion.pace();
            assertEquals(FolderAnimationSpringBuilderManager.STIFFNESS / pace,
                    folder.springs.shape.stiffness, 0.5f);
            assertEquals(FolderAnimationSpringBuilderManager.STIFFNESS / pace,
                    folder.springs.fade.stiffness, 0.5f);
            assertEquals(0.95f, folder.springs.fade.damping, 0f);
            folder.springs.createAnimatorSet(false);
            assertTrue(opens <= folder.springs.shape.damping);
            assertTrue("el muelle de Android no admite 1", folder.springs.shape.damping < 1f);
        }
        assertNoErrors();
    }

    /** Lo de detrás se desenfoca a la vez que se abre, y al cerrarse no queda nada puesto. */
    @Test
    public void blursWhatIsBehind() {
        set(p -> p.putInt("folders_enabled", 1));
        open();
        assertEquals(0f, launcher.depth.widgetDepth.value, 0f);
        clip(0.5f);
        frame();
        float half = launcher.depth.widgetDepth.value;
        assertTrue(half > 0f);
        folder.setClipPath(null);
        frame();
        assertTrue(launcher.depth.widgetDepth.value > half);
        assertNotNull(effect(launcher.workspace));
        assertNotNull(effect(launcher.hotseat));
        // El launcher se lo quita a veces, y se le vuelve a poner.
        launcher.workspace.setRenderEffect(null);
        frame();
        assertNotNull(effect(launcher.workspace));
        folder.closeComplete();
        idle(32);
        assertEquals(0f, launcher.depth.widgetDepth.value, 0f);
        assertNull(effect(launcher.workspace));
        assertNull(effect(launcher.hotseat));

        set(p -> p.putInt("folders_blur", 0));
        open();
        folder.setClipPath(null);
        frame();
        assertEquals(0f, launcher.depth.widgetDepth.value, 0f);
        assertNull(effect(launcher.workspace));
        assertNoErrors();
    }

    /** Android no dice cuál tiene puesto. */
    private static final class Blurred extends Workspace {
        RenderEffect effect;

        Blurred(Context context, View dots) {
            super(context, dots);
        }

        @Override
        public void setRenderEffect(RenderEffect effect) {
            super.setRenderEffect(effect);
            this.effect = effect;
        }
    }

    private static Object effect(View view) {
        return ((Blurred) view).effect;
    }

    /** Pixel Launcher Enhanced vuelve a poner opaco el de Android cada vez que se abre una. */
    @Test
    public void anotherModulePutsAndroidsBack_onlyOursIsSeen() {
        XposedHelpers.findAndHookMethod(Folder.class, "animateOpen", List.class, int.class,
                new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        ((Folder) param.thisObject).mBackground.setAlpha(255);
                    }
                });
        set(p -> p.putInt("folders_enabled", 1));
        for (int i = 0; i < 2; i++) {
            open();
            assertEquals(0, folder.mBackground.getAlpha());
            clip(0.4f);
            frame();
            Bitmap image = shot(layer, 0f, "carpeta-otro-modulo");
            assertNotEquals(Folder.STOCK, image.getPixel(260 + 100, 900 + 100));
            Outline outline = new Outline();
            folder.mBackground.getOutline(outline);
            assertEquals("ni su sombra", 0f, outline.getAlpha(), 0f);
            folder.closeComplete();
            idle(32);
        }
        assertEquals("se dice una vez", 1,
                XposedBridge.LOG.stream().filter(l -> l.contains("another module")).count());
    }

    /** Con una sola app dentro, el launcher ni la abre. */
    @Test
    public void onlyOneInside_nothingHappens() {
        set(p -> p.putInt("folders_enabled", 1));
        folder.animateOpen(List.of("uno"), 0);
        idle(32);
        assertNull(folder.getParent());
        assertEquals(0f, launcher.depth.widgetDepth.value, 0f);
        assertNoErrors();
    }

    /** Si algo no cuadra, vuelven las de Android, también la que esté abierta. */
    @Test
    public void ifItFails_theyAreAndroidsAgain() {
        set(p -> p.putInt("folders_enabled", 1));
        open();
        XposedHelpers.setObjectField(icon, "mBackground", new PreviewBackground() {
            @Override
            public PathWrapper getClipPath() {
                return null;
            }
        });
        icon.mBackground.setInvalidateDelegate(icon);
        try {
            shot(layer, 0f, "carpeta-falla");
        } catch (AssertionError stock) {
            // El propio launcher tampoco puede dibujarla así.
        }
        assertTrue(logged("the folders have failed"));
        assertEquals(255, folder.mBackground.getAlpha());
        assertEquals(0f, launcher.depth.widgetDepth.value, 0f);
        icon.mBackground = new PreviewBackground();
        icon.mBackground.size = ICON;
        shot(layer, 0f, "carpeta-falla");
        assertTrue(icon.mBackground.stockDrawn > 0);
    }

    /** Solo se mete lo del launcher: la isla y lo demás son de SystemUI. */
    @Test
    public void onlyTheLaunchersPartsAreInstalledHere() {
        assertEquals(7, XposedBridge.LOG.stream().filter(l -> l.contains(": active: ")).count());
        assertTrue(logged("folders"));
        assertTrue(logged("long-press menu"));
        assertTrue(logged("app drawer"));
        assertTrue(logged("page dots") && logged("icon press") && logged("icon colors"));
        assertTrue(logged("recent apps"));
        assertFalse(logged("island"));
        assertEquals(Color.GREEN, PreviewBackground.STOCK);
    }
}
