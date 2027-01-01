package local.kame.cinema;

import static local.kame.cinema.RemoteTest.*;
import static local.kame.cinema.SalonTest.*;

import java.util.*;

public final class Usage24Test {
  static Preview glacier() {
    Preview tv = setup();
    h.global.edit().putString("theme", "ice").putBoolean("cinema", true).apply();
    h.changeProfile(0);
    return tv;
  }

  static void landingPolicy() throws Exception {
    glacier();
    Home.Item first = h.item();
    draw("accueil-24");
    assert h.screen.access.targets.get(930).label.contains("suivre");
    keys(DOWN);
    assert h.item() != first;
    h.go(3);
    h.onReturnToHome();
    assert h.item() == first && h.landing().equals("resume");
    h.layout.move(2, -1);
    h.onReturnToHome();
    assert h.row == 1 && h.item() == first;
    h.layout.hidden.add(HomeLayout.Shelf.RESUME);
    h.onReturnToHome();
    assert h.row == 0 && h.item() != first;
    h.layout.hidden.remove(HomeLayout.Shelf.RESUME);
    h.go(8);
    keys(RIGHT);
    assert h.action == Home.SUGGEST;
    draw("mediatheque-24");
    keys(RIGHT, DOWN);
    assert h.action == Home.LANDING;
    draw("accueil-retour");
    keys(OK);
    assert h.landing().equals("last");
    h.go(0);
    keys(DOWN, DOWN);
    Home.Item previous = h.item();
    h.go(3);
    h.onReturnToHome();
    assert h.item() == previous;
    setting(Home.LANDING);
    keys(OK);
    assert h.landing().equals("first");
    h.onReturnToHome();
    assert h.row == 0 && h.current().index == 0;
    h.changeProfile(2);
    assert h.landing().equals("last");
    h.changeProfile(0);
    assert h.landing().equals("first");
    setting(Home.LANDING);
    keys(OK);
    assert h.landing().equals("resume");
    keys(RIGHT);
    draw("systeme-24");
    keys(DOWN, OK);
    assert h.options.mode == Options24.HEALTH;
    draw("etat-24");
    assert h.screen.access.cursor >= 0;
    keys(BACK);
    assert h.options.mode == 0 && h.action == Home.DIAG;
  }

  static void sharing() throws Exception {
    glacier();
    Home.Item a = h.item();
    String key = a.key;
    keys(OK, DOWN, DOWN, DOWN);
    draw("fiche-24");
    assert h.screen.access.cursor == 503;
    keys(OK);
    assert h.options.mode == Options24.TITLE;
    draw("options-titre");
    keys(OK);
    assert h.options.together.keys.contains(key) && h.saved().isEmpty();
    keys(DOWN, RIGHT, RIGHT);
    assert !a.anime();
    draw("classement-24");
    keys(BACK, BACK);
    h.go(4);
    assert h.current().title.equals(Options24.SHARED);
    draw("soiree-24");
    h.changeProfile(1);
    assert h.saved().isEmpty() && a.anime() && h.options.together.keys.contains(key);
    h.go(4);
    keys(OK, DOWN, DOWN, DOWN, OK, OK, BACK, BACK);
    assert h.options.together.stored.isEmpty();
    h.changeProfile(0);
    assert h.options.together.stored.isEmpty() && !a.anime();
    keys(OK, DOWN, DOWN, DOWN, OK, DOWN, RIGHT, BACK, BACK);
    assert a.anime() && h.options.overrides.isEmpty();
  }

  static void filters() throws Exception {
    glacier();
    h.go(7);
    for (int i = 0; i < 8; i++) keys(RIGHT);
    keys(DOWN, DOWN, DOWN, DOWN);
    assert h.kx == 4 && h.ky == 4;
    keys(UP);
    assert h.kx == 8 && h.ky == 3;
    keys(DOWN, LEFT, OK);
    assert h.options.mode == Options24.FILTERS;
    keys(RIGHT, DOWN, RIGHT, DOWN, RIGHT, RIGHT, RIGHT, RIGHT, RIGHT, DOWN, LEFT, LEFT, DOWN);
    draw("filtres-24");
    keys(OK);
    assert h.zone == 0 && h.item() != null && h.item().title.equals("La traversée");
    assert h.options.search.count(h) == 4 && h.current().list.size() == 1;
    Home.Item matched = h.item();
    matched.sourceGenre = "";
    assert !h.options.search.matches(matched, h);
    matched.sourceGenre = null;
    matched.sourceYear = "";
    assert !h.options.search.matches(matched, h);
    matched.sourceYear = null;
    draw("recherche-24");
    keys(BACK, MENU, RIGHT, BACK);
    assert h.filter == 1 && h.item().title.equals("La traversée");
    keys(MENU, DOWN, DOWN, DOWN, DOWN, DOWN, OK, UP, OK);
    assert h.zone == 0 && h.filter == 0 && !h.options.search.active();
    h.go(7);
    keys(UP);
    assert h.zone == 0;
    keys(BACK, MENU, RIGHT, DOWN, DOWN, DOWN, DOWN, OK);
    assert h.filter == 1;
    h.changeProfile(1);
    assert h.filter == 0 && !h.options.search.active();
  }

