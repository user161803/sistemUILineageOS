package de.robv.android.xposed.callbacks;

import android.content.pm.ApplicationInfo;

import org.robolectric.RuntimeEnvironment;

public class XC_LoadPackage {
    public static class LoadPackageParam {
        public String packageName;
        public String processName;
        public ClassLoader classLoader;
        public ApplicationInfo appInfo = RuntimeEnvironment.getApplication().getApplicationInfo();
    }
}
