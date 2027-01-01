package local.kame.cinema;

import static local.kame.cinema.RemoteTest.*;
import static local.kame.cinema.SalonTest.*;

import android.content.SharedPreferences;
import java.util.*;

/** PC-only checks for metadata, masks and preferences over successive synthetic catalogs. */
public final class Media25Test {
  private static Home.Item resume(int n) {
    Home.Item m = episode(n);
    m.kind = 0;
    m.providerId = "id-source-" + n;
    m.link = "demo:episodes/" + n;
    m.date = n;
    m.len = 1300000;
    m.pos = 360000;
    return m;
  }

  private static Home.Item series(String year) {
    Home.Item m = episode(4);
    m.type = 1;
    m.kind = -1;
    m.season = m.ep = "";
    m.year = year;
    m.link = "demo:series/" + year;
    return m;
  }

  private static void metadata() {
    setup();
    Home.Item play = film("Brumes", "", 4, 5);
    play.len = 0;
    Home.Item preview = film("Brumes", "Aventure", 4, 0);
    Home.Item foreign = film("Brumes", "Drame", 4, 0);
    foreign.pkg = Home.C;
    load(preview, foreign, play);
    assert h.library.size() == 1 && h.library.get(0).sources.size() == 2;
    assert h.library.get(0) == play && play.pos == 300000 && play.len == preview.len;
    assert play.filterGenre().equals("Aventure");
    h.go(7);
    keys(MENU, DOWN, RIGHT);
    assert h.options.search.genres.equals(Arrays.asList("", "Aventure", "Drame"));
    keys(DOWN, DOWN, DOWN, OK);
    assert h.options.search.matches(play, h) && !h.options.search.matches(foreign, h);
    assert h.preferred(h.item()) == play;

    play = film("Brumes", "", 4, 5);
    play.providerId = "A";
    preview.providerId = "B";
    load(play, preview);
    assert play.filterGenre().isEmpty();
    play.year = "";
    load(play, preview);
    assert !play.key.equals(preview.key);
    play.year = preview.year;
    preview.providerId = "A";
    preview.link = "demo:autre";
    load(play, preview);
    assert play.filterGenre().isEmpty();
    load(play);
    h.options.search.clear();
    h.options.search.begin(h);
    h.options.search.cycle(1, 1);
    assert h.options.search.genres.size() == 1 && h.options.search.pending[1] == 0;
    h.options.openFilters();
    keys(DOWN, RIGHT, OK);
    assert h.options.search.pending[1] == 0;
    keys(BACK);
  }

  private static void missingNumbers() {
    setup();
    Home.Item first = resume(4), second = resume(5);
    first.ep = second.ep = "";
    first.link = second.link = "demo:common";
    load(first, second);
    h.go(0);
    assert h.canHideSeries() && h.item() == second && ResumeMasks.canHideEpisode(second);
    keys(UP, RIGHT, RIGHT, OK);
    assert h.masks.size() == 1 && !h.masks.contains(first) && h.masks.contains(second);
    assert h.item() == first && h.canUndo();
    Home.Item numbered = resume(5);
    load(first, numbered);
    assert h.masks.contains(numbered) && !h.masks.contains(first);
    Home.Item third = resume(6);
    third.ep = "";
    load(third);
    assert !h.masks.contains(third);
    keys(BACK);
    assert h.masks.size() == 0;

    first.providerId = second.providerId = "";
    first.link = "demo:one";
    second.link = "demo:two";
    load(first, second);
    h.go(0);
    h.hideResume(false);
    assert h.masks.contains(second) && !h.masks.contains(first);
    ResumeMasks saved = new ResumeMasks(h.masks.encodeAll());
    assert saved.contains(second) && !saved.contains(first);
    Home.Item different = resume(6);
    different.pkg = Home.A;
    different.ep = different.providerId = "";
    different.link = second.link;
    assert !saved.contains(different);
    Home.Item ambiguous = series("");
    ambiguous.link = second.link;
    load(second, ambiguous);
    assert !ResumeMasks.canHideEpisode(second);
    assert !ResumeMasks.canHideEpisode(ambiguous);
    assert !h.masks.contains(second);
    h.hideResume(false);
    assert h.masks.size() == 1;
    h.hideResume(true);
    assert h.masks.contains(second) && h.masks.contains(first);
    assert !h.prefs.getAll().toString().contains("demo:");
  }

  private static void selectAlternative(Home.Item a, Home.Item b) {
    b.pkg = Home.C;
    b.date = 1;
    b.link = "demo:other/s2/e4";
    load(a, b);
    h.go(0);
    assert h.item() == a;
    keys(OK, RIGHT);
    assert h.item().sources.get(h.source) == b;
    MediaChoice.remember(h, b);
    keys(BACK);
    assert h.preferred(a) == b;
    h.options.titleKey = a.key;
    h.options.classify(1);
    assert a.animeOverride == Boolean.TRUE;
    h.hideResume(true);
    assert h.masks.contains(a);
  }

