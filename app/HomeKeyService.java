package local.kame.cinema;

import android.accessibilityservice.AccessibilityService;
import android.content.*;
import android.os.*;
import android.view.accessibility.AccessibilityEvent;

public final class HomeKeyService extends AccessibilityService {
  private static final String GOOGLE = "com.google.android.apps.tv.launcherx";

  static final String WAKE = "homeOnWake";
  private final Handler main = new Handler(Looper.getMainLooper());
  private boolean listening;

  private boolean enabled() {
    return getSharedPreferences("kame", MODE_PRIVATE).getBoolean(WAKE, false);
  }

  private final HomeWake wake =
      new HomeWake(
          this::enabled,
          () -> getSystemService(PowerManager.class).isInteractive(),
          () -> launchHome(false),
          () -> launchHome(true),
          SystemClock::uptimeMillis,
          task -> main.postDelayed(task, 650),
          main::removeCallbacks);
  private final BroadcastReceiver display =
      new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
          wake.screen(Intent.ACTION_SCREEN_ON.equals(intent.getAction()));
        }
      };

  @Override
  protected void onServiceConnected() {
    super.onServiceConnected();
    if (listening) return;
    IntentFilter filter = new IntentFilter(Intent.ACTION_SCREEN_ON);
    filter.addAction(Intent.ACTION_SCREEN_OFF);
    if (Build.VERSION.SDK_INT >= 33)
      registerReceiver(display, filter, Context.RECEIVER_NOT_EXPORTED);
    else registerReceiver(display, filter);
    listening = true;
  }

  @Override
  public void onDestroy() {
    wake.cancelWake();
    if (listening) unregisterReceiver(display);
    super.onDestroy();
  }

  @Override
  public void onAccessibilityEvent(AccessibilityEvent event) {
    if (event.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        || !GOOGLE.equals(String.valueOf(event.getPackageName()))
        || !(GOOGLE + ".home.HomeActivity").equals(String.valueOf(event.getClassName()))) return;
    wake.openHome(event.getEventTime());
  }

  private boolean launchHome(boolean wake) {
    HomeStatus.Attempt attempt = HomeStatus.begin(this, wake);
    try {
      startActivity(
          new Intent(this, Home.class)
              .setAction(Intent.ACTION_MAIN)
              .addCategory(Intent.CATEGORY_HOME)
              .putExtra(HomeStatus.EXTRA, attempt.token)
              .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP));
      return true;
    } catch (RuntimeException unavailable) {
      attempt.finish(false);
      // Keep Google TV usable while the activity is unavailable.
      return false;
    }
  }

  @Override
  public void onInterrupt() {}
}
