package dev.sysuitweaks.pill;

import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.RecordingCanvas;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.Shader;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.util.TypedValue;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import java.util.List;
import java.util.function.LongConsumer;

import dev.sysuitweaks.Prefs;

/**
 * Letra que avanza sola con la canción. La línea que suena va nítida, y las demás se difuminan según
 * lo lejos que estén; al tocar una, la canción salta a ella.
 */
@SuppressLint("ViewConstructor")
final class LyricsView extends View {
    private static final int MOVE_MS = 550;
    private static final int APPEAR_MS = 400;
    /** Cada línea de debajo arranca un poco después que la anterior, hasta un límite. */
    private static final int STAGGER_MS = 35;
    private static final int STAGGERED = 5;
    /** Se adelanta un poco: la línea tiene que estar en su sitio cuando empieza a cantarse. */
    private static final long LEAD_MS = 200;
    /** Lo que se espera a que la app salte antes de volver a donde diga que está. */
    private static final long SEEK_MS = 1000;
    /** Opacidad de la línea que suena y de las que están a una, dos, tres y más de distancia. */
    private static final float[] ALPHA = {1f, 0.5f, 0.42f, 0.34f, 0.28f};
    /** Desenfoque de las mismas, en dp. */
    private static final float[] BLUR = {0f, 0.6f, 1.3f, 2f, 2.7f};
    /** De cuánto en cuánto cambia el desenfoque, en dp. */
    private static final float BLUR_STEP = 0.1f;
    private static final float RESTING_SCALE = 0.95f;
    /** Altura de la línea que suena: por debajo caben más, que son las que interesan. */
    private static final float ANCHOR = 0.35f;
    private static final int NOTICE_SP = 15;

    private final LongConsumer onSeek;
    private final TextPaint paint = new TextPaint(TextPaint.ANTI_ALIAS_FLAG);
    private final TextPaint small = new TextPaint(TextPaint.ANTI_ALIAS_FLAG);
    private final Runnable sync = this::sync;
    private final Glide appear = Glide.fraction(this::invalidate);
    private final RenderEffect[] blurs =
            new RenderEffect[Math.round(BLUR[BLUR.length - 1] / BLUR_STEP) + 1];
    private Lyrics lyrics = Lyrics.NONE;
    private Track track;
    private StaticLayout notice;
    private StaticLayout[] texts = {};
    /** Cada línea ya dibujada: moverla o difuminarla no obliga a escribirla otra vez. */
    private RenderNode[] nodes = {};
    /** El centro de cada línea, con la primera arriba del todo. */
    private float[] centers = {};
    /** Por dónde iba cada una al empezar el último avance. */
    private float[] starts = {};
    /** Y a cuántas líneas estaba de la que sonaba. */
    private float[] startsAway = {};
    private boolean blurry;
    private int current;
    private long movedAt;
    /** Dónde se ha tocado, o NaN si no ha sido con el dedo o si no se ha quedado quieto. */
    private float touchX = Float.NaN;
    private float touchY = Float.NaN;
    /** Al abrirse va directa a su línea, sin recorrer las anteriores. */
    private boolean jump = true;

    /** @param onSeek recibe el momento de la línea que se toque, en ms */
    LyricsView(Context context, LongConsumer onSeek) {
        super(context);
        this.onSeek = onSeek;
        paint.setColor(Color.WHITE);
        small.setColor(Color.WHITE);
        setOnClickListener(v -> seek());
        setClickable(false);
    }

    void setSettings(Bundle settings) {
        setVisibility(Prefs.PLAYER_LYRICS.get(settings) ? VISIBLE : GONE);
        blurry = Prefs.PLAYER_LYRICS_BLUR.get(settings);
        paint.setTypeface(Type.of(this, settings, 700));
        paint.setTextSize(sp(Prefs.PLAYER_LYRICS_SIZE.get(settings)));
        small.setTypeface(Type.of(this, settings, 500));
        small.setTextSize(sp(NOTICE_SP));
        layOut();
    }

    void setLyrics(Lyrics lyrics) {
        if (this.lyrics.equals(lyrics)) return;
        this.lyrics = lyrics;
        appear.set(0f);
        appear.springTo(1f, APPEAR_MS);
        layOut();
    }

    void setTrack(Track track) {
        this.track = track;
        updateClickable();
        sync();
    }