  private static void enrichment() throws Exception {
    setup();
    Home.Item original = resume(4), alternative = resume(4);
    selectAlternative(original, alternative);
    String key = original.key;
    Set<String> links = h.prefs.getStringSet("mediaLinks25", Collections.emptySet());
    assert links.size() == 1 && !links.toString().contains("demo:");
    assert !links.toString().contains(original.providerId);
    SharedPreferences[] prefs = new SharedPreferences[HomeLayout.PROFILES];
    for (int i = 0; i < prefs.length; i++) prefs[i] = h.getSharedPreferences(HomeLayout.file(i), 0);
    BackupStore store = new BackupStore(null, prefs);
    BackupStore.Snapshot full = BackupStore.decode(BackupStore.encode(store.capture()));
    assert full.slots.get(0).get("mediaLinks25").equals(links);
    BackupStore.Snapshot lite = BackupStore.decode(BackupStore.encode(store.capture(0, true)));
    assert !lite.slots.get(0).containsKey("mediaLinks25");
    Home.Item dated = resume(4);
    Home.Item fiche = series("1980");
    h.blocked = true;
    load(dated, alternative, fiche);
    assert h.prefs.getStringSet("mediaLinks25", null).equals(links);
    h.blocked = false;
    load(dated, alternative, fiche);
    assert !key.equals(dated.key) && dated.key.endsWith("1980");
    assert h.masks.contains(dated) && dated.animeOverride == Boolean.TRUE;
    assert h.preferred(dated) == alternative;
    assert MediaRows.resumes(h, false).isEmpty();
    h.changeProfile(1);
    assert dated.animeOverride == null && !h.masks.contains(dated) && h.preferred(dated) == dated;
    h.changeProfile(0);
    assert dated.animeOverride == Boolean.TRUE && h.masks.contains(dated);
    load();
    load(original, alternative);
    assert original.preferenceKey().equals(dated.key);
    assert h.masks.contains(original) && original.animeOverride == Boolean.TRUE;
    assert h.preferred(original) == alternative;
    assert h.options.overrides.contains("+" + original.key);
    Home.Item remake = resume(4);
    load(remake, alternative, series("2024"));
    assert remake.animeOverride == null && !h.masks.contains(remake);
    assert h.preferred(remake) == remake;
    load(dated, alternative, fiche);
    assert dated.animeOverride == Boolean.TRUE && h.masks.contains(dated);
    assert h.preferred(dated) == alternative;
    load(original, alternative);
    h.go(7);
    h.options.titleKey = original.key;
    h.options.classify(1);
    assert original.animeOverride == Boolean.FALSE;
    load(dated, alternative, fiche);
    assert dated.animeOverride == Boolean.FALSE;
  }

  private static void staleChoices() {
    setup();
    Home.Item a = resume(4);
    load(a);
    h.go(0);
    h.hideResume(false);
    Home.Item changed = resume(4);
    changed.providerId = "new-id";
    load(changed, series("2024"));
    assert !h.masks.contains(changed); // Same link with a different provider ID.
    load(a, series("1980"));
    assert h.masks.contains(a);
    Home.Item following = resume(5);
    load(a, following, series("1980"));
    assert h.masks.contains(a) && !h.masks.contains(following);
    keys(BACK);
    assert h.masks.size() == 0 && h.prefs.getStringSet("mediaLinks25", null).isEmpty();

    // A pre-2.5 import has no identity evidence. Never pick an edition by its title.
    setup();
    Home.Item old = resume(4);
    load(old);
    h.go(0);
    h.hideResume(true);
    assert h.masks.contains(old);
    h.prefs.edit().remove("mediaLinks25").apply();
    load(changed, series("2024"));
    assert !h.masks.contains(changed);
    assert MediaLinks.mayConfirm(h, changed);
    load(old);
    assert !MediaLinks.confirm(h, changed);
    assert h.masks.contains(old);
    assert !h.prefs.getStringSet("mediaLinks25", Collections.emptySet()).isEmpty();
  }

  private static void confirmation() {
    setup();
    Home.Item old = resume(4), other = resume(4);
    selectAlternative(old, other);
    // Neither dated entry matches the old, undated identifier.
    Home.Item target = series("1980"), remake = series("2024");
    load(target, remake);
    assert MediaLinks.mayConfirm(h, target) && MediaLinks.mayConfirm(h, remake);
    assert !MediaLinks.mayConfirm(h, old) && !MediaLinks.mayConfirm(h, series("1980"));
    assert !h.masks.contains(target) && !h.masks.contains(remake);
    h.loading = true;
    assert !MediaLinks.confirm(h, target);
    h.loading = false;
    h.blocked = true;
    assert !MediaLinks.confirm(h, target);
    h.blocked = false;
    // When the original is still there a reassociation would steal its preferences.
    load(target, remake, old);
    assert !MediaLinks.confirm(h, target) && h.masks.contains(old);
    load(target, remake);
    // A choice on the target must not be overwritten, even if it is in another category.
    h.options.titleKey = remake.key;
    h.options.classify(-1);
    assert !MediaLinks.confirm(h, remake);
    h.changeProfile(2);
    assert !MediaLinks.confirm(h, target);
    h.changeProfile(0);
    assert MediaLinks.confirm(h, target);
    assert !MediaLinks.confirm(h, target);
    assert h.masks.contains(target) && !h.masks.contains(remake);
    assert target.animeOverride == Boolean.TRUE && remake.animeOverride == Boolean.FALSE;
    assert h.prefs.getStringSet("sources24", Collections.emptySet())
        .contains(MediaChoice.prefix(target.key) + Home.C);
    h.changeProfile(2);
    assert !h.masks.contains(target) && target.animeOverride == null;
    h.changeProfile(0);
    load(remake);
    assert !h.masks.contains(remake) && !MediaLinks.mayConfirm(h, remake);
    load(target, remake);
    assert h.masks.contains(target) && target.animeOverride == Boolean.TRUE;
  }

  public static void main(String[] args) throws Exception {
    if (!Media25Test.class.desiredAssertionStatus()) throw new IllegalStateException("Use -ea");
    metadata();
    missingNumbers();
    enrichment();
    staleChoices();
    confirmation();
    System.out.println("Media25Test OK (genres, épisodes incomplets, préférences, éditions, profils)");
  }
}
