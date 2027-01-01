package local.kame.cinema;

import static local.kame.cinema.RemoteTest.*;
import static local.kame.cinema.SalonTest.*;

import android.content.SharedPreferences;
import java.util.*;
import java.util.concurrent.*;

/** PC-only fixtures. No TV, platform requests, playback or Android system services. */
public final class System25Test {
  private static Home.Item demo(String title, int id, int minutes, long date) {
    Home.Item item = film(title, "Aventure", id, minutes);
    item.date = date;
    return item;
  }

  private static void deliver(long ticket, Home.Item... items) {
    List<Home.Item> raw = Arrays.asList(items), catalog = new ArrayList<>();
    for (List<Home.Item> group : Catalog.groups(raw)) {
      Home.Item m = group.get(0);
      m.sources = group;
      catalog.add(m);
    }
    catalog.sort((a, b) -> Long.compare(b.date, a.date));
    h.publishCatalog(ticket, catalog, h.apps, new Catalog.Index(raw), false);
  }

  private static void returns() throws Exception {
    setup();
    h.global.edit().putString("theme", "ice").putBoolean("cinema", true).apply();
    h.changeProfile(0);
    assert h.landing().equals("resume") && !h.loading;
    Home.Item old = demo("Brume", 3, 10, 100);
    Home.Item fresh = demo("La traversée", 2, 30, 200);
    deliver(h.nextCatalogTicket(), old);
    h.go(2);
    long stale = h.nextCatalogTicket();
    h.onReturnToHome();
    deliver(stale, fresh); // Started before the new Home request.
    assert h.item() == old && h.pendingHome;
    long previous = h.nextCatalogTicket(), newest = h.nextCatalogTicket();
    deliver(previous, fresh);
    assert h.item() == old && h.pendingHome;
    deliver(newest, fresh, old);
    assert h.item() == fresh && h.current().index == 0 && !h.pendingHome;
    deliver(previous, old);
    assert h.item() == fresh;
    draw("retour-actualise-25");

    h.onReturnToHome();
    keys(RIGHT);
    assert h.item() == old && !h.pendingHome;
    deliver(h.nextCatalogTicket(), fresh, old);
    assert h.item() == old;
    h.prefs.edit().putString("landing24", "last").apply();
    h.onReturnToHome();
    deliver(h.nextCatalogTicket(), fresh, old);
    assert h.item() == old;
    h.prefs.edit().putString("landing24", "resume").apply();
    h.onReturnToHome();
    draw(null);
    h.screen.access.targets.get(10001).click.run();
    assert !h.pendingHome && h.item() == old && h.detail;
    keys(BACK);
    deliver(h.nextCatalogTicket(), demo("Brume", 3, 0, 100));
    h.go(2);
    h.onReturnToHome();
    assert !h.current().title.equals("Reprendre");
    deliver(h.nextCatalogTicket(), fresh, old);
    assert h.current().title.equals("Reprendre") && h.item() == fresh;
  }

  private static void receipts() {
    setup();
    SharedPreferences store = h.getSharedPreferences(HomeStatus.FILE, 0);
    HomeStatus.Receipts receiver = new HomeStatus.Receipts();
    assert HomeStatus.lastReturn(h).equals("Aucun essai");
    assert HomeStatus.lastWake(h).equals("Aucun essai");
    HomeStatus.Attempt first = new HomeStatus.Attempt(store, false);
    receiver.receive(first.token);
    HomeStatus.Attempt next = new HomeStatus.Attempt(store, false);
    receiver.confirm();
    assert HomeStatus.lastReturn(h).endsWith("· demandé");
    receiver.receive(next.token + 42);
    receiver.confirm();
    assert HomeStatus.lastReturn(h).endsWith("· demandé");
    receiver.receive(next.token);
    HomeStatus.Attempt wake = new HomeStatus.Attempt(store, true);
    receiver.receive(wake.token);
    receiver.confirm();
    assert HomeStatus.lastReturn(h).endsWith("· confirmé");
    assert HomeStatus.lastWake(h).endsWith("· confirmé");
    HomeStatus.Attempt failed = new HomeStatus.Attempt(store, false);
    failed.finish(false);
    receiver.receive(failed.token);
    receiver.confirm();
    assert HomeStatus.lastReturn(h).endsWith("· échec");
    assert HomeStatus.lastWake(h).endsWith("· confirmé");
    HomeStatus.Attempt late = new HomeStatus.Attempt(store, true);
    receiver.receive(late.token);
    for (int i = 0; i < 100; i++) android.os.SystemClock.advanceFrame();
    receiver.confirm();
    assert HomeStatus.lastWake(h).endsWith("· non confirmé");
    assert store.getAll().size() == 4;
    assert !h.global.contains("home.state") && !h.global.contains("wake.state");

    List<String> calls = new ArrayList<>();
    List<Runnable> timers = new ArrayList<>();
    HomeWake tracker = new HomeWake(() -> true, () -> true,
        () -> calls.add("home"), () -> calls.add("wake"),
        () -> 1000, timers::add, timers::remove);
    tracker.screen(false);
    tracker.screen(true);
    tracker.openHome(1001);
    assert timers.isEmpty();
    tracker.openHome(1500);
    tracker.screen(false);
    tracker.screen(true);
    timers.remove(0).run();
    assert calls.equals(Arrays.asList("wake", "home", "wake"));
  }

