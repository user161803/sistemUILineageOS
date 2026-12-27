package dev.sysuitweaks.pill;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ReplacementSpan;
import android.widget.TextView;

import java.lang.ref.WeakReference;

import dev.sysuitweaks.anim.Motion;

/** Un reloj cuyos números ruedan: el de antes se va por arriba y el nuevo llega por abajo. */
public final class Roll {
    private static final int TURN_MS = 640;
    private static final float BOUNCE = 0.72f;
    /** Si cambian varios, cada uno sale un poco después que el de su derecha. */
    private static final float LAG = 0.16f;
    /** Lo que recorren, según el tamaño de la letra: poco, que el reloj no tiene más alto que ella. */
    private static final float TRAVEL = 0.5f;
    /** Una frase entera rodando sería un lío. */
    private static final int LONGEST = 12;

    private final class Digit extends ReplacementSpan {
        /** El que había en su sitio; vacío si no había ninguno. */
        final String before;
        final int order;

        Digit(String before, int order) {
            this.before = before;
            this.order = order;
        }

        @Override
        public int getSize(Paint paint, CharSequence text, int start, int end,
                Paint.FontMetricsInt metrics) {
            if (metrics != null) paint.getFontMetricsInt(metrics);
            return Math.round(paint.measureText(text, start, end));
        }

        @Override
        public void draw(Canvas canvas, CharSequence text, int start, int end, float x, int top,
                int y, int bottom, Paint paint) {
            float at = Math.max(0f, turn.get() * (1f + LAG * order) - LAG * order);
            float travel = TRAVEL * paint.getTextSize();
            int alpha = paint.getAlpha();
            // Se cruzan casi transparentes, y lo que se sale del reloj, que se corta, ya no se ve.
            float gone = Math.min(1f, 2f * at);
            if (gone < 1f && !before.isEmpty()) {
                float inset = (paint.measureText(text, start, end) - paint.measureText(before)) / 2f;
                paint.setAlpha(Math.round(alpha * (1f - gone)));
                canvas.drawText(before, x + inset, y - travel * at, paint);
            }
            paint.setAlpha(Math.round(alpha * Math.max(0f, Math.min(1f, 2f * at - 0.7f))));
            canvas.drawText(text, start, end, x, y + travel * (1f - at), paint);
            paint.setAlpha(alpha);
        }
    }

    /** No lo retiene: Android los tira. */
    private final WeakReference<TextView> view;
    private final Glide turn = Glide.fraction(this::redraw);

    public Roll(TextView view) {
        this.view = new WeakReference<>(view);
        turn.set(1f);
    }

    /**
     * Ya pone lo nuevo: rueda desde lo que ponía.
     *
     * @param slowdown 1 para la velocidad real
     */
    public void from(CharSequence before, Motion motion, int slowdown) {
        TextView clock = view.get();
        if (clock == null || !clock.isShown()) return;
        CharSequence now = clock.getText();
        if (TextUtils.isEmpty(before) || TextUtils.equals(before, now)
                || now.length() > LONGEST) return;
        // Los estilos que ya tenga, como el AM/PM más pequeño, se quedan.
        SpannableString text = new SpannableString(now);
        int order = 0;
        for (int back = 1; back <= now.length(); back++) {
            int at = now.length() - back;
            int was = before.length() - back;
            if (was >= 0 && before.charAt(was) == now.charAt(at)) continue;
            text.setSpan(new Digit(was < 0 ? "" : String.valueOf(before.charAt(was)), order++),
                    at, at + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        clock.setText(text);
        turn.set(0f);
        turn.bounceTo(1f, TURN_MS * motion.pace() * slowdown, motion.damping(BOUNCE));
    }

    boolean isMoving() {
        return turn.isMoving();
    }

    private void redraw() {
        TextView clock = view.get();
        if (clock != null) clock.invalidate();
    }
}
