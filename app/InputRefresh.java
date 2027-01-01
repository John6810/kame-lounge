package local.kame.cinema;

import java.util.concurrent.Executor;
import java.util.function.*;

// All state except reading the input snapshot lives on the UI thread.
final class InputRefresh<T> {
  private final Executor worker, main;
  private final Supplier<T> read;
  private final BiConsumer<T, Boolean> publish;
  private final BiConsumer<Runnable, Long> schedule;
  private final Consumer<Runnable> cancel;
  private static final long[] CHECKS_MS = {1500, 4500, 10000, 20000, 35000};
  private final Runnable changed = this::request;
  private final Runnable[] checks = new Runnable[CHECKS_MS.length];
  private volatile int generation;
  private boolean active, busy, pending, settling;

  InputRefresh(
      Executor worker,
      Executor main,
      Supplier<T> read,
      BiConsumer<T, Boolean> publish,
      BiConsumer<Runnable, Long> schedule,
      Consumer<Runnable> cancel) {
    this.worker = worker;
    this.main = main;
    this.read = read;
    this.publish = publish;
    this.schedule = schedule;
    this.cancel = cancel;
  }

  void start() {
    stop();
    active = settling = true;
    final int ticket = generation;
    // Some HDMI-CEC devices become visible after resume without an input callback.
    for (int i = 0; i < checks.length; i++) {
      final boolean last = i == checks.length - 1;
      checks[i] =
          () -> {
            if (generation != ticket || !active) return;
            if (last) settling = false;
            request();
          };
      schedule.accept(checks[i], CHECKS_MS[i]);
    }
    request();
  }

  void changed() {
    if (!active) return;
    cancel.accept(changed);
    schedule.accept(changed, 220L);
  }

  void stop() {
    generation++;
    active = busy = pending = settling = false;
    cancel.accept(changed);
    for (Runnable r : checks) if (r != null) cancel.accept(r);
  }

  private void request() {
    if (!active) return;
    if (busy) {
      pending = true;
      return;
    }
    busy = true;
    final int ticket = generation;
    worker.execute(
        () -> {
          if (ticket != generation) return;
          T snapshot = read.get();
          main.execute(
              () -> {
                if (!active || ticket != generation) return;
                busy = false;
                if (snapshot != null) publish.accept(snapshot, settling);
                if (pending) {
                  pending = false;
                  request();
                }
              });
        });
  }
}
