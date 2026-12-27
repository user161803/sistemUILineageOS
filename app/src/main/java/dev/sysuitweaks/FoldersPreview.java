package dev.sysuitweaks;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.graphics.drawable.BitmapDrawable;
import android.os.Bundle;
import android.view.View;
import android.widget.FrameLayout;

import dev.sysuitweaks.anim.Motion;
import dev.sysuitweaks.pill.FolderCard;
import dev.sysuitweaks.pill.FolderTile;
import dev.sysuitweaks.pill.Glide;
import dev.sysuitweaks.pill.Scenery;

/** El escritorio de la vista previa, con una carpeta que se abre y se cierra como lo hace el launcher. */
@SuppressLint("ViewConstructor")
final class FoldersPreview extends FrameLayout {
    private static final int[] COLORS = {0xFF25D366, 0xFF4285F4, 0xFFEA4335, 0xFFFBBC04, 0xFF8E24AA,
            0xFF00ACC1, 0xFFFF7043, 0xFF5C6BC0, 0xFF43A047};
    private static final int COLUMNS = 4;
    private static final int ROWS = 5;
    /** En qué hueco del escritorio está la carpeta. */
    private static final int FOLDER = 14;
    private static final float TOP_DP = 64f;
    private static final float ROW_DP = 72f;
    private static final float ICON_DP = 46f;
    private static final float TILE_DP = 54f;
    private static final float MINI_DP = 17f;
    private static final float CARD_WIDTH_DP = 224f;
    private static final float CARD_HEIGHT_DP = 262f;
    private static final float CELL_DP = 68f;
    private static final float DIM = 0.3f;
    private static final int BLUR_DP = 14;

    private final View behind;
    private final View shade;
    private final Desk desk;
    private final Card card;
    /** 0 en su icono, 1 abierta; al llegar se pasa un poco. */
    private final Glide open = new Glide(this::arrange, 1f / 500);
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private boolean blurs;
    private int blurred;

