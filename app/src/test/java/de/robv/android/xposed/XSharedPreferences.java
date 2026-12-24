package de.robv.android.xposed;

import android.content.SharedPreferences;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

public final class XSharedPreferences implements SharedPreferences {
    public static final Map<String, Object> VALUES = new HashMap<>();

    public XSharedPreferences(String packageName, String file) {}

    public boolean hasFileChanged() {
        return false;
    }

    public void reload() {}

    @SuppressWarnings("unchecked")
    private static <T> T get(String key, T fallback) {
        return (T) VALUES.getOrDefault(key, fallback);
    }

    @Override public Map<String, ?> getAll() { return VALUES; }
    @Override public String getString(String k, String d) { return get(k, d); }
    @Override public Set<String> getStringSet(String k, Set<String> d) { return get(k, d); }
    @Override public int getInt(String k, int d) { return get(k, d); }
    @Override public long getLong(String k, long d) { return get(k, d); }
    @Override public float getFloat(String k, float d) { return get(k, d); }
    @Override public boolean getBoolean(String k, boolean d) { return get(k, d); }
    @Override public boolean contains(String k) { return VALUES.containsKey(k); }
    @Override public Editor edit() { throw new UnsupportedOperationException(); }
    @Override public void registerOnSharedPreferenceChangeListener(
            OnSharedPreferenceChangeListener l) {}
    @Override public void unregisterOnSharedPreferenceChangeListener(
            OnSharedPreferenceChangeListener l) {}
}