    private void updateClickable() {
        setClickable(track != null && track.seekable() && texts.length > 0);
    }

    @Override
    protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        if (width != oldWidth) layOut();
    }

    private void layOut() {
        boolean fits = getWidth() > 0;
        List<Lyrics.Line> lines = fits ? lyrics.lines() : List.of();
        notice = fits && !lyrics.notice().isEmpty() ? lay(lyrics.notice(), small) : null;
        setContentDescription(notice == null ? null : lyrics.notice());
        texts = new StaticLayout[lines.size()];
        nodes = new RenderNode[lines.size()];
        centers = new float[lines.size()];
        starts = new float[lines.size()];
        startsAway = new float[lines.size()];
        float y = 0f;
        for (int i = 0; i < texts.length; i++) {
            texts[i] = lay(lines.get(i).text(), paint);
            centers[i] = y + texts[i].getHeight() / 2f;
            y += texts[i].getHeight() + 0.6f * paint.getTextSize();
        }
        jump = true;
        updateClickable();
        sync();
        invalidate();
    }

    private StaticLayout lay(String text, TextPaint paint) {
        return StaticLayout.Builder.obtain(text, 0, text.length(), paint, getWidth())
                .setAlignment(Layout.Alignment.ALIGN_CENTER).setIncludePad(false).build();
    }

    /** Va a la línea que toca, y se repite al empezar la siguiente mientras suene y se vea. */
    private void sync() {
        removeCallbacks(sync);
        if (track == null || texts.length == 0 || !isShown()) return;
        long now = track.at(SystemClock.elapsedRealtime()) + LEAD_MS;
        goTo(lyrics.indexAt(now));
        if (!track.playing() || track.speed() <= 0f || current + 1 == texts.length) return;
        long left = lyrics.lines().get(current + 1).at() - now;
        postDelayed(sync, Math.max(1, (long) Math.ceil(left / track.speed())));
    }

    private void goTo(int index) {
        if (index == current && !jump) return;
        long elapsed = elapsed();
        for (int i = 0; i < starts.length; i++) {
            startsAway[i] = jump ? Math.abs(i - index) : linesAway(i, elapsed);
            starts[i] = jump ? centers[index] : scroll(i, elapsed);
        }
        current = index;
        movedAt = jump ? 0 : SystemClock.uptimeMillis();
        jump = false;
        setContentDescription(lyrics.lines().get(index).text());
        invalidate();
    }

    /** Lo que hace desde el último avance, a la velocidad de animación que haya elegido el usuario. */
    private long elapsed() {
        float speed = ValueAnimator.getDurationScale();
        return speed <= 0f ? Long.MAX_VALUE
                : (long) ((SystemClock.uptimeMillis() - movedAt) / speed);
    }

    /** @return 0..1, cuánto ha avanzado ya esa línea */
    private float moved(int line, long elapsed) {
        int late = Math.max(0, Math.min(STAGGERED, line - current)) * STAGGER_MS;
        return Glide.covered(elapsed - late, MOVE_MS);
    }

    private float scroll(int line, long elapsed) {
        return starts[line] + (centers[current] - starts[line]) * moved(line, elapsed);
    }

    /** @return a cuántas líneas está de la que suena, pasando poco a poco de una a otra */
    private float linesAway(int line, long elapsed) {
        return startsAway[line] + (Math.abs(line - current) - startsAway[line])
                * Glide.covered(elapsed, MOVE_MS);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            touchX = event.getX();
            touchY = event.getY();
        } else if (Float.isNaN(touchY)) {
            return isClickable();
        } else if (Math.hypot(event.getX() - touchX, event.getY() - touchY)
                > ViewConfiguration.get(getContext()).getScaledTouchSlop()) {
            touchY = Float.NaN; // Pasar el dedo por encima no es tocar.
            event.setAction(MotionEvent.ACTION_CANCEL);
        }
        return super.onTouchEvent(event);
    }

    /** Salta a la línea tocada; con TalkBack, al principio de la que suena. */
    private void seek() {
        float y = touchY;
        touchY = Float.NaN;
        if (texts.length == 0) return;
        int line = Float.isNaN(y) ? current : lineAt(y);
        if (line < 0) return;
        goTo(line);
        removeCallbacks(sync);
        postDelayed(sync, SEEK_MS);
        onSeek.accept(lyrics.lines().get(line).at());
    }

    /** @return la que hay ahí, o -1 si ninguna está cerca */
    private int lineAt(float y) {
        long elapsed = elapsed();
        for (int i = 0; i < texts.length; i++) {
            float center = centers[i] + getHeight() * ANCHOR - scroll(i, elapsed);
            float reach = texts[i].getHeight() / 2f + 0.3f * paint.getTextSize();
            if (Math.abs(center - y) <= reach) return i;
        }
        return -1;
    }

    @Override
    public void onVisibilityAggregated(boolean isVisible) {
        super.onVisibilityAggregated(isVisible);
        jump = true;
        if (isVisible) sync(); else removeCallbacks(sync);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (notice != null) {
            small.setAlpha(Math.round(255 * ALPHA[1] * appear.get()));
            canvas.save();
            canvas.translate(0f, getHeight() * ANCHOR - notice.getHeight() / 2f);
            notice.draw(canvas);
            canvas.restore();
        }
        if (texts.length == 0 || jump) return;
        long elapsed = elapsed();
        for (int i = 0; i < texts.length; i++) drawLine(canvas, i, elapsed);
        if (elapsed < MOVE_MS * 2 + STAGGERED * STAGGER_MS) postInvalidateOnAnimation();
    }

    private void drawLine(Canvas canvas, int line, long elapsed) {
        float half = texts[line].getHeight() / 2f;
        float center = centers[line] + getHeight() * ANCHOR - scroll(line, elapsed);
        float room = Math.min(center - half, getHeight() - center - half);
        // Se desvanece antes de llegar al borde, así que nunca se ve cortada.
        float edge = Math.min(1f, room / paint.getTextSize());
        if (edge <= 0f && line != current) return;
        float away = linesAway(line, elapsed);
        float alpha = at(ALPHA, away) * appear.get();
        if (line != current) alpha *= edge;
        float scale = 1f - (1f - RESTING_SCALE) * Math.min(1f, away);
        if (canvas.isHardwareAccelerated()) {
            RenderNode node = node(line);
            node.setTranslationY(center - half - pad());
            node.setAlpha(alpha);
            node.setScaleX(scale);
            node.setScaleY(scale);
            node.setRenderEffect(blurry ? blur(at(BLUR, away)) : null);
            canvas.drawRenderNode(node);
            return;
        }
        // Sin la GPU, p. ej. en una captura, no hay desenfoque.
        paint.setAlpha(Math.round(255 * alpha));
        canvas.save();
        canvas.translate(0f, center - half);
        canvas.scale(scale, scale, getWidth() / 2f, half);
        texts[line].draw(canvas);
        canvas.restore();
        paint.setAlpha(255);
    }

    /** @param place posición en la lista, que puede caer entre dos valores */
    private static float at(float[] values, float place) {
        int index = (int) Math.min(values.length - 1, place);
        int next = Math.min(values.length - 1, index + 1);
        return values[index] + (values[next] - values[index]) * Math.min(1f, place - index);
    }

    private RenderNode node(int line) {
        RenderNode node = nodes[line];
        if (node == null) {
            node = nodes[line] = new RenderNode("letra");
            // Con margen, para que el desenfoque no se corte.
            node.setPosition(-pad(), 0, getWidth() + pad(), texts[line].getHeight() + 2 * pad());
            node.setHasOverlappingRendering(false);
        }
        if (!node.hasDisplayList()) { // Android las tira si le falta memoria.
            RecordingCanvas canvas = node.beginRecording();
            canvas.translate(pad(), pad());
            texts[line].draw(canvas);
            node.endRecording();
        }
        return node;
    }

    /** @param radius en dp */
    private RenderEffect blur(float radius) {
        int step = Math.round(radius / BLUR_STEP);
        if (step == 0) return null;
        if (blurs[step] == null) {
            float px = step * BLUR_STEP * getResources().getDisplayMetrics().density;
            blurs[step] = RenderEffect.createBlurEffect(px, px, Shader.TileMode.DECAL);
        }
        return blurs[step];
    }

    private int pad() {
        return Math.round(10 * getResources().getDisplayMetrics().density);
    }

    private float sp(int value) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value,
                getResources().getDisplayMetrics());
    }
}
