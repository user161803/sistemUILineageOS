package com.android.launcher3.folder;

import com.android.launcher3.Launcher;

/** Imitación. */
public class LauncherDelegate {
    private final Launcher launcher;

    public LauncherDelegate(Launcher launcher) {
        this.launcher = launcher;
    }

    public Launcher getLauncher() {
        return launcher;
    }
}
