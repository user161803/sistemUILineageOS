package dev.sysuitweaks.pill;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction;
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

    /** Por debajo de esto la píldora se está yendo y no debe recibir toques. */
    private static final float TOUCHABLE_ALPHA = 0.9f;

    /** Sin imagen, dibuja la nota. */
    private static final Artwork NOTE = new Artwork();

    private final GradientDrawable fill = new GradientDrawable();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final IconView icon;
    private final TextView text;
    private Bundle settings = Bundle.EMPTY;
    private Track track;
    private int maxWidth = Integer.MAX_VALUE;
    private int foreground;
    private float ambient;
    private Runnable onExpand;
    private float downX = -1f;

    public PillView(Context context) {
        super(context);
        setGravity(Gravity.CENTER_VERTICAL);
        setBackground(fill);
        setWillNotDraw(false);
        setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius());
            }
        });
        setClipToOutline(true);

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
        fill.setCornerRadius(radius());
        invalidateOutline();
        update();
    }

    /** @param track null deja lo último que se mostró, para poder desvanecerlo */
    public void setTrack(Track track) {
        if (track == null) return;
        this.track = track;
        update();
    }

    /** @param ambient 0 con la pantalla encendida, 1 en la pantalla siempre activa */
    public void setAmbient(float ambient) {
        if (this.ambient == ambient) return;
        this.ambient = ambient;
        colors();
        text.setSelected(ambient == 0f); // Solo se desplaza si está seleccionado.
        invalidate();
        icon.invalidate();
    }

    public void setMaxWidth(int maxWidth) {
        if (this.maxWidth == maxWidth) return;
        this.maxWidth = maxWidth;
        requestLayout();
    }

    /**
     * @param onTap al tocar el texto
     * @param onExpand al tocar la carátula, o null para que haga lo mismo que el texto
     */
    public void setListeners(Runnable onTap, Runnable onExpand) {
        this.onExpand = onExpand;
        setOnClickListener(v -> {
            boolean cover = onExpand != null && isOnIcon(downX);
            downX = -1f; // Un lector de pantalla pulsa sin tocar.
            (cover ? onExpand : onTap).run();
        });
    }

    /** Cuenta todo el extremo, no solo el icono: es pequeño para acertar con el dedo. */
    private boolean isOnIcon(float x) {
        if (x < 0 || icon.getVisibility() == GONE) return false;
        return getLayoutDirection() == LAYOUT_DIRECTION_RTL
                ? x >= icon.getLeft() - dp(4) : x <= icon.getRight() + dp(4);
    }

    @Override
    public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        if (onExpand != null) info.addAction(AccessibilityAction.ACTION_EXPAND);
    }

    @Override
    public boolean performAccessibilityAction(int action, Bundle arguments) {
        if (onExpand != null && action == AccessibilityAction.ACTION_EXPAND.getId()) {
            onExpand.run();
            return true;
        }
        return super.performAccessibilityAction(action, arguments);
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
        text.setSelected(ambient == 0f);
        colors();
        invalidate();
        icon.invalidate();
    }

    private void colors() {
        int base = baseColor(getContext(), settings, icon.artwork.average);
        float opacity = Prefs.PILL_OPACITY.percent(settings) * (1f - ambient);
        fill.setColor(withAlpha(base, opacity));
        fill.setStroke(Prefs.PILL_BORDER.get(settings) ? dp(1) : 0,
                withAlpha(Color.WHITE, 0.35f * (1f - ambient)));
        foreground = textColor(settings, base, opacity, ambient);
        text.setTextColor(withAlpha(foreground, 1f - 0.3f * ambient));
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
        canvas.drawRect(0, getHeight() - dp(2), getWidth() * progress, getHeight(), paint);
        if (track.playing()) postInvalidateDelayed(1000);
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
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) downX = event.getX();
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

    float radius() {
        return heightPx() / 2f * Prefs.PILL_CORNERS.percent(settings);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    /** @param average color medio de la carátula */
    static int baseColor(Context context, Bundle settings, int average) {
        return switch (Prefs.PILL_BACKGROUND.get(settings)) {
            case DARK -> Color.BLACK;
            case LIGHT -> Color.WHITE;
            case ACCENT -> context.getColor(android.R.color.system_accent1_200);
            case ART -> average;
        };
    }

    static int textColor(Bundle settings, int base, float opacity, float ambient) {
        return switch (Prefs.PILL_TEXT_COLOR.get(settings)) {
            // Si el fondo deja ver el de pantalla, blanco: como el resto del bloqueo.
            case AUTO -> opacity >= 0.5f && Color.luminance(base) > 0.4f
                    ? Color.BLACK : Color.WHITE;
            case WHITE -> Color.WHITE;
            case BLACK -> ambient > 0.5f ? Color.WHITE : Color.BLACK;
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
                float corner = Math.max(0f, radius() - (heightPx() - size) / 2);
                (kind == Icon.ART ? artwork : NOTE).draw(canvas, size, corner, paint);
            }
        }

        private void equalizer(Canvas canvas, float size) {
            boolean moving = track != null && track.playing() && ambient == 0f;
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
