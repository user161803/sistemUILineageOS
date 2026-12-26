package dev.sysuitweaks.pill;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.format.DateUtils;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.TextView;

import java.util.function.LongConsumer;

/** Barra de progreso; al tocarla engorda, y salta a ese punto si la app lo permite. */
@SuppressLint("ViewConstructor")
final class SeekLine extends View {
    /** Con un cambio mayor no salta, se desliza. */
    private static final float JUMP = 0.02f;
    private static final int JUMP_MS = 300;
    private static final int HOLD_MS = 250;
    private static final int COLOR = Color.WHITE;

    private final TextView elapsed;
    private final TextView total;
    private final LongConsumer onSeek;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path clip = new Path();
    private final RectF bar = new RectF();
    /** 0..1, lo que ha engordado. */
    private final Glide held = Glide.fraction(this::colors);
    /** Lo que le falta por recorrer hasta donde debería estar. */
    private final Glide late = new Glide(this::invalidate, 1f / 1000);
    private Track track;
    private float value;
    private boolean dragging;
    /** Si el dedo ha llegado a una de las dos puntas. */
    private boolean atEnd;

    /** @param onSeek recibe el momento elegido, en ms */
    SeekLine(Context context, TextView elapsed, TextView total, LongConsumer onSeek) {
        super(context);
        this.elapsed = elapsed;
        this.total = total;
        this.onSeek = onSeek;
        setContentDescription("Position");
        // Los tiempos ya los dice la barra.
        elapsed.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        total.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        colors();
    }

    boolean isDragging() {
        return dragging;
    }

    void setTrack(Track track) {
        this.track = track;
        // Aquí y no en tick(): cambiarlo recoloca toda la ventana.
        total.setText(time(track.duration()));
        tick();
    }

    /** Se pone al día; hay que llamarla cada poco mientras se vea. */
    void tick() {
        if (track == null || track.duration() <= 0) return;
        float now = dragging ? value : Math.max(0f, track.progress(SystemClock.elapsedRealtime()));
        show(now);
        elapsed.setText(time((long) (now * track.duration())));
    }

    static String time(long millis) {
        return DateUtils.formatElapsedTime(millis / 1000);
    }

    private String words(float value) {
        return time((long) (value * track.duration())) + " of " + time(track.duration());
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        if (track == null || track.duration() <= 0) return;
        if (track.seekable()) Spoken.bar(info, value, words(value));
        else info.setStateDescription(words(value));
    }

    @Override
    public boolean performAccessibilityAction(int action, Bundle arguments) {
        float next = track == null || track.duration() <= 0 || !track.seekable() ? Float.NaN
                : Spoken.asked(value, action, arguments);
        if (Float.isNaN(next)) return super.performAccessibilityAction(action, arguments);
        show(next);
        onSeek.accept((long) (next * track.duration()));
        setStateDescription(words(next)); // Así lo lee.
        return true;
    }

    private void show(float next) {
        if (isShown() && Math.abs(next - value) > JUMP && !dragging) {
            late.set(late.get() + value - next);
            late.springTo(0f, JUMP_MS);
        }
        value = next;
        invalidate();
    }

    /** Los tiempos se encienden con ella. */
    private void colors() {
        int color = PillView.withAlpha(COLOR, mix(PlayerCard.SOFT, 1f));
        elapsed.setTextColor(color);
        total.setTextColor(color);
        invalidate();
    }

    private float mix(float resting, float touched) {
        return resting + (touched - resting) * held.get();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float density = getResources().getDisplayMetrics().density;
        float half = density * mix(3f, 6f);
        float middle = getHeight() / 2f;
        float wider = density * mix(0f, 4f);
        bar.set(-wider, middle - half, getWidth() + wider, middle + half);
        paint.setColor(PillView.withAlpha(COLOR, 0.25f));
        canvas.drawRoundRect(bar, half, half, paint);
        clip.rewind();
        clip.addRoundRect(bar, half, half, Path.Direction.CW);
        int save = canvas.save();
        canvas.clipPath(clip);
        float now = Math.max(0f, Math.min(1f, value + late.get()));
        bar.right = bar.left + bar.width() * now;
        paint.setColor(PillView.withAlpha(COLOR, mix(0.85f, 1f)));
        canvas.drawRect(bar, paint);
        canvas.restoreToCount(save);
    }

    private static boolean isEnd(float value) {
        return value <= 0f || value >= 1f;
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (track == null || !track.seekable()) return false;
        float touched = Math.max(0f, Math.min(1f, event.getX() / Math.max(1, getWidth())));
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> {
                show(touched); // Hasta el dedo se desliza; después va pegada a él.
                dragging = true;
                atEnd = isEnd(touched);
                held.springTo(1f, HOLD_MS);
                // Que SystemUI no confunda el arrastre con abrir el panel o desbloquear.
                getParent().requestDisallowInterceptTouchEvent(true);
            }
            case MotionEvent.ACTION_MOVE -> {
                value = touched;
                if (isEnd(touched) && !atEnd) {
                    performHapticFeedback(HapticFeedbackConstants.SEGMENT_TICK);
                }
                atEnd = isEnd(touched);
            }
            case MotionEvent.ACTION_UP -> {
                dragging = false;
                held.springTo(0f, HOLD_MS);
                onSeek.accept((long) (value * track.duration()));
                return true;
            }
            case MotionEvent.ACTION_CANCEL -> {
                dragging = false;
                held.springTo(0f, HOLD_MS);
            }
            default -> { }
        }
        tick();
        return true;
    }
}
