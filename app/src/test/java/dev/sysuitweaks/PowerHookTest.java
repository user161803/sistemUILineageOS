package dev.sysuitweaks;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.animation.ValueAnimator;
import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.RectF;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.android.systemui.globalactions.GlobalActionsDialogLite.ActionsDialogLiteDelegate;
import com.android.systemui.globalactions.GlobalActionsLayout;
import com.android.systemui.globalactions.GlobalActionsPowerDialog;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.util.ReflectionHelpers;

import java.util.ArrayList;
import java.util.List;

import de.robv.android.xposed.XposedBridge;

/** El menú de apagado, con lo que SystemUI hace con él imitado aquí. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "w411dp-h891dp-night-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class PowerHookTest extends InSystemUi {
    private static final int RED = 0xFFF55E57;

    /** La ventana entera; cuenta lo que se repinta. */
    private static final class Screen extends FrameLayout {
        int invalidations;

        Screen(Context context) {
            super(context);
        }

        @Override
        public void onDescendantInvalidated(View child, View target) {
            super.onDescendantInvalidated(child, target);
            invalidations++;
        }
    }

    private Screen screen;
    private GridLayout list;
    private Drawable stock;
    private Dialog dialog;
    private GlobalActionsLayout layout;
    private ActionsDialogLiteDelegate menu;

    @Before
    public void setUp() {
        load();
        build();
    }

    @After
    public void tearDown() {
        animations(1f);
    }

    private void build() {
        screen = new Screen(activity);
        layout = new GlobalActionsLayout(activity);
        list = new GridLayout(activity);
        list.setId(android.R.id.list);
        list.setColumnCount(2);
        list.setPadding(dp(24), dp(24), dp(24), dp(24));
        GradientDrawable back = new GradientDrawable();
        back.setColor(0xFF202124);
        back.setCornerRadius(dp(28));
        stock = back;
        list.setBackground(stock);
        list.setTranslationZ(dp(9));
        layout.addView(list, new LinearLayout.LayoutParams(-2, -2));
        layout.adapter = this::actions;
        screen.addView(layout, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        dialog = new Dialog(activity, android.R.style.Theme_Translucent_NoTitleBar_Fullscreen);
        dialog.setContentView(screen);
        WindowManager.LayoutParams params = dialog.getWindow().getAttributes();
        params.dimAmount = 0.6f;
        dialog.getWindow().setAttributes(params);
        menu = new ActionsDialogLiteDelegate(layout);
    }

    private List<View> actions() {
        List<View> items = new ArrayList<>();
        items.add(item(R.drawable.ic_sample_emergency, "Emergency", true));
        items.add(item(R.drawable.ic_sample_lockdown, "Lockdown", false));
        items.add(item(R.drawable.ic_sample_power_off, "Power off", false));
        items.add(item(R.drawable.ic_sample_restart, "Restart", false));
        return items;
    }

    private View item(int icon, String name, boolean emergency) {
        LinearLayout item = new LinearLayout(activity);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setGravity(Gravity.CENTER_HORIZONTAL);
        ImageView circle = new ImageView(activity);
        circle.setId(android.R.id.icon);
        circle.setPadding(dp(34), dp(34), dp(34), dp(34));
        circle.setImageResource(icon);
        circle.setBackground(new GradientDrawable());
        if (emergency) {
            circle.setBackgroundTintList(ColorStateList.valueOf(RED));
            circle.setColorFilter(0xFF3A0907);
        }
        item.addView(circle, new LinearLayout.LayoutParams(dp(96), dp(96)));
        TextView label = new TextView(activity);
        label.setId(android.R.id.message);
        label.setText(name);
        label.setGravity(Gravity.CENTER_HORIZONTAL);
        item.addView(label);
        GridLayout.LayoutParams params = new GridLayout.LayoutParams();
        params.width = dp(132);
        params.bottomMargin = dp(12);
        item.setLayoutParams(params);
        return item;
    }

    @Test
    public void offByDefault() {
        menu.show(dialog);
        idle(600);
        assertSame(stock, list.getBackground());
        assertEquals(1, menu.animated);
        shot("power_android");
        menu.dismiss(dialog);
        assertEquals(2, menu.animated);
        assertFalse(dialog.isShowing());
        assertNoErrors();
    }

    @Test
    public void itComesOutOfTheEdge_andGoesBack() {
        on();
        menu.show(dialog);
        assertEquals("Android no lo mueve", 0, menu.animated);
        assertNotSame(stock, list.getBackground());
        assertEquals("aún no se ha oscurecido nada", 0f, dim(), 0.01f);
        for (int i = 0; i < 16; i++) {
            idle(i < 10 ? 16 : 48);
            shot("power_open_" + (char) ('a' + i));
        }
        idle(900);
        Bitmap open = shot("power_open");
        assertEquals("oscurecido del todo", 0.6f, dim(), 0.001f);
        for (View item : items()) {
            assertNull("en su sitio", item.getAnimationMatrix());
            assertEquals(1f, item.getTransitionAlpha(), 0f);
        }
        RectF card = card();
        int middle = open.getPixel(Math.round(card.centerX()), Math.round(card.top + dp(8)));
        assertTrue("oscura: " + Integer.toHexString(middle), Color.luminance(middle) < 0.05f);

        menu.dismiss(dialog);
        assertTrue("primero se tiene que ir", dialog.isShowing());
        for (int i = 0; i < 10; i++) {
            shot("power_close_" + i);
            idle(16);
        }
        idle(400);
        assertFalse(dialog.isShowing());
        assertEquals(0, menu.animated);
        assertNoErrors();
    }

    /** Se cierra antes de haberse abierto del todo: también acaba, una sola vez. */
    @Test
    public void closingItHalfway() {
        on();
        menu.show(dialog);
        idle(120);
        int[] ends = {0};
        menu.startAnimation(dialog, false, () -> {
            ends[0]++;
            dialog.dismiss();
        });
        idle(1500);
        assertEquals(1, ends[0]);
        assertFalse(dialog.isShowing());
        assertNoErrors();
    }

    @Test
    public void pressingFillsIt() {
        on();
        menu.show(dialog);
        idle(1500);
        ImageView icon = items().get(3).findViewById(android.R.id.icon);
        int before = middle(icon);
        icon.setPressed(true);
        idle(96);
        shot("power_press_0");
        idle(400);
        shot("power_press_1");
        assertTrue("casi transparente", Color.alpha(before) < 60);
        assertEquals("y ahora del color de lo encendido", 255, Color.alpha(middle(icon)));
        icon.setPressed(false);
        idle(1200);
        assertEquals(before, middle(icon));
        ImageView emergency = items().get(0).findViewById(android.R.id.icon);
        assertEquals("la de emergencia sigue roja", RED, middle(emergency));
        assertNoErrors();
    }

    @Test
    public void quietItDoesNotAskForFrames() {
        on();
        menu.show(dialog);
        idle(1500);
        screen.invalidations = 0;
        idle(1000);
        assertEquals(0, screen.invalidations);
        assertNoErrors();
    }

    /** Android rehace las acciones, y al girar cambia de tamaño. */
    @Test
    public void newActionsAreDressedToo() {
        on();
        menu.show(dialog);
        idle(1500);
        list.setPadding(dp(40), dp(24), dp(40), dp(24));
        layout.updateList();
        idle(200);
        assertEquals("la emergencia", RED, middle(items().get(0).findViewById(android.R.id.icon)));
        for (View item : items()) {
            assertNull(item.getAnimationMatrix());
            assertEquals(1f, item.getTransitionAlpha(), 0f);
        }
        Bitmap seen = shot("power_again");
        RectF card = card();
        int side = seen.getPixel(Math.round(card.left + dp(4)), Math.round(card.centerY()));
        assertTrue("llega hasta el borde nuevo", Color.luminance(side) < 0.05f);
        assertNoErrors();
    }

    @Test
    public void withoutAnimationsItIsAndroidWhoShowsIt() {
        on();
        animations(0f);
        assertFalse(ValueAnimator.areAnimatorsEnabled());
        menu.show(dialog);
        idle(100);
        assertEquals(1, menu.animated);
        assertNotSame("pero vestido", stock, list.getBackground());
        for (View item : items()) assertEquals(1f, item.getTransitionAlpha(), 0f);
        menu.dismiss(dialog);
        assertFalse(dialog.isShowing());
        assertNoErrors();
    }

    /** Al abrirse desde los ajustes rápidos, como hace DialogTransitionAnimator. */
    @Test
    public void androidCanBorrowTheBackground() {
        on();
        layout.updateList();
        dialog.show();
        idle(200);
        GradientDrawable back = (GradientDrawable) list.getBackground();
        assertNull(back.getCornerRadii());
        assertEquals(dp(44), back.getCornerRadius(), 1f);
        shot("power_from_settings");
        Bitmap seen = Bitmap.createBitmap(300, 200, Bitmap.Config.ARGB_8888);
        back.setBounds(0, 0, 300, 200);
        float[] round = new float[8];
        java.util.Arrays.fill(round, 60f);
        back.setCornerRadii(round);
        back.draw(new Canvas(seen));
        assertTrue("esquinas redondas", Color.alpha(seen.getPixel(3, 3)) < 60);
        assertTrue("lo llena", Color.alpha(seen.getPixel(150, 100)) > 200);
        assertNoErrors();
    }

    @Test
    public void theSubmenuIsDressedToo() {
        on();
        Dialog sub = submenu();
        assertEquals(Color.TRANSPARENT, ((ColorDrawable)
                sub.getWindow().getDecorView().getBackground()).getColor());
        ViewGroup content = sub.findViewById(android.R.id.content);
        assertNotSame(GradientDrawable.class, content.getChildAt(0).getBackground().getClass());
        sub.show();
        idle(1200);
        Bitmap seen = shot(sub.getWindow().getDecorView(), 0f, "power_submenu");
        assertEquals("sin sombra cortada en las esquinas",
                wallpaper(seen.getWidth(), seen.getHeight()).getPixel(1, 1), seen.getPixel(1, 1));
        sub.dismiss();
        idle(50);
        assertNoErrors();
    }

    private Dialog submenu() {
        List<View> items = actions().subList(2, 4);
        return GlobalActionsPowerDialog.create(activity, new BaseAdapter() {
            @Override
            public int getCount() {
                return items.size();
            }

            @Override
            public Object getItem(int position) {
                return null;
            }

            @Override
            public long getItemId(int position) {
                return position;
            }

            @Override
            public View getView(int position, View old, ViewGroup parent) {
                return items.get(position);
            }
        });
    }

    /** Pase lo que pase, el móvil se tiene que poder apagar. */
    @Test
    public void aFailureGivesAndroidsBack() {
        on();
        layout.adapter = () -> {
            List<View> items = actions();
            View bad = items.get(1);
            LinearLayout broken = new LinearLayout(activity);
            broken.setLayoutParams(bad.getLayoutParams());
            ImageView icon = new ImageView(activity) {
                @Override
                public void setBackground(Drawable background) {
                    if (background != null) throw new IllegalStateException("a propósito");
                }
            };
            icon.setId(android.R.id.icon);
            TextView label = new TextView(activity);
            label.setId(android.R.id.message);
            broken.addView(icon);
            broken.addView(label);
            items.set(1, broken);
            return items;
        };
        menu.show(dialog);
        idle(200);
        assertSame(stock, list.getBackground());
        assertEquals("lo mueve Android", 1, menu.animated);
        assertTrue(XposedBridge.LOG.toString(), logged("the power menu has failed"));
        menu.dismiss(dialog);
        assertFalse(dialog.isShowing());
    }

    @Test
    public void eachStyle() {
        for (Prefs.Look look : Prefs.LOOKS) {
            set(e -> {
                look.put(e);
                e.putInt(Prefs.POWER_ENABLED.key(), 1);
            });
            build();
            menu.show(dialog);
            idle(1500);
            shot("power_style_" + look.key());
            menu.dismiss(dialog);
            idle(500);
        }
        assertNoErrors();
    }

    private static void animations(float scale) {
        ReflectionHelpers.callStaticMethod(ValueAnimator.class, "setDurationScale",
                ReflectionHelpers.ClassParameter.from(float.class, scale));
    }

    private void on() {
        set(e -> e.putInt(Prefs.POWER_ENABLED.key(), 1));
    }

    private List<View> items() {
        List<View> items = new ArrayList<>();
        for (int i = 0; i < list.getChildCount(); i++) items.add(list.getChildAt(i));
        return items;
    }

    private RectF card() {
        int[] at = new int[2];
        list.getLocationInWindow(at);
        return new RectF(at[0], at[1], at[0] + list.getWidth(), at[1] + list.getHeight());
    }

    private float dim() {
        return dialog.getWindow().getAttributes().dimAmount;
    }

    /** El color del círculo, por encima del icono. */
    private int middle(View icon) {
        Bitmap one = Bitmap.createBitmap(icon.getWidth(), icon.getHeight(), Bitmap.Config.ARGB_8888);
        // Hasta que no se dibuja la vista no tiene tamaño.
        icon.getBackground().setBounds(0, 0, icon.getWidth(), icon.getHeight());
        icon.getBackground().draw(new Canvas(one));
        return one.getPixel(icon.getWidth() / 2, icon.getHeight() / 5);
    }

    private Bitmap shot(String name) {
        return shot(dialog.getWindow().getDecorView(), dim(), name);
    }
}
