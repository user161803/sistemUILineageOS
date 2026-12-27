package dev.sysuitweaks;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;

import com.android.launcher3.BubbleTextView;
import com.android.launcher3.Launcher;
import com.android.launcher3.popup.ArrowPopup;
import com.android.launcher3.popup.PopupContainer;
import com.android.launcher3.shortcuts.DeepShortcutView;
import com.android.launcher3.views.BaseDragLayer;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.util.Set;

import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import dev.sysuitweaks.anim.Motion;
import dev.sysuitweaks.pill.MenuCard;

/** El menú de mantener pulsado, con lo que hace el launcher con él imitado aquí. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "w411dp-h891dp-night-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class MenuHookTest extends InSystemUi {
    /** Lo que ocupa el icono, y lo que ocupa su hueco. */
    private static final Rect ICON = new Rect(200, 1300, 400, 1450);

    private Launcher launcher;
    private BaseDragLayer layer;
    private PopupContainer menu;
    private DeepShortcutView chat;
    private DeepShortcutView photo;
    private DeepShortcutView info;

    @Before
    public void setUp() {
        load("com.android.launcher3", Launcher.class);
        launcher = (Launcher) activity;
        layer = new BaseDragLayer(launcher);
        launcher.setContentView(layer);
        idle(64);
        menu = menu(launcher, ICON);
    }

    private PopupContainer menu(Object owner, Rect target) {
        PopupContainer made = new PopupContainer(launcher, owner, layer, target);
        ViewGroup app = made.group(false);
        chat = made.option(app, "New message", Color.RED);
        photo = made.option(app, "Take a photo", Color.BLUE);
        info = made.option(made.group(false), "App info", 0);
        return made;
    }

    private void on() {
        set(p -> p.putInt("menu_enabled", 1));
    }

    /** Uno entero: aquí las ventanas no se dibujan solas. */
    private void frame() {
        idle(16);
        layer.getViewTreeObserver().dispatchOnPreDraw();
    }

    private void frames(int millis) {
        for (int i = 0; i < millis / 16; i++) frame();
    }

    private static MenuCard card(View menu) {
        return (MenuCard) XposedHelpers.getObjectField(menu.getTag(0x5E000001), "card");
    }

    /** La forma que se pinta, medida desde donde está todo. */
    private RectF shape() {
        RectF shape = new RectF((RectF) XposedHelpers.getObjectField(
                XposedHelpers.getObjectField(card(menu), "drop"), "shape"));
        shape.offset(menu.getX(), menu.getY());
        return shape;
    }

    @Test
    public void offByDefault() {
        menu.show();
        frames(400);
        Bitmap image = shot(layer, 0f, "menu-android");
        assertEquals(1, menu.stockAnimations);
        assertEquals(View.VISIBLE, menu.mArrow.getVisibility());
        assertEquals(DeepShortcutView.STOCK, image.getPixel(700, 1000));
        assertEquals(BubbleTextView.STOCK, chat.mBubbleText.getCurrentTextColor());
        assertNull(menu.getTag(0x5E000001));
        assertNoErrors();
    }

    /** Una sola tarjeta, sin los trozos de Android ni su flecha, y con su color en lo que se lee. */
    @Test
    public void isASingleCard() {
        on();
        menu.show();
        frames(1500);
        Bitmap image = shot(layer, 0f, "menu-abierto");
        assertEquals(0, menu.stockAnimations);
        assertNull("ha terminado", menu.mOpenCloseAnimator);
        assertEquals(View.INVISIBLE, menu.mArrow.getVisibility());
        for (int y = 860; y < 1280; y += 10) {
            int color = image.getPixel(700, y);
            assertFalse("a " + y, Set.of(DeepShortcutView.STOCK, PopupContainer.GROUP, ArrowPopup.ARROW)
                    .contains(color));
        }
        for (View piece : new View[] {chat, photo, info, menu.getChildAt(0), menu.getChildAt(1)}) {
            assertNull(piece.getBackground());
        }
        int ink = chat.mBubbleText.getCurrentTextColor();
        assertNotEquals(BubbleTextView.STOCK, ink);
        assertEquals(ink, info.mBubbleText.getCurrentTextColor());
        assertEquals(ink, info.mIconView.getBackgroundTintList().getDefaultColor());
        assertNull("el de la app, con sus colores", chat.mIconView.getBackgroundTintList());
        assertEquals(Color.RED, ((ColorDrawable) chat.mIconView.getBackground()).getColor());
        assertNotNull(chat.mAddButton.getImageTintList());
        assertTrue(chat.mBubbleText.getBackground() instanceof RippleDrawable);
        assertEquals("el nombre no se mueve de sitio", 142, chat.mBubbleText.getPaddingLeft());
        assertEquals("ni pesa sobre el icono que se tiene cogido", 0f, menu.getElevation(), 0f);
        RectF shape = shape();
        assertEquals(menu.getX(), shape.left, 0f);
        assertEquals(menu.getX() + PopupContainer.WIDTH, shape.right, 0f);
        assertTrue(shape.top < menu.getY() && shape.bottom > menu.getY() + menu.getHeight());
        for (View option : new View[] {chat, photo, info}) {
            assertNull(option.getAnimationMatrix());
            assertEquals(1f, option.getTransitionAlpha(), 0f);
        }
        assertNoErrors();
    }

    /** Sale de detrás del icono, y las opciones entran una detrás de otra, primero la más cercana. */
    @Test
    public void growsOutOfTheIcon() {
        on();
        menu.show();
        frame();
        assertTrue("" + shape(), new RectF(ICON).contains(shape()));
        assertEquals(0f, info.getTransitionAlpha(), 0f);
        float most = 0f;
        float before = 0f;
        boolean apart = false;
        for (int i = 0; i < 90; i++) {
            frame();
            if (i % 4 == 0 && i < 40) shot(layer, 0f, "menu-abre-" + (i / 4));
            float now = card(menu).part();
            assertTrue("va seguido: " + before + " " + now, Math.abs(now - before) < 0.2f);
            before = now;
            most = Math.max(most, now);
            assertTrue(info.getTransitionAlpha() >= photo.getTransitionAlpha());
            assertTrue(photo.getTransitionAlpha() >= chat.getTransitionAlpha());
            apart |= info.getTransitionAlpha() > chat.getTransitionAlpha() + 0.2f;
        }
        assertTrue("una detrás de otra", apart);
        assertTrue("se pasa un poco: " + most, most > 1.005f && most < 1.1f);
        assertEquals(1f, before, 0f);
        assertNoErrors();
    }

    /** Debajo del icono, la primera es la de arriba. */
    @Test
    public void belowTheIcon_startsFromTheTop() {
        menu = menu(launcher, new Rect(200, 150, 400, 300));
        on();
        menu.show();
        for (int i = 0; i < 12; i++) frame();
        assertTrue(menu.getY() > 300);
        assertTrue(chat.getTransitionAlpha() > info.getTransitionAlpha());
        shot(layer, 0f, "menu-debajo");
        assertNoErrors();
    }

    /** De un widget sale de la parte que tiene más cerca, no de todo él. */
    @Test
    public void fromSomethingBig_startsSmall() {
        menu = menu(launcher, new Rect(60, 1100, 1020, 1700));
        on();
        menu.show();
        frame();
        RectF first = shape();
        assertTrue("" + first, first.width() < 160 && first.height() < 160);
        assertEquals(1100, first.top, 20);
        assertNoErrors();
    }

    /** Vuelve al icono, y lo que Android mueve a la vez se sigue moviendo. */
    @Test
    public void closes_intoTheIcon() {
        on();
        menu.show();
        frames(1500);
        menu.animateClose();
        frame();
        float before = 1f;
        while (menu.getParent() != null) {
            float now = card(menu).part();
            assertTrue(now <= before);
            before = now;
            if (now > 0f && now < 0.3f) {
                assertEquals("lo de dentro se va antes", 0f, info.getTransitionAlpha(), 0f);
            }
            frame();
        }
        assertEquals(1f, menu.iconText, 0f);
        assertNull(menu.mArrow.getParent());
        assertEquals(0, menu.stockAnimations);
        assertNoErrors();
    }

    /** Mientras aparece o se va, su color está entre el de detrás y el suyo: no se pone negra. */
    @Test
    public void fades_withoutTurningDark() {
        set(p -> p.putInt("menu_enabled", 1).putInt("pill_opacity", 40));
        menu.show();
        frames(1500);
        Bitmap open = shot(layer, 0f, "menu-entero");
        int own = luma(open.getPixel(700, 1000));
        menu.animateClose();
        int checked = 0;
        while (menu.getParent() != null) {
            frame();
            float part = card(menu).part();
            if (menu.getParent() == null || part <= 0.02f || part > 0.17f) continue;
            RectF shape = shape();
            int x = Math.round(shape.centerX());
            int y = Math.round(shape.centerY());
            Bitmap image = shot(layer, 0f, "menu-se-va");
            int behind = luma(wallpaper(image.getWidth(), image.getHeight()).getPixel(x, y));
            int now = luma(image.getPixel(x, y));
            assertTrue(part + ": " + now + " entre " + own + " y " + behind,
                    now >= Math.min(own, behind) - 6);
            checked++;
        }
        assertTrue(checked > 0);
        assertNoErrors();
    }

    private static int luma(int color) {
        return Math.round(0.21f * Color.red(color) + 0.72f * Color.green(color)
                + 0.07f * Color.blue(color));
    }

    /** Cerrarlo a medias no da un salto: sigue desde donde estaba. */
    @Test
    public void closingHalfway_doesNotJump() {
        on();
        menu.show();
        for (int i = 0; i < 8; i++) frame();
        float part = card(menu).part();
        assertTrue(part > 0.1f && part < 1f);
        menu.animateClose();
        frame();
        assertEquals(part, card(menu).part(), 0.15f);
        frames(600);
        assertNull(menu.getParent());
        assertNoErrors();
    }

    /** Al arrastrar el icono, el launcher lo esconde y lo quita después. */
    @Test
    public void dragged_isOnlyHidden() {
        on();
        menu.show();
        frames(1500);
        menu.mDeferContainerRemoval = true;
        menu.animateClose();
        frames(600);
        assertEquals(View.INVISIBLE, menu.getVisibility());
        assertNotNull(menu.getParent());
        menu.closeComplete();
        assertNull(menu.getParent());
        assertNoErrors();
    }

    /** Los atajos y los widgets de la app llegan después: crece sin moverse de golpe. */
    @Test
    public void somethingArrivesLater_itGrows() {
        on();
        menu.show();
        frames(1500);
        RectF before = shape();
        DeepShortcutView widgets = menu.option((ViewGroup) menu.getChildAt(1), "Widgets", 0);
        frame();
        RectF now = shape();
        assertEquals(before.bottom, now.bottom, 1f);
        assertTrue("crece poco a poco: " + before + " " + now, before.top - now.top < 60f);
        assertTrue(widgets.getTransitionAlpha() < 0.7f);
        frames(800);
        now = shape();
        assertEquals(menu.getY(), now.top, 20f);
        assertTrue(before.top - now.top > 100f);
        assertEquals(1f, widgets.getTransitionAlpha(), 0f);
        assertNull(widgets.getBackground());
        assertEquals(info.mBubbleText.getCurrentTextColor(), widgets.mBubbleText.getCurrentTextColor());
        assertNoErrors();
    }

    /** Con muchas opciones, las del sistema se quedan en un icono cada una. */
    @Test
    public void iconsWithoutNames() {
        ViewGroup across = menu.group(true);
        ImageView first = menu.small(across);
        ImageView second = menu.small(across);
        on();
        menu.show();
        frames(1500);
        shot(layer, 0f, "menu-iconos");
        int ink = chat.mBubbleText.getCurrentTextColor();
        assertEquals(ink, first.getImageTintList().getDefaultColor());
        assertEquals(ink, second.getImageTintList().getDefaultColor());
        assertTrue(first.getBackground() instanceof RippleDrawable);
        assertFalse(logged("another module"));
        assertNoErrors();
    }

    /** Se mueve con el carácter elegido en Style, y siempre llega. */
    @Test
    public void moves_likeEverythingElse() {
        on();
        for (Motion motion : Motion.values()) {
            set(p -> p.putString("motion", motion.name()));
            menu = menu(launcher, ICON);
            menu.show();
            float most = 0f;
            for (int i = 0; i < 125; i++) {
                frame();
                most = Math.max(most, card(menu).part());
            }
            assertEquals(motion + " llega", 1f, card(menu).part(), 0f);
            assertNull(motion + " termina", menu.mOpenCloseAnimator);
            if (motion == Motion.CALM) assertTrue("sin rebote: " + most, most <= 1f);
            if (motion == Motion.SPRINGY) assertTrue("" + most, most > 1.03f);
            menu.closeComplete();
        }
        assertNoErrors();
    }

    /** Si otro módulo repone los fondos, solo se ve la nuestra. */
    @Test
    public void anotherModulePutsAndroidsBack_onlyOursIsSeen() {
        on();
        menu.show();
        frames(300);
        chat.setBackground(new ColorDrawable(DeepShortcutView.STOCK));
        menu.mArrow.setVisibility(View.VISIBLE);
        frame();
        idle(32);
        assertNull(chat.getBackground());
        assertEquals(View.INVISIBLE, menu.mArrow.getVisibility());
        photo.setBackground(new ColorDrawable(DeepShortcutView.STOCK));
        frame();
        assertNull(photo.getBackground());
        assertEquals("se dice una vez", 1,
                XposedBridge.LOG.stream().filter(l -> l.contains("another module")).count());
    }

    /** La barra de tareas tiene los suyos. */
    @Test
    public void notTheLauncher_isLeftAlone() {
        menu = menu("taskbar", ICON);
        on();
        menu.show();
        assertEquals(1, menu.stockAnimations);
        assertNotNull(chat.getBackground());
        assertNoErrors();
    }

    /** Al apagarlo con uno abierto, todo como estaba. */
    @Test
    public void turnedOff_givesItBack() {
        on();
        menu.show();
        frames(200);
        set(p -> p.putInt("menu_enabled", 0));
        assertAndroids();
        assertNoErrors();
    }

    private void assertAndroids() {
        frames(64);
        assertNotNull(chat.getBackground());
        assertNotNull(menu.getChildAt(0).getBackground());
        assertNull(menu.getBackground());
        assertEquals(5f, menu.getElevation(), 0f);
        assertEquals(View.VISIBLE, menu.mArrow.getVisibility());
        for (DeepShortcutView option : new DeepShortcutView[] {chat, photo, info}) {
            assertEquals(BubbleTextView.STOCK, option.mBubbleText.getCurrentTextColor());
            assertEquals(1f, option.getTransitionAlpha(), 0f);
            assertNull(option.getAnimationMatrix());
        }
        assertEquals(BubbleTextView.STOCK, info.mIconView.getBackgroundTintList().getDefaultColor());
    }

    /** Si algo no cuadra, vuelve el de Android, y se puede seguir usando. */
    @Test
    public void ifItFails_itIsAndroidsAgain() {
        on();
        menu = new PopupContainer(launcher, launcher, layer, ICON) {
            private int times;

            @Override
            public boolean isShortcutContainer(View view) {
                if (++times > 3) throw new IllegalStateException("otra versión");
                return super.isShortcutContainer(view);
            }
        };
        ViewGroup app = menu.group(false);
        chat = menu.option(app, "New message", Color.RED);
        photo = menu.option(app, "Take a photo", Color.BLUE);
        info = menu.option(menu.group(false), "App info", 0);
        menu.show();
        frames(200);
        assertTrue(logged("the long-press menu has failed"));
        assertAndroids();
        menu.animateClose();
        frames(600);
        assertNull(menu.getParent());
        menu = menu(launcher, ICON);
        menu.show();
        assertEquals("el siguiente ya es el suyo", 1, menu.stockAnimations);
    }
}
