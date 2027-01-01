package local.kame.cinema;

import static local.kame.cinema.RemoteTest.*;

import android.app.Activity;
import java.util.*;

/** Regression scenarios using Home, in-memory preferences and synthetic sources only. */
public final class Media23Test {
  private static void init() {
    Activity.files.clear();
    start();
  }

  private static void load(Home.Item... items) {
    List<Home.Item> all = Arrays.asList(items);
    h.library = new ArrayList<>();
    for (List<Home.Item> group : Catalog.groups(all)) {
      Home.Item first = group.get(0);
      first.sources = group;
      h.library.add(first);
    }
    h.catalogIndex = new Catalog.Index(all);
    h.resolveList();
    h.restoreRows();
  }

  private static Home.Item film(String title, String year) {
    Home.Item m = new Home.Item();
    m.title = title;
    m.normalized = Home.norm(title);
    m.type = 0;
    m.year = year;
    m.pkg = Home.J;
    m.link = "demo:film/" + year;
    m.providerId = "id" + year;
    return m;
  }

  private static void episodes() throws Exception {
    init();
    Home.Item four = episode(4), five = episode(5), copy = episode(5);
    four.pkg = five.pkg = copy.pkg = Home.C;
    four.pos = 120000;
    four.len = 1440000;
    load(four, five, copy);
    h.go(0);
    keys(DOWN);
    assert h.item() == five;
    h.go(1);
    assert h.item() == four && h.current().title.equals("Animes en cours");
    draw("animes-en-cours");
    keys(DOWN);
    assert h.item() == five && h.current().list.size() == 1;
    assert h.current().title.equals("Derniers épisodes");
    draw("animes-suite");
    keys(OK);
    assert h.detail && h.source == 1;
    Home.Item third = episode(3);
    third.pkg = Home.C;
    third.date = 3000;
    load(third, four, five);
    assert h.detail && h.source == 2 && h.item().sources.get(h.source) == five;
    load(four);
    assert !h.detail && !h.expanded;
    load(four, five);
    h.go(0);
    h.row = 0;
    keys(DOWN, OK);
    assert h.detail && h.item().sources.get(h.source) == five;
    load(four);
    assert !h.detail && !h.expanded;
  }

  private static void sheet() throws Exception {
    init();
    Home.Item four = episode(4), five = episode(5);
    four.desc = "Résumé court.";
    five.synopsis =
        String.join(
            " ",
            Collections.nCopies(
                32,
                "Ce synopsis de démonstration remplit plusieurs lignes de la fiche du cinquième"
                    + " épisode."));
    load(four, five);
    keys(OK, RIGHT, DOWN, DOWN, OK);
    assert h.expanded;
    draw(null);
    int end = h.screen.wrap(five.synopsis, 950, 22).size() - 14;
    assert end > 5;
    for (int i = 1; i <= 5; i++) {
      keys(DOWN);
      draw(null);
      assert h.scroll == i;
    }
    for (int i = 0; i < end; i++) keys(DOWN);
    draw(null);
    assert h.scroll == end;
    keys(UP, BACK);
    assert h.detail && !h.expanded && h.source == 1;
    keys(UP, OK);
    assert h.saved().size() == 1 && h.detail && h.source == 1;
    keys(BACK);
    assert !h.detail && h.rows.stream().anyMatch(r -> r.title.equals("Ma liste"));
    four.desc = "";
    load(four, five);
    h.go(0);
    keys(OK, RIGHT);
    assert h.hasSynopsis();
    keys(LEFT);
    assert !h.hasSynopsis();
    keys(BACK);
    // A recommendation can leave its row as soon as it is saved.
    init();
    load(film("Horizon", "2026"));
    h.go(0);
    keys(OK, DOWN, OK);
    assert h.detail && h.saved().size() == 1;
    keys(BACK);
    assert !h.detail && h.current().title.equals("Ma liste");
  }

  private static void search() throws Exception {
    init();
    Home.Item title = film("Psycho-Pass", "2015");
    Home.Item other = film("L’Étoile du Nord", "2017");
    load(title, other);
    String id = title.key;
    h.go(7);
    for (String query :
        Arrays.asList("PSYCHO PASS", "Psycho-Pass", "  PSYCHO  PASS ", "PSYCHOPASS")) {
      h.query = query;
      h.rebuild();
      assert h.item() == title && title.key.equals(id);
      if (query.equals("PSYCHO PASS")) draw("recherche-titre");
    }
    h.query = "L ETOILE";
    h.rebuild();
    draw(null);
    assert h.item() == other;
    assert h.screen.access.targets.get(249).label.contains("1 résultat");
    assert h.screen.access.targets.get(249).click == null;
    h.query = "AAA";
    h.rebuild();
    draw(null);
    assert h.item() == null;
    assert h.screen.access.targets.get(249).label.contains("AAA");
    assert h.screen.announcement.toString().contains("Aucun résultat");
  }

