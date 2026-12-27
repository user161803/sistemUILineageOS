package com.android.quickstep.util;

import android.graphics.Matrix;
import android.graphics.Rect;

/** Imitación: dónde se dibuja la app de verdad, que tiene que coincidir con su tarjeta. */
public class TaskViewSimulator {
    private final Rect mFullTaskSize = new Rect();
    private Matrix mTaskRectTransform;

    public TaskViewSimulator(Rect task) {
        mFullTaskSize.set(task);
    }

    public void setTaskRectTransform(Matrix matrix) {
        mTaskRectTransform = matrix;
        if (matrix != null) matrix.invert(new Matrix());
    }

    public boolean isPlain() {
        return mTaskRectTransform == null;
    }

    /** Las cuatro esquinas, en el orden en que las calcula el de verdad. */
    public float[] corners(float scroll) {
        Matrix matrix = new Matrix();
        matrix.postTranslate(mFullTaskSize.left, mFullTaskSize.top);
        if (mTaskRectTransform != null) matrix.postConcat(mTaskRectTransform);
        matrix.postTranslate(scroll, 0f);
        float width = mFullTaskSize.width();
        float height = mFullTaskSize.height();
        float[] all = {0f, 0f, width, 0f, width, height, 0f, height};
        matrix.mapPoints(all);
        return all;
    }
}
