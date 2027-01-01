package local.kame.cinema;

import java.lang.ref.WeakReference;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;

/** UI-owned reads with a process-wide physical limit, including abandoned providers. */
final class ArtworkReads<T> {
  static final int NORMAL = 3;
  static final long DEADLINE_MS = 9000L;

  static ThreadPoolExecutor readers() {
    return new ThreadPoolExecutor(
        0, NORMAL + 1, 20L, TimeUnit.SECONDS, new SynchronousQueue<>(),
        r -> new Thread(r, "KAME-images"));
  }

  private final Map<String, Job<T>> live = new HashMap<>();
  private final Executor workers, main;
  private final BiConsumer<Runnable, Long> schedule;
  private final Consumer<Runnable> cancel;
  private final BiConsumer<String, T> publish;
  private boolean closed;

  // The provider may ignore interruption. No strong Activity reference on that path.
  private static final class Job<T> extends FutureTask<T> {
    final WeakReference<ArtworkReads<T>> owner;
    final String key;
    final Runnable timeout = this::expired;

    Job(ArtworkReads<T> owner, String key, Callable<T> fetch) {
      super(fetch);
      this.owner = new WeakReference<>(owner);
      this.key = key;
    }

    private void expired() {
      ArtworkReads<T> controller = owner.get();
      if (controller != null) controller.finish(this, true);
    }

    @Override protected void done() {
      ArtworkReads<T> controller = owner.get();
      if (controller != null && !isCancelled())
        controller.main.execute(() -> controller.finish(this, false));
    }
  }

  ArtworkReads(Executor workers, Executor main,
      BiConsumer<Runnable, Long> schedule, Consumer<Runnable> cancel, BiConsumer<String, T> publish) {
    this.workers = workers;
    this.main = main;
    this.schedule = schedule;
    this.cancel = cancel;
    this.publish = publish;
  }

  boolean start(String key, Callable<T> fetch) {
    if (closed || live.containsKey(key)) return false;
    Job<T> job = new Job<>(this, key, fetch);
    live.put(key, job);
    schedule.accept(job.timeout, DEADLINE_MS);
    try {
      workers.execute(job);
      return true;
    } catch (RejectedExecutionException full) {
      live.remove(key);
      cancel.accept(job.timeout);
      return false;
    }
  }

  private void finish(Job<T> job, boolean timeout) {
    if (closed || !live.remove(job.key, job)) return;
    cancel.accept(job.timeout);
    T value = null;
    if (timeout) job.cancel(true);
    else {
      try {
        value = job.get(); // done() has already run; never await a provider on the UI.
      } catch (ExecutionException | CancellationException failed) {
        // A missing image is handled by the normal retry policy.
      } catch (InterruptedException stopped) {
        Thread.currentThread().interrupt();
      }
    }
    publish.accept(job.key, value);
  }

  void close() {
    closed = true;
    for (Job<T> job : live.values()) {
      cancel.accept(job.timeout);
      job.cancel(true);
    }
    live.clear();
  }
}
