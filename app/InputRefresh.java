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
  private final Runnable retry = this::request;
  private Runnable deadline;
  private final Runnable[] checks = new Runnable[CHECKS_MS.length];
  private volatile int generation;
  private boolean active, busy, pending, settling, retried;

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
            if (last) {
              settling = false;
              // A stuck binder call may never deliver even a null snapshot. Abandon
              // this generation but continue accepting input callbacks and manual retries.
              deadline =
                  () -> {
                    if (!active || ticket != generation || deadline == null) return;
                    deadline = null;
                    generation++;
                    busy = pending = retried = false;
                    cancel.accept(retry);
                    publish.accept(null, false);
                  };
              schedule.accept(deadline, 8000L);
            }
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
    active = busy = pending = settling = retried = false;
    cancel.accept(changed);
    cancel.accept(retry);
    clearDeadline();
    for (Runnable r : checks) if (r != null) cancel.accept(r);
  }

  private void clearDeadline() {
    if (deadline != null) cancel.accept(deadline);
    deadline = null;
  }

  private void request() {
    if (!active) return;
    if (busy) {
      pending = true;
      return;
    }
    busy = true;
    final int ticket = generation;
    // A snapshot requested before the final deadline can still arrive after it.
    final boolean provisional = settling;
    worker.execute(
        () -> {
          if (ticket != generation) return;
          T snapshot = read.get();
          main.execute(
              () -> {
                if (!active || ticket != generation) return;
                busy = false;
                if (snapshot != null) {
                  if (!provisional) clearDeadline();
                  cancel.accept(retry);
                  retried = false;
                  publish.accept(snapshot, provisional);
                } else if (!provisional) {
                  // A failed read is not an empty input list. Give the service one more
                  // chance, then expose an explicit retry instead of an endless spinner.
                  cancel.accept(retry);
                  if (retried) {
                    retried = false;
                    clearDeadline();
                    publish.accept(null, false);
                  } else {
                    retried = true;
                    schedule.accept(retry, 2000L);
                  }
                }
                if (pending) {
                  pending = false;
                  request();
                }
              });
        });
  }
}
