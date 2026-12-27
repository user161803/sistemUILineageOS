package dev.sysuitweaks;

import android.animation.ArgbEvaluator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BlendMode;
import android.graphics.BlendModeColorFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

import dev.sysuitweaks.anim.Motion;
import dev.sysuitweaks.pill.Glide;
import dev.sysuitweaks.pill.LightBar;
import dev.sysuitweaks.pill.Scenery;
import dev.sysuitweaks.pill.SongBack;
import dev.sysuitweaks.pill.SongLine;
import dev.sysuitweaks.pill.TileLook;
import dev.sysuitweaks.pill.Type;

/** Los ajustes rápidos de la vista previa: se abren, se enciende un botón, cambia el brillo y la canción. */
final class ControlsPreview extends FrameLayout {
    private static final int TOP_DP = 58;
    private static final int SIDE_DP = 14;
    private static final int TILE_DP = 52;
    private static final int LIGHT_DP = 40;
    private static final int SONG_DP = 112;
    private static final int SPACE_DP = 7;
    private static final int DROP_DP = 46;
    private static final int PLAY_DP = 38;
    private static final int TINT_MS = 380;
    private static final int GLASS = 0x29FFFFFF;
    private static final float DIM = 0.35f;
    private static final float BRIGHT = 0.78f;

    /** Un botón; al encenderlo se tiñe poco a poco. */
    @SuppressLint("ViewConstructor")
    private final class Tile extends View {
        private final Drawable icon;
        private final String label;
        private final boolean starts;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final GradientDrawable back = new GradientDrawable();
        private final ArgbEvaluator colors = new ArgbEvaluator();
        final Glide lit = Glide.fraction(this::invalidate);

        /** @param label null si solo lleva el icono */
        Tile(String icon, String label, boolean starts) {
            super(ControlsPreview.this.getContext());
            this.icon = icon(icon);
            this.label = label;
            this.starts = starts;
        }

        void reset() {
            lit.set(starts ? 1f : 0f);
            paint.setTypeface(face);
            invalidate();
        }

        private int mix(int off, int on) {
            return (int) colors.evaluate(Math.max(0f, Math.min(1f, lit.get())), off, on);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float scale = TILE_DP / (float) TileLook.HEIGHT_DP;
            back.setColor(mix(tiles.off(), tiles.on()));
            back.setCornerRadius(Math.min(getHeight() / 2f, dp(1) * scale * tiles.corner()));
            back.setStroke(Color.alpha(tiles.line()) == 0 ? 0 : dp(1), tiles.line());
            back.setBounds(0, 0, getWidth(), getHeight());
            back.draw(canvas);
            int ink = mix(tiles.ink(), tiles.onInk());
            int size = dp(20);
            int left = label == null ? (getWidth() - size) / 2 : dp(14);
            if (icon != null) {
                icon.setBounds(left, (getHeight() - size) / 2, left + size, (getHeight() + size) / 2);
                icon.setTint(ink);
                icon.draw(canvas);
            }
            if (label == null) return;
            paint.setColor(ink);
            paint.setTextSize(dp(13));
            canvas.drawText(label, left + size + dp(9),
                    getHeight() / 2f - (paint.ascent() + paint.descent()) / 2f, paint);
        }
    }

    /** La de Android, más o menos: dos tramos separados por una raya. */
    private final class PlainLight extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Glide level = Glide.fraction(this::invalidate);

        PlainLight() {
            super(ControlsPreview.this.getContext());
        }

