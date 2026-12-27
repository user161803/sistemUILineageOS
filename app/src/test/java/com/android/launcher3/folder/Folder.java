package com.android.launcher3.folder;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;

import com.android.launcher3.Launcher;
import com.android.launcher3.graphics.PathWrapper;
import com.android.launcher3.pageindicators.PageIndicatorDots;
import com.android.launcher3.views.BaseDragLayer;

import java.util.List;

import de.robv.android.xposed.XposedBridge;

/** Imitación: una carpeta abierta, que se destapa desde su icono. */
public class Folder extends LinearLayout {
    public static final int STOCK = Color.GREEN;
    public static final float STOCK_CORNER = 30f;

    public final GradientDrawable mBackground = new GradientDrawable();
    public final FolderPagedView mContent;
    public final EditText mFolderName;
    public final PageIndicatorDots mPageIndicator;
    public final View mLeftArrow;
    public final View mRightArrow;
    public final FolderIcon mFolderIcon;
    public final FolderAnimationSpringBuilderManager springs = new FolderAnimationSpringBuilderManager();
    protected final LauncherDelegate mLauncherDelegate;
    private final BaseDragLayer layer;
    private PathWrapper mClipPath;
    private int width;
    private int height;
    private int x;
    private int y;

    public Folder(Launcher launcher, BaseDragLayer layer, FolderIcon icon) {
        super(launcher);
        this.layer = layer;
        mFolderIcon = icon;
        mLauncherDelegate = new LauncherDelegate(launcher);
        setOrientation(VERTICAL);
        setWillNotDraw(false);
        mBackground.setColor(STOCK);
        mBackground.setCornerRadius(STOCK_CORNER);
        mContent = new FolderPagedView(launcher, this);
        mFolderName = new EditText(launcher);
        mPageIndicator = new PageIndicatorDots(launcher);
        mLeftArrow = new View(launcher);
        mRightArrow = new View(launcher);
        addView(mContent, new LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));
        addView(mFolderName);
    }

    public void place(int x, int y, int width, int height) {
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
    }

    /** Con menos de dos no se abre. */
    public void animateOpen(List<?> items, int page) {
        XposedBridge.call(Folder.class, "animateOpen", this, () -> {
            if (items.size() < 2) return null;
            mContent.bindItems(items.size());
            BaseDragLayer.LayoutParams params = new BaseDragLayer.LayoutParams(width, height);
            params.x = x;
            params.y = y;
            params.custom = true;
            mBackground.setBounds(0, 0, width, height);
            layer.addView(this, params);
            springs.createAnimatorSet(true);
            return null;
        }, items, page);
    }

    public void setClipPath(PathWrapper path) {
        mClipPath = path;
        invalidate();
    }

    public void closeComplete() {
        layer.removeView(this);
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        XposedBridge.call(Folder.class, "dispatchDraw", this, () -> {
            canvas.save();
            if (mClipPath != null) canvas.clipPath(mClipPath.getPath());
            mBackground.draw(canvas);
            super.dispatchDraw(canvas);
            canvas.restore();
            return null;
        }, canvas);
    }
}
