package com.android.systemui.statusbar.notification.stack;

import android.content.Context;
import android.view.MotionEvent;
import android.widget.FrameLayout;

import com.android.systemui.statusbar.NotificationShelf;
import com.android.systemui.statusbar.notification.row.ExpandableNotificationRow;

import de.robv.android.xposed.XposedBridge;

/** Imitación: coloca las filas una debajo de otra desde el margen y enseña hasta el máximo. */
public class NotificationStackScrollLayout extends FrameLayout {
    public static final int ROW = 200;

    /** Imitación: el tipo de cada animación es su posición. */
    public static final class AnimationEvent {
        public static final AnimationFilter[] FILTERS = new AnimationFilter[8];

        static {
            for (int i = 0; i < FILTERS.length; i++) {
                FILTERS[i] = new AnimationFilter();
                FILTERS[i].hasDelays = true;
            }
        }
    }

    public int mMaxDisplayedNotifications = 2;
    public int mStatusBarState = 1;
    public float mQsExpansionFraction;
    public final AmbientState mAmbientState = new AmbientState();
    public float mIntrinsicContentHeight;
    public final NotificationStackSizeCalculator mNotificationStackSizeCalculator =
            new NotificationStackSizeCalculator();
    public int mPaddingBetweenElements;
    public final StackScrollAlgorithm mStackScrollAlgorithm = new StackScrollAlgorithm();
    public NotificationShelf mShelf;
    public int touches;
    public int lastTouch;

    public NotificationStackScrollLayout(Context context) {
        super(context);
        initView();
    }

    private void initView() {
        XposedBridge.call(NotificationStackScrollLayout.class, "initView", this, () -> {
            mPaddingBetweenElements = 5;
            mStackScrollAlgorithm.mPaddingBetweenElements = 5;
            return null;
        });
    }

    /** Lo que hace SystemUI cuando recoloca el bloqueo, p. ej. mientras cambia el reloj. */
    public void moveTo(int padding) {
        if (mAmbientState.mTopPadding == padding) return;
        mAmbientState.mTopPadding = padding;
        updateContentHeight();
        requestChildrenUpdate();
    }

    public void updateContentHeight() {
        XposedBridge.call(NotificationStackScrollLayout.class, "updateContentHeight", this, () -> {
            int at = 0;
            for (int i = 0; i < getChildCount(); i++) {
                if (!(getChildAt(i) instanceof ExpandableNotificationRow row)) continue;
                row.setVisibility(mMaxDisplayedNotifications == -1
                        || at < mMaxDisplayedNotifications ? VISIBLE : INVISIBLE);
                row.setTranslationY(mAmbientState.mTopPadding + at++ * ROW);
            }
            mIntrinsicContentHeight = at * ROW;
            return null;
        });
    }

    public void requestChildrenUpdate() {}

    public void updateStackEndHeightAndStackHeight(float fraction) {
        XposedBridge.call(NotificationStackScrollLayout.class,
                "updateStackEndHeightAndStackHeight", this, () -> null, fraction);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        return (boolean) XposedBridge.call(NotificationStackScrollLayout.class,
                "dispatchTouchEvent", this, () -> {
            touches++;
            lastTouch = event.getActionMasked();
            super.dispatchTouchEvent(event);
            return true;
        }, event);
    }
}
