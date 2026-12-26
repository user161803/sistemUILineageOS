package dev.sysuitweaks.pill;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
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
import android.view.ViewConfiguration;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Arrays;

import dev.sysuitweaks.Prefs;

/**
 * Reproductor a pantalla completa en que se convierte la píldora. Como ella, no puede usar recursos de
 * la app.
 */
@SuppressLint("ViewConstructor")
public final class PlayerCard extends LinearLayout {
    public interface Listener {
        void onAction(PillView.Action action);

        void onSeek(long position);

        void onClose();
    }

    /** Arrastre hacia abajo para cerrarlo. */
    interface Drag {
        /** Si se está abriendo o cerrando: entonces basta con tocarlo para cogerlo. */
        boolean isMoving();

        void onGrab();

        /** @param down lo que ha bajado el dedo desde que lo cogió */
        void onDrag(float down);

        /** @param velocity hacia abajo, en px por segundo */
        void onRelease(float velocity);
    }

    private static final int CORNER_DP = 40;
    private static final int COVER_CORNER_DP = 20;
    private static final int TINT_MS = 700;
    /** Lo más claros que pueden ser los colores del fondo, arriba y abajo: el texto es blanco. */
    private static final float UPPER_LUMINANCE = 0.09f;
    private static final float LOWER_LUMINANCE = 0.03f;
    /** Opacidad de los textos secundarios. */
    private static final float SOFT = 0.75f;
    private static final int TURN_MS = 380;
    /** Lo que se espera a que la app cambie de canción antes de devolver la carátula a su sitio. */
    private static final int TURN_WAIT_MS = 900;
    /** Parte de su ancho que tiene que recorrer la carátula para pasar de canción. */
    private static final float TURN = 0.4f;

    private final Listener listener;
    private final Backdrop backdrop = new Backdrop(this);
    private final Surface surface = new Surface(this);
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Artwork artwork = new Artwork();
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
    private final LyricsView lyrics;
    private int lyricsTop;
    private int lyricsBottom;
    private Bundle settings = Bundle.EMPTY;
    private Track track;
    private final int foreground = Color.WHITE;
    private Drag drag;
    private final Finger finger = new Finger();
    private boolean dragging;
    private boolean swiping;
    /** Lo que se ha apartado la carátula hacia la derecha, en px. */
    private final Glide aside = new Glide(this::turned, 1f);
    /** Hacia dónde se ha ido la carátula, hasta que llegue la siguiente; 0 si no se ha ido. */
    private int turning;
    private boolean arrived;
    private final Runnable comeBack = this::comeBack;
    /** Hay que recolocarlo todo aunque la forma sea la misma. */
    private boolean stale = true;
    /** Forma actual, en coordenadas propias: de la píldora al panel entero. */
    private final RectF shape = new RectF();
    private final Path clip = new Path();
    private float corner;
    private int screenCorner;
    private float progress;
    /** Colores del fondo, arriba y abajo: los de antes, los de ahora, y cuánto hay de estos. */
    private int[] oldTint = {Color.BLACK, Color.BLACK};
    private int[] tint = oldTint;
    private final Glide tinting = Glide.fraction(this::invalidate);
    private Scenery scenery;
    private float coverCorner;
    private View fingerprint;
    private final RectF pillShape = new RectF();
    /** Sitio y opacidad de la huella la última vez que se dibujó. */
    private final RectF fingerprintLook = new RectF();
    private final RectF look = new RectF();

