package dev.sysuitweaks.pill;

import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.Picture;
import android.graphics.RectF;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.TextUtils;
import android.text.style.CharacterStyle;
import android.text.style.UpdateAppearance;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.LinearLayout;
import android.widget.TextView;

import dev.sysuitweaks.Prefs;
import dev.sysuitweaks.anim.Motion;

/**
 * Píldora translúcida con lo que suena. La usan SystemUI y la vista previa, así que no puede
 * depender de recursos de la app: dentro de SystemUI no existen.
 *
 * <p>Se mueve como la isla: nace como una gota y se estira, y lo que cambia dentro llega desenfocado y
 * se aclara. La vista mide siempre lo que hace falta; la cápsula que se dibuja es la que va y viene.
 */
public final class PillView extends LinearLayout {
    public enum Shape {
        FLOATING,
        /** Sale del borde de abajo, como el volumen del de al lado. */
        PLASMA
    }

    public enum Background { DARK, LIGHT, ACCENT, ART }

    public enum TextColor { AUTO, WHITE, BLACK }

    public enum Content { TITLE_ARTIST, TITLE, ARTIST }

    public enum Icon { ART, NOTE, EQUALIZER, NONE }

    public enum Action { PLAY_PAUSE, NEXT, PREVIOUS, NOTHING, EXPAND }

    /** Tirar de ella hacia arriba. */
    public interface Pull {
        boolean isAllowed();

        void onGrab();

        /** @param down lo que ha bajado el dedo desde que la cogió; negativo si ha subido */
        void onPull(float down);

        /** @param velocity hacia abajo, en px por segundo */
        void onRelease(float velocity);
    }

    /** Lo más que puede ocupar la letra, respecto al alto. */
    static final float TALLEST = 0.7f;
    /** El tirón que la abre sin dedo, en dp por segundo. */
    private static final int PULL_DP = 1000;
    /** Por debajo de esto la píldora se está yendo y no debe recibir toques. */
    private static final float TOUCHABLE_ALPHA = 0.9f;

    /** Lo más que se pasa de ancho al rebotar: a los lados están los accesos rápidos. */
    private static final int SPARE_DP = 5;
    private static final int REST_MS = 1800;
    private static final int PRESS_MS = 200;
    private static final int HAZE_DP = 10;
    /** El cambio de canción: lo de antes se va hacia un lado y lo nuevo llega del otro. */
    private static final int SWAP_MS = 420;
    private static final int SWAP_DP = 14;
    /** En pausa la carátula encoge y se apaga, y encima sale lo que hará al tocarla. */
    private static final float PAUSED = 0.88f;
    private static final float DIMMED = 0.5f;
    private static final int PAUSE_MS = 420;
    /** Con un cambio mayor el progreso no salta, se desliza. */
    private static final float JUMP = 0.02f;
    private static final int JUMP_MS = 500;
    private static final float RING_DP = 1.75f;
    /** El plasma: lo que se abre al juntarse con el borde, lo tendidos que tiene los lados y su sombra. */
    private static final int FLARE_DP = 34;
    private static final float SLOPE = 0.1f;
    private static final float ROUNDER = 1.2f;
    private static final int LEAST_CORNER_DP = 10;
    private static final int BEYOND_DP = 16;
    /** Lo que deja de más a los lados, que se inclinan hacia dentro. */
    private static final int AIR_DP = 3;
    private static final int SIDE_DP = 170;
    private static final float BELLY_PART = 0.65f;
    /** Tan cerca de los hombros la panza no cabe. */
    private static final float BELLY_MARGIN = 0.38f;
    /** Lo que queda entre lo que lleva dentro y el borde: ahí Android pinta la barra de gestos. */
    private static final int FLOOR_DP = 20;
    private static final int SHADE_DP = 14;
    /** Lo que sube al pulsarlo y lo que se acerca al dedo. */
    private static final int REACH_DP = 3;
    private static final int TOUCHED_DP = 5;
    /** Los empujones al salir, al cambiar de canción y al pausar, en dp por segundo. */
    private static final float SPLASH = 110f;
    private static final float NUDGE = 70f;
    private static final float TAP = 60f;
    private static final int WOBBLE_MS = 560;
    private static final float WOBBLE = 0.34f;
    /** Lo que queda de su línea de color en pausa. */
    private static final float RESTING = 0.4f;
    /** Lo que se ve del artista, para que mande el título. */
    static final float SOFT = 0.8f;

