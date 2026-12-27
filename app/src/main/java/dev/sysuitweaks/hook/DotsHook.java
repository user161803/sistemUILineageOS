package dev.sysuitweaks.hook;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Bundle;
import android.view.View;

import java.lang.reflect.Field;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedHelpers;
import dev.sysuitweaks.Prefs;
import dev.sysuitweaks.pill.PageDots;

/** Los puntos de las páginas, en el escritorio y dentro de las carpetas. Cuándo se ven lo dice el launcher. */
final class DotsHook {
    private static final int KEY = 0x5E000001;

    private final Set<View> views = Collections.newSetFromMap(new WeakHashMap<>());
    private Bundle settings = Bundle.EMPTY;
    private boolean broken;

    private Field count;
    private Field position;
    private Field radius;
    private Field pitch;
    private Field paint;
    private Field sizes;
    private Field hides;
    private Field scroll;
    private Field mirrored;

    void install(ClassLoader loader) {
        Class<?> dots = XposedHelpers.findClass(
                "com.android.launcher3.pageindicators.PageIndicatorDots", loader);
        count = XposedHelpers.findField(dots, "mNumPages");
        position = XposedHelpers.findField(dots, "mCurrentPosition");
        radius = XposedHelpers.findField(dots, "mDotRadius");
        pitch = XposedHelpers.findField(dots, "mCircleGap");
        paint = XposedHelpers.findField(dots, "mPaginationPaint");
        sizes = XposedHelpers.findField(dots, "mEntryAnimationRadiusFactors");
        hides = XposedHelpers.findField(dots, "mShouldAutoHide");
        scroll = XposedHelpers.findField(dots, "mTotalScroll");
        mirrored = XposedHelpers.findField(dots, "mIsRtl");

        XposedHelpers.findAndHookMethod(dots, "onDraw", Canvas.class, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                if (broken) return;
                try {
                    if (draw((View) param.thisObject, (Canvas) param.args[0])) param.setResult(null);
                } catch (Throwable t) {
                    fail(t);
                }
            }
        });
        Main.onSettingsChanged(() -> {
            settings = Main.prefs();
            for (View view : List.copyOf(views)) {
                if (view.getTag(KEY) instanceof PageDots mine) mine.dress(settings, 1f);
                view.invalidate();
            }
        });
    }

    private void fail(Throwable t) {
        broken = true;
        Main.log("the page dots have failed and are Android's again", t);
    }

    /** @return si los ha pintado */
    private boolean draw(View view, Canvas canvas) throws ReflectiveOperationException {
        views.add(view);
        if (!Prefs.DESK_ENABLED.get(settings) || !Prefs.DESK_DOTS.get(settings)) return false;
        int pages = count.getInt(view);
        // Con una sola página, o escondidos, él ya sabe qué hacer.
        if (pages < 2 || hides.getBoolean(view) && scroll.getInt(view) == 0) return false;
        if (!(view.getTag(KEY) instanceof PageDots)) {
            PageDots made = new PageDots(view);
            made.dress(settings, 1f);
            view.setTag(KEY, made);
        }
        Paint stock = (Paint) paint.get(view);
        float[] entering = (float[]) sizes.get(view);
        int save = canvas.save();
        if (mirrored.getBoolean(view)) canvas.scale(-1f, 1f, view.getWidth() / 2f, 0f);
        try {
            ((PageDots) view.getTag(KEY)).draw(canvas, radius.getFloat(view), pitch.getFloat(view), pages,
                    position.getFloat(view), stock.getColor() | 0xFF000000,
                    entering != null ? 1f : stock.getAlpha() / 255f, entering);
        } finally {
            canvas.restoreToCount(save);
        }
        return true;
    }
}
