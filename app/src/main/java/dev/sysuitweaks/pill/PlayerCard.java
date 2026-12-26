package dev.sysuitweaks.pill;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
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
    /** Tamaño de la carátula en pausa. */
    private static final float PAUSED = 0.84f;
    private static final int PAUSE_MS = 550;
    private static final int NAMES_OUT_MS = 200;
    private static final int NAMES_IN_MS = 350;
    /** Lo más claros que pueden ser los colores del fondo, arriba y abajo: el texto es blanco. */
    private static final float UPPER_LUMINANCE = 0.09f;
    private static final float LOWER_LUMINANCE = 0.03f;
    /** Opacidad de los textos secundarios. */
    private static final float SOFT = 0.75f;
    private static final int TURN_MS = 380;
    /** Lo que se espera a que la app cambie de canción antes de devolver la carátula a su sitio. */
    private static final int TURN_WAIT_MS = 900;
    /** Y después, a que mande la carátula de la nueva: suele llegar algo más tarde que el título. */
    private static final int ART_WAIT_MS = 350;
    /** Parte de su ancho que tiene que recorrer la carátula para pasar de canción. */
    private static final float TURN = 0.4f;

    private final Listener listener;
    private final Backdrop backdrop = new Backdrop(this);
    private final Surface surface = new Surface(this);
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** Los dibujos de los botones, con las esquinas redondas. */
    private final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Artwork artwork;
    private final RectF square = new RectF();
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
    /** Ya suena otra, y ya se sabe cuál es su carátula. */
    private boolean changed;
    private boolean arrived;
    /** 1 mientras suena, 0 en pausa; al reanudar se pasa un poco. */
    private final Glide awake = Glide.fraction(this::restyle);
    /** Opacidad del título y el artista, que se van antes de cambiar. */
    private final Glide naming = Glide.fraction(this::named);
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
                RectF place = coverSquare();
                canvas.translate(place.left, place.top);
                square.set(0f, 0f, place.width(), place.width());
                float filled = artwork.filled();
                surface.shadow(canvas, square, coverCorner,
                        progress * filled * Math.min(1f, awake.get()), 24);
                if (filled < 1f) {
                    paint.setColor(PillView.withAlpha(foreground, 0.1f * progress * (1f - filled)));
                    canvas.drawRoundRect(square, coverCorner, coverCorner, paint);
                }
                paint.setColor(foreground);
                artwork.draw(canvas, square.width(), coverCorner,
                        square.width() * lerp(1f, 0.5f, progress), paint);
            }
        };
        artwork = new Artwork(cover, this::tint);
        awake.set(1f);
        naming.set(1f);
        pen.setStyle(Paint.Style.FILL_AND_STROKE);
        pen.setStrokeJoin(Paint.Join.ROUND);
        pen.setStrokeWidth(1.6f);
        pen.setColor(foreground);
        cover.setContentDescription("Cerrar el reproductor");
        cover.setOnClickListener(v -> listener.onClose());
        title = text();
        artist = text();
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
        elapsed = text();
        total = text();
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
        lyrics = new LyricsView(context, listener::onSeek);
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
        float grown = lerp(PAUSED, 1f, awake.get());
        RectF open = new RectF(square);
        open.inset((1f - grown) / 2f * square.width(), (1f - grown) / 2f * square.height());
        float shown = Math.max(0f, (progress - 0.4f) / 0.6f);
        cover.setPivotX(0f);
        cover.setPivotY(0f);
        if (icon == null || square.isEmpty()) {
            coverCorner = dp(COVER_CORNER_DP);
            cover.setScaleX(grown);
            cover.setScaleY(grown);
            cover.setTranslationX(open.left - grown * square.left);
            cover.setTranslationY(open.top - grown * square.top);
            cover.setAlpha(shown);
        } else {
            float scale = lerp(icon.width() / square.width(), grown, progress);
            cover.setScaleX(scale);
            cover.setScaleY(scale);
            cover.setTranslationX(lerp(from.left + icon.left,
                    cover.getLeft() + open.left, progress)
                    - cover.getLeft() - scale * square.left);
            cover.setTranslationY(lerp(from.top + icon.top,
                    cover.getTop() + open.top, progress)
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
        for (View view : new View[] {line, times, buttons, lyrics}) view.setAlpha(shown);
        names.setAlpha(shown * naming.get());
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
        coverParams.bottomMargin = dp(24);
        cover.setLayoutParams(coverParams);
        LayoutParams lineParams = new LayoutParams(LayoutParams.MATCH_PARENT, dp(40));
        lineParams.topMargin = dp(6);
        line.setLayoutParams(lineParams);
        for (Button button : new Button[] {previous, play, next}) {
            LayoutParams params = new LayoutParams(0, dp(72), 1f);
            params.leftMargin = params.rightMargin = dp(8);
            button.setLayoutParams(params);
        }
        style(title, 24, 700);
        style(artist, 17, 500);
        for (TextView time : new TextView[] {elapsed, total}) {
            style(time, 12, 500);
            time.setFontFeatureSettings("tnum"); // Si no, bailan al cambiar de cifra.
        }
    }

    public void setTrack(Track track) {
        if (track == null) return;
        boolean other = this.track == null || !track.title().equals(this.track.title())
                || !track.artist().equals(this.track.artist());
        this.track = track;
        lyrics.setTrack(track);
        if (turning != 0 && (other || changed)) {
            arrived = track.art() != null;
            if (!changed && !arrived) {
                removeCallbacks(comeBack);
                postDelayed(comeBack, ART_WAIT_MS);
            }
            changed = true;
        }
        update();
        turned();
    }

    private void restyle() {
        stale = true;
        invalidate();
    }

    /** Ya se han ido los de antes: escribe los de ahora y los trae. */
    private void named() {
        if (naming.target() == 0f && naming.get() < 0.02f) {
            name();
            naming.springTo(1f, NAMES_IN_MS);
        }
        restyle();
    }

    private void name() {
        title.setText(mainText());
        artist.setText(track.title().isEmpty() ? "" : track.artist());
    }

    private String mainText() {
        return track.title().isEmpty() ? track.artist() : track.title();
    }

    private void update() {
        if (track != null) {
            boolean seen = isShown();
            boolean same = mainText().contentEquals(title.getText()) && (track.title().isEmpty()
                    || track.artist().contentEquals(artist.getText()));
            if (!seen) {
                name();
                naming.set(1f);
            } else if (!same) {
                naming.springTo(0f, NAMES_OUT_MS);
            }
            // La que se va se lleva su imagen; la nueva la trae al entrar.
            if (turning == 0) artwork.set(track.art(), !seen);
            float now = track.playing() ? 1f : 0f;
            if (!seen) awake.set(now);
            else if (now > awake.target()) awake.throwTo(1f, 0f, PAUSE_MS);
            else awake.springTo(now, PAUSE_MS);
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
        line.colors();
        play.morph();
        cover.invalidate();
        stale = true;
        tick();
    }

    /** Pasa de canción con la carátula: se va por donde la lanza el dedo y la siguiente la sigue. */
    private void turn(int way, float speed) {
        turning = way;
        changed = arrived = false;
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
        restyle();
    }

    /** P. ej. si era la última, o si la app vuelve al principio de la misma. */
    private void comeBack() {
        if (changed) { // No tiene carátula, o tarda demasiado.
            arrived = true;
            turned();
            return;
        }
        settle();
        aside.springTo(0f, TURN_MS);
    }

    private void settle() {
        removeCallbacks(comeBack);
        turning = 0;
        changed = arrived = false;
        if (track != null) artwork.set(track.art(), true);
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
        line.show(progress);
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
            if (track != null) name();
            naming.set(1f);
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

    private TextView text() {
        TextView view = new TextView(getContext());
        view.setSingleLine();
        view.setEllipsize(TextUtils.TruncateAt.MARQUEE);
        view.setMarqueeRepeatLimit(-1);
        // Los largos se desvanecen por los lados en vez de cortarse.
        view.setHorizontalFadingEdgeEnabled(true);
        view.setFadingEdgeLength(dp(16));
        return view;
    }

    private void style(TextView view, int size, int weight) {
        view.setTextSize(size);
        view.setTypeface(Type.of(this, settings, weight));
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    /** Barra de progreso; al tocarla engorda, y salta a ese punto si la app lo permite. */
    private final class SeekLine extends View {
        /** Con un cambio mayor no salta, se desliza. */
        private static final float JUMP = 0.02f;
        private static final int JUMP_MS = 300;
        private static final int HOLD_MS = 250;
        float value;
        boolean dragging;
        /** 0..1, lo que ha engordado. */
        private final Glide held = Glide.fraction(this::colors);
        /** Lo que le falta por recorrer hasta donde debería estar. */
        private final Glide late = new Glide(this::invalidate, 1f / 1000);

        SeekLine(Context context) {
            super(context);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        void show(float next) {
            if (isShown() && Math.abs(next - value) > JUMP && !dragging) {
                late.set(late.get() + value - next);
                late.springTo(0f, JUMP_MS);
            }
            value = next;
            invalidate();
        }

        /** Los tiempos se encienden con ella. */
        void colors() {
            int color = PillView.withAlpha(foreground, lerp(SOFT, 1f, held.get()));
            elapsed.setTextColor(color);
            total.setTextColor(color);
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float half = lerp(dp(3), dp(6), held.get());
            float middle = getHeight() / 2f;
            float wider = dp(4) * held.get();
            square.set(-wider, middle - half, getWidth() + wider, middle + half);
            paint.setColor(PillView.withAlpha(foreground, 0.25f));
            canvas.drawRoundRect(square, half, half, paint);
            clip.rewind();
            clip.addRoundRect(square, half, half, Path.Direction.CW);
            int save = canvas.save();
            canvas.clipPath(clip);
            float now = Math.max(0f, Math.min(1f, value + late.get()));
            square.right = lerp(square.left, square.right, now);
            paint.setColor(PillView.withAlpha(foreground, lerp(0.85f, 1f, held.get())));
            canvas.drawRect(square, paint);
            canvas.restoreToCount(save);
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
                    held.springTo(1f, HOLD_MS);
                    // Que SystemUI no confunda el arrastre con abrir el panel o desbloquear.
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                case MotionEvent.ACTION_MOVE -> value = touched;
                case MotionEvent.ACTION_UP -> {
                    dragging = false;
                    held.springTo(0f, HOLD_MS);
                    listener.onSeek((long) (value * track.duration()));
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

    /** Se encoge al pulsarlo; el de reanudar se transforma en el de pausar. */
    private final class Button extends View {
        /** Las dos mitades del dibujo, en pausar y en reanudar. */
        private static final float[][] PAUSE = {
                {6.8f, 5.8f, 9.2f, 5.8f, 9.2f, 18.2f, 6.8f, 18.2f},
                {14.8f, 5.8f, 17.2f, 5.8f, 17.2f, 18.2f, 14.8f, 18.2f}};
        private static final float[][] PLAY = {
                {8.8f, 6.4f, 13.2f, 9.2f, 13.2f, 14.8f, 8.8f, 17.6f},
                {13.2f, 9.2f, 17.6f, 12f, 17.6f, 12f, 13.2f, 14.8f}};
        private static final float[][] SKIP = {
                {6.8f, 7f, 10.4f, 9.5f, 10.4f, 14.5f, 6.8f, 17f},
                {10.4f, 9.5f, 14f, 12f, 14f, 12f, 10.4f, 14.5f},
                {16.9f, 6.8f, 17.3f, 6.8f, 17.3f, 17.2f, 16.9f, 17.2f}};
        private static final int MORPH_MS = 350;

        private final PillView.Action action;
        private final Path path = new Path();
        private final Glide press = Glide.fraction(this::invalidate);
        /** 0 el de pausar, 1 el de reanudar. */
        private final Glide morph = Glide.fraction(this::invalidate);

        Button(Context context, PillView.Action action, String description) {
            super(context);
            this.action = action;
            setContentDescription(description);
            setOnClickListener(v -> listener.onAction(action));
        }

        void morph() {
            float next = track == null || !track.playing() ? 1f : 0f;
            if (isShown()) morph.springTo(next, MORPH_MS); else morph.set(next);
        }

        @Override
        public void setPressed(boolean pressed) {
            if (pressed == isPressed()) return;
            super.setPressed(pressed);
            if (pressed) press.springTo(1f, 180); else press.throwTo(0f, 0f, 400);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float x = getWidth() / 2f;
            float y = getHeight() / 2f;
            float pressed = press.get();
            paint.setColor(PillView.withAlpha(foreground, 0.14f * Math.max(0f, pressed)));
            canvas.drawCircle(x, y, lerp(dp(26), dp(34), pressed), paint);
            boolean main = action == PillView.Action.PLAY_PAUSE;
            float unit = dp(main ? 52 : 38) / 24f * lerp(1f, 0.86f, pressed);
            canvas.translate(x, y);
            canvas.scale(action == PillView.Action.PREVIOUS ? -unit : unit, unit);
            canvas.translate(-12f, -12f);
            path.rewind();
            if (main) {
                for (int i = 0; i < PAUSE.length; i++) add(PAUSE[i], PLAY[i], morph.get());
            } else {
                for (float[] part : SKIP) add(part, part, 0f);
            }
            canvas.drawPath(path, pen);
        }

        private void add(float[] from, float[] to, float now) {
            for (int i = 0; i < from.length; i += 2) {
                float x = lerp(from[i], to[i], now);
                float y = lerp(from[i + 1], to[i + 1], now);
                if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
            }
            path.close();
        }
    }
}
