package dev.sysuitweaks.pill;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.ArrayList;
import java.util.List;

import dev.sysuitweaks.Prefs;
import dev.sysuitweaks.anim.Motion;

/**
 * Burbuja con los iconos de las notificaciones. Mide siempre lo mismo y dibuja dentro, centrada, la
 * cápsula que haga falta. Como la píldora, no puede usar recursos de la app.
 *
 * <p>Cada icono va por su cuenta: los nuevos brotan, los demás les hacen sitio y los que se van encogen.
 */
@SuppressLint("ViewConstructor")
public final class BubbleView extends View {
    /**
     * @param text lo que se puede enseñar en el bloqueo
     * @param color el que toma la burbuja mientras lo dice, o 0 para dejarla como está
     * @param line el de la línea que la rodea, o 0 para sacarlo del icono
     */
    public record Item(String app, String text, Drawable icon, int color, int line) {
        public Item(String app, String text, Drawable icon, int color) {
            this(app, text, icon, color, color);
        }
    }

    public interface Listener {
        void onTap();

        /** @param up cuánto ha subido el dedo, en px */
        void onDrag(float up);

        /** @param velocity hacia arriba, en px por segundo */
        void onRelease(float velocity);
    }

    private static final int CHANGE_MS = 300;
    /** Un icono que llega, y los que le hacen sitio. */
    private static final int SPROUT_MS = 460;
    private static final float SPROUT_BOUNCE = 0.6f;
    private static final int SLIDE_MS = 420;
    private static final float SLIDE_BOUNCE = 0.78f;
    /** El anuncio la ensancha con un rebote, y el icono se menea. */
    private static final int SPEAK_MS = 502;
    private static final float SPEAK_BOUNCE = 0.7f;
    private static final int HUSH_MS = 340;
    private static final float SHAKE_PER_SECOND = 420f;
    private static final int SHAKE_MS = 260;
    private static final float SHAKE_BOUNCE = 0.16f;
    private static final int HAZE_DP = 9;
    /** Parte del sitio que puede quedarse el nombre de la app. */
    private static final float NAME_SHARE = 0.5f;
    /** Lo redondeada que está una notificación, que es en lo que se convierte. */
    private static final int CARD_CORNER_DP = 28;
    /** Con el color de una app, para que se lea encima. */
    private static final float TINT_LUMINANCE = 0.12f;
    /** Por debajo de esto se está yendo y no debe recibir toques. */
    private static final float TOUCHABLE_ALPHA = 0.9f;

    private final Listener listener;
    private final Surface surface = new Surface(this);
    private final Outline outline = new Outline(this);
    private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    /** El nombre de la app que anuncia. */
    private final TextPaint strong = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint light = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path clip = new Path();
    private final RectF capsule = new RectF();
    private final RectF where = new RectF();
    private final Haze hazed = new Haze("burbuja");
    private final Haze told = new Haze("anuncio");
    private final Blob blob = new Blob(this, this::invalidate);
    /** 0 con los iconos, 1 anunciando una notificación. */
    private final Glide speech = Glide.fraction(this::invalidate);
    /** 0 con el «+N» de antes, 1 con el de ahora. */
    private final Glide swap = Glide.fraction(this::invalidate);
    /** Dónde empieza el «+N», desde la izquierda de la cápsula, en px. */
    private final Glide moreAt = new Glide(this::invalidate, 1f);
    /** Lo ladeado que está el icono de lo que anuncia, en grados. */
    private final Glide shake = new Glide(this::invalidate, 0.1f);
    private final Runnable hush = this::hush;
    /** Cuándo deja de anunciar, según el reloj que sigue contando con el móvil dormido; 0 si calla. */
    private long until;
    private Bundle settings = Bundle.EMPTY;
    private Motion motion = Motion.NATURAL;
    private List<Chip> chips = new ArrayList<>();
    /** Los que se están yendo. */
    private final List<Chip> gone = new ArrayList<>();
    private String more = "";
    private String oldMore = "";
    private Item announced;
    /** El color de la app de la notificación más reciente. */
    private int newest = Color.GRAY;
    /** El de la que se anuncia. */
    private int speaker = Color.GRAY;
    private float maxWidth = Float.MAX_VALUE;
    private float ambient;
    private int artColor = Color.BLACK;
    private Ink ink = new Ink(Color.WHITE, 0f);
    /** 0..1, lo que ya se ha convertido en la primera notificación de la lista, y el ancho de esta. */
    private float merge;
    private float mergeWidth;
    private VelocityTracker velocity;
    private float downY;
    private boolean dragging;

