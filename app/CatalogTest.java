package local.kame.cinema;

import java.util.*;

public final class CatalogTest {
  static Catalog.Source row(
      String title, int type, String year, String pkg, String link, int kind, long date, long pos) {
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

  static Set<String> set(String... values) {
    return new HashSet<>(Arrays.asList(values));
  }

  static Catalog.Selection refresh(Set<String> saved, Catalog.Source... sources) {
    List<Catalog.Source> rows = new ArrayList<>();
    for (List<Catalog.Source> group : Catalog.groups(Arrays.asList(sources))) rows.addAll(group);
    return Catalog.resolve(saved, rows);
  }

  static void editions() {
    Catalog.Source a = row("rêve: paris", 0, "", "app", "direct:one", -1, 0, 0);
    Catalog.Source b = row(a.normalized, 0, "2024", "app", "direct:two", -1, 0, 0);
    Catalog.Selection empty = refresh(set(), a);
    String undated = a.key;
    Catalog.Selection saved = empty.toggle(a.key);
    check(empty.keys.isEmpty() && saved.keys.equals(set(a.key)), "immutable toggle");
    check(!saved.stored.toString().contains(a.link), "no raw link");
    a.year = "1980";
    Catalog.Selection dated = refresh(saved.stored, a);
    check(!undated.equals(a.key) && dated.keys.equals(set(a.key)), "year added");
    check(refresh(set(undated), a).keys.equals(set(a.key)), "v21 unique year");
    check(refresh(set(undated), b, a).ambiguous == 1, "v21 ambiguous year");
    check(refresh(dated.stored, b, a).keys.equals(set(a.key)), "remake later");
    check(refresh(saved.stored, b, a).keys.equals(set(a.key)), "remake simultaneously");
    check(refresh(saved.stored, b).missing == 1, "no transfer to lone remake");
    check(refresh(dated.stored, b).missing == 1, "dated edition missing");
    check(refresh(set(a.key), b, a).keys.equals(set(a.key)), "v21 known year");
    check(dated.toggle(a.key).stored.isEmpty(), "remove persisted favorite");
  }

  static void providers() {
    Catalog.Source a = row("atlas", 0, "", "app", "old", -1, 0, 0);
    Catalog.Source b = row("atlas", 0, "2024", "other", "old", -1, 0, 0);
    a.providerId = b.providerId = "provider-secret";
    Catalog.Selection saved = refresh(set("atlas"), a);
    check(!saved.stored.toString().contains(a.providerId), "no raw ID");
    a.link = "new";
    a.year = "1980";
    check(refresh(saved.stored, b, a).keys.equals(set(a.key)), "provider scoped to app");
    b.pkg = a.pkg;
    Catalog.Selection conflict = refresh(saved.stored, a, b);
    check(conflict.ambiguous == 1 && conflict.keys.isEmpty(), "provider collision");
    check(refresh(conflict.stored, a).keys.equals(set(a.key)), "collision resolved");
    a.providerId = "";
    a.contentId = "stable";
    saved = refresh(set(a.key), a);
    a.normalized = "titre corrigé";
    a.link = "changed";
    check(refresh(saved.stored, a, b).keys.equals(set(a.key)), "content id survives retitle");
  }

  static void temporaryLoss() {
    Catalog.Source a = row("atlas", 0, "", "app", "first", -1, 0, 0);
    Catalog.Source b = row("atlas", 0, "2024", "app", "second", -1, 0, 0);
    a.providerId = "stable";
    b.providerId = "remake";
    Catalog.Selection saved = refresh(set("atlas"), a);
    a.providerId = "";
    Catalog.Selection partial = refresh(saved.stored, b, a);
    check(partial.keys.equals(set(a.key)), "unambiguous link when provider missing");
    Catalog.Selection offline = refresh(partial.stored, b);
    check(offline.keys.isEmpty() && offline.missing == 1, "only remake available");
    a.providerId = "stable";
    a.year = "1980";
    a.link = "third";
    Catalog.Selection back = refresh(offline.stored, b, a);
    check(back.keys.equals(set(a.key)), "provider returned with new link");
    Catalog.Index index = new Catalog.Index(Arrays.asList(a, b));
    check(index.resolve(set()).keys.isEmpty(), "independent profile");
    check(index.resolve(back.stored).keys.equals(set(a.key)), "shared index");
  }

  static void partial() {
    Catalog.Source a = row("atlas", 0, "1980", "app", "one", -1, 0, 0);
    Catalog.Source b = row("nova", 1, "2010", "other", "two", -1, 0, 0);
    Catalog.Selection first = refresh(set("nova", "absent"), a);
    check(first.missing == 2 && first.keys.isEmpty(), "partial catalog");
    Catalog.Selection second = refresh(first.toggle(a.key).stored, a, b);
    check(second.missing == 1 && second.keys.equals(set(a.key, b.key)), "retry legacy title");
    Catalog.Selection none = refresh(second.stored);
    check(none.missing == 3 && none.stored.equals(second.stored), "offline");
    check(refresh(none.stored, a, b).stored.equals(second.stored), "online again");
  }

  static void incompleteAndRotating() {
    Catalog.Source film = row("atlas", 0, "2024", "app", "only", -1, 0, 0);
    Catalog.Source other = row("nova", 1, "2018", "app", "nova", -1, 0, 0);
    List<Catalog.Source> rows = Arrays.asList(film, other);
    Catalog.groups(rows);
    Catalog.Index index = new Catalog.Index(rows);
    Catalog.Selection partial = index.resolve(set("atlas"), true);
    check(partial.keys.isEmpty() && partial.missing == 1, "no alias lookup on failed query");
    Set<String> plus = partial.toggle(other.key).stored;
    check(plus.size() == 2 && plus.contains("atlas"), "manual edit preserves legacy key");
    check(index.resolve(plus, true).stored.equals(plus), "partial input retains identities");
    Catalog.Source first = row("nova", 3, "", "app", "episode/4", 0, 20, 1);
    first.ep = "4";
    first.providerId = "id4";
    Catalog.Selection saved = refresh(set("nova"), first);
    Catalog.Source next = row("nova", 3, "", "app", "episode/5", 1, 30, 0);
    next.ep = "5";
    next.providerId = "id5";
    check(
        refresh(saved.stored, next).keys.equals(set(next.key)),
        "episode rotation in unique series");
  }

  static void episodes() {
    Catalog.Source series = row("nova", 1, "2010", "app", "shared", -1, 0, 0);
    Catalog.Source resume = row("nova", 3, "2011", "app", "shared", 0, 20, 42);
    Catalog.Source copy = row("nova", 3, "2011", "app", "shared", -1, 90, 0);
    Catalog.Source next = row("nova", 3, "2011", "app", "shared", 1, 30, 0);
    Catalog.Source later = row("nova", 3, "2012", "app", "shared", -1, 0, 0);
    resume.season = copy.season = next.season = "1";
    later.season = "2";
    resume.ep = copy.ep = later.ep = "4";
    next.ep = "5";
    List<Catalog.Source> rows = Arrays.asList(series, copy, resume, next, later);
    Random random = new Random(22);
    for (int i = 0; i < 100; i++) {
      Collections.shuffle(rows, random);
      List<List<Catalog.Source>> groups = Catalog.groups(rows);
      check(
          groups.size() == 1 && groups.get(0).equals(Arrays.asList(resume, next, series, later)),
          "shared link preserves episodes, seasons, series and priority");
    }
  }

  static void confirmedEditions() {
    Catalog.Source old = row("atlas", 0, "", "app", "demo:first", -1, 0, 0);
    Catalog.Source remake = row("atlas", 0, "2024", "app", "demo:second", -1, 0, 0);
    old.providerId = "opaque-original";
    remake.providerId = "opaque-remake";
    Catalog.Selection pending = refresh(set("atlas"), old, remake);
    String key = old.key;
    String legacy = "k23-choice:" + key;
    Catalog.Index snapshot = new Catalog.Index(Arrays.asList(old, remake));
    check(snapshot.resolve(set(legacy), true).stored.equals(set(legacy)), "partial legacy choice");
    Catalog.Selection manual = pending.review(pending.pending.iterator().next(), key);
    check(snapshot.resolve(set(legacy)).stored.equals(manual.stored), "upgrade visible v23 choice");
    String entry = manual.stored.iterator().next();
    check(!entry.contains(old.providerId) && !entry.contains(old.link), "private manual choice");
    check(
        Catalog.titleOf(entry).equals("atlas") && Catalog.yearOf(entry).isEmpty(), "review title");
    old.year = "1980";
    old.link = "demo:changed";
    Catalog.Source third = row("atlas", 0, "", "app", "demo:first", -1, 0, 0);
    third.providerId = "opaque-third";
    Catalog.Selection dated = refresh(manual.stored, remake, old, third);
    check(dated.keys.equals(set(old.key)), "confirmed provider across year correction");
    check(Catalog.yearOf(dated.stored.iterator().next()).equals("1980"), "confirmed year");
    check(refresh(manual.stored, third, remake).keys.isEmpty(), "never reuse another edition URI");
    check(refresh(dated.stored, remake, third).missing == 1, "dated confirmation stays missing");
    Catalog.Selection wait = refresh(set(legacy), old, remake);
    check(wait.ambiguous == 1, "missing undated legacy edition needs confirmation");
    check(refresh(wait.stored, old, remake, third).keys.isEmpty(), "hold missing legacy edition");
    remake.providerId = old.providerId;
    check(
        refresh(dated.stored, old, remake).keys.equals(set(old.key)),
        "explicit year wins collision");
    check(refresh(manual.stored, old, remake).keys.isEmpty(), "ambiguous provider stays pending");
    check(refresh(dated.stored, remake).keys.isEmpty(), "do not follow a reused ID to a remake");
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
    List<Catalog.Source> rows =
        Arrays.asList(film, remake, undated, series, episode, other, next, preview, single);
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
      check(
          episode.pos == 42 && other.pos == 78 && other.len == 178 && next.pos == 0,
          "independent progress");
      Set<String> old = set("atlas", "atlas|0|2024", "nova", "absent");
      Catalog.Selection migrated = Catalog.resolve(old, rows);
      check(
          migrated.keys.equals(set(remake.key, single.key))
              && migrated.ambiguous == 1
              && migrated.missing == 1,
          "migration");
      check(Catalog.resolve(migrated.stored, rows).stored.equals(migrated.stored), "idempotence");
    }
    check(Catalog.groups(Arrays.asList(undated, film)).size() == 1, "unique known year");
    editions();
    providers();
    temporaryLoss();
    partial();
    incompleteAndRotating();
    episodes();
    confirmedEditions();
    System.out.println("CatalogTest OK (200 permutations, favorites and provider changes)");
  }
}
