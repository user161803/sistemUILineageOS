package com.android.systemui.statusbar.notification.collection.coordinator;

import com.android.systemui.statusbar.notification.collection.NotificationEntry;
import com.android.systemui.statusbar.notification.headsup.HeadsUpManagerImpl;

import java.util.ArrayList;
import java.util.List;

import de.robv.android.xposed.XposedBridge;

/** Imitación: solo lo que usa el módulo. */
public final class HeadsUpCoordinator {
    public final HeadsUpManagerImpl mHeadsUpManager = new HeadsUpManagerImpl();
    /** Los avisos que acaba enseñando Android. */
    public final List<NotificationEntry> shown = new ArrayList<>();

    public static final class PostedEntry {
        final NotificationEntry entry;
        final boolean isFromUserAction;

        public PostedEntry(NotificationEntry entry, boolean isFromUserAction) {
            this.entry = entry;
            this.isFromUserAction = isFromUserAction;
        }
    }

    public void bindForAsyncHeadsUp(PostedEntry posted) {
        XposedBridge.call(HeadsUpCoordinator.class, "bindForAsyncHeadsUp", this, () -> {
            shown.add(posted.entry);
            return null;
        }, posted);
    }
}
