package com.android.launcher3;

import android.app.Activity;
import android.view.View;

import com.android.launcher3.statehandlers.BaseDepthController;

import java.util.List;

/** Imitación. */
public class Launcher extends Activity {
    public final BaseDepthController depth = new BaseDepthController();
    public Workspace workspace;
    public View hotseat;

    public BaseDepthController getDepthController() {
        return depth;
    }

    public List<View> getDepthBlurTargets() {
        return List.of(workspace, hotseat);
    }

    public Workspace getWorkspace() {
        return workspace;
    }
}