  private static void artwork() {
    Home.Item play = episode(4), source = episode(5);
    play.pkg = Home.C;
    source.art = "content://org.jellyfin.androidtv.integration.provider.ImageProvider/test";
    play.borrowArtwork(source);
    assert play.pkg.equals(Home.C) && play.imageProvider().equals(Home.J);
    assert play.art.equals(source.art);
    String provider = "org.jellyfin.androidtv.integration.provider.ImageProvider";
    assert Home.Item.acceptsImage(play.imageProvider(), "content", provider, provider, null);
    assert !Home.Item.acceptsImage(play.pkg, "content", provider, provider, null);
    assert !Home.Item.acceptsImage(Home.J, "content", "other", "other", null);
    assert Home.Item.acceptsImage(Home.C, "https", "img.crunchyrollcdn.com", null, null);
    assert Home.Item.acceptsImage(Home.A, "https", "animationdigitalnetwork.com", null, null);
    assert !Home.Item.acceptsImage(Home.C, "https", "crunchyroll.com.example", null, null);
    assert !Home.Item.acceptsImage(Home.C, "http", "crunchyroll.com", null, null);
    assert !Home.Item.acceptsImage(Home.C, "https", "crunchyroll.com", null, "user");
    Home.Item secondary = episode(5);
    secondary.pkg = Home.A;
    secondary.borrowArtwork(play);
    assert secondary.imageProvider().equals(Home.J) && secondary.pkg.equals(Home.A);
    Home.Item original = episode(4);
    original.pkg = Home.A;
    original.art = "demo:own";
    original.borrowArtwork(play);
    assert original.imageProvider().equals(Home.A) && original.art.equals("demo:own");
  }

  private static void editions() throws Exception {
    init();
    Home.Item old = film("Atlas", "1980"), remake = film("Atlas", "2024");
    h.prefs.edit().remove("list22").putStringSet("list", Collections.singleton("atlas")).apply();
    load(old, remake);
    assert h.selection.ambiguous == 1;
    Set<String> held = h.selection.stored;
    String entry = h.selection.pending.iterator().next();
    assert h.selection.review(entry, "unknown") == h.selection;
    h.toggle(old);
    load(remake);
    assert h.saved().isEmpty() && h.selection.missing == 1 && h.selection.ambiguous == 1;
    load(old, remake);
    h.go(4);
    keys(UP, RIGHT, RIGHT, OK);
    assert h.review.active();
    keys(OK);
    draw("liste-editions");
    assert h.screen.access.targets.values().stream().anyMatch(t -> t.label.contains("1980"));
    keys(OK, OK); // cancellation is selected by default
    assert h.selection.ambiguous == 1;
    keys(OK, DOWN, OK);
    assert h.selection.pending.isEmpty() && h.saved().contains(old.key);
    assert h.selection.stored.size() == 1;
    keys(BACK);
    assert !h.review.active();
    load(remake);
    assert h.saved().isEmpty() && h.selection.missing == 1;
    load(remake, old);
    assert h.saved().contains(old.key) && h.saved().size() == 1;
    h.changeProfile(2);
    assert h.saved().isEmpty() && h.selection.pending.isEmpty();
    h.changeProfile(0);
    assert h.saved().contains(old.key);
    h.prefs.edit().putStringSet("list22", held).apply();
    load();
    h.go(4);
    assert h.item() == null;
    keys(OK, OK, OK, DOWN);
    assert h.review.active();
    // A result changing just before confirmation cancels the previous prompt.
    load(remake, old);
    keys(OK);
    assert h.selection.ambiguous == 1;
    keys(OK, DOWN, DOWN, OK, DOWN, OK);
    assert h.selection.stored.isEmpty();
  }

  public static void main(String[] args) throws Exception {
    if (!Media23Test.class.desiredAssertionStatus()) throw new IllegalStateException("Use -ea");
    episodes();
    sheet();
    search();
    artwork();
    editions();
    System.out.println(
        "Media23Test OK (episodes, synopsis, search, artwork provenance, list review)");
  }
}
