package local.kame.cinema;

import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

public final class InputRefreshTest {
  final Queue<Runnable> worker = new ArrayDeque<>(), ui = new ArrayDeque<>();
  final Map<Runnable, Long> tasks = new LinkedHashMap<>();
  final List<String> accepted = new ArrayList<>();
  String state = "HDMI 3";
  final InputRefresh<String> refresh =
      new InputRefresh<>(
          worker::add,
          ui::add,
          () -> state,
          (snapshot, settling) -> accepted.add(snapshot + "/" + settling),
          tasks::put,
          tasks::remove);

  void fire(long time) {
    Runnable task =
        tasks.entrySet().stream().filter(e -> e.getValue() == time).findFirst().get().getKey();
    tasks.remove(task);
    task.run();
  }

  void read() {
    worker.remove().run();
    ui.remove().run();
  }

  void run() {
    refresh.start();
    assert tasks.size() == 6 && tasks.containsValue(8000L);
    read();
    for (int i = 0; i < 20; i++) refresh.changed();
    assert tasks.size() == 6;
    fire(220);
    refresh.changed();
    fire(220);
    assert worker.size() == 1;
    state = "PS5";
    read();
    assert worker.size() == 1;
    read();
    assert accepted.equals(Arrays.asList("HDMI 3/true", "PS5/true", "PS5/true"));
    state = null;
    fire(1500);
    read();
    assert accepted.size() == 3;
    state = "PS5 en veille";
    fire(4500);
    read();
    assert accepted.get(3).equals("PS5 en veille/true");
    fire(10000);
    worker.remove().run();
    refresh.stop();
    refresh.changed();
    assert tasks.isEmpty() && worker.isEmpty();
    refresh.start();
    ui.remove().run();
    assert accepted.size() == 4;
    read();
    for (long time : new long[] {1500, 4500, 10000, 20000, 35000}) {
      fire(time);
      read();
    }
    assert accepted.get(accepted.size() - 1).equals("PS5 en veille/false");
    assert tasks.isEmpty() && worker.isEmpty();
    refresh.changed();
    fire(220);
    state = "HDMI 4";
    read();
    assert accepted.get(accepted.size() - 1).equals("HDMI 4/false");
    refresh.stop();
  }

  void exhausted() {
    refresh.start();
    read();
    for (long time : new long[] {1500, 4500, 10000}) {
      fire(time);
      read();
    }
    // The 20 s read completes after the final check has already been requested.
    fire(20000);
    fire(35000);
    read();
    assert accepted.get(4).equals("HDMI 3/true");
    state = null;
    read();
    assert accepted.size() == 5 && tasks.size() == 2;
    fire(2000);
    read();
    assert accepted.get(5).equals("null/false") && tasks.isEmpty() && worker.isEmpty();
    refresh.changed();
    fire(220);
    state = "PS5";
    read();
    assert accepted.get(6).equals("PS5/false");
    refresh.changed();
    fire(220);
    state = null;
    read();
    assert tasks.size() == 1;
    refresh.stop();
    assert tasks.isEmpty();
  }

  void stalledService() {
    refresh.start();
    read();
    for (long time : new long[] {1500, 4500, 10000, 20000}) {
      fire(time);
      read();
    }
    accepted.clear();
    fire(35000);
    worker.remove().run(); // Hold back delivery of the response.
    fire(8000);
    assert accepted.equals(Collections.singletonList("null/false")) && tasks.isEmpty();
    ui.remove().run();
    assert accepted.size() == 1; // No stale result can re-enable a shortcut.
    state = "Console";
    refresh.changed();
    fire(220);
    read();
    assert accepted.get(1).equals("Console/false");

    // A hotplug after discovery also needs a deadline. An old answer already in
    // the UI queue must not be published once a removal has invalidated it.
    refresh.changed();
    fire(220);
    worker.remove().run();
    assert refresh.removed();
    ui.remove().run();
    assert accepted.size() == 2 && tasks.size() == 1;
    fire(220);
    worker.remove().run();
    fire(8000);
    ui.remove().run();
    assert accepted.get(2).equals("null/false") && tasks.isEmpty();
    refresh.changed();
    fire(220);
    state = "Autre entrée";
    read();
    assert accepted.get(3).equals("Autre entrée/false") && tasks.isEmpty();
    refresh.stop();
    assert !refresh.removed() && tasks.isEmpty();
  }

