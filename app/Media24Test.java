package local.kame.cinema;

import static android.view.KeyEvent.*;
import static local.kame.cinema.RemoteTest.*;
import static local.kame.cinema.SalonTest.load;

import android.app.Activity;
import java.util.*;

/** PC-only checks for the exact media source chosen by each row and key. */
public final class Media24Test {
  private static final class Preview extends Home {
    Item played;

    @Override
    void launch(Item item) {
      // Exercise the same policy as Home, stopping before any Android intent.
      MediaChoice.remember(this, item);
      played = item;
    }
  }

  private static Preview init() {
    Activity.files.clear();
    Preview preview = new Preview();
    h = preview;
    h.global = h.getSharedPreferences(HomeLayout.file(0), 0);
    h.selectProfile(0);
    h.screen = h.new Screen();
    return preview;
  }

  private static Home.Item film(String title, String year, String id, String genre) {
    Home.Item m = new Home.Item();
    m.title = title;
    m.normalized = Home.norm(title);
    m.type = 0;
    m.year = year;
    m.providerId = id;
    m.pkg = Home.J;
    m.link = "demo:film/" + id;
    m.genre = genre;
    return m;
  }

  private static Home.Item resume(int n, String pkg, long date) {
    Home.Item item = episode(n);
    item.pkg = pkg;
    item.link = "demo:" + pkg + "/s2/e" + n;
    item.kind = 0;
    item.pos = 360000;
    item.len = 1400000;
    item.date = date;
    return item;
  }

  private static void manualChoice() {
    init();
    Home.Item old = film("Atlas", "", "old", "");
    Home.Item remake = film("Atlas", "2024", "remake", "");
    h.prefs.edit().putStringSet("list", Collections.singleton("atlas")).apply();
    load(old, remake);
    assert h.selection.ambiguous == 1;
    h.review.open();
    keys(OK, OK, DOWN, OK, BACK);
    assert h.saved().equals(Collections.singleton(old.key));
    Home.Item dated = film("Atlas", "1980", "old", "");
    Home.Item unrelated = film("Atlas", "", "third", "");
    load(dated, remake, unrelated);
    assert h.saved().equals(Collections.singleton(dated.key));
    load(remake, unrelated);
    assert h.saved().isEmpty() && h.selection.missing == 1;
    load(dated, unrelated);
    assert h.saved().equals(Collections.singleton(dated.key));
  }

  private static void episodeShelf() {
    Preview preview = init();
    Home.Item series = episode(4), ep = episode(5);
    series.type = 1;
    series.ep = series.season = "";
    series.kind = ep.kind = -1;
    series.pkg = ep.pkg = Home.C;
    series.link = "demo:a-series";
    ep.link = "demo:b-episode-5";
    load(series, ep);
    h.go(3);
    assert h.item() == series;
    keys(DOWN, DOWN);
    assert h.current().title.equals("Épisodes") && h.item() == ep;
    keys(KEYCODE_MEDIA_PLAY);
    assert preview.played == ep;
    keys(OK);
    assert h.item().sources.get(h.source) == ep;
    keys(BACK);
    h.go(1);
    assert h.current().title.equals("Derniers épisodes") && h.item() == ep;
    ep.kind = 0;
    ep.pos = 90000;
    load(series, ep);
    h.go(3);
    h.row = 0;
    assert h.item() == series;
  }

  private static void masks() {
    init();
    Home.Item four = resume(4, Home.C, 1000), five = resume(5, Home.C, 2000);
    load(four, five);
    h.go(0);
    assert h.item() == five && h.canHide();
    keys(UP, RIGHT, RIGHT, OK);
    assert h.masks.contains(five) && !h.masks.contains(four);
    assert h.current().title.equals("Reprendre") && h.item() == four;
    assert MediaRows.activity(h.library.get(0), h.masks) == four;
    h.go(1);
    assert h.current().title.equals("Animes en cours") && h.item() == four;
    h.masks.hideSeries(four);
    ResumeMasks both = new ResumeMasks(h.masks.encodeAll());
    assert both.size() == 2 && both.contains(four) && both.contains(five);
    Home.Item six = resume(6, Home.C, 3000);
    load(four, five, six);
    assert both.contains(six);
    assert MediaRows.activity(h.library.get(0), both) == null;
    assert h.rows.stream().noneMatch(r -> r.title.equals("Animes en cours"));
    String whole =
        both.sortedKeys().stream()
            .filter(id -> both.title(id).contains("Série entière"))
            .findFirst()
            .get();
    both.show(whole);
    assert !both.contains(four) && both.contains(five) && !both.contains(six);
  }

