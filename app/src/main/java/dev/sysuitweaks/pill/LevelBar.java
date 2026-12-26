package dev.sysuitweaks.pill;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.Bundle;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.function.Consumer;

/** Barra gruesa que se llena con el dedo, como la del brillo. */
@SuppressLint("ViewConstructor")
final class LevelBar extends View {
    private static final int FILL_MS = 260;
    private static final int GRAB_MS = 220;
    /** Nunca vacía del todo: apagar es otra cosa. */
    private static final float LEAST = 0.02f;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path clip = new Path();
    private final Consumer<Float> onLevel;
    private final Glide level = Glide.fraction(this::invalidate);
    private final Glide grab = Glide.fraction(this::invalidate);
    private int color = Color.WHITE;
    private float from;
    private float startedAt;
    private boolean dragging;

    /** @param onLevel recibe 0..1 mientras se arrastra */
    LevelBar(Context context, Consumer<Float> onLevel) {
        super(context);
        this.onLevel = onLevel;
        setContentDescription("Brightness");
    }

    void setColor(int color) {
        this.color = color;
        invalidate();
    }

    /** Lo que diga el sistema; mientras lo lleva el dedo, manda el dedo. */
    void setLevel(float next) {
        if (dragging) return;
        if (isShown()) level.springTo(next, FILL_MS); else level.set(next);
    }

    boolean isDragging() {
        return dragging;
    }

    private static String words(float level) {
        return Math.round(100 * level) + "%";
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        Spoken.bar(info, level.target(), words(level.target()));
    }

    @Override
    public boolean performAccessibilityAction(int action, Bundle arguments) {
        float next = Spoken.asked(level.target(), action, arguments);
        if (Float.isNaN(next)) return super.performAccessibilityAction(action, arguments);
        next = Math.max(LEAST, next);
        setLevel(next);
        onLevel.accept(next);
        setStateDescription(words(next)); // Así lo lee.
        return true;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float density = getResources().getDisplayMetrics().density;
        float half = (17f + 2f * grab.get()) * density;
        float top = getHeight() / 2f - half;
        float bottom = getHeight() / 2f + half;
        clip.rewind();
        clip.addRoundRect(0f, top, getWidth(), bottom, half, half, Path.Direction.CW);
        canvas.save();
        canvas.clipPath(clip);
        canvas.drawColor(PillView.withAlpha(Color.WHITE, 0.16f));
        paint.setColor(color);
        canvas.drawRect(0f, top, getWidth() * Math.max(0f, level.get()), bottom, paint);
        canvas.restore();
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> {
                getParent().requestDisallowInterceptTouchEvent(true);
                dragging = true;
                startedAt = event.getX();
                from = level.get();
                grab.springTo(1f, GRAB_MS);
            }
            case MotionEvent.ACTION_MOVE -> {
                float next = from + (event.getX() - startedAt) / Math.max(1, getWidth());
                next = Math.max(LEAST, Math.min(1f, next));
                if (next == level.get()) return true;
                if (next == 1f || next == LEAST) {
                    performHapticFeedback(HapticFeedbackConstants.SEGMENT_TICK);
                }
                level.set(next);
                onLevel.accept(next);
            }
            case MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                dragging = false;
                grab.throwTo(0f, 0f, 2 * GRAB_MS);
            }
            default -> { }
        }
        return true;
    }
}
