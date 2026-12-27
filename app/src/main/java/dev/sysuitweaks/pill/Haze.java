package dev.sysuitweaks.pill;

import android.graphics.Canvas;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.Shader;

import java.util.function.Consumer;

/** Dibuja lo que sea desenfocado; sin tarjeta gráfica, p. ej. en una captura, tal cual. */
final class Haze {
    private final RenderNode node;

    Haze(String name) {
        node = new RenderNode(name);
    }

    /**
     * @param where lo que ocupa; de ahí no se sale
     * @param radius en px
     */
    void draw(Canvas canvas, RectF where, float radius, Consumer<Canvas> what) {
        if (radius < 1f || !canvas.isHardwareAccelerated()) {
            what.accept(canvas);
            return;
        }
        int left = (int) Math.floor(where.left);
        int top = (int) Math.floor(where.top);
        node.setPosition(left, top, (int) Math.ceil(where.right), (int) Math.ceil(where.bottom));
        node.setRenderEffect(RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.DECAL));
        Canvas inside = node.beginRecording();
        try {
            inside.translate(-left, -top);
            what.accept(inside);
        } finally {
            node.endRecording();
        }
        canvas.drawRenderNode(node);
    }

    /** Lo mismo, dejando sitio alrededor para que el desenfoque no se corte. */
    void spill(Canvas canvas, RectF where, float radius, Consumer<Canvas> what) {
        where.inset(-2f * radius, -2f * radius);
        draw(canvas, where, radius, what);
    }
}
