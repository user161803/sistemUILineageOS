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

import java.util.List;

import dev.sysuitweaks.Prefs;
import dev.sysuitweaks.anim.Motion;

/**
 * Burbuja con los iconos de las notificaciones. Mide siempre lo mismo y dibuja dentro, centrada, la
 * cápsula que haga falta. Como la píldora, no puede usar recursos de la app.
 */
@SuppressLint("ViewConstructor")
public final class BubbleView extends View {
    /**
     * @param text lo que se puede enseñar en el bloqueo
     * @param color el que toma la burbuja mientras lo dice, o 0 para dejarla como está
     */
    public record Item(String app, String text, Drawable icon, int color) {}

    public interface Listener {
        void onTap();

        /** @param up cuánto ha subido el dedo, en px */
        void onDrag(float up);

        /** @param velocity hacia arriba, en px por segundo */
        void onRelease(float velocity);
    }

    private static final int CHANGE_MS = 300;
    /** Con el color de una app, para que se lea encima. */
    private static final float TINT_LUMINANCE = 0.12f;
    /** Por debajo de esto se está yendo y no debe recibir toques. */
    private static final float TOUCHABLE_ALPHA = 0.9f;

    private final Listener listener;
    private final Surface surface = new Surface(this);
    private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Path clip = new Path();
    private final RectF capsule = new RectF();
    private final Glide width = new Glide(this::invalidate, 1f);
    /** 0 con los iconos, 1 anunciando una notificación. */
    private final Glide speech = Glide.fraction(this::invalidate);
    /** 0 con los iconos de antes, 1 con los de ahora. */
    private final Glide swap = Glide.fraction(this::invalidate);
    private final Runnable hush = this::hush;
    /** Cuándo deja de anunciar, según el reloj que sigue contando con el móvil dormido; 0 si calla. */
    private long until;
    private Bundle settings = Bundle.EMPTY;
    private List<Drawable> icons = List.of();
    private String more = "";
    private List<Drawable> oldIcons = List.of();
    private String oldMore = "";
    private Item announced;
    private float maxWidth = Float.MAX_VALUE;
    private float ambient;
    private int artColor = Color.BLACK;
    private Ink ink = new Ink(Color.WHITE, 0f);
    private VelocityTracker velocity;
    private float downY;
    private boolean dragging;

    public BubbleView(Context context, Listener listener) {
        super(context);
        this.listener = listener;
        setOnClickListener(v -> listener.onTap());
        setSettings(Bundle.EMPTY);
    }

    public void setSettings(Bundle settings) {
        this.settings = settings;
        text.setTextSize(Type.fit(this, Prefs.PILL_TEXT_SIZE.get(settings),
                PillView.TALLEST * heightPx()));
        text.setTypeface(Type.of(this, settings, 500));
        surface.setSettings(settings);
        setHapticFeedbackEnabled(Prefs.HAPTICS.get(settings));
        invalidate();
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
        int count = Math.min(icons.size(), Prefs.BUBBLE_ICONS.get(settings));
        List<Drawable> next = List.copyOf(icons.subList(0, count));
        String rest = total > count ? "+" + (total - count) : "";
        if (!next.equals(this.icons) || !rest.equals(more)) {
            oldIcons = this.icons;
            oldMore = more;
            this.icons = next;
            more = rest;
            // Cambian mientras la cápsula se estira: se funden para que no se vean cortados.
            swap.set(0f);
            move(swap, 1f);
        }
        setContentDescription(total == 1 ? "1 notification" : total + " notifications");
        invalidate();
    }

    /** Se ensancha un rato para decir qué ha llegado. */
    public void announce(Item item) {
        int seconds = Prefs.BUBBLE_ANNOUNCE.get(settings);
        if (seconds == 0) return;
        announced = item;
        move(speech, 1f);
        until = SystemClock.elapsedRealtime() + seconds * 1000L;
        removeCallbacks(hush);
        postDelayed(hush, seconds * 1000L);
        announceForAccessibility(item.app() + ". " + item.text());
        invalidate();
    }

    private void hush() {
        until = 0;
        move(speech, 0f);
    }

    /** Se puede llamar en cada fotograma. */
    public void setAmbient(float ambient) {
        if (this.ambient != ambient) {
            this.ambient = ambient;
            for (Glide glide : new Glide[] {width, speech, swap}) move(glide, glide.target());
            invalidate();
        }
        // Con el móvil dormido, la cuenta atrás se queda parada.
        if (until > 0 && SystemClock.elapsedRealtime() >= until) hush();
    }

