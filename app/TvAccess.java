package local.kame.cinema;

import android.graphics.Rect;
import android.os.Bundle;
import android.view.*;
import android.view.accessibility.*;
import java.util.*;

final class TvAccess extends AccessibilityNodeProvider {
  final View host;
  final AccessibilityManager manager;

  static class Target {
    String label;
    Rect rect;
    Runnable click;

    Target(String s, Rect r, Runnable a) {
      label = s;
      rect = r;
      click = a;
    }
  }

  final Map<Integer, Target> targets = new LinkedHashMap<>();
  int focused = -1, cursor = -1, last = -1;
  String lastLabel = "";
  final SourceLabel sourceChanges = new SourceLabel();
  String currentSource;
  String search, lastSearch;
  private final Runnable speakSearch = this::announceSearch;
  boolean active;

  AccessibilityManager.AccessibilityStateChangeListener listener;

  void release() {
    host.removeCallbacks(speakSearch);
    manager.removeAccessibilityStateChangeListener(listener);
  }

  TvAccess(View view) {
    host = view;
    manager = view.getContext().getSystemService(AccessibilityManager.class);
    host.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
    listener = enabled -> host.invalidate();
    manager.addAccessibilityStateChangeListener(listener);
  }

  void begin() {
    active = manager.isEnabled();
    currentSource = null;
    search = null;
    targets.clear();
    cursor = -1;
  }

  void add(int id, String label, int x, int y, int w, int h, boolean selected, Runnable run) {
    if (!active) return;
    int W = host.getWidth(), H = host.getHeight();
    Rect r =
        new Rect(
            x * W / 1280,
            y * H / 720,
            (x + w) * W / 1280,
            Math.min(y >= 663 ? 720 : 663, y + h) * H / 720);
    if (r.isEmpty()) return;
    Runnable click = run;
    if (run != null && host.getContext() instanceof Home) {
      Home home = (Home) host.getContext();
      click = () -> {
        home.pendingHome = false;
        run.run();
      };
    }
    targets.put(id, new Target(label, r, click));
    if (selected) cursor = id;
  }

  void addSource(int id, String label, int x, int y, int w, int h, boolean selected, Runnable run) {
    add(id, "Source suivante. " + label, x, y, w, h, selected, run);
    if (targets.containsKey(id)) currentSource = label;
  }

  void searchStatus(String label) {
    search = label;
    add(249, label, 450, 15, 795, 46, false, null);
  }

  private void announceSearch() {
    if (active
        && search != null
        && search.equals(lastSearch)
        && host.isShown()
        && host.hasWindowFocus()) {
      host.sendAccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED);
      host.announceForAccessibility(search);
    }
  }

  void end() {
    if (!Objects.equals(search, lastSearch)) {
      host.removeCallbacks(speakSearch);
      lastSearch = search;
      if (search != null && !host.postDelayed(speakSearch, 450)) announceSearch();
    }
    boolean changedSource = sourceChanges.changed(currentSource);
    if (!active) return;
    if (!targets.containsKey(focused)) focused = -1;
    Target t = targets.get(cursor);
    boolean changedCursor = t != null && (cursor != last || !lastLabel.equals(t.label));
    if (changedCursor) {
      last = cursor;
      lastLabel = t.label;
    }
    if (changedSource) {
      announceSource();
    } else if (changedCursor) {
      int id = cursor;
      host.post(
          () -> {
            if (cursor == id) {
              host.sendAccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED);
              emit(id, AccessibilityEvent.TYPE_VIEW_FOCUSED);
            }
          });
    }
  }

  private void announceSource() {
    String label = currentSource;
    host.post(
        () -> {
          if (label.equals(currentSource) && host.isShown() && host.hasWindowFocus()) {
            host.sendAccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED);
            host.announceForAccessibility(label);
          }
        });
  }

  void emit(int id, int type) {
    Target t = targets.get(id);
    if (t == null || host.getParent() == null) return;
    AccessibilityEvent e = AccessibilityEvent.obtain(type);
    e.setPackageName(host.getContext().getPackageName());
    e.setClassName(t.click == null ? "android.widget.TextView" : "android.widget.Button");
    e.setSource(host, id);
    e.setEnabled(true);
    e.setContentDescription(t.label);
    host.getParent().requestSendAccessibilityEvent(host, e);
  }

  public AccessibilityNodeInfo createAccessibilityNodeInfo(int id) {
    if (id == HOST_VIEW_ID) {
      AccessibilityNodeInfo n = AccessibilityNodeInfo.obtain(host);
      host.onInitializeAccessibilityNodeInfo(n);
      n.setClassName("android.view.ViewGroup");
      for (int k : targets.keySet()) n.addChild(host, k);
      return n;
    }
    Target t = targets.get(id);
    if (t == null) return null;
    AccessibilityNodeInfo n = AccessibilityNodeInfo.obtain();
    n.setSource(host, id);
    n.setParent(host);
    n.setPackageName(host.getContext().getPackageName());
    n.setClassName(t.click == null ? "android.widget.TextView" : "android.widget.Button");
    n.setContentDescription(t.label);
    n.setVisibleToUser(host.isShown());
    n.setEnabled(true);
    n.setClickable(t.click != null);
    n.setFocusable(true);
    n.setFocused(cursor == id);
    n.setAccessibilityFocused(focused == id);
    n.setBoundsInParent(t.rect);
    int[] offset = new int[2];
    host.getLocationOnScreen(offset);
    Rect screen = new Rect(t.rect);
    screen.offset(offset[0], offset[1]);
    n.setBoundsInScreen(screen);
    if (t.click != null) n.addAction(AccessibilityNodeInfo.ACTION_CLICK);
    n.addAction(
        id == focused
            ? AccessibilityNodeInfo.ACTION_CLEAR_ACCESSIBILITY_FOCUS
            : AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS);
    return n;
  }

  public AccessibilityNodeInfo findFocus(int type) {
    int id = type == AccessibilityNodeInfo.FOCUS_ACCESSIBILITY ? focused : cursor;
    return id < 0 ? null : createAccessibilityNodeInfo(id);
  }

  public boolean performAction(int id, int action, Bundle args) {
    if (id == HOST_VIEW_ID) return host.performAccessibilityAction(action, args);
    Target t = targets.get(id);
    if (t == null) return false;
    if (action == AccessibilityNodeInfo.ACTION_CLICK && t.click != null) {
      t.click.run();
      return true;
    }
    if (action == AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS) {
      if (focused >= 0) emit(focused, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUS_CLEARED);
      focused = id;
      emit(id, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED);
      host.invalidate();
      return true;
    }
    if (action == AccessibilityNodeInfo.ACTION_CLEAR_ACCESSIBILITY_FOCUS && focused == id) {
      focused = -1;
      emit(id, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUS_CLEARED);
      host.invalidate();
      return true;
    }
    return false;
  }
}