  static void hiding() throws Exception {
    glacier();
    Home.Item four = h.item();
    keys(UP, RIGHT, RIGHT, RIGHT);
    draw("masquer-serie");
    assert h.screen.access.cursor == 103;
    keys(OK);
    assert h.canUndo() && h.masks.contains(four) && h.masks.contains(four.sources.get(1));
    draw("annuler-masquage");
    keys(BACK);
    assert !h.canUndo() && h.masks.size() == 0;
    h.onReturnToHome();
    keys(UP, RIGHT, RIGHT, OK);
    assert h.masks.contains(four) && !h.masks.contains(four.sources.get(1));
    h.undoUntil = 0;
    keys(BACK);
    assert h.zone == 1 && h.masks.size() == 1;
    h.changeProfile(2);
    assert !h.canUndo() && h.masks.size() == 0;
  }

  static void refreshWhileMoving() throws Exception {
    Preview view = glacier();
    h.global.edit().putString("fav", ORIGINAL).apply();
    for (String id : Arrays.asList("a", "b", "c")) {
      Home.Item m = new Home.Item();
      m.app = true;
      m.title = "Appli " + id.toUpperCase(Locale.ROOT);
      m.pkg = "com.demo." + id;
      h.apps.add(m);
    }
    h.go(5);
    keys(MENU, RIGHT, OK, RIGHT);
    assert h.move != null && h.current().index == 1;
    load(episode(4), episode(5));
    assert h.move != null && h.current().index == 1;
    draw("favoris-24");
    keys(OK);
    assert h.move == null && view.launches == 0;
    assert h.order("fav").indexOf("com.demo.b") < h.order("fav").indexOf("com.demo.a");
    keys(MENU, RIGHT, OK, LEFT);
    assert h.move != null;
    String pkg = h.item().pkg;
    h.apps.removeIf(a -> a.pkg.equals(pkg));
    load(episode(4));
    keys(OK);
    assert h.move == null && view.launches == 0;
  }

  static void accessibility() throws Exception {
    glacier();
    Home.Item resume = episode(4), next = episode(5);
    next.desc = "";
    resume.synopsis = resume.desc;
    load(resume, next);
    h.onReturnToHome();
    keys(DOWN, OK, LEFT, DOWN, DOWN);
    draw(null);
    assert h.screen.access.cursor == 502;
    h.screen.access.targets.get(592).click.run();
    draw(null);
    assert !h.hasSynopsis() && h.screen.access.cursor == 500;
    assert h.saved().isEmpty();
    keys(OK);
    assert h.saved().isEmpty();
  }

  static void artAndLimits() throws Exception {
    glacier();
    Home.Item[] items = new Home.Item[14];
    for (int i = 0; i < items.length; i++) {
      Home.Item m = film("Film " + (char) ('A' + i), i < 7 ? "Drame" : "Animation", i, 0);
      m.pkg = Home.J;
      m.art = "art" + i;
      items[i] = m;
    }
    load(items);
    h.go(2);
    draw(null);
    assert h.pool.visible.size() == 7 && h.pool.idle.size() == 7;
    System.out.println("Cinéma PC · 7 cartes, 7 affiches prioritaires, 7 reportées");
    h.item().setWide("p1");
    h.refresh();
    assert h.pool.visible.iterator().next().equals("p1");
    assert h.pool.visible.contains(h.item().art);
    Home.Item mock = film("Les lumières du large", "Aventure", 2, 3);
    mock.setWide("p1");
    mock.art = "portrait";
    h.pool.fixtures.put("portrait", Scenery.landscape(0).posterFixture());
    load(mock);
    h.onReturnToHome();
    draw("panorama-24");
    mock.wide = null;
    draw("portrait-24");
    Home.Item demo = film("Voyages", "Documentaire animalier", 2, 0);
    assert !demo.anime();
    Set<String> entries = new HashSet<>();
    for (int i = 0; i < 4096; i++) entries.add("absent " + i);
    h.prefs.edit().putStringSet("list22", entries).apply();
    h.resolveList();
    h.toggle(h.item());
    assert h.selection.stored.size() == 4096 && h.saved().isEmpty();
    assert BackupStore.fits(h.selection.stored);
    h.prefs.edit().putStringSet("list22", Collections.emptySet()).apply();
    h.resolveList();
  }

  public static void main(String[] args) throws Exception {
    if (!Usage24Test.class.desiredAssertionStatus())
      throw new IllegalStateException("Utiliser -ea");
    landingPolicy();
    sharing();
    filters();
    hiding();
    refreshWhileMoving();
    accessibility();
    artAndLimits();
    System.out.println(
        "Usage24Test OK (Home, partage, diagnostic, filtres, masquage, actualisation,"
            + " accessibilité, images et limites)");
  }
}
