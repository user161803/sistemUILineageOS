package com.android.quickstep;

import com.android.quickstep.util.TaskViewSimulator;

/** Imitación. */
public class RemoteTargetGluer {
    /** Una app que sigue viva mientras se ven las recientes. */
    public static class RemoteTargetHandle {
        private final TaskViewSimulator mTaskViewSimulator;

        public RemoteTargetHandle(TaskViewSimulator simulator) {
            mTaskViewSimulator = simulator;
        }

        public TaskViewSimulator getTaskViewSimulator() {
            return mTaskViewSimulator;
        }
    }
}
