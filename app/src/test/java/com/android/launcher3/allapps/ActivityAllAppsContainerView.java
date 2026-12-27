package com.android.launcher3.allapps;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;

import com.android.launcher3.views.ScrimView;

import de.robv.android.xposed.XposedBridge;

/** Imitación: el cajón de apps. El fondo no lo pinta él, sino la vista que tiene detrás. */
public class ActivityAllAppsContainerView extends FrameLayout {
    public static final int SHEET = 0xFF123456;
    public static final int FIELD = android.R.drawable.editbox_background;
    public static final int HANDLE = Color.YELLOW;
    public static final int TOP = 150;

    public final Object mActivityContext;
    public final FrameLayout mBottomSheetBackground;
    public final View mSearchContainer;
    public final View handle;
    public ScrimView mScrimView;
    public boolean blurred = true;
    public int stockDrawn;

    public ActivityAllAppsContainerView(Context context, Object activityContext, View search) {
        super(context);
        mActivityContext = activityContext;
        mBottomSheetBackground = new FrameLayout(context);
        LayoutParams sheet = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT);
        sheet.topMargin = TOP;
        addView(mBottomSheetBackground, sheet);
        mBottomSheetBackground.addView(new View(context),
                new LayoutParams(LayoutParams.MATCH_PARENT, 95));
        handle = new View(context);
        handle.setBackground(new ColorDrawable(HANDLE));
        LayoutParams bar = new LayoutParams(84, 11, Gravity.CENTER_HORIZONTAL);
        bar.topMargin = bar.bottomMargin = 42;
        mBottomSheetBackground.addView(handle, bar);
        mSearchContainer = search;
        search.setBackgroundResource(FIELD);
        LayoutParams field = new LayoutParams(LayoutParams.MATCH_PARENT, 126);
        field.topMargin = TOP + 95;
        field.leftMargin = field.rightMargin = 63;
        addView(search, field);
    }

    public static EditText field(Context context) {
        EditText field = new EditText(context);
        field.setHint("Search");
        field.setTextColor(Color.CYAN);
        field.setHintTextColor(Color.MAGENTA);
        field.setPadding(31, 31, 31, 31);
        return field;
    }

    @Override
    public void onFinishInflate() {
        XposedBridge.call(ActivityAllAppsContainerView.class, "onFinishInflate", this, () -> {
            super.onFinishInflate();
            return null;
        });
    }

    public boolean isBackgroundBlurEnabled() {
        return blurred;
    }

    public void invalidateHeader() {
        if (mScrimView != null) mScrimView.invalidate();
    }

    public void updateHeaderScroll(int y) {
        XposedBridge.call(ActivityAllAppsContainerView.class, "updateHeaderScroll", this, () -> {
            mSearchContainer.setBackgroundResource(FIELD);
            return null;
        }, y);
    }

    public void drawOnScrimWithScaleAndBottomOffset(Canvas canvas, float scale, int below) {
        XposedBridge.call(ActivityAllAppsContainerView.class, "drawOnScrimWithScaleAndBottomOffset",
                this, () -> {
                    stockDrawn++;
                    View view = mBottomSheetBackground;
                    float less = 1f - scale;
                    float side = view.getWidth() * less / 2f;
                    float top = view.getTop() + getTranslationY()
                            + less * (view.getHeight() - getHeight() / 2);
                    Path path = new Path();
                    path.addRoundRect(new RectF(getLeft() + view.getLeft() + side, top,
                            getLeft() + view.getRight() - side, view.getBottom() + below),
                            new float[] {70, 70, 70, 70, 0, 0, 0, 0}, Path.Direction.CW);
                    Paint paint = new Paint();
                    paint.setColor(SHEET);
                    canvas.drawPath(path, paint);
                    return null;
                }, canvas, scale, below);
    }
}