  private static void priorities() {
    List<String> reads = new ArrayList<>();
    List<Runnable> timers = new ArrayList<>();
    ArtworkQueue<String> queue = new ArtworkQueue<>(ArtworkReads.NORMAL, x -> x,
        reads::add, timers::add, timers::remove, () -> true);
    queue.resume();
    Map<String,String> visible = new LinkedHashMap<>();
    for (String id : Arrays.asList("A", "B", "C", "D")) visible.put(id, id);
    queue.display(visible, "A");
    assert reads.equals(Arrays.asList("A", "B", "C"));
    queue.display(Collections.singletonMap("D", "D"), "D");
    assert reads.equals(Arrays.asList("A", "B", "C", "D"));
    queue.display(Collections.singletonMap("E", "E"), "E");
    queue.display(Collections.singletonMap("F", "F"), "F");
    assert reads.size() == 4;
    queue.complete("D");
    assert reads.size() == 5 && reads.get(4).equals("F");
    queue.pause();
    queue.complete("F");
    assert reads.size() == 5 && timers.isEmpty();
  }

  private static void deadlines() {
    ArrayDeque<Runnable> ui = new ArrayDeque<>(), work = new ArrayDeque<>();
    List<String> accepted = new ArrayList<>();
    Map<Runnable,Long> timers = new LinkedHashMap<>();
    ArtworkReads<String> reads = new ArtworkReads<>(work::add, ui::add,
        timers::put, timers::remove, (id, value) -> accepted.add(id + "/" + value));
    assert reads.start("A", () -> "old");
    assert !reads.start("A", () -> "duplicate");
    work.remove().run();
    assert timers.values().contains(9000L);
    timers.keySet().iterator().next().run();
    assert accepted.equals(Collections.singletonList("A/null"));
    assert reads.start("A", () -> "new");
    ui.remove().run(); // Discard the late old result, even if the key has been reused.
    work.remove().run();
    ui.remove().run();
    assert accepted.equals(Arrays.asList("A/null", "A/new")) && timers.isEmpty();
    assert reads.start("B", () -> "ignored");
    work.remove().run();
    reads.close();
    ui.remove().run();
    assert accepted.size() == 2 && timers.isEmpty();
    assert !reads.start("C", () -> "late");
  }

  private static void saturation() throws Exception {
    ThreadPoolExecutor pool = ArtworkReads.readers();
    CountDownLatch blocked = new CountDownLatch(3), release = new CountDownLatch(1);
    BlockingQueue<Runnable> ui = new LinkedBlockingQueue<>();
    List<String> accepted = new ArrayList<>();
    Map<Runnable,Long> timers = new LinkedHashMap<>();
    ArtworkReads<String> reads = new ArtworkReads<>(pool, ui::add,
        timers::put, timers::remove, (id, value) -> accepted.add(id + "/" + value));
    try {
      for (String key : Arrays.asList("A", "B", "C"))
        assert reads.start(key, () -> {
          blocked.countDown();
          release.await();
          return "old";
        });
      assert blocked.await(3, TimeUnit.SECONDS);
      assert reads.start("focus", () -> "visible");
      Runnable answer = ui.poll(3, TimeUnit.SECONDS);
      assert answer != null;
      answer.run();
      assert accepted.equals(Collections.singletonList("focus/visible"));
      assert pool.getLargestPoolSize() == 4 && pool.getQueue().isEmpty();
    } finally {
      reads.close();
      release.countDown();
      pool.shutdownNow();
      assert pool.awaitTermination(3, TimeUnit.SECONDS);
      assert timers.isEmpty();
    }

    ArtworkReads<String> full = new ArtworkReads<>(pool, ui::add,
        timers::put, timers::remove, (id, value) -> {throw new AssertionError();});
    assert !full.start("no-slot", () -> "no") && timers.isEmpty();
  }

  public static void main(String[] args) throws Exception {
    if (!System25Test.class.desiredAssertionStatus()) throw new IllegalStateException("Use -ea");
    returns();
    receipts();
    priorities();
    deadlines();
    saturation();
    System.out.println("System25Test OK (retour tardif, sélection manuelle, diagnostic, images)");
  }
}
