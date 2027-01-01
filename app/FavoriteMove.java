package local.kame.cinema;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Function;

/** Reorder the visible applications without discarding unavailable favorites. */
final class FavoriteMove<T> {
  final int startIndex;
  private final List<String> saved;
  private final List<T> original, preview;
  private final Function<T, String> pkg;
  private int index;

  FavoriteMove(List<String> saved, List<T> visible, int start, Function<T, String> pkg) {
    this.saved = new ArrayList<>(saved);
    original = new ArrayList<>(visible);
    preview = new ArrayList<>(visible);
    startIndex = index = start;
    this.pkg = pkg;
  }

  List<T> preview() {
    return preview;
  }

  List<T> original() {
    return original;
  }

  int step(int dx) {
    int next = Math.max(0, Math.min(index + dx, preview.size() - 1));
    if (next != index) Collections.swap(preview, index, next);
    return index = next;
  }

  List<String> commit() {
    List<String> result = new ArrayList<>(saved);
    // The original row is a subsequence of the preference, in the same order.
    int visible = 0;
    for (int i = 0; i < saved.size() && visible < original.size(); i++) {
      if (saved.get(i).equals(pkg.apply(original.get(visible)))) {
        result.set(i, pkg.apply(preview.get(visible++)));
      }
    }
    // A changed catalog must never leave a partially rewritten preference.
    return visible == original.size() ? result : new ArrayList<>(saved);
  }
}
