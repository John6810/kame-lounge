package local.kame.cinema;

import java.lang.ref.WeakReference;
import java.util.concurrent.*;
import java.util.function.*;

// All state except reading the input snapshot lives on the UI thread.
final class InputRefresh<T> {
  private final Executor worker, main;
  private final Supplier<T> read;
  private final BiConsumer<T, Boolean> publish;
  private final BiConsumer<Runnable, Long> schedule;
  private final Consumer<Runnable> cancel;
  private static final long[] CHECKS_MS = {1500, 4500, 10000, 20000, 35000};
  private final Runnable changed = this::onChange;
  private final Runnable retry = this::request;
  private Runnable deadline, timeout;
  private final Runnable[] checks = new Runnable[CHECKS_MS.length];
  private int generation;
  private boolean active, scheduled, pending, settling, retried;
  private Read<T> current;

  // Normally one read at a time. If Binder never returns, leave a second slot for
  // recovery. Never queue more work or run a rejected read on the main thread.
  static ThreadPoolExecutor readers() {
    return new ThreadPoolExecutor(
        0, 2, 20L, TimeUnit.SECONDS, new SynchronousQueue<>(), r -> new Thread(r, "KAME-HDMI"));
  }

  // A stuck call may outlive its Activity. Only the application-scoped supplier
  // is held strongly while reading, and a late answer cannot reach a new cycle.
  private static final class Read<T> implements Runnable {
    final WeakReference<InputRefresh<T>> owner;
    final Supplier<T> read;
    final boolean provisional;
    volatile boolean cancelled;

    Read(InputRefresh<T> controller) {
      owner = new WeakReference<>(controller);
      read = controller.read;
      provisional = controller.settling;
    }

    @Override
    public void run() {
      if (cancelled) return;
      T value;
      try {
        value = read.get();
      } catch (RuntimeException unavailable) {
        value = null;
      }
      T answer = value;
      InputRefresh<T> controller = owner.get();
      if (!cancelled && controller != null)
        controller.main.execute(() -> controller.finish(this, answer));
    }
  }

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
              // Bound the final check and its retry together, even if an earlier
              // provisional read has not returned yet.
              deadline =
                  () -> {
                    if (!active || ticket != generation || deadline == null) return;
                    deadline = null;
                    abandon();
                    retried = false;
                    cancel.accept(retry);
                    publish.accept(null, false);
                    drain(); // A hotplug was queued while the last call was stalled.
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
    if (!active || scheduled) return;
    scheduled = true;
    schedule.accept(changed, 220L);
  }

  private void onChange() {
    scheduled = false;
    request();
  }

  // Drop even a completed snapshot waiting on the UI thread if it predates
  // a removal. The observer invalidates the corresponding card synchronously.
  boolean removed() {
    if (!active) return false;
    abandon();
    pending = retried = false;
    cancel.accept(retry);
    changed();
    return true;
  }

  private void abandon() {
    if (current != null) current.cancelled = true;
    current = null;
    if (timeout != null) cancel.accept(timeout);
    timeout = null;
  }

  void stop() {
    generation++;
    active = scheduled = pending = settling = retried = false;
    abandon();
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
    if (current != null) {
      pending = true;
      return;
    }
    cancel.accept(retry);
    Read<T> call = current = new Read<>(this);
    if (deadline == null) {
      timeout =
          () -> {
            if (current != call) return;
            abandon();
            if (!call.provisional) {
              retried = false;
              publish.accept(null, false);
            }
            drain();
          };
      schedule.accept(timeout, 8000L);
    }
    try {
      worker.execute(call);
    } catch (RejectedExecutionException saturated) {
      finish(call, null);
    }
  }

  private void finish(Read<T> call, T snapshot) {
    if (!active || current != call) return;
    abandon();
    if (snapshot != null) {
      if (!call.provisional) clearDeadline();
      retried = false;
      publish.accept(snapshot, call.provisional);
    } else if (!call.provisional) {
      if (retried) {
        retried = false;
        clearDeadline();
        publish.accept(null, false);
      } else {
        retried = true;
        schedule.accept(retry, 2000L);
      }
    }
    drain();
  }

  private void drain() {
    if (pending) {
      pending = false;
      request();
    }
  }
}
