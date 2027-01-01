package local.kame.cinema;

import java.util.function.*;

// All events and the delayed callback run on the main thread.
final class HomeWake {
  private final BooleanSupplier enabled, interactive;
  private final Runnable launch;
  private final Consumer<Runnable> schedule, cancel;
  private final Runnable wake = this::onWake;
  private boolean pending;

  HomeWake(
      BooleanSupplier enabled,
      BooleanSupplier interactive,
      Runnable launch,
      Consumer<Runnable> schedule,
      Consumer<Runnable> cancel) {
    this.enabled = enabled;
    this.interactive = interactive;
    this.launch = launch;
    this.schedule = schedule;
    this.cancel = cancel;
  }

  void screen(boolean on) {
    cancelWake();
    if (on && enabled.getAsBoolean()) {
      pending = true;
      schedule.accept(wake);
    }
  }

  void cancelWake() {
    pending = false;
    cancel.accept(wake);
  }

  private void onWake() {
    if (!pending) return;
    pending = false;
    if (enabled.getAsBoolean()) openHome();
  }

  void openHome() {
    if (!interactive.getAsBoolean()) return;
    cancelWake();
    launch.run();
  }
}