  void blockedReader(boolean manualRetry) throws Exception {
    ThreadPoolExecutor readers = InputRefresh.readers();
    BlockingQueue<Runnable> main = new LinkedBlockingQueue<>();
    CountDownLatch blocked = new CountDownLatch(1), release = new CountDownLatch(1);
    AtomicInteger reads = new AtomicInteger();
    InputRefresh<String> inputs =
        new InputRefresh<>(
            readers,
            main::add,
            () -> {
              if (reads.incrementAndGet() != 1) return "PS5";
              blocked.countDown();
              try {
                release.await();
              } catch (InterruptedException stopped) {
                return null;
              }
              return "image périmée";
            },
            (snapshot, settling) -> accepted.add(snapshot),
            tasks::put,
            tasks::remove);
    try {
      inputs.start();
      assert blocked.await(3, TimeUnit.SECONDS);
      if (manualRetry) inputs.start();
      else {
        fire(1500);
        fire(4500);
        fire(8000);
      }
      Runnable next = main.poll(3, TimeUnit.SECONDS);
      assert next != null;
      next.run();
      assert reads.get() == 2 && accepted.equals(Collections.singletonList("PS5"));
      release.countDown();
      readers.shutdown();
      assert readers.awaitTermination(3, TimeUnit.SECONDS);
      assert main.isEmpty() && readers.getLargestPoolSize() == 2;
    } finally {
      inputs.stop();
      release.countDown();
      readers.shutdownNow();
    }
  }

  void hotplugDuringLastCheck() {
    refresh.start();
    read();
    for (long time : new long[] {1500, 4500, 10000, 20000}) {
      fire(time);
      read();
    }
    fire(35000);
    worker.remove().run();
    refresh.changed();
    fire(220);
    fire(8000);
    assert accepted.get(5).equals("null/false") && worker.size() == 1;
    ui.remove().run(); // Discard the late answer, keep the separate hotplug read.
    state = "Nouvelle console";
    read();
    assert accepted.get(6).equals("Nouvelle console/false") && tasks.isEmpty();
    refresh.stop();
  }

  void saturatedReaders() throws Exception {
    ThreadPoolExecutor readers = InputRefresh.readers();
    CountDownLatch blocked = new CountDownLatch(2), release = new CountDownLatch(1);
    try {
      for (int i = 0; i < 2; i++)
        readers.execute(
            () -> {
              blocked.countDown();
              try {
                release.await();
              } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
              }
            });
      assert blocked.await(3, TimeUnit.SECONDS);
      InputRefresh<String> inputs =
          new InputRefresh<>(
              readers,
              ui::add,
              () -> {
                throw new AssertionError("Unexpected third reader");
              },
              (snapshot, settling) -> accepted.add(snapshot),
              tasks::put,
              tasks::remove);
      for (int i = 0; i < 20; i++) inputs.start();
      for (long time : new long[] {1500, 4500, 10000, 20000, 35000, 2000}) fire(time);
      assert tasks.isEmpty() && accepted.equals(Collections.singletonList(null));
      assert readers.getLargestPoolSize() == 2 && readers.getQueue().isEmpty();
      inputs.stop();
    } finally {
      release.countDown();
      readers.shutdownNow();
    }
  }

  public static void main(String[] args) throws Exception {
    if (!InputRefreshTest.class.desiredAssertionStatus())
      throw new IllegalStateException("Use -ea");
    new InputRefreshTest().run();
    new InputRefreshTest().exhausted();
    new InputRefreshTest().stalledService();
    new InputRefreshTest().hotplugDuringLastCheck();
    new InputRefreshTest().blockedReader(true);
    new InputRefreshTest().blockedReader(false);
    new InputRefreshTest().saturatedReaders();
    System.out.println(
        "InputRefreshTest OK (late CEC, removal, timeouts, blocked and saturated readers)");
  }
}
