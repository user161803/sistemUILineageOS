package com.android.keyguard;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.widget.FrameLayout;
import android.widget.TextView;

/** Imitación: una cifra. */
public class NumPadKey extends FrameLayout {
    public static final int STOCK = 0xFFD0E4FF;
    public final NumPadAnimator mAnimator = new NumPadAnimator();
    public final TextView mDigitText;
    public final TextView mKlondikeText;
    public boolean mAnimationsEnabled = true;

    public NumPadKey(Context context, int digit) {
        super(context);
        mDigitText = new TextView(context);
        mDigitText.setText(String.valueOf(digit));
        mDigitText.setTextSize(28);
        mDigitText.setTextColor(STOCK);
        mKlondikeText = new TextView(context);
        addView(mDigitText, new LayoutParams(-2, -2, Gravity.CENTER));
        addView(mKlondikeText, new LayoutParams(-2, -2));
        setBackground(new GradientDrawable());
        setClickable(true);
    }

    void setProgress(float progress) {
        mDigitText.setAlpha((isEnabled() ? 1f : 0.38f) * progress);
        getBackground().mutate().setAlpha((int) (255f * progress * (isEnabled() ? 1f : 0.18f)));
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (mAnimationsEnabled && action != MotionEvent.ACTION_MOVE) {
            mAnimator.touch(action == MotionEvent.ACTION_DOWN);
        }
        return super.onTouchEvent(event);
    }
}