    public PlayerCard(Context context, Listener listener) {
        super(context);
        this.listener = listener;
        setOrientation(VERTICAL);
        setWillNotDraw(false);

        cover = new View(context) {
            @Override
            protected void onDraw(Canvas canvas) {
                RectF square = coverSquare();
                canvas.translate(square.left, square.top);
                paint.setColor(foreground);
                artwork.draw(canvas, square.width(), coverCorner, paint);
            }
        };
        cover.setContentDescription("Cerrar el reproductor");
        cover.setOnClickListener(v -> listener.onClose());
        title = text("sans-serif-medium");
        artist = text("sans-serif");
        names = new LinearLayout(context);
        names.setOrientation(VERTICAL);
        names.addView(title);
        names.addView(artist);
        setClipChildren(false); // La carátula sale de su sitio mientras se abre.
        setClipToPadding(false);
        addView(cover);
        addView(names);

        line = new SeekLine(context);
        addView(line);
        elapsed = text("sans-serif");
        total = text("sans-serif");
        // Los que se desplazan recolocan toda la ventana cada vez que cambian.
        elapsed.setEllipsize(null);
        times = new LinearLayout(context);
        times.addView(elapsed, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        times.addView(total);
        addView(times);

        buttons = new LinearLayout(context) {
            @Override
            protected void onMeasure(int width, int height) {
                // En un panel estrecho se juntan, en vez de salirse.
                super.onMeasure(MeasureSpec.makeMeasureSpec(Math.min(dp(280),
                        MeasureSpec.getSize(width)), MeasureSpec.EXACTLY), height);
            }
        };
        buttons.setLayoutDirection(LAYOUT_DIRECTION_LTR); // Como los de cualquier reproductor.
        previous = new Button(context, PillView.Action.PREVIOUS, "Anterior");
        play = new Button(context, PillView.Action.PLAY_PAUSE, "Pausar o reanudar");
        next = new Button(context, PillView.Action.NEXT, "Siguiente");
        for (Button button : new Button[] {previous, play, next}) buttons.addView(button);
        LayoutParams buttonsParams = new LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        buttonsParams.gravity = Gravity.CENTER_HORIZONTAL;
        addView(buttons, buttonsParams);
        lyrics = new LyricsView(context);
        addView(lyrics, new LayoutParams(LayoutParams.MATCH_PARENT, 0));
        setSettings(Bundle.EMPTY);
    }

    void setDrag(Drag drag) {
        this.drag = drag;
    }

    /**
     * El desenfoque borra lo que haya debajo en la misma ventana, así que el icono de la huella se
     * dibuja otra vez encima.
     *
     * @param fingerprint o null si no hay o no está en la parte de abajo
     */
    void setFingerprint(View fingerprint) {
        if (this.fingerprint == fingerprint) return;
        this.fingerprint = fingerprint;
        invalidate();
    }

    /** Hueco que no se debe ocupar: la barra de estado arriba, y la huella abajo. */
    void setSpace(int top, int bottom) {
        int side = dp(32);
        if (getPaddingTop() == top && getPaddingBottom() == bottom) return;
        setPadding(side, top, side, bottom);
    }

    /** Hueco de la letra, que va aparte de lo demás: por debajo de la huella. Vacío si no cabe. */
    void setLyricsSpace(int top, int bottom) {
        if (lyricsTop == top && lyricsBottom == bottom) return;
        lyricsTop = top;
        lyricsBottom = bottom;
        requestLayout();
    }

    void setLyrics(Lyrics lyrics) {
        this.lyrics.setLyrics(lyrics);
    }

    @Override
    protected void onMeasure(int width, int height) {
        super.onMeasure(width, height);
        int room = getMeasuredWidth() - getPaddingLeft() - getPaddingRight();
        lyrics.measure(MeasureSpec.makeMeasureSpec(Math.max(0, room), MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(Math.max(0, lyricsBottom - lyricsTop),
                        MeasureSpec.EXACTLY));
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        lyrics.layout(getPaddingLeft(), lyricsTop, getPaddingLeft() + lyrics.getMeasuredWidth(),
                lyricsTop + lyrics.getMeasuredHeight());
        stale = true;
    }

    /** La carátula es cuadrada y va centrada en el hueco que le dejan los controles. */
    private RectF coverSquare() {
        float side = Math.min(cover.getWidth(), cover.getHeight());
        float x = (cover.getWidth() - side) / 2f;
        float y = (cover.getHeight() - side) / 2f;
        return new RectF(x, y, x + side, y + side);
    }

    /**
     * Se llama antes de dibujar cada fotograma, así que si no cambia nada no puede pedir otro.
     *
     * @param progress 0 con la forma de la píldora, 1 a pantalla completa
     * @param from sitio de la píldora, en coordenadas de esta vista
     */
    void setShape(float progress, RectF from, PillView pill) {
        if (fingerprint != null) {
            look.set(fingerprint.getX(), fingerprint.getY(), fingerprint.getAlpha(), 0f);
            if (!look.equals(fingerprintLook) || fingerprint.isDirty()) invalidate();
            fingerprintLook.set(look);
        }
        if (!stale && progress == this.progress && from.equals(pillShape)) return;
        stale = false;
        this.progress = progress;
        pillShape.set(from);
        shape.set(lerp(from.left, 0, progress), lerp(from.top, 0, progress),
                lerp(from.right, getWidth(), progress), lerp(from.bottom, getHeight(), progress));
        // Las esquinas no se cierran hasta llegar a las de la pantalla.
        corner = progress == 1f ? 0f : lerp(pill.radius(),
                screenCorner > 0 ? screenCorner : dp(CORNER_DP), progress);

        // La carátula viaja desde la de la píldora; lo demás aparece cuando ya hay sitio.
        RectF icon = pill.iconBounds();
        RectF square = coverSquare();
        float shown = Math.max(0f, (progress - 0.4f) / 0.6f);
        cover.setPivotX(0f);
        cover.setPivotY(0f);
        if (icon == null || square.isEmpty()) {
            coverCorner = dp(COVER_CORNER_DP);
            cover.setScaleX(1f);
            cover.setScaleY(1f);
            cover.setTranslationX(0f);
            cover.setTranslationY(0f);
            cover.setAlpha(shown);
        } else {
            float scale = lerp(icon.width() / square.width(), 1f, progress);
            cover.setScaleX(scale);
            cover.setScaleY(scale);
            cover.setTranslationX(lerp(from.left + icon.left,
                    cover.getLeft() + square.left, progress)
                    - cover.getLeft() - scale * square.left);
            cover.setTranslationY(lerp(from.top + icon.top,
                    cover.getTop() + square.top, progress)
                    - cover.getTop() - scale * square.top);
            coverCorner = lerp(pill.iconCorner(), dp(COVER_CORNER_DP), progress) / scale;
            cover.setAlpha(1f);
        }
        if (aside.get() != 0f) {
            cover.setTranslationX(cover.getTranslationX() + aside.get());
            cover.setAlpha(cover.getAlpha()
                    * Math.max(0f, 1f - Math.abs(aside.get()) / Math.max(1, cover.getWidth())));
        }
        cover.invalidate();
        for (View view : new View[] {names, line, times, buttons, lyrics}) view.setAlpha(shown);
        invalidate();
    }

    private static float lerp(float from, float to, float progress) {
        return from + (to - from) * progress;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int upper = Tone.mix(oldTint[0], tint[0], tinting.get());
        int lower = Tone.mix(oldTint[1], tint[1], tinting.get());
        float opacity = Prefs.PLAYER_DIM.percent(settings);
        if (Prefs.PLAYER_TINT.get(settings)) {
            // Sin saber qué hay detrás, se supone lo peor.
            int behind = scenery == null ? Color.WHITE : scenery.brightest;
            opacity = Math.min(1f, Math.max(
                    Tone.opacityFor(foreground, SOFT, upper, behind, opacity),
                    Tone.opacityFor(foreground, SOFT, lower, behind, opacity)));
        }
        // A pantalla completa ni la sombra ni el borde tienen dónde verse.
        float apart = Math.min(1f, 2f * (1f - progress));
        surface.shadow(canvas, shape, corner, apart);
        backdrop.draw(canvas, shape, corner, dp(Prefs.PLAYER_BLUR.get(settings)), upper, lower,
                opacity, progress);
        surface.edge(canvas, shape, corner, apart);
    }

    void setScenery(Scenery scenery) {
        this.scenery = scenery;
        invalidate();
    }

    /** @param radius el de las esquinas de la pantalla, en px, o 0 si no se sabe */
    void setScreenCorner(int radius) {
        screenCorner = radius;
    }

    /** Pasa poco a poco a los colores de la carátula que se está viendo. */
    private void tint() {
        Palette palette = Prefs.PLAYER_TINT.get(settings) ? artwork.palette : Palette.NONE;
        int[] next = {Tone.darken(palette.main(), UPPER_LUMINANCE),
                Tone.darken(palette.second(), LOWER_LUMINANCE)};
        if (Arrays.equals(next, tint)) return;
        oldTint = new int[] {Tone.mix(oldTint[0], tint[0], tinting.get()),
                Tone.mix(oldTint[1], tint[1], tinting.get())};
        tint = next;
        tinting.set(0f);
        if (isShown()) tinting.springTo(1f, TINT_MS); else tinting.set(1f);
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        clip.rewind();
        clip.addRoundRect(shape, corner, corner, Path.Direction.CW);
        int save = canvas.save();
        canvas.clipPath(clip);
        super.dispatchDraw(canvas);
        if (fingerprint != null && progress > 0f) {
            canvas.translate(fingerprint.getX(), fingerprint.getY());
            canvas.saveLayerAlpha(0f, 0f, fingerprint.getWidth(), fingerprint.getHeight(),
                    Math.round(255 * progress * fingerprint.getAlpha()));
            fingerprint.draw(canvas);
        }
        canvas.restoreToCount(save);
    }

    public void setSettings(Bundle settings) {
        this.settings = settings;
        surface.setSettings(settings);
        lyrics.setSettings(settings);
        resize();
        update();
    }

    private void resize() {
        LayoutParams coverParams = new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f);
        coverParams.bottomMargin = dp(18);
        cover.setLayoutParams(coverParams);
        LayoutParams lineParams = new LayoutParams(LayoutParams.MATCH_PARENT, dp(32));
        lineParams.topMargin = dp(8);
        line.setLayoutParams(lineParams);
        for (Button button : new Button[] {previous, play, next}) {
            LayoutParams params = new LayoutParams(0, dp(72), 1f);
            params.leftMargin = params.rightMargin = dp(8);
            button.setLayoutParams(params);
        }
        title.setTextSize(22);
        artist.setTextSize(16);
        elapsed.setTextSize(12);
        total.setTextSize(12);
    }

    public void setTrack(Track track) {
        if (track == null) return;
        boolean other = this.track == null || !track.title().equals(this.track.title())
                || !track.artist().equals(this.track.artist());
        this.track = track;
        lyrics.setTrack(track);
        if (turning != 0 && other) arrived = true;
        update();
        turned();
    }

    private void update() {
        if (track != null) {
            title.setText(track.title().isEmpty() ? track.artist() : track.title());
            artist.setText(track.title().isEmpty() ? "" : track.artist());
            artist.setVisibility(artist.length() == 0 ? GONE : VISIBLE);
            // La que se va se lleva su imagen; la nueva la trae al entrar.
            if (turning == 0) artwork.set(track.art());
            // Una emisora en directo no tiene duración.
            int known = track.duration() > 0 ? VISIBLE : GONE;
            line.setVisibility(known);
            times.setVisibility(known);
            // Aquí y no en tick(): cambiarlo recoloca toda la ventana.
            total.setText(time(track.duration()));
        }
        title.setTextColor(foreground);
        tint();
        int soft = PillView.withAlpha(foreground, SOFT);
        artist.setTextColor(soft);
        elapsed.setTextColor(soft);
        total.setTextColor(soft);
        for (Button button : new Button[] {previous, play, next}) button.colors();
        cover.invalidate();
        stale = true;
        tick();
    }

    /** Pasa de canción con la carátula: se va por donde la lanza el dedo y la siguiente la sigue. */
    private void turn(int way, float speed) {
        turning = way;
        arrived = false;
        aside.springTo(way * cover.getWidth(), speed, TURN_MS);
        removeCallbacks(comeBack);
        postDelayed(comeBack, TURN_WAIT_MS);
        listener.onAction(way < 0 ? PillView.Action.NEXT : PillView.Action.PREVIOUS);
    }

    /** Coloca la carátula apartada, y si ya se ha ido y hay otra canción, trae la suya. */
    private void turned() {
        if (arrived && Math.abs(aside.get()) > 0.8f * cover.getWidth()) {
            int way = turning;
            settle();
            aside.set(-way * 0.8f * cover.getWidth());
            aside.springTo(0f, TURN_MS);
        }
        stale = true;
        invalidate();
    }

    /** P. ej. si era la última, o si la app vuelve al principio de la misma. */
    private void comeBack() {
        settle();
        aside.springTo(0f, TURN_MS);
    }

    private void settle() {
        removeCallbacks(comeBack);
        turning = 0;
        arrived = false;
        if (track != null) artwork.set(track.art());
        tint();
    }

    private final Runnable tick = this::tick;

    /** Refresca el tiempo y el desenfoque (ver {@link Backdrop#draw}), y se repite mientras se vea. */
    private void tick() {
        removeCallbacks(tick);
        if (isShown()) postDelayed(tick, 500);
        invalidate();
        if (track == null || track.duration() <= 0) return;
        float progress = line.dragging ? line.value
                : Math.max(0f, track.progress(SystemClock.elapsedRealtime()));
        line.value = progress;
        line.invalidate();
        elapsed.setText(time((long) (progress * track.duration())));
    }

    private static String time(long millis) {
        return DateUtils.formatElapsedTime(millis / 1000);
    }

    @Override
    public void onVisibilityAggregated(boolean isVisible) {
        super.onVisibilityAggregated(isVisible);
        title.setSelected(isVisible);
        if (!isVisible) {
            settle();
            aside.set(0f);
        }
        if (isVisible) tick(); else removeCallbacks(tick);
    }

    @Override
    protected void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        update();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        backdrop.attach();
    }

