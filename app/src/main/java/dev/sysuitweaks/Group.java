package dev.sysuitweaks;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.View;
import android.widget.LinearLayout;

/** Filas que van juntas, como en los Ajustes de Android: cada una con su fondo, y el conjunto redondeado. */
final class Group extends LinearLayout {
    private static final int OUTER_DP = 20;
    private static final int INNER_DP = 4;
    private static final int GAP_DP = 2;

    private final int color;
    private final int ripple;
    private final float density = getResources().getDisplayMetrics().density;

    Group(Context context, int color, int ripple) {
        super(context);
        this.color = color;
        this.ripple = ripple;
        setOrientation(VERTICAL);
    }

    @Override
    public void onViewAdded(View child) {
        super.onViewAdded(child);
        reshape();
    }

    @Override
    public void onViewRemoved(View child) {
        super.onViewRemoved(child);
        reshape();
    }

    private void reshape() {
        int last = getChildCount() - 1;
        for (int i = 0; i <= last; i++) {
            View row = getChildAt(i);
            row.setBackground(shape(i == 0, i == last));
            ((LayoutParams) row.getLayoutParams()).topMargin =
                    i == 0 ? 0 : Math.round(GAP_DP * density);
        }
    }

    private Drawable shape(boolean first, boolean last) {
        float top = (first ? OUTER_DP : INNER_DP) * density;
        float bottom = (last ? OUTER_DP : INNER_DP) * density;
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadii(new float[] {top, top, top, top, bottom, bottom, bottom, bottom});
        return new RippleDrawable(ColorStateList.valueOf(ripple), shape, null);
    }
}