    /** Un icono, con su sitio y su tamaño. */
    private final class Chip {
        final Drawable icon;
        /** Desde la izquierda de la cápsula, en px. */
        final Glide x = new Glide(BubbleView.this::invalidate, 1f);
        final Glide size = new Glide(BubbleView.this::invalidate, 1f / 250);
        final Haze haze = new Haze("icono");

        Chip(Drawable icon) {
            this.icon = icon;
        }

        boolean isMoving() {
            return x.isMoving() || size.isMoving();
        }
    }

    public BubbleView(Context context, Listener listener) {
        super(context);
        this.listener = listener;
        setOnClickListener(v -> listener.onTap());
        blob.start();
        setSettings(Bundle.EMPTY);
    }

    public void setSettings(Bundle settings) {
        this.settings = settings;
        motion = Prefs.MOTION.get(settings);
        blob.setMotion(motion);
        for (TextPaint paint : new TextPaint[] {text, strong}) {
            paint.setTextSize(Type.fit(this, Prefs.PILL_TEXT_SIZE.get(settings),
                    PillView.TALLEST * heightPx()));
            paint.setTypeface(Type.of(this, settings, paint == strong ? 700 : 500));
        }
        surface.setSettings(settings);
        outline.setSettings(settings);
        setHapticFeedbackEnabled(Prefs.HAPTICS.get(settings));
        place(false);
        invalidate();
    }

    /** Como {@link PillView#appear}. */
    public void appear(boolean visible, boolean atOnce) {
        blob.appear(visible, atOnce || ambient == 1f);
    }

    /**
     * Al abrir la lista sube pegada a la primera notificación y se va convirtiendo en ella.
     *
     * @param merge 0..1
     * @param width lo que ocupa la notificación, en px
     */
    public void setMerge(float merge, float width) {
        if (this.merge == merge && mergeWidth == width) return;
        this.merge = merge;
        mergeWidth = width;
        invalidate();
    }

    public boolean isMoving() {
        for (Glide glide : new Glide[] {speech, swap, moreAt, shake}) {
            if (glide.isMoving()) return true;
        }
        return blob.isMoving() || outline.isMoving() || !gone.isEmpty() || chips.stream().anyMatch(Chip::isMoving);
    }

    /** @param scenery lo que hay detrás del todo, o null si no se sabe */
    public void setScenery(Scenery scenery) {
        surface.setScenery(scenery);
        look();
        invalidate();
    }

    /** Se ajusta a lo que tenga detrás; se puede llamar en cada fotograma. */
    public void look() {
        if (surface.look(capsule)) invalidate();
    }

    /** @param color el de la carátula de lo que suena, por si el fondo va a juego */
    public void setArtColor(int color) {
        if (artColor == color) return;
        artColor = color;
        invalidate();
    }

    /**
     * @param icons de más reciente a más antigua, sin repetir app
     * @param total cuántas notificaciones hay
     */
    public void setContent(List<Drawable> icons, int total) {
        setContent(icons, total, 0);
    }

    /** @param color el de la app más reciente, o 0 para sacarlo de su icono */
    public void setContent(List<Drawable> icons, int total, int color) {
        newest = icons.isEmpty() ? Color.GRAY : color != 0 ? color : Palette.of(icons.get(0));
        int count = Math.min(icons.size(), Prefs.BUBBLE_ICONS.get(settings));
        boolean first = chips.isEmpty() && more.isEmpty();
        List<Chip> next = new ArrayList<>();
        for (Drawable icon : icons.subList(0, count)) next.add(chip(icon));
        for (Chip chip : chips) {
            if (next.contains(chip)) continue;
            gone.add(chip);
            go(chip.size, 0f, CHANGE_MS, 1f);
        }
        chips = next;
        String rest = total > count ? "+" + (total - count) : "";
        if (!rest.equals(more)) {
            oldMore = more;
            more = rest;
            swap.set(first ? 1f : 0f);
            go(swap, 1f, SLIDE_MS, 1f);
        }
        place(!first);
        setContentDescription(total == 1 ? "1 notification" : total + " notifications");
        invalidate();
    }

    /** El que ya hubiera de ese icono, aunque se estuviera yendo, o uno nuevo, que brota. */
    private Chip chip(Drawable icon) {
        for (Chip chip : chips) {
            if (chip.icon == icon) return chip;
        }
        for (Chip chip : gone) {
            if (chip.icon != icon) continue;
            gone.remove(chip);
            go(chip.size, 1f, SPROUT_MS, SPROUT_BOUNCE);
            return chip;
        }
        Chip chip = new Chip(icon);
        chip.x.set(-1f); // Aún sin sitio.
        go(chip.size, 1f, SPROUT_MS, SPROUT_BOUNCE);
        return chip;
    }