    private final Surface surface = new Surface(this);
    private final Outline outline = new Outline(this);
    private final Plasma plasma = new Plasma();
    private final RectF shape = new RectF();
    private final Path clip = new Path();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path contour = new Path();
    private final Path walked = new Path();
    private final PathMeasure length = new PathMeasure();
    private final RectF where = new RectF();
    private final Haze oldWords = new Haze("palabras de antes");
    private final Haze newWords = new Haze("palabras");
    private final IconView icon;
    private final TextView text;
    private Bundle settings = Bundle.EMPTY;
    private Track track;
    private int maxWidth = Integer.MAX_VALUE;
    private int foreground;
    private float opacity;
    private float ambient;
    private boolean asleep;
    private final Finger finger = new Finger();
    private Pull pull;
    private boolean watching;
    private boolean pulling;
    /** Ya se ha mantenido pulsada: que el dedo tiemble no es tirar de ella. */
    private boolean held;
    private Motion motion = Motion.NATURAL;
    private final Blob blob = new Blob(this, this::arrange);
    /** 0 con lo que ponía antes, 1 con lo de ahora. */
    private final Glide swap = Glide.fraction(this::arrange);
    /** 1 mientras suena, 0 en pausa. */
    private final Glide awake = Glide.fraction(this::arrange);
    /** Lo que le falta al progreso por recorrer hasta donde debería estar. */
    private final Glide late = new Glide(this::invalidate, 1f / 1000);
    private final Coin coin = new Coin(this::arrange);
    /** La panza que hace el plasma y lo que se balancea de lado, en px. */
    private final Glide belly = new Glide(this::arrange, 1f);
    private final Glide sway = new Glide(this::arrange, 1f);
    private final Glide[] all = {swap, awake, late, coin.glide, belly, sway};
    private float bellyAt;
    private int side = 1;
    private boolean flows;
    /** Dónde está el borde de abajo de la pantalla, en px desde lo alto de la vista. */
    private float edge;
    /** Lo que ponía antes, tal y como se veía, mientras se va. */
    private Picture old;
    private float oldLeft;
    /** Si el texto está a punto de empezar a desplazarse. Solo lo hace si está seleccionado. */
    private boolean rolls;
    private final Runnable roll = this::roll;
    /** 0..1, lo desenfocado que está porque el reproductor le pasa por encima. */
    private float veil;

