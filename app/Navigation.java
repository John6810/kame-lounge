package local.kame.cinema;

import java.util.HashMap;
import java.util.Map;
import java.util.function.IntFunction;

final class Navigation {
  static int limit(int x, int n) {
    return Math.max(0, Math.min(x, n - 1));
  }

  static int stride(int repeat) {
    return repeat >= 16 ? 4 : repeat >= 6 ? 2 : 1;
  }

  static boolean movable(String title) {
    return "Favoris".equals(title) || "Applications favorites".equals(title);
  }

  static int actions(boolean input, boolean movable) {
    return input ? 1 : movable ? 3 : 2;
  }

  static final class Position {
    final int index;
    final String key;

    Position(int index, String key) {
      this.index = index;
      this.key = key;
    }

    int resolve(int size, IntFunction<String> keyAt) {
      if (index < size && key.equals(keyAt.apply(index))) return index;
      for (int i = 0; i < size; i++) if (key.equals(keyAt.apply(i))) return i;
      return limit(index, size);
    }
  }

  static final class Page {
    Position row;
    final Map<String, Position> cards = new HashMap<>();
  }

  private final Map<Integer, Page> pages = new HashMap<>();

  Page page(int id) {
    return pages.computeIfAbsent(id, unused -> new Page());
  }

  // A held OK must never trigger the short action again on release.
  static final class Hold {
    private int key = -1;
    private String card;
    private boolean handled;

    void start(int code, String id) {
      key = code;
      card = id;
      handled = false;
    }

    boolean active(int code) {
      return key == code;
    }

    boolean show(String id) {
      if (key == -1 || handled) return false;
      handled = true;
      return card.equals(id);
    }

    boolean release(int code, String id) {
      if (!active(code)) return false;
      key = -1;
      return !handled && card.equals(id);
    }

    void cancel() {
      key = -1;
    }
  }
}
