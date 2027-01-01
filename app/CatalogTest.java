package local.kame.cinema;

import java.util.*;

public final class CatalogTest {
  static Catalog.Source row(String title, int type, String year, String pkg, String link,
                            int kind, long date, long pos) {
    Catalog.Source s = new Catalog.Source();
    s.normalized = title;
    s.type = type;
    s.year = year;
    s.pkg = pkg;
    s.link = link;
    s.kind = kind;
    s.date = date;
    s.pos = pos;
    s.len = pos + 100;
    return s;
  }

  static void check(boolean ok, String label) {
    if (!ok) throw new AssertionError(label);
  }

  public static void main(String[] args) {
    Catalog.Source film = row("atlas", 0, "1980", "a", "1", -1, 0, 0);
    Catalog.Source remake = row("atlas", 0, "2024", "b", "2", -1, 0, 0);
    Catalog.Source undated = row("atlas", 0, "", "c", "3", -1, 0, 0);
    Catalog.Source series = row("atlas", 1, "2018", "a", "4", -1, 0, 0);
    Catalog.Source episode = row("atlas", 3, "2020", "c", "5", 0, 30, 42);
    Catalog.Source other = row("atlas", 3, "2021", "b", "5", 0, 10, 78);
    Catalog.Source next = row("atlas", 3, "2023", "b", "6", 2, 60, 0);
    Catalog.Source preview = row("atlas", 3, "2020", "c", "5", -1, 70, 0);
    Catalog.Source single = row("nova", 0, "1992", "c", "7", -1, 0, 0);
    List<Catalog.Source> rows = Arrays.asList(film, remake, undated, series, episode,
                                               other, next, preview, single);
    Random random = new Random(21);
    String originalKey = null;
    for (int i = 0; i < 100; i++) {
      Collections.shuffle(rows, random);
      List<List<Catalog.Source>> groups = Catalog.groups(rows);
      check(groups.size() == 5, "distinct editions and unresolved year");
      check(!film.key.equals(remake.key) && !film.key.equals(series.key), "homonyms");
      if (originalKey == null) originalKey = film.key;
      check(originalKey.equals(film.key), "stable key");
      check(groups.contains(Arrays.asList(episode, other, next, series)), "resume and links");
      check(episode.pos == 42 && other.pos == 78 && other.len == 178 && next.pos == 0,
            "independent progress");
      Set<String> old = Set.of("atlas", "atlas|0|2024", "nova", "absent");
      Set<String> migrated = Catalog.migrate(old, rows);
      check(migrated.equals(Set.of("atlas", remake.key, single.key, "absent")), "migration");
      check(Catalog.migrate(migrated, rows).equals(migrated), "idempotence");
    }
    check(Catalog.groups(Arrays.asList(undated, film)).size() == 1, "unique known year");
    System.out.println("CatalogTest OK (100 permutations)");
  }
}
