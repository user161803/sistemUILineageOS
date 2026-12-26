package dev.sysuitweaks.pill;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.util.TypedValue;
import android.view.View;

import java.util.List;

import dev.sysuitweaks.Prefs;

/** Letra que avanza sola con la canción. */
final class LyricsView extends View {
    private static final int MOVE_MS = 400;
    private static final int APPEAR_MS = 300;
    /** Se adelanta un poco: la línea tiene que estar en su sitio cuando empieza a cantarse. */
    private static final long LEAD_MS = 200;
    private static final float RESTING_ALPHA = 0.4f;
    /** Altura de la línea que suena: por debajo caben más, que son las que interesan. */
    private static final float ANCHOR = 0.35f;

    private final TextPaint paint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Runnable sync = this::sync;
    private final Glide move = Glide.fraction(this::invalidate);
    private final Glide appear = Glide.fraction(this::invalidate);
    private Lyrics lyrics = Lyrics.NONE;
    private Track track;
    private StaticLayout[] texts = {};
    /** El centro de cada línea, con la primera arriba del todo. */
    private float[] centers = {};
    private int current;
    private int before;
    private float from;
    /** Al abrirse va directa a su línea, sin recorrer las anteriores. */
    private boolean jump = true;

    LyricsView(Context context) {
        super(context);
        paint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
    }

    void setSettings(Bundle settings) {
        setVisibility(Prefs.PLAYER_LYRICS.get(settings) ? VISIBLE : GONE);
        paint.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP,
                Prefs.PLAYER_LYRICS_SIZE.get(settings), getResources().getDisplayMetrics()));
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
        sync();
    }

    @Override
    protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        if (width != oldWidth) layOut();
    }

    private void layOut() {
        List<Lyrics.Line> lines = getWidth() == 0 ? List.of() : lyrics.lines();
        texts = new StaticLayout[lines.size()];
        centers = new float[lines.size()];
        float y = 0f;
        for (int i = 0; i < texts.length; i++) {
            String text = lines.get(i).text();
            texts[i] = StaticLayout.Builder.obtain(text, 0, text.length(), paint, getWidth())
                    .setAlignment(Layout.Alignment.ALIGN_CENTER).setIncludePad(false).build();
            centers[i] = y + texts[i].getHeight() / 2f;
            y += texts[i].getHeight() + 0.5f * paint.getTextSize();
        }
        jump = true;
        sync();
        invalidate();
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
        from = jump ? centers[index] : scroll();
        before = jump ? index : current;
        current = index;
        move.set(jump ? 1f : 0f);
        move.springTo(1f, MOVE_MS);
        jump = false;
        setContentDescription(lyrics.lines().get(index).text());
        invalidate();
    }

    private float scroll() {
        return from + (centers[current] - from) * move.get();
    }

    @Override
    public void onVisibilityAggregated(boolean isVisible) {
        super.onVisibilityAggregated(isVisible);
        jump = true;
        if (isVisible) sync(); else removeCallbacks(sync);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (texts.length == 0 || jump) return;
        float shift = getHeight() * ANCHOR - scroll();
        for (int i = 0; i < texts.length; i++) {
            float half = texts[i].getHeight() / 2f;
            float room = Math.min(centers[i] + shift - half, getHeight() - centers[i] - shift - half);
            // Se desvanece antes de llegar al borde, así que nunca se ve cortada.
            float edge = Math.min(1f, room / paint.getTextSize());
            if (edge <= 0f && i != current) continue;
            float lit = i == current ? move.get() : i == before ? 1f - move.get() : 0f;
            float alpha = RESTING_ALPHA + (1f - RESTING_ALPHA) * lit;
            if (i != current) alpha *= edge;
            paint.setColor(PillView.withAlpha(Color.WHITE, alpha * appear.get()));
            canvas.save();
            canvas.translate(0f, centers[i] + shift - half);
            texts[i].draw(canvas);
            canvas.restore();
        }
    }
}
