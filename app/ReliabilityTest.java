package local.kame.cinema;

import java.util.*;

public final class ReliabilityTest {
  private static final class Timer {
    Runnable task;

    void schedule(Runnable callback) {
      assert task == null;
      task = callback;
    }

    void cancel(Runnable callback) {
      if (task == callback) task = null;
    }

    void fire() {
      Runnable next = task;
      task = null;
      if (next != null) next.run();
    }
  }

  private boolean enabled = true, interactive;
  private int launches;
  private final Timer timer = new Timer();
  private final HomeWake wake =
      new HomeWake(
          () -> enabled, () -> interactive, () -> launches++, timer::schedule, timer::cancel);

  private void wakeSequence() {
    wake.screen(true);
    wake.screen(false);
    assert timer.task == null;
    wake.openHome(); // late Google TV event
    timer.fire();
    assert launches == 0;
    interactive = true;
    wake.screen(true);
    timer.fire();
    assert launches == 1;

    wake.screen(true);
    wake.openHome(); // Google TV before the delay expires
    assert timer.task == null;
    timer.fire();
    assert launches == 2;

    wake.screen(true);
    interactive = false; // power state changed before the broadcast
    timer.fire();
    assert launches == 2;
    interactive = true;
    wake.screen(true);
    enabled = false; // settings changed during the delay
    timer.fire();
    assert launches == 2;
    wake.screen(true);
    assert timer.task == null;
    wake.openHome(); // normal Home remains available
    assert launches == 3;
  }

  private static void artworkSequence() {
    Timer timer = new Timer();
    List<String> reads = new ArrayList<>();
    ArtworkQueue<String> queue =
        new ArtworkQueue<>(1, id -> id, reads::add, timer::schedule, timer::cancel, () -> true);
    Map<String, String> visible = new LinkedHashMap<>();
    visible.put("a", "a");
    visible.put("b", "b");
    queue.display(visible);
    assert reads.isEmpty();
    queue.resume();
    assert reads.equals(Arrays.asList("a"));
    queue.preload(Arrays.asList("c"), visible.keySet());
    queue.pause();
    queue.complete("a");
    assert reads.equals(Arrays.asList("a"));
    assert timer.task == null;
    // A catalog delivered in the background replaces the old row.
    queue.display(Collections.singletonMap("d", "d"));
    queue.preload(Arrays.asList("d", "e", "f"), Collections.singleton("d"));
    assert timer.task == null;
    assert reads.equals(Arrays.asList("a"));
    queue.resume();
    assert reads.equals(Arrays.asList("a", "d"));
    queue.complete("d");
    Runnable stale = timer.task;
    queue.pause();
    assert timer.task == null;
    stale.run();
    assert reads.size() == 2;
    queue.resume();
    timer.fire();
    assert reads.equals(Arrays.asList("a", "d", "e"));
    queue.pause();
    queue.complete("e");
    assert timer.task == null;
    queue.resume();
    timer.fire();
    assert reads.equals(Arrays.asList("a", "d", "e", "f"));
    queue.complete("f");
    assert timer.task == null;
  }

  public static void main(String[] args) {
    if (!ReliabilityTest.class.desiredAssertionStatus()) throw new IllegalStateException("Use -ea");
    new ReliabilityTest().wakeSequence();
    artworkSequence();
    System.out.println("ReliabilityTest OK");
  }
}
