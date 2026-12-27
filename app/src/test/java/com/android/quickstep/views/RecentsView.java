package com.android.quickstep.views;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Rect;
import android.view.View;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.widget.Button;
import android.widget.FrameLayout;

import com.android.launcher3.PagedView;
import com.android.quickstep.RemoteTargetGluer;
import com.android.quickstep.orientation.RecentsPagedOrientationHandler;
import com.android.quickstep.util.TaskViewSimulator;

import java.util.HashMap;
import java.util.Map;

import de.robv.android.xposed.XposedBridge;

/** Imitación: unas tarjetas en fila, y al final el botón de cerrarlas. */
public class RecentsView extends PagedView {
    public static final int CARD_WIDTH = 734;
    public static final int CARD_HEIGHT = 1647;
    public static final int STEP = CARD_WIDTH + 42;

    private OverviewActionsView mActionsView;
    private Object mActiveGestureGroupedTaskInfo;
    protected boolean mEnableDrawingLiveTile;
    protected float mTaskModalness;
    private float mAdjacentPageHorizontalOffset;
    protected boolean mDisallowScrollToClearAll;
    private final Button mClearAllButton;
    protected RemoteTargetGluer.RemoteTargetHandle[] mRemoteTargetHandles;
    protected final Rect mInsets = new Rect();
    /** La app de la que se viene. */
    public TaskView running;
    /** Para las pruebas. */
    public boolean broken;
    public boolean splitting;
    public int redrawn;
    public int fitted;
    public int cleared;
    public final Button clearAll;
    private final Map<View, Float> places = new HashMap<>();

    public RecentsView(Context context) {
        super(context);
        setClipChildren(false);
        clearAll = new Button(context);
        clearAll.setText("Clear all");
        clearAll.setBackground(new ColorDrawable(Color.CYAN));
        clearAll.setAlpha(0f);
        mClearAllButton = clearAll;
        addView(clearAll, new LayoutParams(300, 126));
    }

    /**
     * Cuánto las aparta el launcher, como él lo calcula: con la app en el dedo, las demás hasta que no se
     * vean; y para irse al inicio, todas lo mismo, hasta que la de en medio sale por la izquierda.
     */
    public void offset(float part) {
        mAdjacentPageHorizontalOffset = part;
        boolean carried = mActiveGestureGroupedTaskInfo != null;
        for (View view : places.keySet()) {
            if (view == running && carried) continue;
            float edge = (1080 + CARD_WIDTH) / 2f - (carried ? STEP : 0);
            ((TaskView) view).setTaskOffsetTranslationX(-edge * part);
        }
    }

    public void setFullscreenProgress(float progress) {
        for (View view : places.keySet()) ((TaskView) view).setFullscreenProgress(progress);
    }

    public void setDisallowScrollToClearAll(boolean disallow) {
        mDisallowScrollToClearAll = disallow;
    }

    public boolean reachesTheEnd() {
        return !mDisallowScrollToClearAll;
    }

    @Override
    protected int pageStep() {
        return 0;
    }

    /** El dedo lleva la app, o la ha soltado. */
    public void gesture(boolean active) {
        mActiveGestureGroupedTaskInfo = active ? "app" : null;
        mEnableDrawingLiveTile = !active;
    }

    /** La app de la que se viene, dibujada por debajo. */
    public TaskViewSimulator live(TaskView card) {
        running = card;
        TaskViewSimulator simulator = new TaskViewSimulator(new Rect(
                card.getLeft(), card.getTop(), card.getRight(), card.getBottom()));
        mRemoteTargetHandles = new RemoteTargetGluer.RemoteTargetHandle[] {
                new RemoteTargetGluer.RemoteTargetHandle(simulator)};
        mEnableDrawingLiveTile = true;
        return simulator;
    }

    public TaskView getRunningTaskView() {
        return running;
    }

    public RemoteTargetGluer.RemoteTargetHandle[] getRemoteTargetHandles() {
        return mRemoteTargetHandles;
    }

    public void redrawLiveTile() {
        redrawn++;
    }

    public boolean isSplitSelectionActive() {
        return splitting;
    }

    public boolean showAsGrid() {
        if (broken) throw new IllegalStateException("otra versión");
        return false;
    }

    public RecentsPagedOrientationHandler getPagedOrientationHandler() {
        return () -> true;
    }

    public void setInsets(Rect insets) {
        mInsets.set(insets);
        fitted++;
    }

    private void dismissAllTasks(View view) {
        cleared++;
    }

    @Override
    public boolean snapToPage(int page, int duration) {
        ValueAnimator scroll = ValueAnimator.ofInt(getScrollX(),
                Math.round(places.get(getChildAt(page))));
        scroll.addUpdateListener(moving -> setScrollX((int) moving.getAnimatedValue()));
        scroll.setDuration(duration);
        scroll.start();
        return true;
    }

    /** Llega más tarde, cuando el launcher ya está montado. */
    public void init(OverviewActionsView actions) {
        mActionsView = actions;
    }

    /** @param place 0 en medio; las demás, a la izquierda */
    public void add(TaskView card, int place) {
        LayoutParams at = new LayoutParams(CARD_WIDTH, CARD_HEIGHT);
        at.leftMargin = (1080 - CARD_WIDTH) / 2;
        at.topMargin = 280;
        addView(card, at);
        card.place = -place * STEP;
        card.setTranslationX(card.place);
        places.put(card, (float) -place * STEP);
    }

    @Override
    protected void onAttachedToWindow() {
        XposedBridge.call(RecentsView.class, "onAttachedToWindow", this, () -> {
            super.onAttachedToWindow();
            return null;
        });
    }
}