    /** Cada uno a su sitio, y la cápsula a lo que ocupan. */
    private void place(boolean slowly) {
        float pad = pad();
        float each = size() + gap();
        for (int i = 0; i < chips.size(); i++) {
            Chip chip = chips.get(i);
            float x = pad + i * each;
            if (!slowly) {
                chip.x.set(x);
                chip.size.set(1f);
            } else if (chip.x.get() < 0f) {
                chip.x.set(x);
            } else {
                go(chip.x, x, SLIDE_MS, SLIDE_BOUNCE);
            }
        }
        float end = pad + chips.size() * each;
        if (!slowly || oldMore.isEmpty()) moreAt.set(end); else go(moreAt, end, SLIDE_MS, SLIDE_BOUNCE);
        float wide = end - (chips.isEmpty() ? 0f : gap()) + pad;
        if (!more.isEmpty()) wide = end + text.measureText(more) + 2f * pad;
        blob.setWidth(Math.max(heightPx(), wide), !slowly || ambient == 1f);
    }

    private float pad() {
        return 0.16f * heightPx();
    }

    private float size() {
        return heightPx() - 2f * pad();
    }

    private int gap() {
        return dp(5);
    }

    /** Se ensancha un rato para decir qué ha llegado. */
    public void announce(Item item) {
        int seconds = Prefs.BUBBLE_ANNOUNCE.get(settings);
        if (seconds == 0) return;
        announced = item;
        speaker = item.line() != 0 ? item.line() : Palette.of(item.icon());
        go(speech, 1f, SPEAK_MS, SPEAK_BOUNCE);
        if (ambient < 1f) {
            blob.jolt();
            shake.set(0f);
            shake.kick(SHAKE_PER_SECOND / motion.pace(), SHAKE_MS * motion.pace(),
                    motion.damping(SHAKE_BOUNCE));
        }
        until = SystemClock.elapsedRealtime() + seconds * 1000L;
        removeCallbacks(hush);
        postDelayed(hush, seconds * 1000L);
        announceForAccessibility(item.app() + ". " + item.text());
        invalidate();
    }

    private void hush() {
        until = 0;
        go(speech, 0f, HUSH_MS, 1f);
    }

    /** Se puede llamar en cada fotograma. */
    public void setAmbient(float ambient) {
        if (this.ambient != ambient) {
            this.ambient = ambient;
            if (ambient == 1f) settle();
            invalidate();
        }
        // Con el móvil dormido, la cuenta atrás se queda parada.
        if (until > 0 && SystemClock.elapsedRealtime() >= until) hush();
    }

    /**
     * En la pantalla siempre activa no se mueve nada: el móvil se duerme entre un fotograma y otro, y
     * se quedaría a medias.
     */
    private void settle() {
        blob.settle();
        shake.set(0f);
        for (Glide glide : new Glide[] {speech, swap, moreAt}) glide.set(glide.target());
        for (Chip chip : chips) {
            chip.x.set(chip.x.target());
            chip.size.set(1f);
        }
        gone.clear();
    }

    /** @param damping 1 para lo que no puede pasarse, p. ej. un fundido */
    private void go(Glide glide, float target, int millis, float damping) {
        if (ambient == 1f) glide.set(target);
        else glide.bounceTo(target, millis * motion.pace(), motion.damping(damping));
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        Spoken.button(info);
        Spoken.says(info, AccessibilityNodeInfo.ACTION_CLICK, "Show");
    }

    public void setMaxWidth(float maxWidth) {
        if (this.maxWidth == maxWidth) return;
        this.maxWidth = maxWidth;
        invalidate();
    }

    public int heightPx() {
        return dp(Prefs.BUBBLE_HEIGHT.get(settings));
    }

    /** Dónde se ve la cápsula, con sus desplazamientos. */
    public RectF boundsInParent() {
        RectF bounds = new RectF(capsule);
        bounds.offset(getX(), getY());
        return bounds;
    }

