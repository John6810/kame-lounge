package local.kame.cinema;

import java.util.*;

/** A pending choice never changes the results until Apply is selected. */
final class Search24 {
  static final String[] DURATIONS = {
    "Toutes", "Moins de 30 min", "30 à 59 min", "1 h à 1 h 59", "2 h et plus"
  };
  final List<String> genres = new ArrayList<>(), years = new ArrayList<>();
  String genre = "", year = "";
  int length, column;
  final int[] pending = new int[4];

  void clear() {
    genre = year = "";
    length = column = 0;
    resetDraft();
  }

  void resetDraft() {
    Arrays.fill(pending, 0);
  }

  boolean active() {
    return !genre.isEmpty() || !year.isEmpty() || length != 0;
  }

  String summary(Home h) {
    return Home.join(
        h.filter == 0 ? "" : h.filters[h.filter],
        genre,
        year,
        length == 0 ? "" : DURATIONS[length]);
  }

  int count(Home h) {
    return (genre.isEmpty() ? 0 : 1)
        + (year.isEmpty() ? 0 : 1)
        + (length == 0 ? 0 : 1)
        + (h.filter == 0 ? 0 : 1);
  }

  static String norm(String text) {
    return Home.norm(text).replace("œ", "oe").replace("_", " ").trim();
  }

  void begin(Home h) {
    Map<String, String> list = new TreeMap<>();
    Set<String> dates = new TreeSet<>(Comparator.reverseOrder());
    for (Home.Item group : h.library)
      for (Home.Item item : group.sources) {
        for (String part : item.filterGenre().split("[,;]"))
          if (!part.trim().isEmpty()) list.putIfAbsent(norm(part), part.trim());
        if (!item.filterYear().isEmpty()) dates.add(item.filterYear());
      }
    if (!year.isEmpty()) dates.add(year);
    if (!genre.isEmpty()) list.put(norm(genre), genre);
    genres.clear();
    genres.add("");
    genres.addAll(list.values());
    years.clear();
    years.add("");
    years.addAll(dates);
    pending[0] = h.filter;
    pending[1] = Math.max(0, genres.indexOf(genre));
    pending[2] = Math.max(0, years.indexOf(year));
    pending[3] = length;
  }

  void cycle(int i, int dir) {
    int n = i == 0 ? 4 : i == 1 ? genres.size() : i == 2 ? years.size() : DURATIONS.length;
    pending[i] = (pending[i] + n + dir) % n;
  }

  String[] labels(Home h) {
    return new String[] {
      "Plateforme     ‹  " + h.filters[pending[0]] + "  ›",
      "Genre     ‹  " + Home.first(genres.get(pending[1]), "Tous") + "  ›",
      "Année     ‹  " + Home.first(years.get(pending[2]), "Toutes") + "  ›",
      "Durée     ‹  " + DURATIONS[pending[3]] + "  ›",
      "Afficher les résultats",
      "Réinitialiser les filtres"
    };
  }

  void apply(Home h) {
    h.filter = pending[0];
    genre = genres.get(pending[1]);
    year = years.get(pending[2]);
    length = pending[3];
  }

  boolean matches(Home.Item m, Home h) {
    if (h.filter != 0 && !m.provider().equals(h.filters[h.filter])) return false;
    if (!year.isEmpty() && !m.filterYear().equals(year)) return false;
    if (length != 0) {
      if (m.len <= 0) return false;
      long minutes = m.len / 60000;
      int span = minutes < 30 ? 1 : minutes < 60 ? 2 : minutes < 120 ? 3 : 4;
      if (span != length) return false;
    }
    if (genre.isEmpty()) return true;
    for (String part : m.filterGenre().split("[,;]"))
      if (norm(part).equals(norm(genre))) return true;
    return false;
  }
}
