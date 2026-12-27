package com.android.systemui.statusbar.notification.row;

import android.content.Context;

import com.android.systemui.statusbar.notification.collection.EntryAdapter;

import java.util.ArrayList;
import java.util.List;

import de.robv.android.xposed.XposedBridge;

/** Imitación: solo lo que usa el módulo. */
public class ExpandableNotificationRow extends ActivatableNotificationView {
    public EntryAdapter mEntryAdapter;
    /** Como NotificationChildrenContainer. */
    public static final class Children {
        public final List<Object> mAttachedChildren = new ArrayList<>();
    }

    public boolean mSensitive;
    public boolean mIsSummaryWithChildren;
    public boolean expanded;
    public boolean pinned;
    public boolean inGroup;
    public final Children mChildrenContainer = new Children();
    public int mActualHeight = 190;

    public ExpandableNotificationRow(Context context, EntryAdapter entry) {
        super(context);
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
                () -> null);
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
