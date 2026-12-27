package dev.sysuitweaks.pill;

import android.animation.ValueAnimator;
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
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

import dev.sysuitweaks.Prefs;
import dev.sysuitweaks.anim.Motion;

/**
 * Reproductor a pantalla completa en que se convierte la píldora. Como ella, no puede usar recursos de
 * la app.
 *
 * <p>Al abrirse, todo cuelga de la carátula, que viaja desde la de la píldora: lo de debajo la sigue y va
 * llegando por turnos, desenfocado, a medida que hay sitio.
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

    /** Lo abierto que está cuando ya no le queda nada del negro del plasma. */
    private static final float CLEARS = 0.7f;
    /** Lo deprisa que le sale el borde. */
    private static final float EDGED = 6f;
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
    static final float SOFT = 0.75f;
    private static final int TURN_MS = 380;
    /** Lo que se espera a que la app cambie de canción antes de devolver la carátula a su sitio. */
    private static final int TURN_WAIT_MS = 900;
    /** Y después, a que mande la carátula de la nueva: suele llegar algo más tarde que el título. */
    private static final int ART_WAIT_MS = 350;
    /** En qué punto del recorrido empieza a llegar cada cosa, y cuánto tarda. */
    private static final float NAMES_AT = 0.2f;
    private static final float LINE_AT = 0.3f;
    private static final float TIMES_AT = 0.35f;
    private static final float BUTTONS_AT = 0.42f;
    private static final float LYRICS_AT = 0.5f;
    private static final float ARRIVES_IN = 0.45f;
    private static final int RISE_DP = 36;
    private static final int HAZE_DP = 12;
    /** El título de antes se va hacia un lado y el nuevo llega del otro. */
    private static final int NAMES_DP = 18;
    /** Al relevarse, la carátula se desenfoca y encoge un poco. */
    private static final int FOG_DP = 18;
    private static final float FOG_SCALE = 0.05f;
    /** De cuánto en cuánto se mueven los colores del fondo: van tan despacio que no hace falta más. */
    private static final int FLOW_MS = 33;
    /** Parte de su ancho que tiene que recorrer la carátula para pasar de canción. */
    private static final float TURN = 0.4f;

    private final Listener listener;
    private final Backdrop backdrop = new Backdrop(this);
    private final Surface surface = new Surface(this);
    private final Outline outline = new Outline(this);
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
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
    private final RoundButton play;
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
    private final Paint black = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** Forma actual, en coordenadas propias: de la píldora al panel entero. */
    private final RectF shape = new RectF();
    private final Path clip = new Path();
    private float corner;
    private int screenCorner;
    private float progress;
    /** Si sale del plasma, y el color de la línea que lo rodea. */
    private boolean liquid;
    private int lineColor;
    /** Colores del fondo, arriba y abajo: los de antes, los de ahora, y cuánto hay de estos. */
    private int[] oldTint = {Color.BLACK, Color.BLACK, Color.BLACK};
    private int[] tint = oldTint;
    private final Glide tinting = Glide.fraction(this::invalidate);
    /** Por dónde van los colores del fondo, en segundos, y cuándo se miró. */
    private float flow;
    private long flowedAt;
    private final Runnable drift = this::invalidate;
    /** Lo que le falta por llegar a cada cosa: 1 nada más empezar, 0 en su sitio. */
    private final Map<View, Float> missing = new HashMap<>();
    private final Map<View, Haze> hazes = new HashMap<>();
    private final Haze fog = new Haze("carátula");
    private final RectF where = new RectF();
    /** Hacia dónde se va la canción de antes: 1 a la izquierda, -1 a la derecha. */
    private int heading = 1;
    private Motion motion = Motion.NATURAL;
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
            public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(info);
                Spoken.button(info);
            }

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
                float fogged = artwork.fog();
                float side = square.width();
                canvas.scale(1f - FOG_SCALE * fogged, 1f - FOG_SCALE * fogged, side / 2f, side / 2f);
                fog.spill(canvas, square, fogged * dp(FOG_DP), inside -> artwork.draw(inside, side,
                        coverCorner, side * lerp(1f, 0.5f, progress), paint));
            }
        };
        artwork = new Artwork(cover, this::tint);
        awake.set(1f);
        naming.set(1f);
        cover.setContentDescription("Close the player");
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

        elapsed = text();
        total = text();
        line = new SeekLine(context, elapsed, total, listener::onSeek);
        addView(line);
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
        play = new RoundButton(context, PillView.Action.PLAY_PAUSE, 52, this::act);
        buttons.addView(new RoundButton(context, PillView.Action.PREVIOUS, 38, this::act));
        buttons.addView(play);
        buttons.addView(new RoundButton(context, PillView.Action.NEXT, 38, this::act));
        LayoutParams buttonsParams = new LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        buttonsParams.gravity = Gravity.CENTER_HORIZONTAL;
        addView(buttons, buttonsParams);
        lyrics = new LyricsView(context, listener::onSeek);
        addView(lyrics, new LayoutParams(LayoutParams.MATCH_PARENT, 0));
        setSettings(Bundle.EMPTY);
    }

    private void act(PillView.Action action) {
        if (action != PillView.Action.PLAY_PAUSE) {
            heading = action == PillView.Action.PREVIOUS ? -1 : 1;
        }
        listener.onAction(action);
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
     */
    void setShape(float progress, PillView pill) {
        if (fingerprint != null) {
            look.set(fingerprint.getX(), fingerprint.getY(), fingerprint.getAlpha(), 0f);
            if (!look.equals(fingerprintLook) || fingerprint.isDirty()) invalidate();
            fingerprintLook.set(look);
        }
        liquid = pill.flows();
        lineColor = pill.lineColor();
        RectF from = pill.capsuleInParent();
        if (!stale && progress == this.progress && (progress == 1f || from.equals(pillShape))) return;
        stale = false;
        this.progress = progress;
        pillShape.set(from);
        // Se ensancha enseguida y luego sube: así lo de dentro cabe cuanto antes.
        float wide = 1f - (1f - progress) * (1f - progress);
        shape.set(lerp(from.left, 0, wide), lerp(from.top, 0, progress),
                lerp(from.right, getWidth(), wide), lerp(from.bottom, getHeight(), progress));
        // Las esquinas no se cierran hasta llegar a las de la pantalla.
        corner = progress == 1f ? 0f : lerp(pill.corner(),
                screenCorner > 0 ? screenCorner : dp(CORNER_DP), Math.min(1f, 2f * progress));
        // El plasma no se despega del borde: las esquinas de abajo quedan fuera de la pantalla.
        if (liquid) shape.bottom += corner;

        float below = placeCover(pill, wide);
        float scale = getWidth() == 0 ? 1f : shape.width() / getWidth();
        arrive(names, NAMES_AT, scale, below);
        arrive(line, LINE_AT, scale, below);
        arrive(times, TIMES_AT, scale, below);
        arrive(buttons, BUTTONS_AT, scale, below);
        // La letra va al final de la pantalla, no detrás de la carátula.
        arrive(lyrics, LYRICS_AT, scale, lyrics.getTop());
        float named = naming.get();
        float leaving = naming.target() == 0f ? -1f : 1f;
        names.setAlpha(names.getAlpha() * Blob.clamp(named));
        names.setTranslationX(names.getTranslationX()
                + heading * leaving * (1f - named) * dp(NAMES_DP));
        missing.merge(names, 1f - Blob.clamp(named), Float::max);
        invalidate();
    }

    /**
     * La carátula viaja desde la de la píldora.
     *
     * @return dónde acaba ahora, contando lo que mide de serie y no lo que encoge en pausa
     */
    private float placeCover(PillView pill, float wide) {
        RectF from = pillShape;
        RectF icon = pill.iconBounds();
        RectF square = coverSquare();
        float grown = lerp(PAUSED, 1f, awake.get());
        RectF open = new RectF(square);
        open.inset((1f - grown) / 2f * square.width(), (1f - grown) / 2f * square.height());
        float openCorner = Prefs.PILL_CORNERS.percent(settings) * dp(COVER_CORNER_DP);
        float size = square.width();
        cover.setPivotX(0f);
        cover.setPivotY(0f);
        boolean flies = icon != null && !square.isEmpty();
        // Sin carátula en la píldora, crece desde lo alto del panel.
        RectF start = flies ? new RectF(icon) : new RectF(from.width() / 2f - 0.25f * size, 0f,
                from.width() / 2f + 0.25f * size, 0.5f * size);
        start.offset(from.left, from.top);
        float scale = size <= 0f ? 1f : lerp(start.width() / size, grown, progress);
        cover.setScaleX(scale);
        cover.setScaleY(scale);
        cover.setTranslationX(lerp(start.left, cover.getLeft() + open.left, wide)
                - cover.getLeft() - scale * square.left);
        cover.setTranslationY(lerp(start.top, cover.getTop() + open.top, progress)
                - cover.getTop() - scale * square.top);
        coverCorner = flies ? lerp(pill.iconCorner(), openCorner, progress) / scale : openCorner;
        cover.setAlpha(flies ? 1f : Blob.clamp((progress - 0.25f) / 0.5f));
        if (aside.get() != 0f) {
            cover.setTranslationX(cover.getTranslationX() + aside.get());
            cover.setAlpha(cover.getAlpha()
                    * Math.max(0f, 1f - Math.abs(aside.get()) / Math.max(1, cover.getWidth())));
        }
        cover.invalidate();
        return lerp(start.bottom, cover.getTop() + square.bottom, progress);
    }

    /**
     * @param from en qué punto del recorrido empieza a llegar
     * @param scale lo que mide el panel ahora, respecto a lo que medirá
     * @param below dónde está ahora lo que tiene encima: guarda con ello la distancia que tendrá
     */
    private void arrive(View view, float from, float scale, float below) {
        float now = Blob.clamp((progress - from) / ARRIVES_IN);
        now = now * now * (3f - 2f * now);
        float base = view == lyrics ? view.getTop() : cover.getTop() + coverSquare().bottom;
        view.setPivotX(0f);
        view.setPivotY(0f);
        view.setScaleX(scale);
        view.setScaleY(scale);
        view.setTranslationX(shape.left + scale * view.getLeft() - view.getLeft());
        view.setTranslationY(below + scale * (view.getTop() - base) - view.getTop()
                + (1f - now) * dp(RISE_DP));
        view.setAlpha(now);
        missing.put(view, 1f - now);
    }

    @Override
    protected boolean drawChild(Canvas canvas, View child, long time) {
        float fogged = missing.getOrDefault(child, 0f);
        if (fogged <= 0f || child.getAlpha() == 0f) return super.drawChild(canvas, child, time);
        where.set(0f, 0f, child.getWidth() * child.getScaleX(), child.getHeight() * child.getScaleY());
        where.offset(child.getX(), child.getY());
        boolean[] more = new boolean[1];
        hazes.computeIfAbsent(child, v -> new Haze("reproductor")).spill(canvas, where,
                fogged * dp(HAZE_DP), inside -> more[0] = super.drawChild(inside, child, time));
        return more[0];
    }

    private static float lerp(float from, float to, float progress) {
        return from + (to - from) * progress;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int upper = Tone.mix(oldTint[0], tint[0], tinting.get());
        int lower = Tone.mix(oldTint[1], tint[1], tinting.get());
        int accent = Tone.mix(oldTint[2], tint[2], tinting.get());
        float opacity = Prefs.PLAYER_DIM.percent(settings);
        if (Prefs.PLAYER_TINT.get(settings)) {
            // Sin saber qué hay detrás, se supone lo peor.
            int behind = scenery == null ? Color.WHITE : scenery.brightest;
            for (int color : new int[] {upper, lower, accent}) {
                opacity = Math.max(opacity,
                        Tone.opacityFor(foreground, SOFT, color, behind, opacity));
            }
            opacity = Math.min(1f, opacity);
        }
        // A pantalla completa ni la sombra ni el borde tienen dónde verse.
        float apart = Math.min(1f, 2f * (1f - progress));
        surface.shadow(canvas, shape, corner, apart);
        backdrop.draw(canvas, shape, corner, dp(Prefs.PLAYER_BLUR.get(settings)), upper, lower,
                accent, flows() ? flow() : -1f, opacity, progress, liquid ? 1f : progress);
        if (liquid && progress < CLEARS) {
            // Nace negro, como él, y se aclara mientras crece.
            float left = 1f - progress / CLEARS;
            black.setColor(PillView.withAlpha(Color.BLACK, left * (2f - left)));
            canvas.drawRoundRect(shape, corner, corner, black);
        }
        // Recién salida, sus lados caen dentro del plasma, que aún tiene los suyos.
        float edged = liquid ? apart * Math.min(1f, EDGED * progress) : apart;
        if (outline.isOn()) outline.draw(canvas, shape, corner, lineColor, edged);
        else surface.edge(canvas, shape, corner, edged);
    }

    private boolean flows() {
        return Prefs.PLAYER_FLOW.get(settings) && Prefs.PLAYER_TINT.get(settings);
    }

    /** Los colores del fondo van y vienen mientras suena; en pausa se paran poco a poco, con la carátula. */
    private float flow() {
        long now = SystemClock.uptimeMillis();
        float speed = Blob.clamp(awake.get());
        flow += Math.min(2 * FLOW_MS, now - flowedAt) / 1000f * speed;
        flowedAt = now;
        removeCallbacks(drift);
        boolean colorful = tint[0] != tint[2] || tint[0] != tint[1];
        if (speed > 0f && colorful && isShown() && ValueAnimator.areAnimatorsEnabled()) {
            postDelayed(drift, FLOW_MS);
        }
        return flow;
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
                Tone.darken(palette.second(), LOWER_LUMINANCE),
                Tone.darken(palette.second(), UPPER_LUMINANCE)};
        if (Arrays.equals(next, tint)) return;
        oldTint = new int[] {Tone.mix(oldTint[0], tint[0], tinting.get()),
                Tone.mix(oldTint[1], tint[1], tinting.get()),
                Tone.mix(oldTint[2], tint[2], tinting.get())};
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
            // Lo que rodea al dedo se sale de la vista.
            float around = fingerprint.getWidth() / 2f;
            canvas.saveLayerAlpha(-around, -around, fingerprint.getWidth() + around,
                    fingerprint.getHeight() + around,
                    Math.round(255 * progress * fingerprint.getAlpha()));
            fingerprint.draw(canvas);
        }
        canvas.restoreToCount(save);
    }

    public void setSettings(Bundle settings) {
        this.settings = settings;
        motion = Prefs.MOTION.get(settings);
        for (int i = 0; i < buttons.getChildCount(); i++) {
            ((RoundButton) buttons.getChildAt(i)).setMotion(motion);
        }
        surface.setSettings(settings);
        outline.setSettings(settings);
        lyrics.setSettings(settings);
        setHapticFeedbackEnabled(Prefs.HAPTICS.get(settings));
        line.setHapticFeedbackEnabled(Prefs.HAPTICS.get(settings));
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
        for (int i = 0; i < buttons.getChildCount(); i++) {
            LayoutParams params = new LayoutParams(0, dp(72), 1f);
            params.leftMargin = params.rightMargin = dp(8);
            buttons.getChildAt(i).setLayoutParams(params);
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
            line.setTrack(track);
            play.setPlaying(track.playing());
        }
        title.setTextColor(foreground);
        tint();
        int soft = PillView.withAlpha(foreground, SOFT);
        artist.setTextColor(soft);
        cover.invalidate();
        stale = true;
        tick();
    }

    /** Pasa de canción con la carátula: se va por donde la lanza el dedo y la siguiente la sigue. */
    private void turn(int way, float speed) {
        PillView.Action action = way < 0 ? PillView.Action.NEXT : PillView.Action.PREVIOUS;
        if (!ValueAnimator.areAnimatorsEnabled()) {
            aside.set(0f);
            listener.onAction(action);
            return;
        }
        turning = way;
        heading = -way;
        changed = arrived = false;
        aside.springTo(way * cover.getWidth(), speed, TURN_MS);
        removeCallbacks(comeBack);
        postDelayed(comeBack, TURN_WAIT_MS);
        listener.onAction(action);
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
        line.tick();
    }

    @Override
    public void onVisibilityAggregated(boolean isVisible) {
        super.onVisibilityAggregated(isVisible);
        title.setSelected(isVisible && ValueAnimator.areAnimatorsEnabled());
        if (!isVisible) {
            settle();
            aside.set(0f);
            if (track != null) name();
            naming.set(1f);
        }
        if (isVisible) {
            tick();
        } else {
            removeCallbacks(tick);
            removeCallbacks(drift);
        }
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
            if (!dragging && !swiping && !line.isDragging()) decide(event);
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
        if (!far) {
            aside.throwTo(0f, speed, TURN_MS);
            return;
        }
        performHapticFeedback(HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE);
        turn(landing < 0f ? -1 : 1, speed);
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
}
