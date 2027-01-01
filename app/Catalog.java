package local.kame.cinema;

import java.util.*;

final class Catalog {
  static class Source {
    String normalized = "", pkg = "", link = "", year = "", season = "", ep = "", key = "";
    int type = -1, kind = -1;
    long pos, len, date;

    // A season or episode date is not a series premiere year.
    String family() {
      return normalized + "\u241f" + (type == 2 || type == 3 ? 1 : type);
    }

    String edition() {
      return type == 0 || type == 1 ? year : "";
    }
  }

  private static final Comparator<Source> PRIORITY =
      Comparator.comparingInt((Source s) -> s.kind == 0 ? 0 : s.kind > 0 ? 1 : 2)
          .thenComparing((a, b) -> Long.compare(b.date, a.date))
          .thenComparingInt(s -> s.kind)
          .thenComparing(s -> s.pkg)
          .thenComparing(s -> s.link)
          .thenComparing(s -> s.season)
          .thenComparing(s -> s.ep)
          .thenComparingInt(s -> s.type)
          .thenComparing(s -> s.year)
          .thenComparing((a, b) -> Long.compare(b.pos, a.pos))
          .thenComparingLong(s -> s.len);

  static <T extends Source> List<List<T>> groups(List<T> rows) {
    Map<String, String> years = new HashMap<>();
    for (T s : rows)
      if (!s.edition().isEmpty())
        years.merge(s.family(), s.edition(), (a, b) -> a.equals(b) ? a : "");
    Map<String, List<T>> groups = new TreeMap<>();
    for (T s : rows) {
      String year = s.edition().isEmpty() ? years.getOrDefault(s.family(), "") : s.edition();
      s.key = s.family() + "\u241f" + year;
      groups.computeIfAbsent(s.key, k -> new ArrayList<>()).add(s);
    }
    for (List<T> group : groups.values()) {
      group.sort(PRIORITY);
      Set<List<String>> seen = new HashSet<>();
      group.removeIf(s -> !seen.add(Arrays.asList(s.pkg, s.link)));
    }
    return new ArrayList<>(groups.values());
  }

  static Set<String> migrate(Set<String> saved, List<? extends Source> rows) {
    Map<String, String> aliases = new HashMap<>();
    for (Source s : rows) {
      aliases.merge(s.normalized, s.key, (a, b) -> a.equals(b) ? a : "");
      String old = s.normalized + "|" + s.type + "|" + s.year;
      aliases.merge(old, s.key, (a, b) -> a.equals(b) ? a : "");
    }
    Set<String> result = new LinkedHashSet<>();
    for (String legacy : saved) {
      String key = aliases.get(legacy);
      result.add(key == null || key.isEmpty() ? legacy : key);
    }
    return result;
  }
}
