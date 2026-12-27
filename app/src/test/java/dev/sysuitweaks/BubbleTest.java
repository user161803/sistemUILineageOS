package dev.sysuitweaks;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationManager;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.RectF;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;
import android.service.notification.NotificationListenerService.Ranking;
import android.service.notification.StatusBarNotification;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;

import androidx.constraintlayout.widget.ConstraintLayout;
import androidx.constraintlayout.widget.ConstraintSet;

import com.android.systemui.biometrics.domain.interactor.UdfpsOverlayInteractor;
import com.android.systemui.media.controls.ui.controller.KeyguardMediaController;
import com.android.systemui.shade.NotificationPanelViewController;
import com.android.systemui.shade.NotificationShadeWindowView;
import com.android.systemui.statusbar.notification.collection.EntryAdapter;
import com.android.systemui.statusbar.notification.row.ExpandableNotificationRow;
import com.android.systemui.statusbar.notification.stack.AnimationFilter;
import com.android.systemui.statusbar.notification.stack.NotificationStackScrollLayout;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowChoreographer;
import org.robolectric.util.ReflectionHelpers;

import java.io.File;
import java.io.FileOutputStream;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;
import dev.sysuitweaks.hook.Main;
import dev.sysuitweaks.pill.BubbleView;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "w411dp-h891dp-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class BubbleTest {
    private static final int ROOT = 0x7f000001;
    private static final int START = 0x7f000002;
    private static final int END = 0x7f000003;
    private static final int FINGERPRINT = 0x7f000005;
    private static final int SHARED = 0x7f000006;
    private static final int STACK = 0x7f000007;
    private static final int PLACEHOLDER = 0x7f000008;
    private static final int AMBIENT_ICONS = 0x7f000009;
    private static final Map<String, Integer> IDS = Map.of("keyguard_root_view", ROOT,
            "start_button", START, "end_button", END, "device_entry_icon_view", FINGERPRINT,
            "shared_notification_container", SHARED, "notification_stack_scroller", STACK,
            "nssl_placeholder", PLACEHOLDER,
            "aod_notification_icon_container", AMBIENT_ICONS);
    /** Donde acaba el reloj pequeño, según SystemUI. */
    private static final int TOP = 598;

    private Activity activity;
    private Context context;
    private NotificationShadeWindowView window;
    private ConstraintLayout root;
    private View start;
    private View fingerprint;
    private View statusBar;
    private NotificationStackScrollLayout stack;
    private NotificationPanelViewController panel;
    private UdfpsOverlayInteractor sensor;
    private KeyguardMediaController media;

    @Before
    public void setUp() {
        ShadowChoreographer.setPaused(true);
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16));
        XposedBridge.reset();
        XC_LoadPackage.LoadPackageParam lpp = new XC_LoadPackage.LoadPackageParam();
        lpp.packageName = lpp.processName = "com.android.systemui";
        lpp.classLoader = getClass().getClassLoader();
        new Main().handleLoadPackage(lpp);
        panel = new NotificationPanelViewController();
        sensor = new UdfpsOverlayInteractor();

        activity = Robolectric.buildActivity(Activity.class).setup().get();
        context = new SystemUiContext(activity);
        window = new NotificationShadeWindowView(context);
        window.setBackgroundColor(0xFF1F6F68);
        root = new ConstraintLayout(context);
        root.setId(ROOT);
        start = shortcut(START);
        shortcut(END);
        fingerprint = shortcut(FINGERPRINT);
        View placeholder = new View(context);
        placeholder.setId(PLACEHOLDER);
        root.addView(placeholder);
        constrain();
        window.addView(root);
        FrameLayout shared = new FrameLayout(context);
        shared.setId(SHARED);
        stack = new NotificationStackScrollLayout(context);
        stack.setId(STACK);
        shared.addView(stack);
        statusBar = new View(context);
        shared.addView(statusBar, new FrameLayout.LayoutParams(100, 100));
        window.addView(shared);
        activity.setContentView(window);
        idle(50);
        media = new KeyguardMediaController();
        media.refreshMediaPosition("");
    }

    @Test
    public void offByDefault() {
        post("a", "Ana", false);
        frame();
        assertNull(bubble());
        assertEquals(1f, stack.getTransitionAlpha(), 0f);
        assertEquals(2, stack.mMaxDisplayedNotifications);
        assertNoErrors();
    }

    @Test
    public void collectsNotificationsAndKeepsLargeClock() throws Exception {
        enable();
        assertEquals("sin notificaciones no se ve", View.GONE, bubble().getVisibility());
        for (String key : new String[] {"a", "b", "c"}) post(key, "Ana", false);
        settle();
        BubbleView bubble = bubble();
        assertEquals(1f, bubble.getTransitionAlpha(), 0f);
        assertEquals("3 notifications", bubble.getContentDescription());
        assertEquals("la lista se esconde", 0f, stack.getTransitionAlpha(), 0f);
        assertFalse("el reloj sigue grande", panel.smallClock);
        assertTrue(sensor.handles);
        ExpandableNotificationRow group = (ExpandableNotificationRow) stack.getChildAt(1);
        group.mIsSummaryWithChildren = true;
        group.mChildrenContainer.mAttachedChildren.addAll(List.of(1, 2, 3));
        frame();
        assertEquals("un grupo cuenta por todas", "5 notifications",
                bubble.getContentDescription());
        assertEquals("la barra de estado, en el mismo contenedor, no se mueve", 0f,
                statusBar.getY() + ((View) statusBar.getParent()).getY(), 0f);
        // Sin música ocupa el hueco de la píldora.
        draw();
        assertEquals((start.getTop() + start.getBottom()) / 2f,
                bubble.boundsInParent().centerY(), 1f);
        stack.touches = 0;
        press(window.getWidth() / 2f, 600);
        assertEquals("escondida no recibe toques", 0, stack.touches);
        save("bubble");
        assertNoErrors();
    }

    @Test
    public void risesInOnePiece_whileTheClockChanges() throws Exception {
        enable();
        for (int i = 0; i < 6; i++) post("n" + i, "Ana", false);
        settle();
        tapBubble();
        float before = Float.MAX_VALUE;
        for (int i = 0; i < 60; i++) {
            // Lo que hace SystemUI mientras el reloj se encoge.
            if (i == 6) stack.moveTo(1504);
            if (i == 20) stack.moveTo(640);
            if (i == 30) stack.moveTo(TOP);
            idle(16);
            frame();
            if (i % 6 == 0 && i < 30) save("curtain_" + i / 6);
            float first = rowTop(0);
            assertTrue("fotograma " + i + ": baja de " + before + " a " + first,
                    first <= before + 0.5f);
            before = first;
            for (int row = 1; row < 6; row++) {
                assertEquals("siempre a la misma distancia",
                        row * NotificationStackScrollLayout.ROW, rowTop(row) - first, 0.5f);
            }
        }
        settleClock();
        assertEquals("justo debajo del reloj", TOP, rowTop(0), 0.5f);
        assertEquals(1f, stack.getTransitionAlpha(), 0f);
        assertEquals(0f, bubble().getTransitionAlpha(), 0f);
        assertTrue("ahora sí se encoge", panel.smallClock);
        assertEquals("la lista pasa por encima", 0f, fingerprint.getTransitionAlpha(), 0f);
        assertFalse(sensor.handles);
        for (int i = 0; i < 6; i++) {
            assertEquals(View.VISIBLE, stack.getChildAt(i).getVisibility());
            assertEquals(1f, stack.getChildAt(i).getTransitionAlpha(), 0f);
            assertNull("a su tamaño", stack.getChildAt(i).getAnimationMatrix());
        }
        save("list");

        // Quieta no debe pedir más fotogramas: gastaría batería.
        frame();
        idle(50);
        Shadows.shadowOf(root).clearWasInvalidated();
        frame();
        idle(50);
        assertFalse(Shadows.shadowOf(root).wasInvalidated());
        assertNoErrors();
    }

    @Test
    public void closesOutsideOrDraggingDown() {
        enable();
        for (int i = 0; i < 4; i++) post("n" + i, "Ana", false);
        settle();
        open();
        stack.touches = 0;
        press(window.getWidth() / 2f, TOP + 100);
        assertNotEquals("abierta sí recibe toques", 0, stack.touches);
        assertEquals("tocar una no la cierra", TOP, rowTop(0), 0.5f);

        press(window.getWidth() / 2f, 300);
        settle();
        assertClosed();

        open();
        drag(700, 740);
        assertEquals("un arrastre corto la devuelve", TOP, rowTop(0), 0.5f);
        drag(700, 700 + window.getHeight() * 0.45f);
        assertClosed();

        drag(bubble().boundsInParent().centerY(), 700);
        assertEquals("avisa al pasar de la mitad", HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE,
                Shadows.shadowOf(bubble()).lastHapticFeedbackPerformed());
        settleClock();
        assertEquals("al subir la burbuja se abre", TOP, rowTop(0), 0.5f);
        assertNoErrors();
    }

    /** SystemUI crea parte del bloqueo cuando la burbuja ya está puesta. */
    @Test
    public void hidesSystemUiIconsInAod_evenIfCreatedLater() {
        enable();
        View icons = shortcut(AMBIENT_ICONS);
        post("a", "Ana", false);
        settle();
        media.statusBarStateController.mDozeAmount = 1f;
        idle(50);
        frame();
        assertEquals("los de la burbuja ya los sustituyen", 0f, icons.getTransitionAlpha(), 0f);
        set(e -> e.putInt(Prefs.BUBBLE_AOD.key(), 0));
        frame();
        assertEquals("sin burbuja en el AOD hacen falta", 1f, icons.getTransitionAlpha(), 0f);
        set(e -> e.putInt(Prefs.BUBBLE_AOD.key(), 1));
        frame();
        assertEquals(0f, icons.getTransitionAlpha(), 0f);
        set(e -> e.putInt(Prefs.BUBBLE_ENABLED.key(), 0));
        assertEquals(1f, icons.getTransitionAlpha(), 0f);
        assertNoErrors();
    }

    /** Al apagar la pantalla, No molestar quita unas cuantas de golpe. */
    /** El que sigue no se mueve de la vista: el que se va encoge, y el que llega brota. */
    @Test
    public void changesOnlyTheIconsThatChange() {
        BubbleView bubble = new BubbleView(activity, new BubbleView.Listener() {
            @Override public void onTap() {}
            @Override public void onDrag(float up) {}
            @Override public void onRelease(float velocity) {}
        });
        bubble.layout(0, 0, 600, bubble.heightPx());
        int[] seen = new int[3];
        Drawable[] icons = new Drawable[3];
        for (int i = 0; i < 3; i++) {
            int index = i;
            icons[i] = new ColorDrawable(Color.RED) {
                @Override
                public void draw(Canvas canvas) {
                    seen[index] = getAlpha();
                }
            };
        }
        Runnable draw = () -> {
            java.util.Arrays.fill(seen, 0);
            bubble.draw(new Canvas(Bitmap.createBitmap(
                    600, bubble.heightPx(), Bitmap.Config.ARGB_8888)));
        };
        bubble.setContent(List.of(icons[0], icons[1]), 2);
        draw.run();
        assertEquals("los primeros ya están en su sitio", 255, seen[0]);
        bubble.setContent(List.of(icons[2], icons[1]), 3);
        idle(20);
        draw.run();
        assertTrue("el que se va aún se ve", seen[0] > 100);
        int before = -1;
        for (int i = 0; i < 40; i++) {
            idle(20);
            draw.run();
            assertEquals("el que sigue no parpadea", 255, seen[1]);
            assertTrue("el nuevo no retrocede", seen[2] >= before);
            before = seen[2];
        }
        assertEquals(0, seen[0]);
        assertEquals(255, seen[2]);
        assertFalse(bubble.isMoving());
        // Si vuelve antes de haberse ido del todo, es el mismo.
        bubble.setContent(List.of(icons[1]), 1);
        idle(40);
        bubble.setContent(List.of(icons[2], icons[1]), 2);
        idle(800);
        draw.run();
        assertEquals(255, seen[2]);
    }

    @Test
    public void goesToShadeInOnePiece() {
        AnimationFilter[] filters = NotificationStackScrollLayout.AnimationEvent.FILTERS;
        assertTrue("apagada, como siempre", combined(filters[7]).hasDelays);
        enable();
        assertFalse(combined(filters[7]).hasDelays);
        assertTrue("las demás animaciones no cambian", combined(filters[0]).hasDelays);
        assertNoErrors();
    }

    private static AnimationFilter combined(AnimationFilter filter) {
        AnimationFilter result = new AnimationFilter();
        result.combineFilter(filter);
        return result;
    }

    /** Desde el borde de arriba se bajan los ajustes rápidos sin salir del bloqueo. */
    @Test
    public void quickSettingsOverLockscreen_systemUiDecides() {
        enable();
        for (int i = 0; i < 4; i++) post("n" + i, "Ana", false);
        settle();
        stack.mMaxDisplayedNotifications = 3;
        stack.moveTo(252);
        assertNotEquals("cerrada, el margen es el de la lista", 252, stack.mAmbientState.mTopPadding);

        stack.mQsExpansionFraction = 0.3f;
        frame();
        for (int padding : new int[] {700, 1300, 2000}) {
            stack.moveTo(padding);
            frame();
            assertEquals("el fondo baja con los ajustes", padding, stack.mAmbientState.mTopPadding);
        }
        assertEquals(3, stack.mMaxDisplayedNotifications);
        assertNull(stack.getClipBounds());
        assertNull(stack.getAnimationMatrix());
        assertFalse("el reloj no cambia por eso", panel.smallClock);

        stack.mQsExpansionFraction = 0f;
        stack.moveTo(252);
        settle();
        assertClosed();
        assertNotEquals(252, stack.mAmbientState.mTopPadding);

        // Con la lista abierta, al volver sigue abierta.
        open();
        stack.mQsExpansionFraction = 0.3f;
        frame();
        stack.moveTo(1300);
        frame();
        assertEquals(1300, stack.mAmbientState.mTopPadding);
        stack.mQsExpansionFraction = 0f;
        stack.moveTo(TOP);
        settle();
        assertEquals(TOP, rowTop(0), 0.5f);
        assertEquals(1f, stack.getTransitionAlpha(), 0f);
        assertNoErrors();
    }

    private void assertClosed() {
        assertEquals(0f, stack.getTransitionAlpha(), 0f);
        assertEquals(1f, bubble().getTransitionAlpha(), 0f);
        assertFalse(panel.smallClock);
        assertTrue(sensor.handles);
        assertEquals(1f, fingerprint.getTransitionAlpha(), 0f);
    }

    @Test
    public void tooMany_keepScrolling() throws Exception {
        enable();
        for (int i = 0; i < 20; i++) post("n" + i, "Ana", false);
        settle();
        open();
        assertEquals("sin límite de cuántas caben", View.VISIBLE,
                stack.getChildAt(19).getVisibility());
        // El dedo la lleva tal cual, y al soltar despacio se queda ahí.
        drag(1500, 1000);
        float slop = android.view.ViewConfiguration.get(context).getScaledTouchSlop();
        assertEquals(TOP - 500, rowTop(0), 2 * slop + 60);
        assertEquals("la notificación bajo el dedo se olvida de él",
                MotionEvent.ACTION_CANCEL, stack.lastTouch);
        assertTrue("sube por detrás del reloj",
                stack.getChildAt(0).getTransitionAlpha() == 0f);
        save("list_scrolled");

        float limit = start.getTop();
        for (int i = 0; i < 8; i++) drag(1700, 700);
        assertTrue("se llega hasta la última", rowBottom(19) <= limit);
        assertTrue("y no más allá", rowBottom(19) > limit - dp(40));
        assertEquals(1f, stack.getChildAt(19).getTransitionAlpha(), 0f);

        for (int i = 0; i < 8; i++) drag(700, 1700);
        settle();
        if (stack.getTransitionAlpha() > 0f) drag(700, 1900);
        assertClosed();

        // Con el panel desplegado, SystemUI quita el límite y hay que dejarle.
        stack.mMaxDisplayedNotifications = -1;
        stack.moveTo(300);
        assertEquals(-1, stack.mMaxDisplayedNotifications);
        assertEquals(300, stack.mAmbientState.mTopPadding);
        assertNoErrors();
    }

    @Test
    public void announcesNewOnes_withoutPrivateContent() throws Exception {
        enable();
        post("a", "Ana", false);
        idle(5000); // También se anuncia.
        settle();
        draw();
        float compact = bubble().boundsInParent().width();
        assertTrue(compact > 0f);
        post("b", "Un secreto", true);
        settle();
        BubbleView.Item said = (BubbleView.Item) XposedHelpers.getObjectField(
                bubble(), "announced");
        assertEquals("New notification", said.text());
        draw();
        assertTrue("se ensancha", bubble().boundsInParent().width() > 2 * compact);
        save("bubble_announcing");
        idle(5000);
        settle();
        draw();
        assertTrue("y se encoge", bubble().boundsInParent().width() < 2 * compact);
        post("c", "Luis", false);
        settle();
        said = (BubbleView.Item) XposedHelpers.getObjectField(bubble(), "announced");
        assertEquals("Luis", said.text());

        // Con el color que se le haya puesto a su app; después, como siempre.
        idle(5000);
        settle();
        int usual = inside(draw());
        set(e -> new AppRule(AppRule.Where.EVERYWHERE, 0xFFFF453A).put(e, "app.d"));
        post("d", "Marta", false);
        settle();
        int tinted = inside(draw());
        assertTrue(Integer.toHexString(usual) + " → " + Integer.toHexString(tinted),
                Color.red(tinted) - Color.blue(tinted) > Color.red(usual) - Color.blue(usual) + 15);
        save("bubble_announcing_color");
        idle(5000);
        settle();
        assertEquals(usual, inside(draw()));
        assertNoErrors();
    }

    /** El móvil se duerme entre un fotograma y otro: lo que se moviera se quedaría a medias. */
    @Test
    public void nothingMovesInAod() {
        enable();
        post("a", "Ana", false);
        idle(5000);
        settle();
        media.statusBarStateController.mDozeAmount = 1f;
        frame();
        draw();
        float compact = bubble().boundsInParent().width();
        post("b", "Luis", false);
        frame();
        draw();
        assertFalse("se mueve algo", bubble().isMoving());
        float wide = bubble().boundsInParent().width();
        assertTrue("lo anuncia de una vez", wide > 1.5f * compact);

        // Dormido, los avisos pendientes no llegan; solo se dibuja al cambiar el minuto.
        org.robolectric.util.ReflectionHelpers.setField(bubble(), "until",
                SystemClock.elapsedRealtime() - 1);
        frame();
        draw();
        assertTrue("y al siguiente minuto calla, sin encogerse poco a poco",
                bubble().boundsInParent().width() < 0.7f * wide);
        assertNoErrors();
    }

    @Test
    public void letsGoOfEverything_whenUnlockedOrDisabled() {
        enable();
        for (int i = 0; i < 4; i++) post("n" + i, "Ana", false);
        settle();
        stack.mStatusBarState = 0;
        frame();
        assertEquals("fuera del bloqueo, las de siempre", 1f, stack.getTransitionAlpha(), 0f);
        assertEquals(0f, bubble().getTransitionAlpha(), 0f);
        assertFalse("para que no crezca al volver", panel.smallClock);
        stack.mStatusBarState = 1;
        settle();
        assertEquals(0f, stack.getTransitionAlpha(), 0f);

        // Bajando el panel desde el bloqueo manda SystemUI.
        stack.mNotificationStackSizeCalculator.lockscreenShadeTransitionController
                .fractionToShade = 0.8f;
        frame();
        assertEquals(1f, stack.getTransitionAlpha(), 0f);
        assertEquals("con su margen", TOP, stack.mAmbientState.mTopPadding);
        assertNull(stack.getClipBounds());
        stack.mNotificationStackSizeCalculator.lockscreenShadeTransitionController
                .fractionToShade = 0f;

        tapBubble();
        settle();
        media.statusBarStateController.mDozeAmount = 1f;
        frame();
        assertEquals("al apagar la pantalla se recoge", 0f, stack.getTransitionAlpha(), 0f);
        assertTrue(sensor.handles);
        media.statusBarStateController.mDozeAmount = 0f;

        tapBubble();
        idle(100);
        frame();
        set(e -> e.putInt(Prefs.BUBBLE_ENABLED.key(), 0));
        assertNull(bubble());
        assertTrue(panel.smallClock);
        assertEquals(1f, stack.getTransitionAlpha(), 0f);
        assertNull(stack.getAnimationMatrix());
        assertNull(stack.getClipBounds());
        assertEquals(1f, fingerprint.getTransitionAlpha(), 0f);
        assertTrue(sensor.handles);
        for (int i = 0; i < stack.getChildCount(); i++) {
            assertNull(stack.getChildAt(i).getAnimationMatrix());
            assertEquals(1f, stack.getChildAt(i).getTransitionAlpha(), 0f);
        }
        assertNoErrors();
    }

    private void enable() {
        set(e -> e.putInt(Prefs.BUBBLE_ENABLED.key(), 1));
        settle();
    }

    private void post(String key, String title, boolean secret) {
        Notification notification = new Notification.Builder(activity, "canal")
                .setSmallIcon(android.R.drawable.ic_dialog_email)
                .setContentTitle(title).build();
        StatusBarNotification sbn = new StatusBarNotification("app." + key, "app." + key,
                key.hashCode(), key, 1, 1, 0, notification, Process.myUserHandle(),
                System.currentTimeMillis());
        Ranking ranking = new Ranking();
        ReflectionHelpers.setField(
                ranking, "mImportance", NotificationManager.IMPORTANCE_DEFAULT);
        ExpandableNotificationRow row =
                new ExpandableNotificationRow(context, new EntryAdapter(sbn, ranking));
        row.mSensitive = secret;
        row.setBackgroundColor(0xFF201A1E);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, 190);
        params.leftMargin = params.rightMargin = dp(16);
        stack.addView(row, params);
        stack.updateContentHeight();
        idle(16);
    }

    private BubbleView bubble() {
        for (int i = 0; i < root.getChildCount(); i++) {
            if (root.getChildAt(i) instanceof BubbleView bubble) return bubble;
        }
        return null;
    }

    private void tapBubble() {
        draw(); // La cápsula se conoce al dibujarla.
        RectF bounds = bubble().boundsInParent();
        press(bounds.centerX(), bounds.centerY());
    }

    private void open() {
        tapBubble();
        settle();
        settleClock();
    }

    /** SystemUI ha terminado de recolocar el bloqueo. */
    private void settleClock() {
        for (int i = 0; i < 4; i++) {
            idle(500);
            frame();
        }
    }

    /** Lo que se dibuja la lista por debajo de donde está. */
    private float lowered() {
        float[] at = {0f, 0f};
        if (stack.getAnimationMatrix() != null) stack.getAnimationMatrix().mapPoints(at);
        return at[1];
    }

    private float rowTop(int index) {
        return stack.getChildAt(index).getY() + lowered();
    }

    private float rowBottom(int index) {
        return rowTop(index) + stack.getChildAt(index).getHeight();
    }

    private void press(float x, float y) {
        long now = SystemClock.uptimeMillis();
        window.dispatchTouchEvent(
                MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, x, y, 0));
        window.dispatchTouchEvent(
                MotionEvent.obtain(now, now + 20, MotionEvent.ACTION_UP, x, y, 0));
    }

    private void drag(float fromY, float toY) {
        float x = window.getWidth() / 2f;
        long now = SystemClock.uptimeMillis();
        window.dispatchTouchEvent(
                MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, x, fromY, 0));
        for (int i = 1; i <= 30; i++) {
            window.dispatchTouchEvent(MotionEvent.obtain(now, now + 40L * i,
                    MotionEvent.ACTION_MOVE, x, fromY + (toY - fromY) * i / 30, 0));
            frame();
        }
        window.dispatchTouchEvent(
                MotionEvent.obtain(now, now + 1600, MotionEvent.ACTION_UP, x, toY, 0));
        settle();
    }

    private void settle() {
        for (int i = 0; i < 4; i++) {
            idle(200);
            frame();
        }
    }

    private void frame() {
        window.getViewTreeObserver().dispatchOnPreDraw();
    }

    private static void idle(long millis) {
        for (long t = 0; t < millis; t += 16) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16));
        }
    }

    private View shortcut(int id) {
        View view = new View(context);
        view.setId(id);
        view.setBackgroundColor(0x59FFFFFF);
        root.addView(view);
        return view;
    }

    private void constrain() {
        ConstraintSet set = new ConstraintSet();
        for (int id : new int[] {START, END}) {
            set.constrainWidth(id, dp(48));
            set.constrainHeight(id, dp(48));
            set.connect(id, ConstraintSet.BOTTOM, 0, ConstraintSet.BOTTOM, dp(32));
        }
        set.connect(START, ConstraintSet.LEFT, 0, ConstraintSet.LEFT, dp(16));
        set.connect(END, ConstraintSet.RIGHT, 0, ConstraintSet.RIGHT, dp(16));
        set.constrainWidth(FINGERPRINT, dp(72));
        set.constrainHeight(FINGERPRINT, dp(72));
        set.connect(FINGERPRINT, ConstraintSet.BOTTOM, 0, ConstraintSet.BOTTOM, dp(217));
        set.connect(FINGERPRINT, ConstraintSet.START, 0, ConstraintSet.START);
        set.connect(FINGERPRINT, ConstraintSet.END, 0, ConstraintSet.END);
        set.constrainWidth(PLACEHOLDER, 1);
        set.constrainHeight(PLACEHOLDER, 1);
        set.connect(PLACEHOLDER, ConstraintSet.TOP, 0, ConstraintSet.TOP, TOP);
        set.connect(PLACEHOLDER, ConstraintSet.START, 0, ConstraintSet.START);
        set.applyTo(root);
    }

    private int dp(int value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }

    private void set(Consumer<SharedPreferences.Editor> change) {
        SharedPreferences prefs = SettingsProvider.prefs(activity);
        int serial = prefs.getInt("serial", 0) + 1;
        SharedPreferences.Editor edit = prefs.edit().putInt("serial", serial);
        change.accept(edit);
        edit.apply();
        SettingsProvider.notifyChanged(activity);
        for (int i = 0; i < 200; i++) {
            boolean loaded = loadedSerial() == serial;
            await();
            if (loaded) return;
        }
        throw new AssertionError("no llegaron los ajustes: " + XposedBridge.LOG);
    }

    private static int loadedSerial() {
        Bundle current = (Bundle) XposedHelpers.getObjectField(
                ReflectionHelpers.getStaticField(Main.class, "settings"), "current");
        return current.getInt("serial");
    }

    private static void await() {
        try {
            Thread.sleep(20);
        } catch (InterruptedException e) {
            throw new AssertionError(e);
        }
        idle(32);
    }

    /** El fondo de la burbuja, junto al borde de arriba: ahí no hay texto ni iconos. */
    private int inside(Bitmap drawn) {
        int[] at = new int[2];
        bubble().getLocationInWindow(at);
        return drawn.getPixel(at[0] + bubble().getWidth() / 2, at[1] + 8);
    }

    private Bitmap draw() {
        Bitmap bitmap = Bitmap.createBitmap(
                window.getWidth(), window.getHeight(), Bitmap.Config.ARGB_8888);
        window.draw(new Canvas(bitmap));
        return bitmap;
    }

    private void save(String name) throws Exception {
        File dir = new File("build/previews");
        dir.mkdirs();
        try (FileOutputStream out = new FileOutputStream(new File(dir, name + ".png"))) {
            draw().compress(Bitmap.CompressFormat.PNG, 100, out);
        }
    }

    private static void assertNoErrors() {
        assertTrue(XposedBridge.LOG.toString(), XposedBridge.LOG.stream().allMatch(
                l -> l.contains(": active: ") || l.contains("settings read")));
    }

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
