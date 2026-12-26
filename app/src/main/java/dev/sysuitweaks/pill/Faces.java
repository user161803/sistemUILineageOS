package dev.sysuitweaks.pill;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Shader;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;

/** La foto de quien escribe, en un círculo y con el icono de su app en la esquina. */
public final class Faces {
    private static final int SIZE_DP = 46;
    private static final int BADGE_DP = 19;
    private static final int GAP_DP = 2;

    private Faces() {}

    public static Drawable of(Context context, Drawable photo, Drawable badge) {
        float density = context.getResources().getDisplayMetrics().density;
        int size = Math.round(SIZE_DP * density);
        Bitmap square = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        // Si no es cuadrada, se recorta en vez de aplastarse.
        int w = Math.max(1, photo.getIntrinsicWidth());
        int h = Math.max(1, photo.getIntrinsicHeight());
        float scale = (float) size / Math.min(w, h);
        int x = Math.round((size - w * scale) / 2f);
        int y = Math.round((size - h * scale) / 2f);
        photo.setBounds(x, y, size - x, size - y);
        photo.draw(new Canvas(square));

        Bitmap face = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(face);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setShader(new BitmapShader(square, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
        canvas.drawCircle(size / 2f, size / 2f, size / 2f, paint);
        if (badge != null) {
            paint.setShader(null);
            paint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR));
            float half = BADGE_DP * density / 2f;
            canvas.drawCircle(size - half, size - half, half + GAP_DP * density, paint);
            badge.setBounds(Math.round(size - 2f * half), Math.round(size - 2f * half), size, size);
            badge.draw(canvas);
        }
        return new BitmapDrawable(context.getResources(), face);
    }
}
