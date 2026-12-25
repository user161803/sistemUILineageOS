package com.android.systemui.statusbar.notification.row;

import android.content.Context;
import android.widget.FrameLayout;

import com.android.systemui.statusbar.notification.collection.EntryAdapter;

import java.util.ArrayList;
import java.util.List;

/** Imitación: solo lo que usa el módulo. */
public class ExpandableNotificationRow extends FrameLayout {
    public final EntryAdapter mEntryAdapter;
    /** Como NotificationChildrenContainer. */
    public static final class Children {
        public final List<Object> mAttachedChildren = new ArrayList<>();
    }

    public boolean mSensitive;
    public boolean mIsSummaryWithChildren;
    public final Children mChildrenContainer = new Children();
    public int mActualHeight = 190;

    public ExpandableNotificationRow(Context context, EntryAdapter entry) {
        super(context);
        mEntryAdapter = entry;
    }
}
