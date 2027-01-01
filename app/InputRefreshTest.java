package local.kame.cinema;

import java.util.*;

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
    assert tasks.size() == 5;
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

  public static void main(String[] args) {
    new InputRefreshTest().run();
    System.out.println("InputRefreshTest OK (late CEC, bursts, fallback, stop and stale results)");
  }
}
