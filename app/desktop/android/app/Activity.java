package android.app;

import android.content.*;
import java.util.*;

public class Activity extends Context {
  public static final Map<String, SharedPreferences> files = new HashMap<>();

  public SharedPreferences getSharedPreferences(String name, int mode) {
    return files.computeIfAbsent(name, n -> new Memory());
  }

  public boolean hasWindowFocus() {
    return true;
  }

  public void finish() {}

  protected void onStop() {}

  static class Memory implements SharedPreferences, SharedPreferences.Editor {
    final Map<String, Object> values = new HashMap<>();

    public Map<String, ?> getAll() {
      return new HashMap<>(values);
    }

    public String getString(String k, String d) {
      return (String) values.getOrDefault(k, d);
    }

    public int getInt(String k, int d) {
      return (Integer) values.getOrDefault(k, d);
    }

    public long getLong(String k, long d) {
      return (Long) values.getOrDefault(k, d);
    }

    public boolean getBoolean(String k, boolean d) {
      return (Boolean) values.getOrDefault(k, d);
    }

    public float getFloat(String k, float d) {
      return (Float) values.getOrDefault(k, d);
    }

    @SuppressWarnings("unchecked")
    public Set<String> getStringSet(String k, Set<String> d) {
      return (Set<String>) values.getOrDefault(k, d);
    }

    public boolean contains(String k) {
      return values.containsKey(k);
    }

    public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) {}

    public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) {}

    public Editor edit() {
      return this;
    }

    public Editor putString(String k, String v) {
      values.put(k, v);
      return this;
    }

    public Editor putStringSet(String k, Set<String> v) {
      values.put(k, new HashSet<>(v));
      return this;
    }

    public Editor putBoolean(String k, boolean v) {
      values.put(k, v);
      return this;
    }

    public Editor putInt(String k, int v) {
      values.put(k, v);
      return this;
    }

    public Editor putLong(String k, long v) {
      values.put(k, v);
      return this;
    }

    public Editor putFloat(String k, float v) {
      values.put(k, v);
      return this;
    }

    public Editor remove(String k) {
      values.remove(k);
      return this;
    }

    public Editor clear() {
      values.clear();
      return this;
    }

    public boolean commit() {
      return true;
    }

    public void apply() {}
  }
}
