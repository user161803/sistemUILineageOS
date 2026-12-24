package dev.sysuitweaks;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import dev.sysuitweaks.anim.BouncerEffect;
import dev.sysuitweaks.anim.ExitEffect;
import dev.sysuitweaks.anim.RippleEffect;

/** Móvil en miniatura que reproduce los efectos con el mismo código que usa SystemUI. */
public final class PreviewView extends FrameLayout {
    private static final long RESET_DELAY_MS = 500;
    private static final int ACCENT = 0xFF9CE5E8;

    private final View home;
    private final View clock;
    private final View notifications;
    private final View keypad;
    private final RippleLayer ripple;
    private final Runnable reset = this::showLockscreen;
    private Animator running;

    public PreviewView(Context context) {
        super(context);
        setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] {0xFF123B4A, 0xFF1F6F68}));
        setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(20));
            }
        });
        setClipToOutline(true);

        home = grid(4, 4, 24, 0x66FFFFFF, false);
        keypad = grid(4, 3, 34, 0x40FFFFFF, true);
        clock = clock();
        notifications = notifications();
        ripple = new RippleLayer(context);
        addView(home, centered());
        addView(clock, matchParent());
        addView(notifications, matchParent());
        addView(keypad, centered());
        addView(ripple, matchParent());
        showLockscreen();
    }

    public void playExit(ExitEffect style, int duration, float intensity) {
        stop();
        ExitEffect.Pose pose = new ExitEffect.Pose();
        run(style == ExitEffect.INSTANT ? 1 : duration, p -> {
            if (style == ExitEffect.STOCK) {
                pose.alpha = Math.max(0f, 1f - 2f * p);
            } else {
                style.pose(p, intensity, getHeight(), pose);
            }
            apply(clock, pose, pose.clockY);
            apply(notifications, pose, pose.notificationsY);
            home.setAlpha(p);
            home.setScaleX(0.95f + 0.05f * p);
            home.setScaleY(0.95f + 0.05f * p);
        });
    }

    public void playRipple(RippleEffect style, int duration, float intensity) {
        stop();
        ripple.style = style == RippleEffect.STOCK ? RippleEffect.GLOW : style;
        ripple.intensity = intensity;
        run(duration, p -> {
            ripple.progress = p;
            ripple.invalidate();
        });
    }

    public void playBouncer(BouncerEffect style, int duration, float intensity) {
        stop();
        clock.setVisibility(INVISIBLE);
        notifications.setVisibility(INVISIBLE);
        keypad.setVisibility(VISIBLE);
        BouncerEffect shown = style == BouncerEffect.STOCK ? BouncerEffect.SLIDE_UP : style;
        // Un instante para que se vea el teclado antes de que se vaya.
        postDelayed(play = () -> running = shown.play(keypad, duration, intensity,
                RESET_DELAY_MS, () -> postDelayed(reset, RESET_DELAY_MS)), 350);
    }

    private Runnable play;

    private interface Frame {
        void at(float progress);
    }

    private void run(int duration, Frame frame) {
        ValueAnimator animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setInterpolator(new LinearInterpolator());
        animator.setDuration(duration);
        animator.addUpdateListener(a -> frame.at((float) a.getAnimatedValue()));
        animator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                postDelayed(reset, RESET_DELAY_MS);
            }
        });
        running = animator;
        animator.start();
    }

    private void stop() {
        if (running != null) running.cancel();
        removeCallbacks(play);
        removeCallbacks(reset);
        showLockscreen();
    }

    private void showLockscreen() {
        ExitEffect.Pose still = new ExitEffect.Pose();
        apply(clock, still, 0f);
        apply(notifications, still, 0f);
        clock.setVisibility(VISIBLE);
        notifications.setVisibility(VISIBLE);
        keypad.setVisibility(INVISIBLE);
        home.setAlpha(0f);
        ripple.progress = 1f;
        ripple.invalidate();
    }

    private static void apply(View view, ExitEffect.Pose pose, float y) {
        view.setAlpha(pose.alpha);
        view.setScaleX(pose.scale);
        view.setScaleY(pose.scale);
        view.setTranslationY(y);
        view.setRenderEffect(pose.blur <= 0f ? null
                : RenderEffect.createBlurEffect(pose.blur, pose.blur, Shader.TileMode.DECAL));
    }

    private View clock() {
        TextView view = new TextView(getContext());
        view.setText("12:45");
        view.setTextColor(0xFFFFFFFF);
        view.setTextSize(44);
        view.setGravity(Gravity.CENTER_HORIZONTAL);
        view.setPadding(0, dp(28), 0, 0);
        return view;
    }

    private View notifications() {
        LinearLayout list = new LinearLayout(getContext());
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(14), dp(120), dp(14), 0);
        for (int i = 0; i < 2; i++) {
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(40));
            params.bottomMargin = dp(6);
            list.addView(shape(0x59FFFFFF, 12), params);
        }
        return list;
    }

    private GridLayout grid(int rows, int columns, int sizeDp, int color, boolean keys) {
        GridLayout grid = new GridLayout(getContext());
        grid.setRowCount(rows);
        grid.setColumnCount(columns);
        for (int i = 0; i < rows * columns; i++) {
            View cell = shape(color, sizeDp / 2);
            // BouncerEffect reconoce las teclas por ser pulsables, igual que en SystemUI.
            cell.setClickable(keys);
            cell.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            GridLayout.LayoutParams params = new GridLayout.LayoutParams();
            params.width = params.height = dp(sizeDp);
            params.setMargins(dp(6), dp(6), dp(6), dp(6));
            grid.addView(cell, params);
        }
        return grid;
    }

    private View shape(int color, int radiusDp) {
        View view = new View(getContext());
        GradientDrawable background = new GradientDrawable();
        background.setColor(color);
        background.setCornerRadius(dp(radiusDp));
        view.setBackground(background);
        return view;
    }

    private static LayoutParams matchParent() {
        return new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT);
    }

    private static LayoutParams centered() {
        return new LayoutParams(
                LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private static final class RippleLayer extends View {
        private final Paint paint = new Paint();
        RippleEffect style = RippleEffect.NONE;
        float intensity;
        float progress = 1f;

        RippleLayer(Context context) {
            super(context);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            style.draw(canvas, paint, progress, intensity,
                    getWidth() / 2f, getHeight() * 0.82f, getWidth(), getHeight(), ACCENT);
        }
    }
}
