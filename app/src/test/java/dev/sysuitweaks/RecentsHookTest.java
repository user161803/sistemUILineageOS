package dev.sysuitweaks;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.android.launcher3.Launcher;
import com.android.launcher3.uioverrides.states.OverviewState;
import com.android.launcher3.views.BaseDragLayer;
import com.android.quickstep.BaseContainerInterface;
import com.android.quickstep.FullscreenDrawParams;
import com.android.quickstep.util.TaskCornerRadius;
import com.android.quickstep.util.TaskViewSimulator;
import com.android.quickstep.views.DesktopTaskView;
import com.android.quickstep.views.IconAppChipView;
import com.android.quickstep.views.OverviewActionsView;
import com.android.quickstep.views.RecentsView;
import com.android.quickstep.views.TaskMenuView;
import com.android.quickstep.views.TaskView;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.util.ArrayList;
import java.util.List;

import de.robv.android.xposed.XposedHelpers;
import dev.sysuitweaks.pill.CardLayout;
import dev.sysuitweaks.pill.MenuCard;
import dev.sysuitweaks.pill.Slab;

/** Las apps recientes, con lo que hace el launcher con ellas imitado aquí. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "w411dp-h891dp-night-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class RecentsHookTest extends InSystemUi {
    private static final int RED = 0xFFD02020;
    private static final int BLUE = 0xFF2040D0;

    private BaseDragLayer layer;
    private RecentsView recents;
    private OverviewActionsView actions;
    private TaskView first;
    private TaskView second;

    @Before
    public void setUp() {
        load("com.android.launcher3", Launcher.class);
        layer = new BaseDragLayer(activity);
        recents = new RecentsView(activity);
        recents.setVisibility(View.INVISIBLE);
        layer.addView(recents, new FrameLayout.LayoutParams(-1, -1));
        actions = new OverviewActionsView(activity);
        FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        layer.addView(actions, at);
        activity.setContentView(layer);
        recents.init(actions);
        first = card(new ColorDrawable(RED));
        second = card(new ColorDrawable(BLUE));
        recents.add(second, 1);
        recents.add(first, 0);
        idle(64);
    }

    private TaskView card(Drawable... icons) {
        return new TaskView(activity, icons);
    }

    private void on(int outline) {
        set(p -> p.putInt("recents_enabled", 1).putInt("island_outline", outline)
                .putString("island_tint", "CONTENT"));
    }

    private void open() {
        recents.setVisibility(View.VISIBLE);
        frame();
    }

    /** Uno entero: aquí las ventanas no se dibujan solas. */
    private void frame() {
        idle(16);
        layer.getViewTreeObserver().dispatchOnPreDraw();
    }

    private void frames(int millis) {
        for (int i = 0; i < millis / 16; i++) frame();
    }

    private static float radius(View view) {
        Outline outline = new Outline();
        view.getOutlineProvider().getOutline(view, outline);
        return outline.getRadius();
    }

    /** Lo que se ve dentro de la tarjeta de en medio, a media altura y pegado al borde. */
    private static int edge(Bitmap image) {
        return image.getPixel((1080 - RecentsView.CARD_WIDTH) / 2 + 2, 1300);
    }

    private static boolean isRed(int color) {
        return Color.red(color) > Color.green(color) + 40 && Color.red(color) > Color.blue(color) + 40;
    }

    @Test
    public void offByDefault() {
        set(p -> p.putInt("island_outline", 1));
        open();
        frames(200);
        Bitmap image = shot(layer, 0.3f, "recientes-android");
        assertFalse(isRed(edge(image)));
        assertEquals(TaskCornerRadius.STOCK, first.thumbs.get(0).getCornerRadius(), 0f);
        assertTrue(first.chips.get(0).getBackground() instanceof ColorDrawable);
        assertTrue(actions.mScreenshot.getBackground() instanceof GradientDrawable);
        assertEquals(OverviewActionsView.TEXT, actions.mScreenshot.getCurrentTextColor());
        assertNoErrors();
    }

    /** Las que ya estaban hechas cuando llegan los ajustes, también. */
    @Test
    public void cornersOfTheStyle() {
        on(0);
        open();
        assertEquals(dp(38), TaskCornerRadius.get(activity), 1f);
        assertEquals(dp(38), first.thumbs.get(0).getCornerRadius(), 1f);
        assertEquals(dp(38), second.thumbs.get(0).getCornerRadius(), 1f);
        set(p -> p.putInt("recents_enabled", 1).putInt("pill_corners", 40));
        frame();
        assertEquals(dp(15.2f), first.thumbs.get(0).getCornerRadius(), 1f);
        // A pantalla completa, las de la pantalla.
        first.setFullscreenProgress(1f);
        assertEquals(FullscreenDrawParams.WINDOW, first.thumbs.get(0).getCornerRadius(), 0f);
        first.setFullscreenProgress(0f);
        set(p -> p.putInt("recents_enabled", 1).putInt("recents_corners", 0));
        frame();
        assertEquals(TaskCornerRadius.STOCK, first.thumbs.get(0).getCornerRadius(), 0f);
        assertNoErrors();
    }

    /** Una que estaba guardada con las de Android y sale después. */
    @Test
    public void corners_ofOneThatWasWaiting() {
        TaskView waiting = card(new ColorDrawable(Color.GREEN));
        on(0);
        open();
        assertEquals(TaskCornerRadius.STOCK, waiting.thumbs.get(0).getCornerRadius(), 0f);
        recents.add(waiting, 2);
        frame();
        assertEquals(dp(38), waiting.thumbs.get(0).getCornerRadius(), 1f);
        assertNoErrors();
    }

    /** Del color de cada app, más en la de en medio, y según se encoge la app. */
    @Test
    public void outlineInTheColorOfTheApp() {
        on(1);
        first.setFullscreenProgress(1f);
        second.setFullscreenProgress(1f);
        open();
        frames(600);
        assertFalse("a pantalla completa no", isRed(edge(shot(layer, 0.3f, "recientes-llena"))));
        first.setFullscreenProgress(0f);
        second.setFullscreenProgress(0f);
        frames(600);
        Bitmap image = shot(layer, 0.3f, "recientes");
        int near = edge(image);
        assertTrue(Integer.toHexString(near), isRed(near));
        // La de al lado asoma por la izquierda.
        int right = (1080 - RecentsView.CARD_WIDTH) / 2 - 42 - 3;
        int aside = image.getPixel(right, 1300);
        assertTrue(Integer.toHexString(aside), Color.blue(aside) > Color.red(aside) + 15);
        assertTrue("se ve menos", Color.red(aside) > Color.green(near));
        assertNoErrors();
    }

    /** El icono es del launcher: mirarlo no lo mueve. */
    @Test
    public void lookingAtTheIcon_leavesItAlone() {
        Drawable icon = first.chips.get(0).getDrawable();
        icon.setAlpha(120);
        int alpha = icon.getAlpha();
        Rect was = icon.copyBounds();
        on(1);
        open();
        frames(100);
        assertEquals(was, icon.getBounds());
        assertEquals(alpha, icon.getAlpha());
        assertNoErrors();
    }

    /** Sin la línea del estilo, tampoco la llevan. */
    @Test
    public void outline_followsTheStyle() {
        on(0);
        open();
        frames(600);
        assertFalse(isRed(edge(shot(layer, 0.3f, "recientes-sin-linea"))));
        on(1);
        frames(600);
        assertTrue(isRed(edge(shot(layer, 0.3f, "recientes-con-linea"))));
        set(p -> p.putInt("recents_enabled", 0).putInt("island_outline", 1));
        frame();
        assertFalse(isRed(edge(shot(layer, 0.3f, "recientes-apagada"))));
        assertNoErrors();
    }

    /** Los de Android, y los que otro módulo añade más tarde o vuelve a pintar. */
    @Test
    public void dressesWhateverButtonsThereAre() {
        on(1);
        open();
        frames(700);
        assertTrue(actions.mScreenshot.getBackground() instanceof Slab);
        assertNotEquals(OverviewActionsView.TEXT, actions.mScreenshot.getCurrentTextColor());
        assertEquals(actions.mScreenshot.getCurrentTextColor(),
                actions.mScreenshot.getCompoundDrawableTintList().getColorForState(
                        actions.mScreenshot.getDrawableState(), 0));
        Button clear = actions.button("Clear all");
        LinearLayout wrap = new LinearLayout(activity);
        wrap.addView(clear);
        actions.mActionButtons.addView(wrap);
        TextView memory = new TextView(activity);
        memory.setText("3.1 GB free");
        memory.setTextColor(Color.YELLOW);
        actions.addView(memory);
        frame();
        assertTrue(clear.getBackground() instanceof Slab);
        assertNull("un texto suelto no es un botón", memory.getBackground());
        assertEquals(Color.YELLOW, memory.getCurrentTextColor());
        GradientDrawable again = new GradientDrawable();
        memory.setBackground(again);
        clear.setBackground(again);
        frames(700);
        assertTrue(memory.getBackground() instanceof Slab);
        assertTrue(clear.getBackground() instanceof Slab);
        shot(layer, 0.3f, "recientes-botones");
        set(p -> p.putInt("recents_enabled", 1).putInt("recents_buttons", 0));
        assertSame(again, clear.getBackground());
        assertTrue(actions.mScreenshot.getBackground() instanceof GradientDrawable);
        assertEquals(OverviewActionsView.TEXT, actions.mScreenshot.getCurrentTextColor());
        assertEquals(OverviewActionsView.TEXT,
                actions.mScreenshot.getCompoundDrawableTintList().getDefaultColor());
        assertNull(actions.mScreenshot.getAnimationMatrix());
        assertNoErrors();
    }

    /** Uno detrás de otro, y se quedan quietos en su sitio. */
    @Test
    public void buttonsRiseOneAfterAnother() {
        actions.mSplitButton.setVisibility(View.VISIBLE);
        actions.mActionButtons.setAlpha(0f);
        on(1);
        open();
        frames(100);
        actions.mActionButtons.setAlpha(0.2f);
        frame();
        assertTrue("sale de abajo: " + rise(actions.mScreenshot), rise(actions.mScreenshot) > dp(8));
        boolean apart = false;
        float highest = 0f;
        float before = rise(actions.mScreenshot);
        for (int i = 0; i < 90; i++) {
            frame();
            float now = rise(actions.mScreenshot);
            assertTrue("va seguido", Math.abs(now - before) < dp(5));
            before = now;
            apart |= rise(actions.mSplitButton) > now + dp(2);
            highest = Math.min(highest, now);
        }
        assertTrue(apart);
        assertTrue("se pasa un poco: " + highest, highest < 0f && highest > -dp(4));
        assertNull(actions.mScreenshot.getAnimationMatrix());
        assertNull(actions.mSplitButton.getAnimationMatrix());
        assertNoErrors();
    }

    private static float rise(View view) {
        Matrix matrix = view.getAnimationMatrix();
        if (matrix == null) return 0f;
        float[] middle = {view.getWidth() / 2f, view.getHeight() / 2f};
        matrix.mapPoints(middle);
        return middle[1] - view.getHeight() / 2f;
    }

    @Test
    public void sinksWhenTouched() {
        on(1);
        open();
        frames(900);
        Button button = actions.mScreenshot;
        assertNull(button.getAnimationMatrix());
        button.setPressed(true);
        frames(200);
        float[] values = new float[9];
        button.getAnimationMatrix().getValues(values);
        assertEquals(0.92f, values[Matrix.MSCALE_X], 0.01f);
        button.setPressed(false);
        frames(1200);
        assertNull(button.getAnimationMatrix());
        assertNoErrors();
    }

    /** El nombre de la app, con su forma, y en su sitio cuando el launcher lo vuelve a colocar. */
    @Test
    public void dressesTheNameOfTheApp() {
        IconAppChipView chip = first.chips.get(0);
        on(1);
        open();
        frames(700);
        assertTrue(chip.getBackground() instanceof Slab);
        assertNull(chip.iconArrowView.getBackground());
        assertNotEquals(IconAppChipView.TEXT, chip.appTitle.getCurrentTextColor());
        assertEquals(47.5f, radius(chip), 0f);
        RectF shape = (RectF) XposedHelpers.getObjectField(chip.getBackground(), "shape");
        assertEquals(new RectF(chip.location()), shape);
        chip.setIconOrientation();
        frame();
        assertEquals(47.5f, radius(chip), 0f);
        set(p -> p.putInt("recents_enabled", 1).putInt("pill_corners", 50));
        frame();
        assertEquals(23.75f, radius(chip), 0f);
        set(p -> p.putInt("recents_enabled", 0));
        assertEquals(IconAppChipView.STOCK, ((ColorDrawable) chip.getBackground()).getColor());
        assertEquals(IconAppChipView.TEXT, chip.appTitle.getCurrentTextColor());
        assertNotNull(chip.iconArrowView.getBackground());
        assertEquals(73.5f, radius(chip), 0f);
        assertNoErrors();
    }

    private TaskMenuView menu() {
        TaskMenuView menu = new TaskMenuView(activity, first);
        for (String name : new String[] {"App info", "Split screen", "Pause app"}) menu.option(name);
        return menu;
    }

    private static MenuCard cardOf(View menu) {
        return (MenuCard) XposedHelpers.getObjectField(menu.getTag(0x5E000004), "card");
    }

    private static RectF shape(View menu) {
        RectF shape = new RectF((RectF) XposedHelpers.getObjectField(
                XposedHelpers.getObjectField(cardOf(menu), "drop"), "shape"));
        shape.offset(menu.getX(), menu.getY());
        return shape;
    }

    /** Sale de debajo del nombre, que sigue viéndose, y vuelve a él. */
    @Test
    public void menuComesOutOfTheName() {
        on(1);
        open();
        frames(700);
        TaskMenuView menu = menu();
        View row = menu.option("Close");
        menu.show(layer);
        IconAppChipView chip = first.chips.get(0);
        RectF name = new RectF(chip.location());
        name.offset(first.getX() + chip.getLeft(), first.getY() + chip.getTop());
        float most = 0f;
        float before = 0f;
        int widest = 0;
        boolean started = false;
        for (int i = 0; i < 90; i++) {
            frame();
            if (menu.getTag(0x5E000004) == null || cardOf(menu).part() == 0f) continue;
            RectF now = shape(menu);
            if (!started) {
                started = true;
                assertTrue("" + now + name, now.left >= name.left - dp(9) && now.top >= name.top - dp(9));
                assertTrue("aún casi donde el nombre: " + now, now.bottom < name.bottom + dp(40));
            }
            if (i % 3 == 0 && i < 40) shot(layer, 0.3f, "recientes-menu-" + (i / 3));
            float part = cardOf(menu).part();
            assertTrue("va seguido: " + before + " " + part, Math.abs(part - before) < 0.25f);
            before = part;
            most = Math.max(most, part);
            widest = Math.max(widest, chip.location().width());
            assertFalse("no la recorta Android", menu.getClipToOutline());
        }
        assertTrue(started);
        assertEquals(1f, before, 0f);
        assertTrue("se pasa un poco: " + most, most > 1.005f && most < 1.1f);
        assertTrue("el nombre también: " + widest, widest > 568 && widest < 620);
        assertEquals(new Rect(0, 0, 567, 137), chip.location());
        assertEquals(1f, first.menuOpen, 0f);
        assertEquals(1f, menu.getAlpha(), 0f);
        assertEquals(0f, menu.getElevation(), 0f);
        assertNotEquals(TaskMenuView.TEXT,
                ((TextView) ((LinearLayout) row).getChildAt(1)).getCurrentTextColor());
        Bitmap image = shot(layer, 0.3f, "recientes-menu");
        for (int y = Math.round(menu.getY()) + 20; y < menu.getY() + menu.getHeight(); y += 30) {
            int color = image.getPixel(Math.round(menu.getX()) + 500, y);
            assertNotEquals(TaskMenuView.STOCK, color);
            assertNotEquals(TaskMenuView.ROW, color);
        }
        menu.close();
        for (int i = 0; menu.getParent() != null; i++) {
            assertTrue("Android lo quita", i < 60);
            frame();
            assertTrue(cardOf(menu).part() <= before + 0.001f);
            before = cardOf(menu).part();
        }
        assertTrue("ya había vuelto: " + before, before < 0.05f);
        assertEquals(0f, first.menuOpen, 0f);
        assertNoErrors();
    }

    /** Si se cierra a medio abrir, vuelve desde donde estuviera. */
    @Test
    public void menuClosedHalfway() {
        on(1);
        open();
        frames(700);
        TaskMenuView menu = menu();
        menu.show(layer);
        frames(110);
        float part = cardOf(menu).part();
        assertTrue("" + part, part > 0.05f && part < 1f);
        menu.close();
        frame();
        assertEquals(part, cardOf(menu).part(), 0.25f);
        frames(500);
        assertNull(menu.getParent());
        assertNoErrors();
    }

    @Test
    public void menuOfAndroid_whenOff() {
        on(1);
        set(p -> p.putInt("recents_enabled", 1).putInt("recents_buttons", 0));
        open();
        TaskMenuView menu = menu();
        menu.show(layer);
        frames(600);
        assertNull(menu.getTag(0x5E000004));
        assertEquals(TaskMenuView.STOCK, ((ColorDrawable) menu.getBackground()).getColor());
        menu.close();
        frames(500);
        assertNull(menu.getParent());
        assertNoErrors();
    }

    /** Cada app de la pantalla dividida lleva lo suyo. */
    @Test
    public void splitScreen() {
        TaskView both = card(new ColorDrawable(RED), new ColorDrawable(BLUE));
        recents.removeView(first);
        recents.add(both, 0);
        idle(64);
        on(1);
        open();
        frames(700);
        Bitmap image = shot(layer, 0.3f, "recientes-dos");
        int x = (1080 - RecentsView.CARD_WIDTH) / 2 + 2;
        assertTrue(isRed(image.getPixel(x, 700)));
        int below = image.getPixel(x, 1600);
        assertTrue(Color.blue(below) > Color.red(below) + 40);
        for (IconAppChipView chip : both.chips) assertTrue(chip.getBackground() instanceof Slab);
        assertNoErrors();
    }

    /** En modo escritorio las ventanas van y vienen: esa se queda como estaba. */
    @Test
    public void desktopIsLeftAlone() {
        TaskView desktop = new DesktopTaskView(activity, new ColorDrawable(RED));
        recents.add(desktop, 2);
        idle(64);
        on(1);
        open();
        frames(200);
        assertTrue(desktop.chips.get(0).getBackground() instanceof ColorDrawable);
        assertNoErrors();
    }

    // --- colocación ---

    private void layout(CardLayout layout) {
        set(p -> p.putInt("recents_enabled", 1).putString("recents_layout", layout.name()));
    }

    /** Las cuatro esquinas de una tarjeta en la pantalla. */
    private float[] corners(View view) {
        float[] all = {0f, 0f, view.getWidth(), 0f, view.getWidth(), view.getHeight(), 0f, view.getHeight()};
        view.getMatrix().mapPoints(all);
        for (int i = 0; i < all.length; i += 2) {
            all[i] += view.getLeft() - recents.getScrollX();
            all[i + 1] += view.getTop();
        }
        return all;
    }

    private List<TaskView> older(int count) {
        List<TaskView> all = new ArrayList<>(List.of(first, second));
        for (int i = 0; i < count; i++) {
            TaskView card = card(new ColorDrawable(Color.GREEN));
            recents.add(card, 2 + i);
            all.add(card);
        }
        idle(64);
        return all;
    }

    /** La de en medio no se mueve, que ahí encaja la app al encogerse; las demás van a su sitio. */
    @Test
    public void layout_leavesTheMiddleOneAlone() {
        for (CardLayout layout : CardLayout.values()) {
            layout(layout);
            open();
            frames(900);
            String name = layout.name();
            assertEquals(name, 0f, first.getTranslationX(), 0.5f);
            assertEquals(name, 0f, first.getTranslationY(), 0.5f);
            assertEquals(name, 1f, first.getScaleX(), 0.001f);
            assertEquals(name, 0f, first.getRotation(), 0f);
            assertEquals(name, layout == CardLayout.STOCK, second.getScaleX() == 1f);
            shot(layer, 0.3f, "recientes-" + name.toLowerCase());
            recents.setVisibility(View.INVISIBLE);
            frame();
        }
        assertNoErrors();
    }

    @Test
    public void smallerSides_keepTheirDistance() {
        layout(CardLayout.SMALLER);
        List<TaskView> all = older(1);
        open();
        frames(900);
        float gap = RecentsView.STEP - RecentsView.CARD_WIDTH;
        for (int i = 1; i < 3; i++) {
            assertEquals(0.75f, all.get(i).getScaleX(), 0.001f);
            // De su borde derecho al izquierdo de la siguiente.
            assertEquals(gap, corners(all.get(i - 1))[0] - corners(all.get(i))[2], 1.5f);
        }
        assertNoErrors();
    }

    /** Cada una asoma menos que la anterior y queda debajo; las del fondo no se dibujan. */
    @Test
    public void stack_goesUnder() {
        layout(CardLayout.STACK);
        List<TaskView> all = older(4);
        open();
        frames(900);
        float last = Float.MAX_VALUE;
        for (int i = 1; i < 4; i++) {
            TaskView card = all.get(i);
            float peek = corners(all.get(i - 1))[0] - corners(card)[0];
            assertTrue(i + ": " + peek, peek > 0f && peek < last);
            assertTrue(corners(card)[0] > 0f);
            assertTrue(card.getTranslationZ() < all.get(i - 1).getTranslationZ());
            assertEquals(1f, card.getTransitionAlpha(), 0f);
            last = peek;
        }
        assertEquals(0f, all.get(5).getTransitionAlpha(), 0f);
        // Al pasar a la siguiente, la de encima se va hacia la derecha.
        recents.setScrollX(-RecentsView.STEP);
        frame();
        assertEquals(-RecentsView.STEP, second.getTranslationX(), 0.5f);
        assertTrue(corners(first)[0] > corners(second)[2]);
        shot(layer, 0.3f, "recientes-pila-pasada");
        assertNoErrors();
    }

    @Test
    public void wheel_doesNotTouchTheMiddleOne() {
        layout(CardLayout.WHEEL);
        for (int amount : new int[] {0, 50, 100}) {
            set(p -> p.putInt("recents_enabled", 1).putString("recents_layout", "WHEEL")
                    .putInt("recents_amount", amount));
            open();
            frames(900);
            float[] side = corners(second);
            assertTrue(second.getRotation() < 0f);
            for (int i = 0; i < 8; i += 2) {
                assertTrue(amount + ": " + side[i], side[i] <= first.getLeft() + 1f);
            }
        }
        assertNoErrors();
    }

    /** La app de la que se viene es la de verdad, por debajo: tiene que ir donde su tarjeta. */
    @Test
    public void liveApp_followsItsCard() {
        for (CardLayout layout : new CardLayout[] {
                CardLayout.SMALLER, CardLayout.STACK, CardLayout.WHEEL}) {
            layout(layout);
            TaskViewSimulator app = recents.live(first);
            open();
            frames(900);
            assertTrue("en medio no hace falta", app.isPlain());
            for (int scroll : new int[] {-200, -776, -400, 0}) {
                recents.setScrollX(scroll);
                int before = recents.redrawn;
                frame();
                assertArrayEquals(layout + " " + scroll, corners(first), app.corners(-scroll), 1f);
                assertTrue(recents.redrawn > before);
            }
            recents.setVisibility(View.INVISIBLE);
            frame();
        }
        assertNoErrors();
    }

    private static final CardLayout[] OURS = {CardLayout.SMALLER, CardLayout.STACK, CardLayout.WHEEL};

    /** Llegan ya en su sitio: ni al levantar el dedo ni después tienen que recolocarse. */
    @Test
    public void arriving_areInPlaceFromTheStart() {
        List<TaskView> all = older(2);
        for (CardLayout layout : OURS) {
            layout(layout);
            recents.live(first);
            recents.gesture(true);
            recents.setFullscreenProgress(1f);
            recents.offset(1f);
            open();
            assertEquals(layout + "", 0f, second.getTransitionAlpha(), 0f);
            // El dedo se para a media altura y salen; luego se levanta.
            recents.setFullscreenProgress(0.5f);
            for (int i = 9; i >= 0; i--) {
                recents.offset(i / 10f);
                frame();
            }
            List<float[]> there = new ArrayList<>();
            for (TaskView card : all) there.add(corners(card));
            assertEquals(1f, second.getTransitionAlpha(), 0f);
            recents.setFullscreenProgress(0f);
            recents.gesture(false);
            for (int i = 0; i < 50; i++) {
                frame();
                for (int k = 0; k < all.size(); k++) {
                    assertArrayEquals(layout + " " + k, there.get(k), corners(all.get(k)), 0.5f);
                }
            }
            recents.setVisibility(View.INVISIBLE);
            frame();
        }
        assertNoErrors();
    }

    /** En el montón salen de debajo de la de encima, sin pasarse ni asomar antes por otro lado. */
    @Test
    public void stack_comesFromUnderTheFirst() {
        layout(CardLayout.STACK);
        recents.live(first);
        recents.gesture(true);
        recents.offset(1f);
        open();
        float last = corners(second)[0];
        assertTrue(last > corners(first)[0]);
        assertTrue(corners(second)[2] < corners(first)[2]);
        for (int i = 19; i >= 0; i--) {
            recents.offset(i / 20f);
            frame();
            float now = corners(second)[0];
            assertTrue(i + ": " + now + " " + last, now < last);
            last = now;
        }
        assertTrue(last < corners(first)[0]);
        assertNoErrors();
    }

    /** Al volver al inicio se van todas por la izquierda, sin quedarse ninguna por el camino. */
    @Test
    public void leaving_goAllTheWay() {
        List<TaskView> all = older(2);
        for (CardLayout layout : CardLayout.values()) {
            layout(layout);
            recents.offset(0f);
            open();
            frames(900);
            float last = 0f;
            for (int i = 1; i <= 20; i++) {
                recents.offset(i / 20f);
                frame();
                float now = first.getTranslationX();
                // La de delante va con el launcher, no a su aire.
                assertTrue(layout + " " + now, now <= -(1080 + RecentsView.CARD_WIDTH) / 2f * i / 20f + 0.5f);
                assertTrue(now < last);
                last = now;
                if (i == 8) shot(layer, 0.3f, "recientes-salir-" + layout.name().toLowerCase());
            }
            for (TaskView card : all) {
                float[] at = corners(card);
                for (int k = 0; k < 8; k += 2) assertTrue(layout + " " + at[k], at[k] <= 1f);
            }
            recents.setVisibility(View.INVISIBLE);
            frame();
        }
        assertNoErrors();
    }

    /** Al abrir la de en medio crece ella: las otras se quedan donde estaban. */
    @Test
    public void opening_leavesTheOthersWhereTheyAre() {
        for (CardLayout layout : OURS) {
            layout(layout);
            recents.setFullscreenProgress(0f);
            open();
            frames(900);
            float[] before = corners(second);
            for (int i = 1; i <= 10; i++) {
                recents.setFullscreenProgress(i / 10f);
                frame();
                assertArrayEquals(layout + "", before, corners(second), 0.01f);
            }
            recents.setVisibility(View.INVISIBLE);
            frame();
        }
        assertNoErrors();
    }

    /** Pasar a la app de antes deslizando por abajo es otra cosa: van enteras, una al lado de la otra. */
    @Test
    public void switchingApps_isTheLaunchers() {
        for (CardLayout layout : OURS) {
            layout(layout);
            TaskViewSimulator app = recents.live(first);
            recents.gesture(true);
            recents.setFullscreenProgress(1f);
            recents.offset(1f);
            open();
            recents.setFullscreenProgress(0.98f);
            for (int i = 1; i <= 10; i++) {
                recents.offset(1f - i / 10f);
                recents.setScrollX(-40 * i);
                frame();
                assertEquals(layout + "", 1f, second.getScaleX(), 0f);
                assertEquals(0f, second.getRotation(), 0f);
                assertTrue(app.isPlain());
            }
            assertEquals(-RecentsView.STEP, second.getTranslationX(), 0f);
            assertEquals(1f, second.getTransitionAlpha(), 0f);
            // Y si al final sube el dedo, se queda en las recientes.
            recents.setFullscreenProgress(0f);
            recents.gesture(false);
            recents.setScrollX(0);
            frames(900);
            assertTrue(second.getScaleX() < 0.95f);
            recents.setVisibility(View.INVISIBLE);
            frame();
        }
        assertNoErrors();
    }

    /** La app va con el dedo, sin nada nuestro; al soltarla, sin saltos a donde su tarjeta. */
    @Test
    public void carriedApp_goesWithTheFinger() {
        layout(CardLayout.WHEEL);
        TaskViewSimulator app = recents.live(first);
        recents.gesture(true);
        recents.setFullscreenProgress(0.2f);
        open();
        recents.setScrollX(-300);
        frames(100);
        assertTrue(app.isPlain());
        assertEquals(0f, first.getRotation(), 0f);
        recents.setFullscreenProgress(0f);
        recents.gesture(false);
        float last = 0f;
        for (int i = 0; i < 60; i++) {
            frame();
            assertArrayEquals(corners(first), app.corners(300), 1f);
            assertTrue(Math.abs(first.getRotation() - last) < 0.6f);
            last = first.getRotation();
        }
        assertTrue(last > 1f);
        assertNoErrors();
    }

    /** Lo que mueva el launcher se suma a lo nuestro, y al apagarlo queda solo lo suyo. */
    @Test
    public void layout_addsToTheLauncher() {
        layout(CardLayout.SMALLER);
        open();
        frames(900);
        float ours = second.getTranslationX() + RecentsView.STEP;
        assertTrue(ours > 50f);
        first.setTranslationY(-500f); // La están quitando con el dedo.
        second.setTranslationX(-RecentsView.STEP / 2f); // Y la de al lado viene a ocupar su sitio.
        frame();
        assertEquals(-500f, first.getTranslationY(), 0.5f);
        assertEquals(0.875f, second.getScaleX(), 0.001f);
        frames(100);
        assertEquals("no se acumula", 0.875f, second.getScaleX(), 0.001f);
        second.setTranslationX(-RecentsView.STEP);
        layout(CardLayout.STOCK);
        frames(600);
        assertEquals(-RecentsView.STEP, second.getTranslationX(), 0f);
        assertEquals(1f, second.getScaleX(), 0f);
        assertEquals(0f, second.getTranslationZ(), 0f);
        assertEquals(-500f, first.getTranslationY(), 0f);
        assertNoErrors();
    }

    /** Las esquinas se ven igual de redondas en una más pequeña. */
    @Test
    public void corners_doNotShrinkWithTheCard() {
        layout(CardLayout.SMALLER);
        open();
        frames(900);
        assertEquals(dp(38), second.thumbs.get(0).getCornerRadius() * second.getScaleX(), 1f);
        assertNoErrors();
    }

    /** Las apps se abren desde el centro. */
    @Test
    public void tappingOneAside_bringsItFirst() {
        layout(CardLayout.STACK);
        open();
        frames(900);
        first.touch();
        assertEquals("la de en medio, ya", 1, first.opened);
        second.touch();
        assertEquals(0, second.opened);
        frames(500);
        assertEquals(-RecentsView.STEP, recents.getScrollX());
        assertEquals(1, second.opened);
        // Tal como vienen, el launcher las abre desde donde estén.
        layout(CardLayout.STOCK);
        frames(600);
        first.touch();
        assertEquals(2, first.opened);
        assertNoErrors();
    }

    @Test
    public void layoutThatFails_putsThemBack() {
        layout(CardLayout.WHEEL);
        open();
        frames(900);
        recents.broken = true;
        frames(100);
        assertTrue(logged("where the cards go in recent apps have failed"));
        assertEquals(-RecentsView.STEP, second.getTranslationX(), 0f);
        assertEquals(0f, second.getRotation(), 0f);
        assertEquals(1f, second.getScaleX(), 0f);
        second.touch();
        assertEquals(1, second.opened);
        assertTrue(actions.mScreenshot.getBackground() instanceof Slab);
    }

    /** Se cambia donde lo mide todo el launcher, y se le pide que vuelva a medir. */
    @Test
    public void sizeOfTheCards() {
        BaseContainerInterface measures = new BaseContainerInterface() {};
        Rect rect = new Rect();
        set(p -> p.putInt("recents_enabled", 1));
        idle(64);
        measures.calculateTaskSize(activity, null, rect, null);
        assertEquals(new Rect(173, 280, 907, 1927), rect);
        int before = recents.fitted;
        set(p -> p.putInt("recents_enabled", 1).putInt("recents_size", 80));
        assertEquals(before + 1, recents.fitted);
        measures.calculateTaskSize(activity, null, rect, null);
        assertEquals(734 * 0.8f, rect.width(), 1.5f);
        assertEquals(1647 * 0.8f, rect.height(), 1.5f);
        assertEquals(540, rect.centerX());
        set(p -> p.putInt("recents_enabled", 0).putInt("recents_size", 80));
        assertEquals(before + 2, recents.fitted);
        measures.calculateTaskSize(activity, null, rect, null);
        assertEquals(734, rect.width());
        assertNoErrors();
    }

    @Test
    public void backgroundLetsTheWallpaperThrough() {
        OverviewState state = new OverviewState();
        set(p -> p.putInt("recents_enabled", 1));
        assertEquals(OverviewState.STOCK, state.getWorkspaceScrimColor(null).backgroundColor);
        set(p -> p.putInt("recents_enabled", 1).putInt("recents_back", 40));
        int color = state.getWorkspaceScrimColor(null).backgroundColor;
        assertEquals(102, Color.alpha(color));
        assertEquals(OverviewState.STOCK & 0xFFFFFF, color & 0xFFFFFF);
        assertNoErrors();
    }

    /** Solo las de los lados, y también sin colocarlas de otra manera. */
    @Test
    public void darkensTheOnesOnTheSides() {
        on(0);
        open();
        frames(300);
        int x = (1080 - RecentsView.CARD_WIDTH) / 2 - 42 - 30;
        Bitmap before = shot(layer, 0.3f, "recientes-claras");
        set(p -> p.putInt("recents_enabled", 1).putInt("recents_dim", 60));
        frames(300);
        Bitmap after = shot(layer, 0.3f, "recientes-oscuras");
        assertEquals(before.getPixel(540, 1300), after.getPixel(540, 1300));
        assertEquals(0.4f * Color.green(before.getPixel(x, 1300)), Color.green(after.getPixel(x, 1300)), 6f);
        assertNoErrors();
    }

    // --- debajo ---

    @Test
    public void choosesTheButtonsBelow() {
        set(p -> p.putInt("recents_enabled", 1).putInt("recents_clear", 1).putInt("recents_memory", 1));
        open();
        frames(700);
        assertEquals(3, actions.mActionButtons.getChildCount());
        TextView clear = (TextView) actions.mActionButtons.getChildAt(2);
        assertEquals("Clear all", clear.getText().toString());
        assertTrue(clear.getBackground() instanceof Slab);
        clear.performClick();
        assertEquals(1, recents.cleared);
        // Con uno sobra: la lista acaba en la última app, aunque el launcher diga otra cosa al abrirse.
        assertEquals(View.INVISIBLE, recents.clearAll.getVisibility());
        assertFalse(recents.reachesTheEnd());
        recents.setDisallowScrollToClearAll(false);
        frame();
        assertFalse(recents.reachesTheEnd());
        TextView memory = (TextView) actions.getChildAt(actions.getChildCount() - 1);
        assertTrue(memory.getText() + "", memory.getText().toString().endsWith(" free"));
        assertTrue(memory.getBackground() instanceof Slab);
        shot(layer, 0.3f, "recientes-botones");
        assertTrue(memory.getTop() >= actions.mActionButtons.getBottom());
        // Si no cabe debajo, no tapa los botones.
        ((ViewGroup.MarginLayoutParams) actions.mActionButtons.getLayoutParams()).bottomMargin = 60;
        frame();
        assertEquals(View.INVISIBLE, memory.getVisibility());
        ((ViewGroup.MarginLayoutParams) actions.mActionButtons.getLayoutParams()).bottomMargin = 180;
        frame();
        assertEquals(View.VISIBLE, memory.getVisibility());
        // Con la fila desaparece también la memoria.
        actions.mActionButtons.setAlpha(0.3f);
        frame();
        assertEquals(0.3f, memory.getAlpha(), 0f);
        actions.mActionButtons.setAlpha(1f);

        set(p -> p.putInt("recents_screenshot", 0).putInt("recents_clear", 0));
        frame();
        assertEquals(View.VISIBLE, recents.clearAll.getVisibility());
        assertTrue(recents.reachesTheEnd());
        assertEquals(View.GONE, actions.mScreenshot.getVisibility());
        assertEquals(2, actions.mActionButtons.getChildCount());
        set(p -> p.putInt("recents_enabled", 0));
        frame();
        assertEquals(View.VISIBLE, actions.mScreenshot.getVisibility());
        assertNull(memory.getParent());
        assertNoErrors();
    }

    /** Si falla una parte, las otras siguen. */
    @Test
    public void oneThatFails_leavesTheOthers() {
        on(1);
        XposedHelpers.setObjectField(first, "thumbnailFullscreenParams", null);
        open();
        frames(700);
        assertTrue(logged("the corners of the cards in recent apps have failed"));
        assertEquals(TaskCornerRadius.STOCK, TaskCornerRadius.get(activity), 0f);
        assertTrue(actions.mScreenshot.getBackground() instanceof Slab);
        assertTrue(isRed(edge(shot(layer, 0.3f, "recientes-falla"))));
    }
}
