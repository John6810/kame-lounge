package local.kame.cinema;

import java.util.function.*;

// All events and the delayed callback run on the main thread.
final class HomeWake {
  private final BooleanSupplier enabled, interactive, launch, launchWake;
  private final LongSupplier uptime;
  private final Consumer<Runnable> schedule, cancel;
  private final Runnable wake = this::onWake;
  private boolean pending, waitingForScreenOn, openedBeforeScreenOn;
  private long handledThrough = -1;

  HomeWake(
      BooleanSupplier enabled,
      BooleanSupplier interactive,
      BooleanSupplier launch,
      LongSupplier uptime,
      Consumer<Runnable> schedule,
      Consumer<Runnable> cancel) {
    this(enabled, interactive, launch, launch, uptime, schedule, cancel);
  }

  HomeWake(
      BooleanSupplier enabled,
      BooleanSupplier interactive,
      BooleanSupplier launch,
      BooleanSupplier launchWake,
      LongSupplier uptime,
      Consumer<Runnable> schedule,
      Consumer<Runnable> cancel) {
    this.enabled = enabled;
    this.interactive = interactive;
    this.launch = launch;
    this.launchWake = launchWake;
    this.uptime = uptime;
    this.schedule = schedule;
    this.cancel = cancel;
  }

  void screen(boolean on) {
    cancelWake();
    if (!on) {
      waitingForScreenOn = true;
      openedBeforeScreenOn = false;
      // An old window event must not count as a new launch if the receiver
      // processes it just as the television becomes interactive again.
      handledThrough = uptime.getAsLong();
      return;
    }
    waitingForScreenOn = false;
    if (!openedBeforeScreenOn && enabled.getAsBoolean()) {
      pending = true;
      schedule.accept(wake);
    }
    openedBeforeScreenOn = false;
  }

  void cancelWake() {
    pending = false;
    cancel.accept(wake);
  }

  private void onWake() {
    if (!pending) return;
    pending = false;
    if (enabled.getAsBoolean() && interactive.getAsBoolean()) launchForWake();
  }

  private boolean launchForWake() {
    long started = uptime.getAsLong();
    if (!launchWake.getAsBoolean()) return false;
    handledThrough = started;
    return true;
  }

  void openHome(long eventTime) {
    // Both timestamps use Android uptime. Ignore a queued window event that was
    // already generated at wake-up. Never apply a cooldown to a later Home press.
    if (!interactive.getAsBoolean() || (eventTime > 0 && eventTime <= handledThrough)) return;
    if (pending) {
      if (launchForWake()) cancelWake();
    } else if (waitingForScreenOn && enabled.getAsBoolean()) {
      openedBeforeScreenOn |= launchForWake();
    } else launch.getAsBoolean();
  }
}
