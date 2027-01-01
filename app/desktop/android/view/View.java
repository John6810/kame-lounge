package android.view;

import android.content.Context;

public class View {
  final Context context;
  public CharSequence announcement;

  public View(Context c) {
    context = c;
  }

  public Context getContext() {
    return context;
  }

  public ViewParent getParent() {
    return null;
  }

  public int getWidth() {
    return 1280;
  }

  public int getHeight() {
    return 720;
  }

  public void setFocusable(boolean b) {}

  public void setImportantForAccessibility(int i) {}

  public void invalidate() {}

  public void postInvalidateOnAnimation() {}

  public boolean isShown() {
    return true;
  }

  public boolean hasWindowFocus() {
    return true;
  }

  public boolean postDelayed(Runnable r, long t) {
    return false;
  }

  public boolean post(Runnable r) {
    r.run();
    return true;
  }

  public boolean removeCallbacks(Runnable r) {
    return true;
  }

  public void sendAccessibilityEvent(int type) {}

  public void announceForAccessibility(CharSequence label) {
    announcement = label;
  }
}