    public PillView(Context context) {
        super(context);
        setGravity(Gravity.CENTER_VERTICAL);
        setWillNotDraw(false);
        // Al rebotar es más ancha que la vista, y lo de dentro va con ella. Ya recorta la cápsula.
        setClipToPadding(false);
        setClipChildren(false);

        icon = new IconView(context);
        icon.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        addView(icon);
        text = new TextView(context);
        text.setSingleLine();
        text.setEllipsize(TextUtils.TruncateAt.MARQUEE);
        text.setMarqueeRepeatLimit(-1);
        text.setIncludeFontPadding(false);
        // Los largos se desvanecen por los lados en vez de cortarse.
        text.setHorizontalFadingEdgeEnabled(true);
        text.setFadingEdgeLength(dp(12));
        addView(text, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        blob.start();
        swap.set(1f);
        awake.set(1f);
        setSettings(Bundle.EMPTY);
    }

    public void setSettings(Bundle settings) {
        this.settings = settings;
        motion = Prefs.MOTION.get(settings);
        blob.setMotion(motion);
        int height = heightPx();
        int inset = dp(6);
        icon.kind = Prefs.PILL_ICON.get(settings);
        icon.setVisibility(icon.kind == Icon.NONE ? GONE : VISIBLE);
        LayoutParams iconParams = new LayoutParams(height - 2 * inset, height - 2 * inset);
        iconParams.setMarginEnd(dp(8));
        icon.setLayoutParams(iconParams);
        setPaddingRelative(icon.kind == Icon.NONE ? dp(14) : inset, 0, dp(14), 0);
        text.setTextSize(TypedValue.COMPLEX_UNIT_PX,
                Type.fit(this, Prefs.PILL_TEXT_SIZE.get(settings), TALLEST * height));
        text.setTypeface(Type.of(this, settings, 500));
        surface.setSettings(settings);
        outline.setSettings(settings);
        flows = Prefs.PILL_SHAPE.get(settings) == Shape.PLASMA;
        if (flows) setPivotY(edge);
        else resetPivot();
        setHapticFeedbackEnabled(Prefs.HAPTICS.get(settings));
        update();
        arrange();
    }

    /** @param scenery lo que hay detrás del todo, o null si no se sabe */
    public void setScenery(Scenery scenery) {
        surface.setScenery(scenery);
        look();
        invalidate();
    }

    /** Se ajusta a lo que tenga detrás; se puede llamar en cada fotograma. */
    public void look() {
        shape.set(0f, 0f, getWidth(), getHeight());
        if (surface.look(shape)) colors();
    }

    /**
     * La hace nacer o recogerse. No la quita: de eso, y de su opacidad, se encarga quien la coloca.
     *
     * @param atOnce sin que se vea el camino
     */
    public void appear(boolean visible, boolean atOnce) {
        blob.appear(visible, atOnce || !moves());
        if (visible && !atOnce) push(belly, SPLASH, getWidth() / 2f);
    }

    /** El color de la línea que la rodea. */
    int lineColor() {
        return outline.shown();
    }

    /** Si sale del borde: entonces no se desvanece, se hunde. */
    public boolean flows() {
        return flows;
    }

    /**
     * El plasma se ciñe a lo que lleva dentro, así que va más cerca del borde que la cápsula.
     *
     * @param room lo que queda por debajo de su sitio hasta el borde de la pantalla, en px
     * @return cuánto hay que bajarla
     */
    public float sinks(float room) {
        return flows ? Math.max(0f, room - dp(FLOOR_DP)) : 0f;
    }

    /** @param edge dónde está el borde de abajo de la pantalla, en px desde lo alto de la vista */
    public void setEdge(float edge) {
        if (this.edge == edge) return;
        this.edge = edge;
        if (!flows) return;
        setPivotY(edge); // Para que al encoger no se despegue de él.
        arrange();
    }

    /** Lo que sobresale ahora mismo por encima de su sitio, en px: empuja a lo que tenga encima. */
    public float bump() {
        return flows ? Math.max(0f, -down()) + Math.max(0f, belly.get()) : 0f;
    }

    /** Le da un empujón al plasma, que se queda temblando. */
    private void push(Glide what, float speed, float at) {
        if (!flows || !seen()) return;
        if (what == belly) bellyAt = at;
        what.kick(speed * getResources().getDisplayMetrics().density, WOBBLE_MS * motion.pace(),
                motion.damping(WOBBLE));
    }

    /** @param veil 0..1, lo que la tapa ya el reproductor */
    public void setVeil(float veil) {
        if (this.veil == veil) return;
        this.veil = veil;
        arrange();
    }

    public boolean isMoving() {
        for (Glide glide : all) {
            if (glide.isMoving()) return true;
        }
        return blob.isMoving() || outline.isMoving();
    }

    /** Todo a su sitio de una vez. */
    private void settle() {
        blob.settle();
        coin.glide.set(0f);
        for (Glide glide : all) glide.set(glide.target());
    }

    /** El color que más destaca de la carátula. */
    public int artColor() {
        return icon.artwork.palette.main();
    }

    private int base() {
        return baseColor(getContext(), settings, artColor());
    }

    /** @param track null deja lo último que se mostró, para poder desvanecerlo */
    public void setTrack(Track track) {
        if (track == null) return;
        follow(this.track, track);
        this.track = track;
        update();
    }

    /** El progreso se desliza hasta donde esté la nueva. */
    private void follow(Track before, Track now) {
        long clock = SystemClock.elapsedRealtime();
        float from = before == null ? -1f : before.progress(clock);
        float to = now.progress(clock);
        if (from < 0f || to < 0f || !seen() || Math.abs(to - from) < JUMP) return;
        late.set(late.get() + from - to);
        late.springTo(0f, JUMP_MS * motion.pace());
    }

    /**
     * @param ambient 0 con la pantalla encendida, 1 en la pantalla siempre activa
     * @param asleep con la pantalla en reposo nada se mueve, se vea o no: gastaría batería
     */
    public void setAmbient(float ambient, boolean asleep) {
        if (this.ambient == ambient && this.asleep == asleep) return;
        this.ambient = ambient;
        this.asleep = asleep;
        if (!moves()) settle();
        colors();
        scroll();
        invalidate();
        icon.invalidate();
    }

    public void setPull(Pull pull) {
        this.pull = pull;
    }

    @Override
    public boolean performLongClick() {
        held = true;
        letGo();
        return super.performLongClick();
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (pull == null) return super.onTouchEvent(event);
        finger.track(event);
        squeeze(event);
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> {
                held = pulling = false;
                // Si no, SystemUI entiende que se quiere desbloquear y se queda con el gesto.
                watching = pull.isAllowed();
                getParent().requestDisallowInterceptTouchEvent(watching);
            }
            case MotionEvent.ACTION_MOVE -> {
                int slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
                float up = -finger.down();
                float side = Math.abs(finger.right());
                if (watching && !pulling && !held && up > slop && up > side) {
                    pulling = true;
                    letGo();
                    finger.restart();
                    pull.onGrab();
                    MotionEvent cancel = MotionEvent.obtain(event);
                    cancel.setAction(MotionEvent.ACTION_CANCEL);
                    super.onTouchEvent(cancel);
                    cancel.recycle();
                } else if (watching && !pulling && Math.max(side, -up) > slop) {
                    watching = false;
                    getParent().requestDisallowInterceptTouchEvent(false);
                }
                if (pulling) {
                    pull.onPull(finger.down());
                    return true;
                }
            }
            case MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (pulling) {
                    pull.onRelease(event.getActionMasked() == MotionEvent.ACTION_UP
                            ? finger.speedDown() : 0f);
                }
                finger.lift();
                if (pulling) return true;
            }
            default -> { }
        }
        return super.onTouchEvent(event);
    }

    private void letGo() {
        blob.release();
        if (belly.target() != 0f) {
            belly.bounceTo(0f, WOBBLE_MS * motion.pace(), motion.damping(WOBBLE));
        }
    }

    private void squeeze(MotionEvent event) {
        int action = event.getActionMasked();
        if (flows && action == MotionEvent.ACTION_DOWN) {
            bellyAt = event.getX();
            belly.springTo(dp(TOUCHED_DP), PRESS_MS * motion.pace());
        }
        if (action == MotionEvent.ACTION_DOWN) {
            blob.press(Prefs.PILL_LONG_PRESS.get(settings) == Action.EXPAND);
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            letGo();
        }
    }

    public void setMaxWidth(int maxWidth) {
        if (this.maxWidth == maxWidth) return;
        this.maxWidth = maxWidth;
        requestLayout();
    }

    /** Alto elegido, en px. */
    public int heightPx() {
        return dp(Prefs.PILL_HEIGHT.get(settings));
    }

    private void update() {
        if (track != null) {
            String title = track.title();
            String artist = track.artist();
            String value = switch (Prefs.PILL_CONTENT.get(settings)) {
                case TITLE_ARTIST -> title.isEmpty() || artist.isEmpty()
                        ? title + artist : title + " · " + artist;
                case TITLE -> title.isEmpty() ? artist : title;
                case ARTIST -> artist.isEmpty() ? title : artist;
            };
            // Volver a poner el mismo texto reiniciaría su desplazamiento.
            if (!value.contentEquals(text.getText())) say(value, title);
            setContentDescription(value);
            setStateDescription(track.playing() ? "Playing" : "Paused");
            icon.artwork.set(track.art(), !moves());
            float playing = track.playing() ? 1f : 0f;
            if (seen()) {
                if (awake.target() != playing) push(belly, TAP, icon.getX() + icon.getWidth() / 2f);
                awake.bounceTo(playing, PAUSE_MS * motion.pace(), motion.damping(Glide.THROWN));
            } else {
                awake.set(playing);
            }
        }
        scroll();
        colors();
        invalidate();
        icon.invalidate();
    }

    /** Si se vería el cambio. */
    private boolean seen() {
        return moves() && isShown() && ValueAnimator.areAnimatorsEnabled();
    }

    /** Lo que ponía se va desenfocándose hacia un lado mientras lo nuevo llega del otro. */
    private void say(String value, String title) {
        if (seen() && text.getWidth() > 0 && text.length() > 0) {
            old = new Picture();
            text.draw(old.beginRecording(text.getWidth(), text.getHeight()));
            old.endRecording();
            oldLeft = text.getLeft();
            swap.set(0f);
            swap.springTo(1f, SWAP_MS * motion.pace());
            coin.flip(motion, motion.pace());
            // Una vez hacia cada lado, para que varias seguidas no lo dejen torcido.
            side = -side;
            push(sway, side * NUDGE, 0f);
            push(belly, SPLASH, getWidth() / 2f);
        } else {
            old = null;
            swap.set(1f);
        }
        SpannableStringBuilder words = new SpannableStringBuilder(value);
        if (value.length() > title.length() && value.startsWith(title) && !title.isEmpty()) {
            words.setSpan(new Softer(), title.length(), value.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        // La espera vuelve a empezar.
        removeCallbacks(roll);
        rolls = false;
        text.setSelected(false);
        text.setText(words);
    }

    /** Si no cabe, el texto se desplaza; pero antes se queda quieto un momento, para poder leerlo. */
    private void scroll() {
        if (!scrolls()) {
            removeCallbacks(roll);
            rolls = false;
            text.setSelected(false);
        } else if (!text.isSelected() && !rolls) {
            rolls = postDelayed(roll, REST_MS);
        }
    }

    /** Un poco más transparente que el resto, sea cual sea el color. */
    private static final class Softer extends CharacterStyle implements UpdateAppearance {
        @Override
        public void updateDrawState(TextPaint paint) {
            paint.setAlpha(Math.round(SOFT * paint.getAlpha()));
        }
    }

    private boolean moves() {
        return ambient == 0f && !asleep;
    }

    private void roll() {
        rolls = false;
        text.setSelected(scrolls());
    }

    private boolean scrolls() {
        return moves() && ValueAnimator.areAnimatorsEnabled();
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        if (pull == null) return;
        Spoken.button(info);
        says(info, AccessibilityNodeInfo.ACTION_CLICK, Prefs.PILL_TAP.get(settings));
        says(info, AccessibilityNodeInfo.ACTION_LONG_CLICK, Prefs.PILL_LONG_PRESS.get(settings));
        if (pull.isAllowed()) says(info, AccessibilityNodeInfo.ACTION_EXPAND, Action.EXPAND);
    }

    private void says(AccessibilityNodeInfo info, int gesture, Action action) {
        switch (action) {
            case PLAY_PAUSE -> Spoken.says(info, gesture,
                    track != null && track.playing() ? "Pause" : "Play");
            case NEXT -> Spoken.says(info, gesture, "Next");
            case PREVIOUS -> Spoken.says(info, gesture, "Previous");
            case EXPAND -> Spoken.says(info, gesture, "Open the player");
            case NOTHING -> info.removeAction(
                    new AccessibilityNodeInfo.AccessibilityAction(gesture, null));
        }
    }

    /** Con TalkBack no se puede tirar de ella: se tira por el usuario. */
    @Override
    public boolean performAccessibilityAction(int action, Bundle arguments) {
        if (action != AccessibilityNodeInfo.ACTION_EXPAND || pull == null || !pull.isAllowed()) {
            return super.performAccessibilityAction(action, arguments);
        }
        pull.onGrab();
        pull.onRelease(-dp(PULL_DP));
        return true;
    }

    /** Ha cambiado el color principal. */
    public void recolor() {
        colors();
    }

    private void colors() {
        boolean both = Prefs.PILL_CONTENT.get(settings) == Content.TITLE_ARTIST;
        Ink ink = Ink.on(settings, base(), surface.behind(), ambient, both ? SOFT : 1f);
        // El plasma es el marco del móvil, que se estira: negro.
        opacity = flows ? 1f : ink.opacity();
        foreground = flows ? Color.WHITE : ink.text();
        outline.setColor(outline.color(artColor(), false, foreground), !seen());
        text.setTextColor(withAlpha(foreground, 1f - 0.3f * ambient));
        invalidate();
    }

    /** Coloca lo de dentro según vaya la cápsula. */
    private void arrange() {
        if (!swap.isMoving() && swap.get() == 1f) old = null;
        capsule();
        boolean mirrored = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        float start = mirrored ? shape.right - getWidth() : shape.left;
        icon.setTranslationX(start);
        icon.invalidate();
        float arrived = arrived();
        text.setTranslationX(start + (1f - arrived) * dp(SWAP_DP));
        text.setAlpha(blob.room() * Blob.clamp(1.6f * arrived - 0.6f));
        invalidate();
    }

    private float arrived() {
        return old == null ? 1f : Blob.clamp(swap.get());
    }

    /** La cápsula de este fotograma, sin contar lo que la hincha el dedo. */
    private void capsule() {
        // Por mucho que rebote o se hinche, no toca lo que tiene a los lados.
        float swollen = flows ? 1f : Math.max(1f, blob.scale());
        float wide = Math.min(blob.width(getHeight()),
                Math.max(getWidth(), maxWidth + 2f * dp(SPARE_DP)) / swollen);
        shape.set((getWidth() - wide) / 2f, 0f, (getWidth() + wide) / 2f, getHeight());
        if (flows) pour();
    }

    /** El plasma llega del borde a donde estaría la cápsula, que es su punta. */
    private void pour() {
        plasma.depth = Math.max(0f, edge - down());
        plasma.flare = dp(FLARE_DP);
        plasma.slope = SLOPE;
        // Parte del empujón lo sube entero y el resto hace panza; con poco ancho, todo lo primero.
        float part = BELLY_PART * Blob.clamp((shape.width() - getHeight()) / dp(SIDE_DP));
        plasma.depth = Math.max(0f, plasma.depth + (1f - part) * belly.get());
        plasma.bulge = Math.max(-0.4f * plasma.depth, part * belly.get());
        plasma.bulgeAt = shape.left + shape.width() * Math.max(BELLY_MARGIN,
                Math.min(1f - BELLY_MARGIN, (bellyAt - shape.left) / shape.width()));
        plasma.corner = corner();
        plasma.beyond = dp(BEYOND_DP);
        float wider = plasma.narrows() + dp(AIR_DP);
        plasma.from = shape.left - wider + sway.get();
        plasma.to = shape.right + wider + sway.get();
        plasma.pour(Plasma.Edge.BOTTOM, edge);
    }

    /** Lo que le falta al plasma para llegar a su sitio, en px; negativo si se pasa. */
    private float down() {
        return edge * (1f - blob.risen()) - dp(REACH_DP) * blob.pressed();
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        blob.setWidth(right - left, !seen());
        arrange();
    }

    @Override
    public void draw(Canvas canvas) {
        if (flows) {
            super.draw(canvas);
            return;
        }
        float scale = blob.scale();
        int save = canvas.save();
        canvas.scale(scale, scale, getWidth() / 2f, getHeight() / 2f);
        super.draw(canvas);
        canvas.restoreToCount(save);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        capsule();
        float strength = 1f - ambient;
        if (flows) {
            if (strength <= 0f || plasma.depth <= 0f) return;
            surface.shadow(canvas, plasma.path, strength, SHADE_DP);
            paint.setColor(withAlpha(Color.BLACK, strength));
            canvas.drawPath(plasma.path, paint);
            surface.edge(canvas, plasma.path, plasma.body, strength);
        } else {
            surface.draw(canvas, shape, radius(), base(), opacity, strength);
        }
        // El plasma no se ilumina al pulsarlo: se acerca al dedo.
        float lit = flows ? 0f : blob.glow() * strength;
        if (lit > 0f) {
            paint.setColor(withAlpha(Color.WHITE, lit));
            canvas.drawRoundRect(shape, radius(), radius(), paint);
        }
        float line = strength * (RESTING + (1f - RESTING) * Blob.clamp(awake.get()));
        if (flows) outline.draw(canvas, plasma.path, outline.shown(), line);
        else outline.draw(canvas, shape, radius(), outline.shown(), line);
    }

    /** Si no, al desvanecerse se cortaría la sombra, que se sale de la vista. */
    @Override
    public boolean hasOverlappingRendering() {
        return false;
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        if (MeasureSpec.getMode(widthSpec) != MeasureSpec.EXACTLY) {
            int limit = MeasureSpec.getMode(widthSpec) == MeasureSpec.UNSPECIFIED
                    ? maxWidth : Math.min(maxWidth, MeasureSpec.getSize(widthSpec));
            if (limit != Integer.MAX_VALUE) {
                widthSpec = MeasureSpec.makeMeasureSpec(limit, MeasureSpec.AT_MOST);
            }
        }
        super.onMeasure(widthSpec, heightSpec);
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        capsule();
        int before = canvas.save();
        clip.rewind();
        if (!flows) {
            clip.addRoundRect(shape, radius(), radius(), Path.Direction.CW);
        } else if (ambient == 0f) {
            clip.set(plasma.path);
        } else {
            clip.addRect(shape, Path.Direction.CW); // Ahí no hay plasma: solo lo que lleva escrito.
        }
        int save = canvas.save();
        canvas.clipPath(clip);
        carry(canvas);
        if (old != null) drawOld(canvas);
        super.dispatchDraw(canvas);
        canvas.restoreToCount(save);
        carry(canvas);
        drawProgress(canvas);
        canvas.restoreToCount(before);
    }

    /** Lo de dentro va en la punta del plasma, esté donde esté. */
    private void carry(Canvas canvas) {
        if (flows) canvas.translate(sway.get(), down());
    }

    @Override
    protected boolean drawChild(Canvas canvas, View child, long time) {
        float fog = Math.max(veil, child == text ? Math.max(blob.haze(), 1f - arrived())
                : 0.6f * blob.haze());
        if (child != text && veil == 0f) return super.drawChild(canvas, child, time);
        where.set(child.getLeft(), child.getTop(), child.getRight(), child.getBottom());
        where.offset(child.getTranslationX(), 0f);
        boolean[] more = new boolean[1];
        (child == text ? newWords : icon.haze).spill(canvas, where, Blob.clamp(fog) * dp(HAZE_DP),
                inside -> more[0] = super.drawChild(inside, child, time));
        return more[0];
    }

    private void drawOld(Canvas canvas) {
        float gone = Blob.clamp(swap.get());
        float alpha = Blob.clamp(1f - 1.8f * gone) * blob.room();
        if (alpha <= 0f) return;
        float x = shape.left + oldLeft - gone * dp(SWAP_DP);
        float y = (getHeight() - old.getHeight()) / 2f;
        where.set(x, y, x + old.getWidth(), y + old.getHeight());
        oldWords.spill(canvas, where, gone * dp(HAZE_DP), inside -> {
            int save = inside.saveLayerAlpha(x, y, x + old.getWidth(), y + old.getHeight(),
                    Math.round(255 * alpha));
            inside.translate(x, y);
            inside.drawPicture(old);
            inside.restoreToCount(save);
        });
    }

    /** Un aro fino alrededor de la carátula o, si no hay, un trazo por el borde de abajo. */
    private void drawProgress(Canvas canvas) {
        if (track == null || ambient > 0f || !Prefs.PILL_PROGRESS.get(settings)) return;
        float progress = track.progress(SystemClock.elapsedRealtime());
        float shown = blob.room() * (1f - veil);
        if (progress < 0f || shown <= 0f) return;
        float stroke = RING_DP * getResources().getDisplayMetrics().density;
        contour.rewind();
        if (icon.getVisibility() == GONE) underline(stroke); else ring(stroke);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(stroke);
        paint.setColor(withAlpha(foreground, 0.2f * shown));
        canvas.drawPath(contour, paint);
        length.setPath(contour, false);
        walked.rewind();
        length.getSegment(0f, length.getLength() * Blob.clamp(progress + late.get()), walked, true);
        paint.setColor(withAlpha(foreground, 0.95f * shown));
        canvas.drawPath(walked, paint);
        paint.setStyle(Paint.Style.FILL);
        if (track.playing() && moves()) postInvalidateDelayed(1000);
    }

    /** Desde arriba en el centro, como un reloj. */
    private void ring(float stroke) {
        where.set(icon.getLeft(), icon.getTop(), icon.getRight(), icon.getBottom());
        where.offset(icon.getTranslationX(), 0f);
        float gap = 1.4f * stroke;
        where.inset(-gap, -gap);
        float round = 2f * Math.min(iconCorner() + gap, where.width() / 2f);
        contour.moveTo(where.centerX(), where.top);
        contour.arcTo(where.right - round, where.top, where.right, where.top + round, -90f, 90f, false);
        contour.arcTo(where.right - round, where.bottom - round, where.right, where.bottom, 0f, 90f,
                false);
        contour.arcTo(where.left, where.bottom - round, where.left + round, where.bottom, 90f, 90f,
                false);
        contour.arcTo(where.left, where.top, where.left + round, where.top + round, 180f, 90f, false);
        contour.lineTo(where.centerX(), where.top);
    }

    private void underline(float stroke) {
        float from = Math.max(radius(), dp(14));
        contour.moveTo(shape.left + from, shape.bottom - 2f * stroke);
        contour.lineTo(shape.right - from, shape.bottom - 2f * stroke);
    }

    /** Al ocultarse se deja de dibujar y se corta la animación: aquí se retoma. */
    @Override
    public void onVisibilityAggregated(boolean isVisible) {
        super.onVisibilityAggregated(isVisible);
        if (!isVisible) return;
        invalidate();
        icon.invalidate();
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        float alpha = getAlpha() * getTransitionAlpha();
        if (getParent() instanceof View parent) alpha *= parent.getAlpha();
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN && alpha < TOUCHABLE_ALPHA) {
            return false;
        }
        return super.dispatchTouchEvent(event);
    }

    @Override
    protected void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        setSettings(settings);
    }

    /** Su sitio, con sus desplazamientos. */
    public RectF boundsInParent() {
        return new RectF(getX(), getY(), getX() + getWidth(), getY() + getHeight());
    }

    /** La cápsula tal y como se ve en este momento, en las mismas coordenadas. */
    RectF capsuleInParent() {
        capsule();
        RectF bounds = new RectF(shape);
        if (flows) {
            bounds.offset(sway.get(), down());
            bounds.bottom = Math.max(bounds.top, edge);
        } else {
            blob.swell(bounds);
        }
        bounds.offset(getX(), getY());
        return bounds;
    }

    /** Sitio de la carátula dentro de la cápsula, o null si no lleva. */
    RectF iconBounds() {
        if (icon.getVisibility() == GONE) return null;
        capsule();
        RectF bounds = new RectF(icon.getLeft(), icon.getTop(), icon.getRight(), icon.getBottom());
        bounds.offset(icon.getTranslationX() - shape.left, 0f);
        return bounds;
    }

    /** Redondeo de la carátula, para que deje un borde parejo. */
    float iconCorner() {
        return Math.max(0f, radius() - (heightPx() - icon.getWidth()) / 2f);
    }

    /** El redondeo de lo que se ve, que en el plasma es más suave. */
    float corner() {
        return flows ? Math.max(dp(LEAST_CORNER_DP), ROUNDER * radius()) : radius();
    }

    float radius() {
        return heightPx() / 2f * Prefs.PILL_CORNERS.percent(settings);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    /** @param art color de la carátula */
    static int baseColor(Context context, Bundle settings, int art) {
        return switch (Prefs.PILL_BACKGROUND.get(settings)) {
            case DARK -> Color.BLACK;
            case LIGHT -> Color.WHITE;
            case ACCENT -> MainColor.of(
                    settings, context.getColor(android.R.color.system_accent1_200));
            case ART -> art;
        };
    }

    static int withAlpha(int color, float alpha) {
        return (color & 0xFFFFFF) | (Math.round(255 * alpha) << 24);
    }

    /** Carátula, nota o ecualizador. */
    private final class IconView extends View {
        Icon kind = Icon.ART;
        final Artwork artwork = new Artwork(this, PillView.this::colors);
        private final Equalizer equalizer = new Equalizer(this, 33);
        private final Path toggle = new Path();
        final Haze haze = new Haze("icono");

        IconView(Context context) {
            super(context);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float size = getWidth();
            float shown = 1f - 0.3f * ambient;
            float playing = Blob.clamp(awake.get());
            boolean toggles = Prefs.PILL_TAP.get(settings) == Action.PLAY_PAUSE;
            int save = canvas.save();
            if (kind == Icon.ART) {
                coin.turn(canvas, size / 2f, size / 2f, getResources().getDisplayMetrics().density);
                float scale = PAUSED + (1f - PAUSED) * awake.get();
                canvas.scale(scale, scale, size / 2f, size / 2f);
                // Sin carátula lo que hay es una nota: deja sitio, en vez de quedar debajo.
                float note = 1f - (1f - playing) * (1f - artwork.filled());
                paint.setColor(withAlpha(foreground, shown * (toggles ? note : 1f)));
                artwork.draw(canvas, size, iconCorner(), size, paint);
                paint.setColor(withAlpha(Color.BLACK, DIMMED * (1f - playing) * artwork.filled()));
                canvas.drawRoundRect(0f, 0f, size, size, iconCorner(), iconCorner(), paint);
            } else {
                paint.setColor(withAlpha(foreground, shown * (toggles ? playing : 1f)));
                if (kind == Icon.EQUALIZER) {
                    equalizer.draw(canvas, size, paint,
                            track != null && track.playing() && moves());
                } else {
                    Artwork.drawNote(canvas, size, paint);
                }
            }
            canvas.restoreToCount(save);
            if (!toggles || playing == 1f) return;
            float lit = kind == Icon.ART && artwork.filled() > 0.5f ? 1f : 0f;
            pen.setColor(withAlpha(lit == 1f ? Color.WHITE : foreground, shown * (1f - playing)));
            float side = 0.72f * size;
            canvas.translate((size - side) / 2f, (size - side) / 2f);
            RoundButton.drawToggle(canvas, side, 1f - playing, toggle, pen);
        }
    }
}