    @Override
    protected void onDetachedFromWindow() {
        backdrop.detach();
        super.onDetachedFromWindow();
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent event) {
        return followDrag(event);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        // El primer toque ya ha pasado por onInterceptTouchEvent.
        if (event.getActionMasked() != MotionEvent.ACTION_DOWN) followDrag(event);
        return true; // Los toques entre botones no deben llegar a lo que hay debajo.
    }

    /** @return si el gesto es nuestro, y no de lo que haya debajo del dedo */
    private boolean followDrag(MotionEvent event) {
        int action = event.getActionMasked();
        finger.track(event);
        if (action == MotionEvent.ACTION_DOWN) {
            getParent().requestDisallowInterceptTouchEvent(true);
            swiping = false;
            dragging = drag != null && drag.isMoving();
            if (dragging) drag.onGrab();
        }
        if (!finger.isDown()) return false;
        if (action == MotionEvent.ACTION_MOVE) {
            if (!dragging && !swiping && !line.dragging) decide(event);
            if (dragging) drag.onDrag(finger.down());
            if (swiping) aside.set(finger.right());
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            boolean up = action == MotionEvent.ACTION_UP;
            if (dragging) drag.onRelease(up ? finger.speedDown() : 0f);
            if (swiping) letGo(up ? finger.speedRight() : 0f);
            finger.lift();
        }
        return dragging || swiping;
    }

    /** Si el dedo ya ha elegido un sentido: hacia abajo cierra, y de lado pasa de canción. */
    private void decide(MotionEvent event) {
        int slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
        float side = Math.abs(finger.right());
        if (drag != null && finger.down() > slop && finger.down() > side) {
            dragging = true;
            drag.onGrab();
        } else if (side > slop && side > Math.abs(finger.down()) && turning == 0
                && event.getY() - finger.down() < names.getTop()) {
            swiping = true;
        }
        if (dragging || swiping) finger.restart();
    }

    private void letGo(float speed) {
        float landing = Glide.landing(aside.get(), speed);
        boolean far = Math.abs(landing) > TURN * cover.getWidth()
                && Math.signum(landing) == Math.signum(aside.get());
        if (far) turn(landing < 0f ? -1 : 1, speed); else aside.throwTo(0f, speed, TURN_MS);
    }

    private TextView text(String font) {
        TextView view = new TextView(getContext());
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
            float unit = dp(action == PillView.Action.PLAY_PAUSE ? 48 : 36) / 24f;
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