    @Override
    public void draw(Canvas canvas) {
        float scale = blob.scale();
        int save = canvas.save();
        canvas.scale(scale, scale, getWidth() / 2f, getHeight() / 2f);
        super.draw(canvas);
        canvas.restoreToCount(save);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        gone.removeIf(chip -> !chip.size.isMoving() && chip.size.get() <= 0f);
        float height = getHeight();
        float say = speech.get();
        float limit = Math.min(maxWidth, getWidth());
        CharSequence name = "";
        CharSequence line = "";
        float wide = 0f;
        if (announced != null) {
            float start = pad() + size() + gap() + dp(1);
            float side = height * 0.42f;
            float room = Math.max(0f, limit - start - side);
            boolean both = !announced.text().isEmpty() && !announced.app().isEmpty();
            float space = both ? dp(6) : 0f;
            name = cut(announced.app(), strong, both ? NAME_SHARE * room : room);
            float used = strong.measureText(name, 0, name.length()) + space;
            line = cut(announced.text(), text, room - used);
            wide = start + used + text.measureText(line, 0, line.length()) + side;
        }
        float compact = blob.width(height);
        float now = Math.min(limit, compact + (Math.max(height, wide) - compact) * say);
        now += (mergeWidth - now) * merge;
        capsule.set((getWidth() - now) / 2f, 0f, (getWidth() + now) / 2f, height);

        int base = PillView.baseColor(getContext(), settings, artColor);
        if (announced != null && announced.color() != 0) {
            base = Tone.mix(base, Tone.darken(announced.color(), TINT_LUMINANCE), Blob.clamp(say));
        }
        float corner = height / 2f * Prefs.PILL_CORNERS.percent(settings);
        corner += (Math.min(height / 2f, dp(CARD_CORNER_DP)) - corner) * merge;
        ink = Ink.on(settings, base, surface.behind(), ambient, PillView.SOFT);
        surface.draw(canvas, capsule, corner, base, ink.opacity(), 1f - ambient);
        boolean speaking = announced != null && speech.target() == 1f;
        outline.setColor(outline.color(speaking ? speaker : newest,
                speaking && announced.color() != 0, ink.text()), ambient == 1f);
        outline.draw(canvas, capsule, corner, outline.shown(), (1f - ambient) * (1f - merge));
        float lit = blob.glow() * (1f - ambient);
        if (lit > 0f) {
            light.setColor(PillView.withAlpha(Color.WHITE, lit));
            canvas.drawRoundRect(capsule, corner, corner, light);
        }

        int save = canvas.save();
        clip.rewind();
        clip.addRoundRect(capsule, corner, corner, Path.Direction.CW);
        canvas.clipPath(clip);
        float shown = Blob.clamp(1f - 2f * merge);
        float quiet = shown * Blob.clamp(1f - 2f * say);
        for (Chip chip : gone) drawChip(canvas, chip, quiet, 0f);
        boolean mine = false;
        for (int i = 0; i < chips.size(); i++) {
            Chip chip = chips.get(i);
            // El de quien habla no se va: se queda delante de lo que dice.
            boolean speaks = announced != null && chip.icon == announced.icon();
            mine |= speaks;
            float room = i == 0 ? 1f : blob.room();
            drawChip(canvas, chip, room * (speaks ? shown : quiet), speaks ? Blob.clamp(say) : 0f);
        }
        float haze = Math.max(blob.haze(), Blob.clamp(2f * Math.max(say, merge)));
        drawMore(canvas, oldMore, quiet * Blob.clamp(1f - 2f * swap.get()), -swap.get(), haze);
        drawMore(canvas, more, quiet * blob.room() * Blob.clamp(2f * swap.get() - 1f),
                1f - swap.get(), haze);
        float heard = shown * Blob.clamp(2f * say - 1f);
        if (heard > 0f) drawAnnouncement(canvas, name, line, heard, !mine);
        canvas.restoreToCount(save);
    }

    private static CharSequence cut(String words, TextPaint paint, float room) {
        return TextUtils.ellipsize(words, paint, Math.max(0f, room), TextUtils.TruncateAt.END);
    }

    /** @param front 0..1, lo que ha ido hacia el principio porque es quien habla */
    private void drawChip(Canvas canvas, Chip chip, float alpha, float front) {
        float grown = chip.size.get();
        float shown = alpha * Blob.clamp(1.5f * grown);
        if (shown <= 0f) return;
        float x = capsule.left + chip.x.get() + (pad() - chip.x.get()) * front;
        float fog = Math.max(0.6f * blob.haze(), Math.max(1f - Blob.clamp(grown), 1f - alpha));
        where.set(x, pad(), x + size(), pad() + size());
        chip.haze.spill(canvas, where, fog * dp(HAZE_DP),
                inside -> draw(inside, chip.icon, x, grown, shown, front > 0f ? shake.get() : 0f));
    }

