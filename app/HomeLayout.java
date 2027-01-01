package local.kame.cinema;

import java.nio.charset.StandardCharsets;
import java.util.*;

/** The layout and shortcuts outlive temporary gaps in the Android TV catalog. */
final class HomeLayout {
  enum Shelf {
    PINS("Épinglés"),
    RESUME("Reprendre"),
    NEXT("À suivre et nouveaux épisodes"),
    PICKS("Pour toi"),
    LIST("Ma liste"),
    ALL("Toute la bibliothèque"),
    FAVORITES("Applications favorites");

    final String label;

    Shelf(String label) {
      this.label = label;
    }
  }

  final List<Shelf> order = new ArrayList<>();
  final Set<Shelf> hidden = EnumSet.noneOf(Shelf.class);
  final Set<String> pins = new LinkedHashSet<>();

  HomeLayout(String layout, String shortcuts) {
    for (String part : layout.split(",")) {
      if (part.isEmpty()) continue;
      boolean off = part.startsWith("-");
      try {
        Shelf shelf = Shelf.valueOf(off ? part.substring(1) : part);
        if (order.contains(shelf)) continue;
        order.add(shelf);
        if (off) hidden.add(shelf);
      } catch (IllegalArgumentException unknown) {
        // Ignore obsolete row identifiers.
      }
    }
    for (Shelf shelf : Shelf.values()) if (!order.contains(shelf)) order.add(shelf);
    for (String entry : shortcuts.split(",")) {
      if (entry.isEmpty()) continue;
      try {
        String id = new String(Base64.getUrlDecoder().decode(entry), StandardCharsets.UTF_8);
        if (id.startsWith("app:") || id.startsWith("input:")) pins.add(id);
      } catch (IllegalArgumentException invalid) {
        // Keep the remaining shortcuts even if one entry cannot be decoded.
      }
    }
  }

  String encodeRows() {
    StringJoiner result = new StringJoiner(",");
    for (Shelf shelf : order) result.add((hidden.contains(shelf) ? "-" : "") + shelf.name());
    return result.toString();
  }

  String encodePins() {
    StringJoiner result = new StringJoiner(",");
    for (String id : pins)
      result.add(
          Base64.getUrlEncoder()
              .withoutPadding()
              .encodeToString(id.getBytes(StandardCharsets.UTF_8)));
    return result.toString();
  }

  boolean togglePin(String id) {
    if (pins.remove(id)) return false;
    pins.add(id);
    return true;
  }

  void toggle(int index) {
    Shelf shelf = order.get(index);
    if (!hidden.remove(shelf)) hidden.add(shelf);
  }

  int move(int index, int delta) {
    int next = Navigation.limit(index + delta, order.size());
    Collections.swap(order, index, next);
    return next;
  }

  void resetRows() {
    order.clear();
    Collections.addAll(order, Shelf.values());
    hidden.clear();
  }

  static final int PROFILES = 4;

  static int profile(int id) {
    return id >= 0 && id < PROFILES ? id : 0;
  }

  // Slot zero must keep the original preference file on an in-place upgrade.
  static String file(int id) {
    return profile(id) == 0 ? "kame" : "kame_profile_" + id;
  }
}
