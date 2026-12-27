package dev.sysuitweaks.pill;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

import java.util.List;
import java.util.function.IntConsumer;

/** Varias opciones en fila de las que se elige una; la marca se desliza hasta ella. */
@SuppressLint("ViewConstructor")
final class Segments extends View {
    private static final int SLIDE_MS = 320;
    private static final int INSET_DP = 3;

    private final List<String> names;
    private final IntConsumer onChoice;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path clip = new Path();
    private final RectF mark = new RectF();
    /** Cuál está elegida; entre medias mientras se desliza. */
    private final Glide at = Glide.fraction(this::invalidate);
    private int fill = Color.WHITE;
    private float roundness = 1f;

    Segments(Context context, List<String> names, IntConsumer onChoice) {
        super(context);
        this.names = names;
        this.onChoice = onChoice;
        paint.setTextAlign(Paint.Align.CENTER);
    }

    /** @param roundness 0..1 */
    void setLook(Typeface face, int fill, float roundness) {
        paint.setTypeface(face);
        this.fill = fill;
        this.roundness = roundness;
        invalidate();
    }

    void select(int which) {
        int next = Math.max(0, Math.min(names.size() - 1, which));
        if (isShown()) at.springTo(next, SLIDE_MS); else at.set(next);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float density = getResources().getDisplayMetrics().density;
        float corner = roundness * getHeight() / 2f;
        paint.setTextSize(Type.fit(this, 13, 1.2f * 13 * density));
        paint.setColor(PillView.withAlpha(Color.WHITE, 0.16f));
        canvas.drawRoundRect(0f, 0f, getWidth(), getHeight(), corner, corner, paint);
        float each = (float) getWidth() / names.size();
        mark.set(each * at.get(), 0f, each * (at.get() + 1f), getHeight());
        mark.inset(INSET_DP * density, INSET_DP * density);
        float inner = Math.max(0f, corner - INSET_DP * density);
        paint.setColor(fill);
        canvas.drawRoundRect(mark, inner, inner, paint);

        clip.rewind();
        clip.addRoundRect(mark, inner, inner, Path.Direction.CW);
        canvas.save();
        canvas.clipOutPath(clip);
        write(canvas, each, Color.WHITE);
        canvas.restore();
        canvas.save();
        canvas.clipPath(clip);
        write(canvas, each, Color.BLACK);
        canvas.restore();
    }

    private void write(Canvas canvas, float each, int color) {
        paint.setColor(color);
        float y = getHeight() / 2f - (paint.ascent() + paint.descent()) / 2f;
        for (int i = 0; i < names.size(); i++) {
            canvas.drawText(names.get(i), each * (i + 0.5f), y, paint);
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (event.getActionMasked() != MotionEvent.ACTION_UP) return true;
        int which = (int) (event.getX() * names.size() / Math.max(1, getWidth()));
        which = Math.max(0, Math.min(names.size() - 1, which));
        if (which == Math.round(at.target())) return true;
        performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
        select(which);
        onChoice.accept(which);
        return true;
    }
}
