package com.android.systemui.statusbar.notification.row;

import android.content.Context;
import android.view.MotionEvent;
import android.widget.FrameLayout;

import com.android.systemui.statusbar.notification.Roundable;
import com.android.systemui.statusbar.notification.RoundableState;

import de.robv.android.xposed.XposedBridge;

/** Imitación: solo lo que usa el módulo. */
public abstract class ActivatableNotificationView extends FrameLayout implements Roundable {
    /** Los colores de SystemUI: deja ver el panel desenfocado, menos en el bloqueo. */
    public static final int CLEAR = 0x991B1B1F;
    public static final int SOLID = 0xFF1B1B1F;

    public NotificationBackgroundView mBackgroundNormal;
    public RoundableState mRoundableState;
    public int mBgTint;
    public boolean mOnKeyguard;

    protected ActivatableNotificationView(Context context) {
        super(context);
        mRoundableState = new RoundableState(calculateMaxRadius());
    }

    @Override
    protected void onFinishInflate() {
        XposedBridge.call(ActivatableNotificationView.class, "onFinishInflate", this, () -> {
            super.onFinishInflate();
            mBackgroundNormal = new NotificationBackgroundView(getContext());
            addView(mBackgroundNormal);
            updateBackgroundTint();
            return null;
        });
    }

    public void updateBackgroundTint() {
        mBackgroundNormal.setTint(mBgTint != 0 ? mBgTint : mOnKeyguard ? SOLID : CLEAR);
    }

    public float calculateMaxRadius() {
        return (float) XposedBridge.call(ActivatableNotificationView.class, "calculateMaxRadius",
                this, () -> 28 * getResources().getDisplayMetrics().density);
    }

    @Override
    public RoundableState getRoundableState() {
        return mRoundableState;
    }

    @Override
    public void applyRoundnessAndInvalidate() {
        mBackgroundNormal.setRadius(mRoundableState.topRoundness * mRoundableState.maxRadius,
                mRoundableState.bottomRoundness * mRoundableState.maxRadius);
        invalidate();
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        return (boolean) XposedBridge.call(ActivatableNotificationView.class, "dispatchTouchEvent",
                this, () -> super.dispatchTouchEvent(event), event);
    }
}