        @Override
        protected void onDraw(Canvas canvas) {
            TileLook look = TileLook.stock(dark);
            float at = getWidth() * level.get();
            float thin = dp(5);
            paint.setColor(look.on());
            canvas.drawRoundRect(0f, thin, at - thin, getHeight() - thin, dp(10), dp(10), paint);
            canvas.drawRoundRect(at - dp(1), 0f, at + dp(2), getHeight(), dp(2), dp(2), paint);
            paint.setColor(look.off());
            canvas.drawRoundRect(at + thin + dp(1), thin, getWidth(), getHeight() - thin, dp(10), dp(10),
                    paint);
        }
    }

    private final boolean dark = (getResources().getConfiguration().uiMode
            & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    private TileLook tiles = TileLook.stock(dark);
    private Typeface face = Typeface.DEFAULT;
    private final List<Tile> all = List.of(new Tile("ic_wifi_signal_4", "Wi-Fi", true),
            new Tile("ic_qs_bluetooth", "Bluetooth", false),
            new Tile("ic_qs_flashlight", null, false), new Tile("ic_qs_dnd", null, true),
            new Tile("ic_qs_airplane", null, false), new Tile("ic_qs_battery_saver", null, false));
    private final LightBar light = new LightBar(getContext());
    private final PlainLight plainLight = new PlainLight();
    private final View auto = new View(getContext());
    private final FrameLayout song = new FrameLayout(getContext());
    private final SongBack songBack;
    private final SongLine songLine;
    private final Drawable plainSong;
    private final View songTrack = new View(getContext());
    private final ImageView play = new ImageView(getContext());
    private final List<SongBack.Colors> covers;
    private final Glide opened = Glide.fraction(this::arrange);
    private float corner;

    /** @param art la carátula de lo que suena */
    ControlsPreview(Context context, Bitmap art) {
        super(context);
        float density = getResources().getDisplayMetrics().density;
        for (Tile tile : all) addView(tile);
        addView(light);
        addView(plainLight);
        addView(auto);
        songBack = new SongBack(density);
        songLine = new SongLine(density);
        songLine.setLevel(4000);
        plainSong = new BitmapDrawable(getResources(), art);
        plainSong.setColorFilter(new BlendModeColorFilter(0x8C000000, BlendMode.SRC_ATOP));
        covers = List.of(SongBack.Colors.of(art), SongBack.Colors.of(other()));
        song.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), corner);
            }
        });
        song.setClipToOutline(true);
        text(R.string.sample_title, 15, 1f, 16);
        text(R.string.sample_artist, 13, 0.75f, 37);
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        play.setBackground(circle);
        play.setScaleType(ImageView.ScaleType.CENTER);
        LayoutParams right = new LayoutParams(dp(PLAY_DP), dp(PLAY_DP), Gravity.TOP | Gravity.RIGHT);
        right.setMargins(0, dp(17), dp(16), 0);
        song.addView(play, right);
        LayoutParams foot = new LayoutParams(LayoutParams.MATCH_PARENT, dp(14), Gravity.BOTTOM);
        foot.setMargins(dp(16), 0, dp(16), dp(16));
        song.addView(songTrack, foot);
        addView(song);
        setVisibility(INVISIBLE); // Hasta que se abran.
    }

    private static Bitmap other() {
        Bitmap art = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
        Paint paint = new Paint();
        paint.setShader(new LinearGradient(0, 64, 64, 0, 0xFF00838F, 0xFF7CB342,
                Shader.TileMode.CLAMP));
        new Canvas(art).drawPaint(paint);
        return art;
    }

    private void text(int what, int size, float alpha, int top) {
        TextView view = new TextView(getContext());
        view.setText(what);
        view.setTextColor(Color.WHITE);
        view.setAlpha(alpha);
        view.setIncludeFontPadding(false);
        // No crece con la letra del sistema: es un dibujo.
        view.setTextSize(TypedValue.COMPLEX_UNIT_PX, dp(size));
        LayoutParams params = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        params.setMargins(dp(16), dp(top), 0, 0);
        song.addView(view, params);
    }

    /** Uno de Android; null si no está. */
    @SuppressLint("DiscouragedApi")
    private Drawable icon(String name) {
        int id = Resources.getSystem().getIdentifier(name, "drawable", "android");
        return id == 0 ? null : getContext().getDrawable(id).mutate();
    }

    /** @param scenery lo que hay detrás; se ve ya desenfocado, como en el panel */
    void setScenery(Scenery scenery) {
        Drawable behind = new BitmapDrawable(getResources(), scenery.blurred());
        behind.setTint(dark ? 0x59000000 : 0x40FFFFFF);
        behind.setTintMode(PorterDuff.Mode.SRC_ATOP);
        setBackground(behind);
    }

    /** @return lo que tarda, en milisegundos */
    long play(Bundle settings, int slowdown, PanelPreview.Later later) {
        dress(settings, slowdown);
        Motion motion = Prefs.MOTION.get(settings);
        float pace = motion.pace() * slowdown;
        opened.set(0f);
        later.run(200, () -> opened.springTo(1f, 620 * pace));
        later.run(1200 + 300L * slowdown, () -> all.get(1).lit.springTo(1f, TINT_MS * slowdown));
        later.run(1700 + 600L * slowdown, () -> brighten(BRIGHT, slowdown));
        later.run(2300 + 1000L * slowdown, () -> brighten(0.55f, slowdown));
        later.run(2800 + 1400L * slowdown, () -> songBack.setColors(covers.get(1), true));
        later.run(3800 + 2000L * slowdown, () -> opened.springTo(0f, 480 * pace));
        return 4000 + 2500L * slowdown;
    }

    private void brighten(float level, int slowdown) {
        light.set(level);
        plainLight.level.springTo(level, 300 * slowdown);
    }

    private void dress(Bundle settings, int slowdown) {
        TileLook ours = TileLook.of(getContext(), settings, dark);
        TileLook plain = TileLook.stock(dark);
        tiles = Prefs.CONTROLS_TILES.get(settings) ? ours : plain;
        face = Type.of(this, settings, 600);
        all.forEach(Tile::reset);
        boolean liquid = Prefs.CONTROLS_LIGHT.get(settings);
        light.setVisibility(liquid ? VISIBLE : GONE);
        plainLight.setVisibility(liquid ? GONE : VISIBLE);
        light.setLook(face, ours, Prefs.MOTION.get(settings), slowdown);
        light.set(DIM);
        plainLight.level.set(DIM);
        GradientDrawable round = new GradientDrawable();
        round.setShape(GradientDrawable.OVAL);
        round.setColor((liquid ? ours : plain).on());
        auto.setBackground(round);
        Drawable letter = icon("ic_qs_night_display_on");
        if (letter != null) letter.setTint((liquid ? ours : plain).onInk());
        auto.setForeground(letter);
        auto.setForegroundGravity(Gravity.CENTER);
        boolean colored = Prefs.CONTROLS_SONG.get(settings);
        songBack.setSettings(getContext(), settings);
        songBack.setColors(covers.get(0), false);
        songBack.setPlaying(true, false);
        corner = colored ? songBack.corner() : dp(24);
        song.setBackground(colored ? songBack : plainSong);
        song.invalidateOutline();
        songTrack.setBackground(songLine);
        play.getBackground().setTint(colored ? GLASS : plain.on());
        Drawable pause = icon("ic_media_pause");
        if (pause != null) pause.setTint(colored ? Color.WHITE : plain.onInk());
        play.setImageDrawable(pause);
    }

    void stop() {
        opened.set(0f);
    }

    @Override
    protected void onMeasure(int width, int height) {
        super.onMeasure(width, height);
        for (Tile tile : all) size(tile, tile.label == null ? 4 : 2, TILE_DP);
        int row = getMeasuredWidth() - 2 * dp(SIDE_DP);
        int bar = row - dp(LIGHT_DP + SPACE_DP);
        for (View one : List.of(light, plainLight)) exactly(one, bar, dp(LIGHT_DP));
        exactly(auto, dp(LIGHT_DP), dp(LIGHT_DP));
        exactly(song, row, dp(SONG_DP));
    }

    private void size(View view, int across, int height) {
        int row = getMeasuredWidth() - 2 * dp(SIDE_DP);
        exactly(view, (row - (across - 1) * dp(SPACE_DP)) / across, dp(height));
    }

    private static void exactly(View view, int width, int height) {
        view.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY));
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int top = dp(TOP_DP);
        int left = dp(SIDE_DP);
        for (View one : List.of(light, plainLight)) at(one, left, top);
        at(auto, left + light.getMeasuredWidth() + dp(SPACE_DP), top);
        top += dp(LIGHT_DP + 2 * SPACE_DP);
        int x = left;
        for (Tile tile : all) {
            if (x + tile.getMeasuredWidth() > getWidth() - left + dp(1)) {
                x = left;
                top += dp(TILE_DP + SPACE_DP);
            }
            at(tile, x, top);
            x += tile.getMeasuredWidth() + dp(SPACE_DP);
        }
        at(song, left, top + dp(TILE_DP + 2 * SPACE_DP));
    }

    private static void at(View view, int left, int top) {
        view.layout(left, top, left + view.getMeasuredWidth(), top + view.getMeasuredHeight());
    }

    /** Bajan todos juntos, como tirando del panel, y los de abajo llegan un poco después. */
    private void arrange() {
        float open = Math.max(0f, opened.get());
        setVisibility(open > 0f ? VISIBLE : INVISIBLE);
        setAlpha(Math.min(1f, 2f * open));
        List<View> rows = new ArrayList<>(List.of(light, plainLight, auto));
        rows.addAll(all);
        rows.add(song);
        float shut = 1f - Math.min(1f, open);
        for (View row : rows) {
            row.setTranslationY(-shut * (dp(DROP_DP) + 0.12f * row.getTop()));
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
