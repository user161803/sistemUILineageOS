package dev.sysuitweaks.pill;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.TextUtils;
import android.text.format.DateUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import dev.sysuitweaks.Prefs;

/** Controles completos que se abren desde la píldora. Como ella, no puede usar recursos de la app. */
@SuppressLint("ViewConstructor")
public final class PlayerCard extends LinearLayout {
    public interface Listener {
        void onAction(PillView.Action action);

        void onSeek(long position);

        void onClose();
    }

    private static final int CORNER_DP = 28;

    private final Listener listener;
    private final GradientDrawable fill = new GradientDrawable();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Artwork artwork = new Artwork();
    private final LinearLayout header;
    private final LinearLayout names;
    private final LinearLayout buttons;
    private final View cover;
    private final TextView title;
    private final TextView artist;
    private final SeekLine line;
    private final TextView elapsed;
    private final TextView total;
    private final LinearLayout times;
    private final Button previous;
    private final Button play;
    private final Button next;
    private Bundle settings = Bundle.EMPTY;
    private Track track;
    private int foreground;
    /** Forma actual, en coordenadas propias: de la píldora al panel entero. */
    private final RectF shape = new RectF();
    private final Path clip = new Path();
    private float corner;

    public PlayerCard(Context context, Listener listener) {
        super(context);
        this.listener = listener;
        setOrientation(VERTICAL);
        setWillNotDraw(false);
        setClickable(true); // Los toques entre botones no deben llegar a lo que hay debajo.
        setPadding(dp(16), dp(16), dp(16), dp(8));

        cover = new View(context) {
            @Override
            protected void onDraw(Canvas canvas) {
                paint.setColor(foreground);
                artwork.draw(canvas, getWidth(), dp(CORNER_DP - 16), paint);
            }
        };
        cover.setContentDescription("Cerrar los controles");
        cover.setOnClickListener(v -> listener.onClose());
        title = text(16, "sans-serif-medium");
        artist = text(14, "sans-serif");
        names = new LinearLayout(context);
        names.setOrientation(VERTICAL);
        names.setPaddingRelative(dp(12), 0, 0, 0);
        names.addView(title);
        names.addView(artist);
        header = new LinearLayout(context);
        header.setGravity(Gravity.CENTER_VERTICAL);
        // La carátula sale de su fila mientras se abre.
        header.setClipChildren(false);
        setClipChildren(false);
        header.addView(cover, new LayoutParams(dp(56), dp(56)));
        header.addView(names, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        addView(header);

        line = new SeekLine(context);
        LayoutParams lineParams = new LayoutParams(LayoutParams.MATCH_PARENT, dp(28));
        lineParams.topMargin = dp(8);
        addView(line, lineParams);
        elapsed = text(12, "sans-serif");
        total = text(12, "sans-serif");
        times = new LinearLayout(context);
        times.addView(elapsed, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        times.addView(total);
        addView(times);

        buttons = new LinearLayout(context);
        buttons.setGravity(Gravity.CENTER);
        buttons.setLayoutDirection(LAYOUT_DIRECTION_LTR); // Como los de cualquier reproductor.
        previous = new Button(context, PillView.Action.PREVIOUS, "Anterior");
        play = new Button(context, PillView.Action.PLAY_PAUSE, "Pausar o reanudar");
        next = new Button(context, PillView.Action.NEXT, "Siguiente");
        for (Button button : new Button[] {previous, play, next}) {
            LayoutParams params = new LayoutParams(dp(56), dp(56));
            params.leftMargin = params.rightMargin = dp(12);
            buttons.addView(button, params);
        }
        addView(buttons);
        setSettings(Bundle.EMPTY);
    }

    /**
     * @param progress 0 con la forma de la píldora, 1 desplegado
     * @param from sitio de la píldora, en coordenadas de esta vista
     */
    public void setShape(float progress, RectF from, PillView pill) {
        shape.set(lerp(from.left, 0, progress), lerp(from.top, 0, progress),
                lerp(from.right, getWidth(), progress), lerp(from.bottom, getHeight(), progress));
        corner = lerp(pill.radius(), dp(CORNER_DP), progress);

        // La carátula viaja desde la de la píldora; lo demás aparece cuando ya hay sitio.
        RectF icon = pill.iconBounds();
        float shown = Math.max(0f, (progress - 0.4f) / 0.6f);
        float x = header.getLeft() + cover.getLeft();
        float y = header.getTop() + cover.getTop();
        cover.setPivotX(0f);
        cover.setPivotY(0f);
        float scale = icon == null ? 1f : lerp(icon.width() / cover.getWidth(), 1f, progress);
        cover.setScaleX(scale);
        cover.setScaleY(scale);
        cover.setTranslationX(icon == null ? 0f
                : lerp(from.left + icon.left - x, 0f, progress));
        cover.setTranslationY(icon == null ? 0f : lerp(from.top + icon.top - y, 0f, progress));
        cover.setAlpha(icon == null ? shown : 1f);
        for (View view : new View[] {names, line, times, buttons}) view.setAlpha(shown);
        invalidate();
    }

    private static float lerp(float from, float to, float progress) {
        return from + (to - from) * progress;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        fill.setBounds(Math.round(shape.left), Math.round(shape.top),
                Math.round(shape.right), Math.round(shape.bottom));
        fill.setCornerRadius(corner);
        fill.draw(canvas);
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        clip.rewind();
        clip.addRoundRect(shape, corner, corner, Path.Direction.CW);
        int save = canvas.save();
        canvas.clipPath(clip);
        super.dispatchDraw(canvas);
        canvas.restoreToCount(save);
    }

    public void setSettings(Bundle settings) {
        this.settings = settings;
        update();
    }

    public void setTrack(Track track) {
        if (track == null) return;
        this.track = track;
        update();
    }

    private void update() {
        if (track != null) {
            title.setText(track.title().isEmpty() ? track.artist() : track.title());
            artist.setText(track.title().isEmpty() ? "" : track.artist());
            artist.setVisibility(artist.length() == 0 ? GONE : VISIBLE);
            artwork.set(track.art());
            // Una emisora en directo no tiene duración.
            int known = track.duration() > 0 ? VISIBLE : GONE;
            line.setVisibility(known);
            times.setVisibility(known);
        }
        float opacity = Prefs.PILL_CARD_OPACITY.percent(settings);
        int base = PillView.baseColor(getContext(), settings, artwork.average);
        fill.setColor(PillView.withAlpha(base, opacity));
        fill.setStroke(Prefs.PILL_BORDER.get(settings) ? dp(1) : 0,
                PillView.withAlpha(0xFFFFFF, 0.35f));
        foreground = PillView.textColor(settings, base, opacity, 0f);
        title.setTextColor(foreground);
        int soft = PillView.withAlpha(foreground, 0.75f);
        artist.setTextColor(soft);
        elapsed.setTextColor(soft);
        total.setTextColor(soft);
        for (Button button : new Button[] {previous, play, next}) button.colors();
        cover.invalidate();
        tick();
    }

    private final Runnable tick = this::tick;

    /** Refresca el tiempo, y se repite mientras suene y se vea. */
    private void tick() {
        removeCallbacks(tick);
        if (track == null || track.duration() <= 0) return;
        float progress = line.dragging ? line.value
                : Math.max(0f, track.progress(SystemClock.elapsedRealtime()));
        line.value = progress;
        line.invalidate();
        elapsed.setText(time((long) (progress * track.duration())));
        total.setText(time(track.duration()));
        if (track.playing() && isShown()) postDelayed(tick, 500);
    }

    private static String time(long millis) {
        return DateUtils.formatElapsedTime(millis / 1000);
    }

    @Override
    public void onVisibilityAggregated(boolean isVisible) {
        super.onVisibilityAggregated(isVisible);
        title.setSelected(isVisible);
        if (isVisible) tick(); else removeCallbacks(tick);
    }

    @Override
    protected void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        update();
    }

    private TextView text(int size, String font) {
        TextView view = new TextView(getContext());
        view.setTextSize(size);
        view.setTypeface(Typeface.create(font, Typeface.NORMAL));
        view.setSingleLine();
        view.setEllipsize(TextUtils.TruncateAt.MARQUEE);
        view.setMarqueeRepeatLimit(-1);
        return view;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    /** Barra de progreso; al arrastrar, salta a ese punto si la app lo permite. */
    private final class SeekLine extends View {
        float value;
        boolean dragging;

        SeekLine(Context context) {
            super(context);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float middle = getHeight() / 2f;
            float half = dp(2);
            float x = getWidth() * value;
            paint.setColor(PillView.withAlpha(foreground, 0.3f));
            canvas.drawRoundRect(0, middle - half, getWidth(), middle + half, half, half, paint);
            paint.setColor(foreground);
            canvas.drawRoundRect(0, middle - half, x, middle + half, half, half, paint);
            if (track == null || !track.seekable()) return;
            float knob = dp(dragging ? 8 : 6);
            canvas.drawCircle(Math.max(knob, Math.min(getWidth() - knob, x)), middle, knob, paint);
        }

        @SuppressLint("ClickableViewAccessibility")
        @Override
        public boolean onTouchEvent(MotionEvent event) {
            if (track == null || !track.seekable()) return false;
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN -> {
                    dragging = true;
                    // Que SystemUI no confunda el arrastre con abrir el panel o desbloquear.
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                case MotionEvent.ACTION_UP -> {
                    dragging = false;
                    listener.onSeek((long) (value * track.duration()));
                    invalidate();
                    return true;
                }
                case MotionEvent.ACTION_CANCEL -> {
                    dragging = false;
                    tick();
                    return true;
                }
                default -> { }
            }
            value = Math.max(0f, Math.min(1f, event.getX() / Math.max(1, getWidth())));
            tick();
            return true;
        }
    }

    private final class Button extends View {
        private final PillView.Action action;
        private final Path path = new Path();

        Button(Context context, PillView.Action action, String description) {
            super(context);
            this.action = action;
            setContentDescription(description);
            setOnClickListener(v -> listener.onAction(action));
        }

        void colors() {
            GradientDrawable mask = new GradientDrawable();
            mask.setShape(GradientDrawable.OVAL);
            mask.setColor(foreground);
            setBackground(new RippleDrawable(
                    ColorStateList.valueOf(PillView.withAlpha(foreground, 0.2f)), null, mask));
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            paint.setColor(foreground);
            float unit = dp(action == PillView.Action.PLAY_PAUSE ? 36 : 28) / 24f;
            canvas.translate(getWidth() / 2f - 12 * unit, getHeight() / 2f - 12 * unit);
            canvas.scale(unit, unit);
            path.rewind();
            if (action == PillView.Action.PLAY_PAUSE) {
                if (track != null && track.playing()) {
                    path.addRect(6, 5, 10, 19, Path.Direction.CW);
                    path.addRect(14, 5, 18, 19, Path.Direction.CW);
                } else {
                    triangle(8, 19, 5, 19);
                }
            } else if (action == PillView.Action.NEXT) {
                triangle(6, 15, 6, 18);
                path.addRect(16, 6, 18, 18, Path.Direction.CW);
            } else {
                triangle(18, 9, 6, 18);
                path.addRect(6, 6, 8, 18, Path.Direction.CW);
            }
            canvas.drawPath(path, paint);
        }

        private void triangle(float base, float tip, float top, float bottom) {
            path.moveTo(base, top);
            path.lineTo(tip, (top + bottom) / 2);
            path.lineTo(base, bottom);
            path.close();
        }
    }
}
