package com.android.launcher3.graphics;

import android.graphics.Path;
import android.graphics.RectF;

/** Imitación: una forma, y si es un rectángulo redondeado, cuál. */
public class PathWrapper {
    private final Path path = new Path();
    private final RectF bounds = new RectF();
    private float cornerRadius;

    public Path getPath() {
        return path;
    }

    public void set(float left, float top, float right, float bottom, float corner) {
        path.rewind();
        bounds.set(left, top, right, bottom);
        cornerRadius = corner;
        path.addRoundRect(bounds, corner, corner, Path.Direction.CW);
    }

    /** Una que no lo es. */
    public void setStrange(Path other) {
        path.set(other);
        path.computeBounds(bounds, true);
        cornerRadius = 0f;
    }
}
