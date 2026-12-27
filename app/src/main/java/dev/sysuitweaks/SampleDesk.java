package dev.sysuitweaks;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/** Un escritorio de mentira, con todos los iconos menos el que se dibuje aparte. */
@SuppressLint("ViewConstructor")
class SampleDesk extends View {
    static final int[] COLORS = {0xFF25D366, 0xFF4285F4, 0xFFEA4335, 0xFFFBBC04, 0xFF8E24AA,
            0xFF00ACC1, 0xFFFF7043, 0xFF5C6BC0, 0xFF43A047};
    static final int COLUMNS = 4;
    private static final int ROWS = 5;
    static final float TOP_DP = 64f;
    private static final float ROW_DP = 72f;
    static final float ICON_DP = 46f;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int apart;

    /** @param apart en qué hueco está el que no dibuja */
    SampleDesk(Context context, int apart) {
        super(context);
        this.apart = apart;
    }

    /** El centro de ese hueco. */
    float x(int place) {
        return dp(14) + (place % COLUMNS + 0.5f) * (getWidth() - 2 * dp(14)) / COLUMNS;
    }

    float y(int place) {
        return dp(TOP_DP) + (place / COLUMNS + 0.5f) * dp(ROW_DP);
    }

    float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        paint.setColor(0x8CFFFFFF);
        for (int i = COLUMNS; i < COLUMNS * ROWS; i++) {
            if (i != apart) canvas.drawCircle(x(i), y(i), dp(ICON_DP) / 2f, paint);
        }
    }
}
