package com.android.systemui.statusbar.notification.row;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.widget.FrameLayout;

import com.android.systemui.statusbar.notification.RoundableState;
import com.android.systemui.statusbar.notification.collection.EntryAdapter;

import java.util.ArrayList;
import java.util.List;

import de.robv.android.xposed.XposedBridge;

/** Imitación: solo lo que usa el módulo. */
public class ExpandableNotificationRow extends ActivatableNotificationView {
    public EntryAdapter mEntryAdapter;
    /** Como NotificationChildrenContainer. */
    public static final class Children extends FrameLayout {
        public static final int USUAL_GAP = 5;

        public final List<Object> mAttachedChildren = new ArrayList<>();
        public final Header mGroupHeader;
        public final Wrapper mGroupHeaderWrapper = new Wrapper();
        public int mDividerHeight = USUAL_GAP;

        Children(Context context) {
            super(context);
            mGroupHeader = new Header(context);
            addView(mGroupHeader, 1000, 170);
        }

        public void updateHeaderForExpansion(boolean expanded) {
            mGroupHeader.setHeaderBackgroundDrawable(expanded ? new ColorDrawable(SOLID) : null);
        }
    }

    /** Como NotificationHeaderView, que es de Android. */
    public static final class Header extends View {
        public Drawable background;

        Header(Context context) {
            super(context);
        }

        public void setHeaderBackgroundDrawable(Drawable background) {
            this.background = background;
            setWillNotDraw(background == null);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (background == null) return;
            background.setBounds(0, 0, getWidth(), getHeight());
            background.draw(canvas);
        }
    }

    /** Como NotificationHeaderViewWrapper. */
    public static final class Wrapper {
        public final RoundableState mRoundableState = new RoundableState(73f);
    }

    public boolean mSensitive;
    public boolean mIsSummaryWithChildren;
    public boolean expanded;
    public boolean pinned;
    public boolean inGroup;
    /** Mientras se abre o se cierra. */
    public boolean changing;
    public boolean mIsBundle;
    public boolean mShowNoBackground;
    public ExpandableNotificationRow mNotificationParent;
    public Children mChildrenContainer;
    public int mActualHeight = 190;

    public ExpandableNotificationRow(Context context, EntryAdapter entry) {
        super(context);
        setClickable(true);
        onFinishInflate();
        initialize(entry);
    }

    private void initialize(EntryAdapter entry) {
        XposedBridge.call(ExpandableNotificationRow.class, "initialize", this, () -> {
            mEntryAdapter = entry;
            return null;
        }, entry);
    }

    @Override
    public void updateBackgroundTint() {
        super.updateBackgroundTint();
        updateBackgroundForGroupState();
    }

    public void updateBackgroundForGroupState() {
        XposedBridge.call(ExpandableNotificationRow.class, "updateBackgroundForGroupState", this,
                () -> {
            decide();
            return null;
        });
    }

    /** Con las de dentro se llama a sí misma, y compilada esa llamada no pasa por los ganchos. */
    private void decide() {
        if (mIsSummaryWithChildren && mChildrenContainer != null) {
            mShowNoBackground = expanded && !changing;
            mChildrenContainer.updateHeaderForExpansion(mShowNoBackground);
            for (Object child : mChildrenContainer.mAttachedChildren) {
                if (child instanceof ExpandableNotificationRow row) row.decide();
            }
        } else {
            mShowNoBackground = mNotificationParent != null
                    && !mNotificationParent.mShowNoBackground;
        }
        mBackgroundNormal.setVisibility(mShowNoBackground ? INVISIBLE : VISIBLE);
    }

    /** Mete esas en esta, que pasa a ser la del grupo. */
    public void group(ExpandableNotificationRow... inside) {
        mChildrenContainer = new Children(getContext());
        addView(mChildrenContainer);
        mIsSummaryWithChildren = true;
        for (ExpandableNotificationRow child : inside) {
            mChildrenContainer.mAttachedChildren.add(child);
            mChildrenContainer.addView(child, 1000, 190);
            child.mNotificationParent = this;
            child.inGroup = true;
        }
        updateBackgroundForGroupState();
    }

    public void open(boolean open, boolean changing) {
        expanded = open;
        this.changing = changing;
        updateBackgroundForGroupState();
    }

    public void setIsChildInGroup(boolean child) {
        inGroup = child;
        updateBackgroundForGroupState();
    }

    public void setOnKeyguard(boolean keyguard) {
        mOnKeyguard = keyguard;
        updateBackgroundTint();
    }

    public boolean isChildInGroup() {
        return inGroup;
    }

    public boolean isSummaryWithChildren() {
        return mIsSummaryWithChildren;
    }

    public boolean isGroupExpanded() {
        return expanded;
    }

    public boolean isPinned() {
        return pinned;
    }
}
