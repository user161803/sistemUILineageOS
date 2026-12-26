package dev.sysuitweaks.pill;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.LinearLayout;
import android.widget.TextView;

import dev.sysuitweaks.Prefs;

/**
 * Píldora translúcida con lo que suena. La usan SystemUI y la vista previa, así que no puede
 * depender de recursos de la app: dentro de SystemUI no existen.
 */
public final class PillView extends LinearLayout {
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

    /** Por debajo de esto la píldora se está yendo y no debe recibir toques. */
    private static final float TOUCHABLE_ALPHA = 0.9f;

    /** Sin imagen, dibuja la nota. */
    private static final Artwork NOTE = new Artwork();

    private final Surface surface = new Surface(this);
    private final RectF shape = new RectF();
    private final Path clip = new Path();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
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

    public PillView(Context context) {
        super(context);
        setGravity(Gravity.CENTER_VERTICAL);
        setWillNotDraw(false);

        icon = new IconView(context);
        icon.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        addView(icon);
        text = new TextView(context);
        text.setSingleLine();
        text.setEllipsize(TextUtils.TruncateAt.MARQUEE);
        text.setMarqueeRepeatLimit(-1);
        text.setIncludeFontPadding(false);
        text.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        addView(text, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        setSettings(Bundle.EMPTY);
    }

    public void setSettings(Bundle settings) {
        this.settings = settings;
        int height = heightPx();
        int inset = dp(6);
        icon.kind = Prefs.PILL_ICON.get(settings);
        icon.setVisibility(icon.kind == Icon.NONE ? GONE : VISIBLE);
        LayoutParams iconParams = new LayoutParams(height - 2 * inset, height - 2 * inset);
        iconParams.setMarginEnd(dp(8));
        icon.setLayoutParams(iconParams);
        setPaddingRelative(icon.kind == Icon.NONE ? dp(14) : inset, 0, dp(14), 0);
        text.setTextSize(Prefs.PILL_TEXT_SIZE.get(settings));
        surface.setSettings(settings);
        update();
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
        this.track = track;
        update();
    }

    /**
     * @param ambient 0 con la pantalla encendida, 1 en la pantalla siempre activa
     * @param asleep con la pantalla en reposo nada se mueve, se vea o no: gastaría batería
     */
    public void setAmbient(float ambient, boolean asleep) {
        if (this.ambient == ambient && this.asleep == asleep) return;
        this.ambient = ambient;
        this.asleep = asleep;
        colors();
        text.setSelected(moves()); // Solo se desplaza si está seleccionado.
        invalidate();
        icon.invalidate();
    }

    public void setPull(Pull pull) {
        this.pull = pull;
    }

    @Override
    public boolean performLongClick() {
        held = true;
        return super.performLongClick();
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (pull == null) return super.onTouchEvent(event);
        finger.track(event);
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
            if (!value.contentEquals(text.getText())) text.setText(value);
            setContentDescription(value);
            icon.artwork.set(track.art());
        }
        text.setSelected(moves());
        colors();
        invalidate();
        icon.invalidate();
    }

    private boolean moves() {
        return ambient == 0f && !asleep;
    }

    private void colors() {
        Ink ink = Ink.on(settings, base(), surface.behind(), ambient);
        opacity = ink.opacity();
        foreground = ink.text();
        text.setTextColor(withAlpha(foreground, 1f - 0.3f * ambient));
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        shape.set(0f, 0f, getWidth(), getHeight());
        surface.draw(canvas, shape, radius(), base(), opacity, 1f - ambient);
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
        super.dispatchDraw(canvas);
        if (track == null || ambient > 0f || !Prefs.PILL_PROGRESS.get(settings)) return;
        float progress = track.progress(SystemClock.elapsedRealtime());
        if (progress < 0f) return;
        paint.setColor(withAlpha(foreground, 0.8f));
        clip.rewind();
        shape.set(0f, 0f, getWidth(), getHeight());
        clip.addRoundRect(shape, radius(), radius(), Path.Direction.CW);
        int save = canvas.save();
        canvas.clipPath(clip);
        canvas.drawRect(0, getHeight() - dp(2), getWidth() * progress, getHeight(), paint);
        canvas.restoreToCount(save);
        if (track.playing() && moves()) postInvalidateDelayed(1000);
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

    /** Dónde se ve, con sus desplazamientos. */
    public RectF boundsInParent() {
        return new RectF(getX(), getY(), getX() + getWidth(), getY() + getHeight());
    }

    /** Sitio de la carátula dentro de la píldora, o null si no lleva. */
    RectF iconBounds() {
        return icon.getVisibility() == GONE ? null : new RectF(
                icon.getLeft(), icon.getTop(), icon.getRight(), icon.getBottom());
    }

    /** Redondeo de la carátula, para que deje un borde parejo. */
    float iconCorner() {
        return Math.max(0f, radius() - (heightPx() - icon.getWidth()) / 2f);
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
            case ACCENT -> context.getColor(android.R.color.system_accent1_200);
            case ART -> art;
        };
    }

    static int withAlpha(int color, float alpha) {
        return (color & 0xFFFFFF) | (Math.round(255 * alpha) << 24);
    }

    /** Carátula, nota o ecualizador. */
    private final class IconView extends View {
        Icon kind = Icon.ART;
        final Artwork artwork = new Artwork();

        IconView(Context context) {
            super(context);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float size = getWidth();
            paint.setColor(withAlpha(foreground, 1f - 0.3f * ambient));
            if (kind == Icon.EQUALIZER) {
                equalizer(canvas, size);
            } else {
                (kind == Icon.ART ? artwork : NOTE).draw(canvas, size, iconCorner(), paint);
            }
        }

        private void equalizer(Canvas canvas, float size) {
            boolean moving = track != null && track.playing() && moves();
            double t = SystemClock.uptimeMillis() / 1000.0;
            float bar = size / 7f;
            for (int i = 0; i < 3; i++) {
                float level = moving ? (float) (0.55 + 0.4 * Math.sin(t * (5 + 2 * i) + 2 * i))
                        : 0.25f;
                float left = size / 2 + (i - 1) * 2 * bar - bar / 2;
                float height = size * 0.75f * level;
                canvas.drawRoundRect(left, (size - height) / 2, left + bar, (size + height) / 2,
                        bar / 2, bar / 2, paint);
            }
            if (moving) postInvalidateDelayed(33);
        }
    }
}
