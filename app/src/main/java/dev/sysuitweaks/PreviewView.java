package dev.sysuitweaks;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.SystemClock;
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
import dev.sysuitweaks.anim.Pose;
import dev.sysuitweaks.anim.RippleEffect;
import dev.sysuitweaks.pill.PillView;
import dev.sysuitweaks.pill.Track;

/** Móvil en miniatura que reproduce los efectos con el mismo código que usa SystemUI. */
public final class PreviewView extends FrameLayout {
    private static final long RESET_DELAY_MS = 500;
    /** Escala de los accesos rápidos: a tamaño real no cabría la píldora. */
    private static final float SHORTCUTS_SCALE = 0.6f;
    private static final int SHORTCUTS_WIDTH_DP = 283;
    private static final int ACCENT = 0xFF9CE5E8;

    private final View home;
    private final View clock;
    private final View notifications;
    private final Pose.Base clockBase;
    private final Pose.Base notificationsBase;
    private final View keypad;
    private final RippleLayer ripple;
    private final Runnable reset = this::showLockscreen;
    private final FrameLayout shortcuts;
    private final PillView pill;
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
        clockBase = new Pose.Base(clock);
        notificationsBase = new Pose.Base(notifications);
        ripple = new RippleLayer(context);
        addView(home, centered());
        addView(clock, matchParent());
        addView(notifications, matchParent());
        addView(keypad, centered());
        addView(ripple, matchParent());
        pill = new PillView(context);
        shortcuts = shortcuts();
        addView(shortcuts, new LayoutParams(
                dp(SHORTCUTS_WIDTH_DP), LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        showLockscreen();
    }

    /** @param slowdown 1 para la velocidad real */
    public void play(Prefs.Section section, Bundle settings, int slowdown) {
        stop();
        if (section.style() == null) showPill(settings);
        else if (section.style() == Prefs.EXIT_STYLE) playExit(settings, slowdown);
        else if (section.style() == Prefs.RIPPLE_STYLE) playRipple(settings, slowdown);
        else playBouncer(settings, slowdown);
    }

    private void showPill(Bundle settings) {
        shortcuts.setVisibility(VISIBLE);
        pill.setVisibility(Prefs.PILL_ENABLED.get(settings) ? VISIBLE : INVISIBLE);
        pill.setSettings(settings);
        int room = SHORTCUTS_WIDTH_DP - 2 * (16 + 48 + 8);
        pill.setMaxWidth(Math.round(dp(room) * Prefs.PILL_WIDTH.percent(settings)));
        pill.setLayoutParams(new LayoutParams(
                LayoutParams.WRAP_CONTENT, pill.heightPx(), Gravity.CENTER));
        pill.setTranslationY(-dp(Prefs.PILL_OFFSET.get(settings)));
        pill.setTrack(new Track(getContext().getString(R.string.sample_title),
                getContext().getString(R.string.sample_artist), sampleArt(), true,
                80_000, SystemClock.elapsedRealtime(), 1f, 200_000, true));
    }

    private FrameLayout shortcuts() {
        FrameLayout row = new FrameLayout(getContext());
        for (int side : new int[] {Gravity.LEFT, Gravity.RIGHT}) {
            LayoutParams params = new LayoutParams(dp(48), dp(48), side | Gravity.CENTER_VERTICAL);
            params.leftMargin = params.rightMargin = dp(16);
            row.addView(shape(0x59FFFFFF, 24), params);
        }
        row.addView(pill);
        row.setPadding(0, dp(120), 0, dp(24)); // Sitio para subir la píldora.
        row.setClipToPadding(false);
        row.setPivotX(0f);
        row.setScaleX(SHORTCUTS_SCALE);
        row.setScaleY(SHORTCUTS_SCALE);
        row.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> v.setPivotY(b - t));
        return row;
    }

    private static Bitmap sampleArt() {
        Bitmap art = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
        Paint paint = new Paint();
        paint.setShader(new LinearGradient(0, 0, 64, 64, 0xFFFF7043, 0xFF8E24AA,
                Shader.TileMode.CLAMP));
        new Canvas(art).drawPaint(paint);
        return art;
    }

    private void playExit(Bundle settings, int slowdown) {
        ExitEffect.Params params = new ExitEffect.Params(settings);
        Pose pose = new Pose();
        run(params.duration * slowdown, p -> {
            params.pose(p, false, getWidth(), getHeight(), pose);
            if (params.style == ExitEffect.STOCK) pose.alpha = Math.max(0f, 1f - 2f * p);
            clockBase.apply(pose);
            params.pose(p, true, getWidth(), getHeight(), pose);
            if (params.style == ExitEffect.STOCK) pose.alpha = Math.max(0f, 1f - 4f * p);
            notificationsBase.apply(pose);
            home.setAlpha(p);
            home.setScaleX(0.95f + 0.05f * p);
            home.setScaleY(0.95f + 0.05f * p);
        });
    }

    private void playRipple(Bundle settings, int slowdown) {
        ripple.params = new RippleEffect.Params(settings);
        if (ripple.params.style == RippleEffect.STOCK) {
            Bundle similar = new Bundle();
            similar.putString(Prefs.RIPPLE_STYLE.key(), RippleEffect.GLOW.name());
            similar.putInt(Prefs.RIPPLE_DURATION.key(), 800);
            ripple.params = new RippleEffect.Params(similar);
        }
        run(ripple.params.duration * slowdown, p -> {
            ripple.progress = p;
            ripple.invalidate();
        });
    }

    private void playBouncer(Bundle settings, int slowdown) {
        clock.setVisibility(INVISIBLE);
        notifications.setVisibility(INVISIBLE);
        keypad.setVisibility(VISIBLE);
        BouncerEffect.Params chosen = new BouncerEffect.Params(settings);
        if (chosen.style == BouncerEffect.STOCK) {
            Bundle similar = new Bundle();
            similar.putString(Prefs.BOUNCER_STYLE.key(), BouncerEffect.SLIDE_UP.name());
            chosen = new BouncerEffect.Params(similar);
        }
        BouncerEffect.Params params = chosen;
        // Un instante para que se vea el teclado antes de que se vaya.
        play = () -> running = params.play(keypad, (long) params.duration * slowdown,
                RESET_DELAY_MS, () -> postDelayed(reset, RESET_DELAY_MS + 50));
        postDelayed(play, 350);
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
        clockBase.restore();
        notificationsBase.restore();
        clock.setVisibility(VISIBLE);
        notifications.setVisibility(VISIBLE);
        keypad.setVisibility(INVISIBLE);
        home.setAlpha(0f);
        shortcuts.setVisibility(INVISIBLE);
        ripple.progress = 1f;
        ripple.invalidate();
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
        RippleEffect.Params params;
        float progress = 1f;

        RippleLayer(Context context) {
            super(context);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (params == null) return;
            params.draw(canvas, progress, getWidth() / 2f, getHeight() * 0.82f,
                    getWidth(), getHeight(), ACCENT);
        }
    }
}
