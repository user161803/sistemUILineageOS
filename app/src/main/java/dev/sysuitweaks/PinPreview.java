package dev.sysuitweaks;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Color;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

import dev.sysuitweaks.pill.PinDrops;
import dev.sysuitweaks.pill.PinKey;
import dev.sysuitweaks.pill.PinPad;
import dev.sysuitweaks.pill.Scenery;

/** El teclado del PIN de la vista previa: se escribe uno que no es, y otra vez. */
@SuppressLint("ViewConstructor")
final class PinPreview extends FrameLayout {
    private static final int KEY_DP = 56;
    private static final int GAP_DP = 14;
    private static final int TOP_DP = 138;
    private static final int DROPS_DP = 80;
    private static final int DROPS_HEIGHT_DP = 44;
    private static final float DIM = 0.35f;
    private static final int[] TYPED = {4, 1, 8, 5};
    private static final int EVERY_MS = 330;
    private static final int HELD_MS = 110;

    private final View behind;
    private final List<View> views = new ArrayList<>();
    private final PinPad pad;
    private final PinDrops drops;

    PinPreview(Context context) {
        super(context);
        setClipChildren(false);
        behind = new View(context);
        addView(behind, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        View shade = new View(context);
        shade.setBackgroundColor(Color.BLACK);
        shade.setAlpha(DIM);
        addView(shade, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        List<PinKey> keys = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            View view;
            List<TextView> texts = List.of();
            if (i == 9 || i == 11) {
                ImageView image = new ImageView(context);
                image.setScaleType(ImageView.ScaleType.CENTER);
                image.setImageResource(i == 9 ? R.drawable.ic_sample_delete : R.drawable.ic_sample_enter);
                view = image;
            } else {
                TextView text = new TextView(context);
                text.setText(String.valueOf((i + 1) % 11));
                text.setTextSize(24);
                text.setGravity(Gravity.CENTER);
                text.setTextColor(Color.WHITE);
                texts = List.of(text);
                view = text;
            }
            GradientDrawable stock = new GradientDrawable();
            stock.setColor(0x40FFFFFF);
            stock.setCornerRadius(dp(KEY_DP) / 2f);
            view.setBackground(stock);
            LayoutParams params = new LayoutParams(dp(KEY_DP), dp(KEY_DP),
                    Gravity.TOP | Gravity.CENTER_HORIZONTAL);
            params.topMargin = dp(TOP_DP + i / PinPad.COLUMNS * (KEY_DP + GAP_DP));
            int aside = (i % PinPad.COLUMNS - 1) * dp(KEY_DP + GAP_DP);
            params.leftMargin = Math.max(0, aside);
            params.rightMargin = Math.max(0, -aside);
            addView(view, params);
            views.add(view);
            keys.add(new PinKey(view, texts, () -> true));
        }
        pad = new PinPad(keys, getResources().getDisplayMetrics().density);
        drops = new PinDrops(context);
        LayoutParams params = new LayoutParams(LayoutParams.MATCH_PARENT, dp(DROPS_HEIGHT_DP));
        params.topMargin = dp(DROPS_DP);
        addView(drops, params);
        getViewTreeObserver().addOnPreDrawListener(() -> {
            if (getVisibility() == VISIBLE) pad.follow();
            return true;
        });
        setVisibility(INVISIBLE);
    }

    /** @param scenery lo que hay detrás; se ve ya desenfocado, como en el bloqueo */
    void setScenery(Scenery scenery) {
        behind.setBackground(new BitmapDrawable(getResources(), scenery.blurred()));
        behind.setRenderEffect(RenderEffect.createBlurEffect(dp(6), dp(6), Shader.TileMode.CLAMP));
        pad.setScenery(scenery);
    }

    static long lasts(int slowdown) {
        return 700 + 2 * (TYPED.length + 3L) * EVERY_MS * slowdown + 900L * slowdown;
    }

    void play(Bundle settings, int slowdown, PanelPreview.Later later) {
        setVisibility(VISIBLE);
        pad.dress(settings, slowdown);
        drops.dress(settings, slowdown);
        boolean flows = Prefs.PIN_DROPS.get(settings);
        drops.setVisibility(flows ? VISIBLE : INVISIBLE);
        pad.enter();
        long at = 700 + 200L * slowdown;
        for (int round = 0; round < 2; round++) {
            for (int i = 0; i < TYPED.length; i++) {
                int count = i + 1;
                View key = views.get(TYPED[i] - 1);
                later.run(at, () -> {
                    key.getBackground().setHotspot(key.getWidth() * 0.4f, key.getHeight() * 0.6f);
                    key.setPressed(true);
                });
                later.run(at + (long) HELD_MS * slowdown, () -> {
                    key.setPressed(false);
                    drops.setCount(count);
                });
                at += (long) EVERY_MS * slowdown;
            }
            at += (long) EVERY_MS * slowdown;
            // La segunda se queda puesta: es lo que hay al desbloquear.
            if (round == 0) {
                later.run(at, () -> {
                    drops.fail();
                    drops.setCount(0);
                });
            }
            at += 3L * EVERY_MS * slowdown;
        }
    }

    void stop() {
        for (View view : views) view.setPressed(false);
        pad.undress();
        drops.clear();
        setVisibility(INVISIBLE);
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
