package local.kame.cinema;

import java.util.*;
import java.util.function.*;

// UI thread only. A stopped activity may still receive a new catalog and completed reads.
final class ArtworkQueue<T> {
  private final int limit;
  private final Function<T, String> key;
  private final Predicate<T> start;
  private final Consumer<Runnable> schedule, cancel;
  private final BooleanSupplier hasRoom;
  private final ArrayDeque<T> waiting = new ArrayDeque<>();
  private final LinkedHashMap<String, T> later = new LinkedHashMap<>();
  private final Set<String> running = new HashSet<>();
  private final Runnable idle = this::prefetch;
  private boolean active;
  private String priority;

  ArtworkQueue(
      int limit,
      Function<T, String> key,
      Predicate<T> start,
      Consumer<Runnable> schedule,
      Consumer<Runnable> cancel,
      BooleanSupplier hasRoom) {
    this.limit = limit;
    this.key = key;
    this.start = start;
    this.schedule = schedule;
    this.cancel = cancel;
    this.hasRoom = hasRoom;
  }

  boolean isActive() {
    return active;
  }

  void pause() {
    active = false;
    cancel.accept(idle);
  }

  void resume() {
    active = true;
    pump();
  }

  void display(Map<String, T> visible) {
    display(visible, null);
  }

  void display(Map<String, T> visible, String selected) {
    waiting.clear();
    priority = selected;
    if (selected != null && visible.containsKey(selected)) waiting.add(visible.get(selected));
    for (Map.Entry<String, T> e : visible.entrySet())
      if (!e.getKey().equals(selected)) waiting.add(e.getValue());
    later.keySet().removeAll(visible.keySet());
    pump();
  }

  void preload(List<T> items, Set<String> visible) {
    later.clear();
    for (T item : items) {
      if (later.size() >= 12) break;
      String id = key.apply(item);
      if (!id.isEmpty() && !visible.contains(id)) later.putIfAbsent(id, item);
    }
    pump();
  }

  void complete(String id) {
    running.remove(id);
    pump();
  }

  private boolean request(T item) {
    String id = key.apply(item);
    if (running.contains(id) || !start.test(item)) return false;
    running.add(id);
    return true;
  }

  private void pump() {
    if (!active) return;
    cancel.accept(idle);
    // Reserve one extra physical slot solely for the selected artwork.
    // Rapid scrolling replaces the waiting row and cannot grow the pool.
    if (running.size() == limit && !waiting.isEmpty()
        && key.apply(waiting.peekFirst()).equals(priority)) request(waiting.removeFirst());
    while (running.size() < limit && !waiting.isEmpty()) request(waiting.removeFirst());
    if (running.isEmpty() && !later.isEmpty()) schedule.accept(idle);
  }

  private void prefetch() {
    if (!active || !running.isEmpty()) return;
    if (!hasRoom.getAsBoolean()) {
      later.clear();
      return;
    }
    Iterator<T> it = later.values().iterator();
    while (it.hasNext()) {
      T next = it.next();
      it.remove();
      if (request(next)) break;
    }
  }
}