  private static void tagsAndSearch() {
    init();
    h.changeProfile(1);
    Home.Item saved = film("Sélection", "2010", "s", "Comédie");
    Home.Item first = film("Alizé", "2011", "a", "Drame");
    Home.Item match = film("Le Cœur", "2012", "b", "COMÉDIE; comedie, Comédie");
    load(first, match, saved);
    h.toggle(saved);
    assert h.listOnly && h.recommended().get(0) == match;
    assert MediaRows.tags(match).equals(MediaRows.tags(saved));
    h.go(7);
    String key = match.key;
    for (String query : Arrays.asList("COEUR", "CŒUR", "Le-coeur")) {
      h.query = query;
      h.rebuild();
      assert h.item() == match && key.equals(match.key);
    }
    assert Home.Item.searchable("Æon").equals("aeon");
    first.genre = "Documentaire animalier";
    assert !first.anime();
    first.genre = "Animation, Aventure";
    assert first.anime();
    first.animeOverride = false;
    assert !first.anime();
    first.genre = "Documentaire animalier";
    first.animeOverride = true;
    assert first.anime();
  }

  private static void provider() throws Exception {
    Preview preview = init();
    Home.Item c = resume(4, Home.C, 5000), j = resume(4, Home.J, 3000);
    load(c, j);
    h.go(0);
    keys(KEYCODE_MEDIA_PLAY);
    assert preview.played == c && !h.prefs.contains("sources24");
    keys(OK, RIGHT, BACK);
    assert !h.prefs.contains("sources24");
    keys(OK, KEYCODE_MEDIA_PLAY, BACK);
    assert !h.prefs.contains("sources24");
    keys(OK, RIGHT, KEYCODE_MEDIA_PLAY_PAUSE, BACK);
    assert preview.played == j && h.preferred(h.item()) == j;
    Set<String> stored = h.prefs.getStringSet("sources24", Collections.emptySet());
    assert stored.size() == 1 && !stored.toString().contains("demo:");
    draw(null);
    assert h.screen.access.targets.get(10000).label.contains("Jellyfin");
    keys(OK);
    assert h.item().sources.get(h.source) == j && !h.sourceChosen;
    keys(BACK, KEYCODE_MEDIA_PLAY);
    assert preview.played == j;
    h.changeProfile(1);
    assert h.preferred(h.item()) == c;
    h.changeProfile(0);
    assert h.preferred(h.item()) == j;
    h.go(7);
    h.filter = 2;
    h.rebuild();
    assert h.preferred(h.item()) == c;
    h.filter = 0;
    h.go(0);
    Home.Item next = resume(5, Home.C, 7000);
    load(next, j);
    assert h.preferred(h.item()) == next;
    Home.Item candidate = resume(5, Home.J, 4000);
    candidate.season = "1";
    load(next, candidate);
    assert h.preferred(h.item()) == next;
    candidate.season = next.season = "";
    load(next, candidate);
    assert h.preferred(h.item()) == next;
    candidate.season = next.season = "2";
    candidate.kind = -1;
    load(next, candidate);
    assert h.preferred(h.item()) == next;
    candidate.kind = 0;
    candidate.pos = 0;
    load(next, candidate);
    assert h.preferred(h.item()) == next;
    candidate.pos = 120000;
    load(next, candidate);
    assert h.preferred(h.item()) == candidate;
    load(next);
    assert h.preferred(h.item()) == next;
    load(next, candidate);
    assert h.preferred(h.item()) == candidate;
    keys(OK, LEFT, OK, BACK);
    assert preview.played == next && h.preferred(h.item()) == next;
    assert h.prefs.getStringSet("sources24", Collections.emptySet()).size() == 1;
    Set<String> full = new HashSet<>();
    for (int i = 0; i < 4096; i++) full.add("other" + i + "." + Home.J);
    h.prefs.edit().putStringSet("sources24", full).apply();
    keys(OK, RIGHT, KEYCODE_MEDIA_PLAY, BACK);
    assert preview.played == candidate;
    assert h.prefs.getStringSet("sources24", Collections.emptySet()).equals(full);
  }

  public static void main(String[] args) throws Exception {
    if (!Media24Test.class.desiredAssertionStatus()) throw new IllegalStateException("Use -ea");
    manualChoice();
    episodeShelf();
    masks();
    tagsAndSearch();
    provider();
    System.out.println("Media24Test OK (editions, episodes, masks, genres, search, providers)");
  }
}