    private void draw(Canvas canvas, Drawable icon, float x, float scale, float alpha, float tilt) {
        float half = size() / 2f;
        canvas.save();
        canvas.translate(x + half, getHeight() / 2f);
        canvas.scale(scale, scale);
        canvas.rotate(tilt);
        icon.setBounds(Math.round(-half), Math.round(-half), Math.round(half), Math.round(half));
        icon.setAlpha(Math.round(255 * alpha * (1f - 0.3f * ambient)));
        icon.draw(canvas);
        canvas.restore();
    }

    /** Al cambiar, el número de antes sube y se va, y el nuevo llega de abajo. */
    private void drawMore(Canvas canvas, String line, float alpha, float away, float haze) {
        if (alpha <= 0f || line.isEmpty()) return;
        float x = capsule.left + moreAt.get();
        where.set(x, 0f, x + text.measureText(line), getHeight());
        hazed.spill(canvas, where, Math.max(haze, Math.abs(away)) * dp(HAZE_DP),
                inside -> write(inside, line, text, x, away * 0.4f * getHeight(), alpha));
    }

    private void drawAnnouncement(Canvas canvas, CharSequence name, CharSequence line, float alpha,
            boolean withIcon) {
        if (withIcon) {
            draw(canvas, announced.icon(), capsule.left + pad(), 0.5f + 0.5f * alpha, alpha,
                    shake.get());
        }
        float x = capsule.left + pad() + size() + gap() + dp(1);
        // Llega de un poco más a la derecha, desenfocado.
        float late = (1f - alpha) * dp(12);
        float space = name.length() > 0 && line.length() > 0 ? dp(6) : 0f;
        float after = x + strong.measureText(name, 0, name.length()) + space;
        where.set(x, 0f, capsule.right, getHeight());
        told.spill(canvas, where, (1f - alpha) * dp(HAZE_DP), inside -> {
            write(inside, name, strong, x + late, 0f, alpha);
            write(inside, line, text, after + 1.6f * late, 0f, PillView.SOFT * alpha);
        });
    }

    private void write(Canvas canvas, CharSequence line, TextPaint paint, float x, float down,
            float alpha) {
        paint.setColor(PillView.withAlpha(ink.text(), alpha * (1f - 0.3f * ambient)));
        float baseline = getHeight() / 2f - (paint.ascent() + paint.descent()) / 2f + down;
        canvas.drawText(line, 0, line.length(), x, baseline, paint);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN -> {
                if (!isOnCapsule(event) || !isTouchable()) return false;
                // Que SystemUI no confunda el gesto con desbloquear.
                getParent().requestDisallowInterceptTouchEvent(true);
                velocity = VelocityTracker.obtain();
                downY = event.getRawY();
                dragging = false;
                blob.press(false);
            }
            case MotionEvent.ACTION_MOVE -> {
                float up = downY - event.getRawY();
                int slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
                if (!dragging && Math.abs(up) > slop) {
                    dragging = true;
                    blob.release();
                    downY = event.getRawY();
                    up = 0f;
                }
                if (dragging) listener.onDrag(Math.max(0f, up));
            }
            case MotionEvent.ACTION_UP -> {
                blob.release();
                if (dragging) {
                    velocity.computeCurrentVelocity(1000);
                    listener.onRelease(-velocity.getYVelocity());
                } else {
                    performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
                    performClick();
                }
            }
            case MotionEvent.ACTION_CANCEL -> {
                blob.release();
                if (dragging) listener.onRelease(0f);
            }
            default -> { }
        }
        if (velocity != null) {
            // En pantalla: la burbuja se puede mover bajo el dedo.
            MotionEvent raw = MotionEvent.obtain(event);
            raw.setLocation(event.getRawX(), event.getRawY());
            velocity.addMovement(raw);
            raw.recycle();
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                velocity.recycle();
                velocity = null;
            }
        }
        return true;
    }

    /** Si no, al desvanecerse se cortaría la sombra, que se sale de la vista. */
    @Override
    public boolean hasOverlappingRendering() {
        return false;
    }

    /** Con margen: es pequeña para acertar con el dedo. */
    private boolean isOnCapsule(MotionEvent event) {
        return event.getX() >= capsule.left - dp(12) && event.getX() <= capsule.right + dp(12);
    }

    private boolean isTouchable() {
        float alpha = getAlpha() * getTransitionAlpha();
        if (getParent() instanceof View parent) alpha *= parent.getAlpha();
        return alpha >= TOUCHABLE_ALPHA;
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(hush);
        until = 0;
        speech.set(0f);
        super.onDetachedFromWindow();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
