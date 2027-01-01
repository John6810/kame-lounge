package android.view.accessibility;

public class AccessibilityManager {
  public interface AccessibilityStateChangeListener {
    void onAccessibilityStateChanged(boolean enabled);
  }

  public boolean addAccessibilityStateChangeListener(AccessibilityStateChangeListener l) {
    return true;
  }

  public boolean removeAccessibilityStateChangeListener(AccessibilityStateChangeListener l) {
    return true;
  }

  public boolean isEnabled() {
    return true;
  }
}
