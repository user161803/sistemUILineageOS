package dev.sysuitweaks.pill;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;

/** Un altavoz que echa más ondas cuanto más alto está, y una cruz si está callado. */
final class Speaker {
    private static final float BOX = 24f;

    private final Path cone = new Path();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    Speaker() {
        cone.moveTo(3f, 9.2f);
        cone.lineTo(6.8f, 9.2f);
        cone.lineTo(11.8f, 4.6f);
        cone.lineTo(11.8f, 19.4f);
        cone.lineTo(6.8f, 14.8f);
        cone.lineTo(3f, 14.8f);
        cone.close();
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStrokeWidth(2f);
    }

    /** @param level 0..1 */
    void draw(Canvas canvas, float size, float level, int color) {
        canvas.save();
        canvas.scale(size / BOX, size / BOX);
        paint.setColor(color);
        // Con el trazo, las esquinas quedan redondas.
        paint.setStyle(Paint.Style.FILL_AND_STROKE);
        paint.setStrokeWidth(1.2f);
        canvas.drawPath(cone, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2f);
        // Lo poco que hay justo encima de cero ya cuenta como sonido.
        float sounds = Math.min(1f, level / 0.04f);
        int alpha = Color.alpha(color);
        paint.setAlpha(Math.round(alpha * sounds));
        canvas.drawArc(9.6f, 7.8f, 18f, 16.2f, -50f, 100f, false, paint);
        paint.setAlpha(Math.round(alpha * Math.max(0f, Math.min(1f, (level - 0.5f) / 0.02f))));
        canvas.drawArc(6.4f, 4f, 22.4f, 20f, -48f, 96f, false, paint);
        paint.setAlpha(Math.round(alpha * (1f - sounds)));
        canvas.drawLine(16f, 9.4f, 21.2f, 14.6f, paint);
        canvas.drawLine(21.2f, 9.4f, 16f, 14.6f, paint);
        canvas.restore();
    }
}