    FoldersPreview(Context context) {
        super(context);
        setClipChildren(false);
        behind = new View(context);
        shade = new View(context);
        shade.setBackgroundColor(Color.BLACK);
        desk = new Desk(context);
        card = new Card(context);
        addView(behind, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        addView(shade, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        addView(desk, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        addView(card, new LayoutParams(Math.round(dp(CARD_WIDTH_DP)), Math.round(dp(CARD_HEIGHT_DP))));
        setVisibility(INVISIBLE);
    }

    /** @param scenery lo que hay detrás; se ve ya desenfocado, como con una carpeta abierta */
    void setScenery(Scenery scenery) {
        desk.scenery = scenery;
        behind.setBackground(new BitmapDrawable(getResources(), scenery.blurred()));
    }

    /** @return lo que tarda, en milisegundos */
    long play(Bundle settings, int slowdown, PanelPreview.Later later) {
        Motion motion = Prefs.MOTION.get(settings);
        float pace = FolderCard.SPRING_MS * motion.pace() * slowdown;
        blurs = Prefs.FOLDERS_BLUR.get(settings);
        desk.tile.dress(settings, desk.scenery);
        card.inside.dress(settings, desk.scenery);
        setVisibility(VISIBLE);
        arrange();
        later.run(700, () -> {
            card.begin();
            open.bounceTo(1f, pace, FolderCard.damping(motion, true));
        });
        long closes = 2200 + 700L * slowdown;
        later.run(closes, () -> open.bounceTo(0f, pace, FolderCard.damping(motion, false)));
        return closes + 500 + 700L * slowdown;
    }

    void stop() {
        open.set(0f);
        arrange();
        setVisibility(INVISIBLE);
    }

    private void arrange() {
        float there = open.get();
        boolean shut = there == 0f && !open.isMoving();
        card.setVisibility(shut ? INVISIBLE : VISIBLE);
        if (desk.shut != shut) {
            desk.shut = shut;
            desk.invalidate();
        }
        if (!shut) card.arrange(there);
        float amount = Math.max(0f, Math.min(1f, there));
        behind.setAlpha(blurs ? amount : 0f);
        int radius = blurs ? Math.round(dp(BLUR_DP) * amount) : 0;
        if (radius != blurred) {
            blurred = radius;
            desk.setRenderEffect(radius == 0 ? null
                    : RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.DECAL));
        }
        shade.setAlpha(DIM * amount);
    }

    private void icon(Canvas canvas, int which, float x, float y, float size, float alpha) {
        paint.setColor(COLORS[which % COLORS.length]);
        paint.setAlpha(Math.round(255 * Math.max(0f, Math.min(1f, alpha))));
        canvas.drawCircle(x, y, size / 2f, paint);
    }

    /** Dónde va uno de los cuatro iconos de una carpeta cerrada, medido desde su esquina. */
    private float mini(int column) {
        return dp(TILE_DP / 2f + (column - 0.5f) * (MINI_DP + 3f));
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }

    /** Los iconos, y la carpeta cerrada entre ellos. */
    private final class Desk extends View {
        final FolderTile tile = new FolderTile(this);
        final RectF folder = new RectF();
        private final int[] place = new int[2];
        Scenery scenery;
        boolean shut = true;

        Desk(Context context) {
            super(context);
        }

        @Override
        protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
            float half = dp(TILE_DP) / 2f;
            float x = x(FOLDER % COLUMNS);
            float y = y(FOLDER / COLUMNS);
            folder.set(x - half, y - half, x + half, y + half);
            // Centrada en su icono, sin salirse.
            float wide = dp(CARD_WIDTH_DP);
            float edge = dp(14);
            card.x = Math.max(edge, Math.min(width - edge - wide, x - wide / 2f));
            card.y = Math.max(dp(TOP_DP) - dp(24), Math.min(
                    height - edge - dp(CARD_HEIGHT_DP), y - dp(CARD_HEIGHT_DP) / 2f));
        }

        private float x(int column) {
            return dp(14) + (column + 0.5f) * (getWidth() - 2 * dp(14)) / COLUMNS;
        }

        private float y(int row) {
            return dp(TOP_DP) + (row + 0.5f) * dp(ROW_DP);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            for (int i = COLUMNS; i < COLUMNS * ROWS; i++) {
                if (i == FOLDER) continue;
                paint.setColor(0x8CFFFFFF);
                canvas.drawCircle(x(i % COLUMNS), y(i / COLUMNS), dp(ICON_DP) / 2f, paint);
            }
            if (!shut) return;
            getLocationOnScreen(place);
            tile.draw(canvas, null, folder, folder.width() / 2f, place[0], place[1]);
            for (int i = 0; i < 4; i++) {
                icon(canvas, i, folder.left + mini(i % 2), folder.top + mini(i / 2), dp(MINI_DP), 1f);
            }
        }
    }

    /** La carpeta abierta: se mueve ella, y dentro va destapándose, como en el launcher. */
    private final class Card extends View {
        final FolderCard inside = new FolderCard(this);
        private final RectF bounds = new RectF();
        private final int[] place = new int[2];
        float x;
        float y;
        private float there;

        Card(Context context) {
            super(context);
        }

        void begin() {
            RectF icon = new RectF(desk.folder);
            icon.offset(-x, -y);
            desk.getLocationOnScreen(place);
            inside.put(place[0] + Math.round(x), place[1] + Math.round(y), getWidth(), getHeight(), icon);
        }

        void arrange(float there) {
            this.there = there;
            float opened = Math.max(0f, Math.min(1f, there));
            float small = dp(TILE_DP);
            setTranslationX(x + (1f - there) * (desk.folder.left - x));
            setTranslationY(y + (1f - there) * (desk.folder.top - y));
            bounds.set(0f, 0f, small + (getWidth() - small) * opened, small + (getHeight() - small) * opened);
            float scale = MINI_DP / ICON_DP + (1f - MINI_DP / ICON_DP) * there;
            inside.follow(there == 1f ? null : bounds,
                    small / 2f + (inside.corner() - small / 2f) * opened, null, scale);
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            inside.draw(canvas);
            float opened = inside.opened();
            // Lo de dentro asoma según se va destapando.
            if (opened < 1f) canvas.clipRect(bounds);
            float side = (getWidth() - 3 * dp(CELL_DP)) / 2f;
            float late = (opened - 0.45f) / 0.45f;
            for (int i = 0; i < COLORS.length; i++) {
                float farX = side + (i % 3 + 0.5f) * dp(CELL_DP);
                float farY = side + (i / 3 + 0.42f) * dp(CELL_DP);
                boolean first = i % 3 < 2 && i / 3 < 2;
                float nearX = first ? mini(i % 3) : farX * MINI_DP / ICON_DP;
                float nearY = first ? mini(i / 3) : farY * MINI_DP / ICON_DP;
                float at = nearX + (farX - nearX) * there;
                float down = nearY + (farY - nearY) * there;
                float size = dp(MINI_DP + (ICON_DP - 4f - MINI_DP) * there);
                icon(canvas, first ? i % 3 + 2 * (i / 3) : i + 2, at, down, size, first ? 1f : late);
                paint.setColor(inside.ink());
                paint.setAlpha(Math.round(120 * Math.max(0f, Math.min(1f, late))));
                float half = dp(i % 2 == 0 ? 12f : 15f);
                canvas.drawRoundRect(at - half, down + dp(27), at + half, down + dp(31), dp(2), dp(2), paint);
            }
            paint.setColor(inside.ink());
            paint.setAlpha(Math.round(255 * Math.max(0f, Math.min(1f, late))));
            paint.setTextSize(dp(15));
            paint.setTextAlign(Paint.Align.CENTER);
            canvas.drawText(getContext().getString(R.string.sample_folder), getWidth() / 2f,
                    getHeight() - dp(19), paint);
        }
    }
}