    /**
     * En la pantalla siempre activa no se mueve nada: el móvil se duerme entre un fotograma y otro, y
     * se quedaría a medias.
     */
    private void move(Glide glide, float target) {
        if (ambient == 1f) {
            glide.set(target);
            return;
        }
        Motion motion = Prefs.MOTION.get(settings);
        // Lo demás son fundidos, que no se pueden pasar.
        glide.bounceTo(target, CHANGE_MS * motion.pace(), glide == width ? motion.settling() : 1f);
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
    protected void onDraw(Canvas canvas) {
        float height = getHeight();
        float pad = height * 0.16f;
        float size = height - 2 * pad;
        float gap = dp(5);
        float compact = compactWidth(icons, more, pad, size, gap);
        String line = announced == null ? "" : announced.app() + " · " + announced.text();
        float limit = Math.min(maxWidth, getWidth());
        float side = height * 0.4f;
        float room = Math.max(0f, limit - pad - size - gap - side);
        CharSequence shown = TextUtils.ellipsize(line, text, room, TextUtils.TruncateAt.END);
        float wide = pad + size + gap + text.measureText(shown, 0, shown.length()) + side;

        // La primera vez aparece ya con su tamaño.
        if (width.get() == 0f) width.set(compact); else move(width, compact);
        float say = speech.get();
        float now = Math.min(limit, width.get() + (Math.max(height, wide) - width.get()) * say);
        capsule.set((getWidth() - now) / 2f, 0f, (getWidth() + now) / 2f, height);

        int base = PillView.baseColor(getContext(), settings, artColor);
        if (announced != null && announced.color() != 0) {
            base = Tone.mix(base, Tone.darken(announced.color(), TINT_LUMINANCE), say);
        }
        float corner = height / 2f * Prefs.PILL_CORNERS.percent(settings);
        ink = Ink.on(settings, base, surface.behind(), ambient);
        surface.draw(canvas, capsule, corner, base, ink.opacity(), 1f - ambient);

        int save = canvas.save();
        clip.rewind();
        clip.addRoundRect(capsule, corner, corner, Path.Direction.CW);
        canvas.clipPath(clip);
        float quiet = Math.max(0f, 1f - 2f * say);
        float swapped = swap.get();
        drawIcons(canvas, oldIcons, oldMore, pad, size, gap,
                quiet * Math.max(0f, 1f - 2f * swapped));
        drawIcons(canvas, icons, more, pad, size, gap, quiet * Math.max(0f, 2f * swapped - 1f));
        drawAnnouncement(canvas, pad, size, gap, shown, Math.max(0f, 2f * say - 1f));
        canvas.restoreToCount(save);
    }

    private float compactWidth(List<Drawable> icons, String more, float pad, float size,
            float gap) {
        float total = 2 * pad + icons.size() * size + Math.max(0, icons.size() - 1) * gap;
        if (!more.isEmpty()) total += gap + text.measureText(more) + pad;
        return Math.max(getHeight(), total);
    }

    private void drawIcons(Canvas canvas, List<Drawable> icons, String more, float pad, float size,
            float gap, float alpha) {
        if (alpha == 0f) return;
        float x = capsule.centerX() - compactWidth(icons, more, pad, size, gap) / 2f + pad;
        if (icons.size() == 1 && more.isEmpty()) x = capsule.centerX() - size / 2f;
        for (Drawable icon : icons) {
            draw(canvas, icon, x, pad, size, alpha);
            x += size + gap;
        }
        drawText(canvas, more, x, alpha);
    }

    private void drawAnnouncement(Canvas canvas, float pad, float size, float gap,
            CharSequence line, float alpha) {
        if (alpha == 0f || announced == null) return;
        draw(canvas, announced.icon(), capsule.left + pad, pad, size, alpha);
        drawText(canvas, line, capsule.left + pad + size + gap, alpha);
    }

    private void draw(Canvas canvas, Drawable icon, float x, float y, float size, float alpha) {
        icon.setBounds(Math.round(x), Math.round(y), Math.round(x + size), Math.round(y + size));
        icon.setAlpha(Math.round(255 * alpha * (1f - 0.3f * ambient)));
        icon.draw(canvas);
    }

    private void drawText(Canvas canvas, CharSequence line, float x, float alpha) {
        text.setColor(PillView.withAlpha(ink.text(), alpha * (1f - 0.3f * ambient)));
        float baseline = getHeight() / 2f - (text.ascent() + text.descent()) / 2f;
        canvas.drawText(line, 0, line.length(), x, baseline, text);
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
            }
            case MotionEvent.ACTION_MOVE -> {
                float up = downY - event.getRawY();
                int slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
                if (!dragging && Math.abs(up) > slop) {
                    dragging = true;
                    downY = event.getRawY();
                    up = 0f;
                }
                if (dragging) listener.onDrag(Math.max(0f, up));
            }
            case MotionEvent.ACTION_UP -> {
                if (dragging) {
                    velocity.computeCurrentVelocity(1000);
                    listener.onRelease(-velocity.getYVelocity());
                } else {
                    performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
                    performClick();
                }
            }
            case MotionEvent.ACTION_CANCEL -> {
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
