package de.robv.android.xposed;

import java.util.HashMap;
import java.util.Map;

public abstract class XC_MethodHook {
    protected void beforeHookedMethod(MethodHookParam param) throws Throwable {}

    protected void afterHookedMethod(MethodHookParam param) throws Throwable {}

    public static class Unhook {}

    public static class MethodHookParam {
        public Object thisObject;
        public Object[] args;
        Object result;
        boolean returnEarly;
        private final Map<String, Object> extras = new HashMap<>();

        public Throwable getThrowable() {
            return null;
        }

        public Object getResult() {
            return result;
        }

        public void setResult(Object value) {
            result = value;
            returnEarly = true;
        }

        public Object getObjectExtra(String key) {
            return extras.get(key);
        }

        public void setObjectExtra(String key, Object value) {
            extras.put(key, value);
        }
    }
}
