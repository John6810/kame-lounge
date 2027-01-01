package local.kame.cinema;

import static android.view.KeyEvent.*;
import static local.kame.cinema.RemoteTest.*;

import android.app.Activity;
import java.util.*;

public final class SalonTest {
  static class Preview extends Home {
    Item played;
    int launches;

    @Override
    void launch(Item m) {
      played = m;
      launches++;
    }
  }

  static Home.Item film(String title, String genre, int index, int play) {
    Home.Item m = new Home.Item();
    m.normalized = Home.norm(title);
    m.title = title;
    m.type = 0;
    m.pkg = index % 2 == 0 ? Home.J : Home.C;
    m.link = "demo:film/" + index;
    m.year = "202" + index;
    m.genre = genre;
    m.len = 6000000;
    if (play != 0) {
      m.kind = 0;
      m.pos = play * 60000L;
    }
    m.art = "p" + index;
    return m;
  }

  static void load(Home.Item... items) {
    h.library = new ArrayList<>();
    List<Home.Item> list = Arrays.asList(items);
    for (List<Home.Item> group : Catalog.groups(list)) {
      Home.Item m = group.get(0);
      m.sources = group;
      h.library.add(m);
    }
    h.library.sort((a, b) -> Long.compare(b.date, a.date));
    h.catalogIndex = new Catalog.Index(list);
    h.loading = false;
    h.resolveList();
    h.restoreRows();
  }

  static Preview setup() {
    Activity.files.clear();
    Preview tv = new Preview();
    h = tv;
    h.global = h.getSharedPreferences("kame", 0);
    h.global.edit().putBoolean("homeOnWake", true).putBoolean("motion", false).apply();
    String[] colors = {"gold", "ice", "mint", "rose"};
    for (int i = 1; i < 4; i++)
      h.getSharedPreferences(HomeLayout.file(i), 0).edit().putString("theme", colors[i]).apply();
    h.selectProfile(0);
    h.screen = h.new Screen();
    for (int i = 0; i < 6; i++) h.pool.fixtures.put("p" + i, Scenery.landscape(i));
    Home.Item four = episode(4), five = episode(5);
    four.pkg = five.pkg = Home.C;
    four.pos = 320000;
    four.len = 1440000;
    four.date = 5000;
    four.year = "2026";
    four.art = five.art = "p0";
    four.genre = "Aventure";
    four.desc =
        "Un phare s’allume chaque nuit au-dessus des nuages. À l’aube, une nouvelle île apparaît à"
            + " l’horizon.";
    Home.Item other = film("Dernier métro", "Comédie", 1, 21);
    Home.Item a = film("La traversée", "Aventure", 2, 0);
    Home.Item b = film("Brume", "Comédie", 3, 0);
    Home.Item c = film("Les dunes", "Drame", 4, 63);
    Home.Item d = film("L’archipel", "Mystère", 5, 15);
    load(four, five, other, a, b, c, d);
    h.go(0);
    assert h.item() == four;
    return tv;
  }

  static void setting(int index) {
    h.go(8);
    for (int i = 0; i < index; i++) keys(DOWN);
    assert h.action == index;
  }

  static void profilesAndMasks() throws Exception {
    Preview tv = setup();
    Home.Item four = h.item();
    draw("accueil-23");
    keys(KEYCODE_MEDIA_PLAY, OK, RIGHT, KEYCODE_MEDIA_PLAY_PAUSE);
    assert tv.launches == 2 && tv.played.ep.equals("5");
    keys(BACK);
    assert h.item() == four;
    keys(BACK, UP, RIGHT);
    assert h.quickProfile == 1;
    draw("profils-rapides");
    assert h.screen.access.targets.size() == 5;
    keys(BACK);
    assert h.quickProfile == -1 && h.zone == 0 && h.item() == four && h.profile == 0;
    keys(BACK, UP, RIGHT, RIGHT, OK);
    assert h.profile == 2 && h.page == 0 && h.theme.equals("mint") && h.option(Home.WAKE);
    setting(Home.CINEMA);
    keys(OK);
    assert h.cinema;
    keys(DOWN, OK);
    assert h.theme.equals("rose");
    draw("theme-rose");
    keys(OK, OK);
    assert h.theme.equals("ice");
    keys(DOWN);
    assert h.listOnly;
    keys(OK);
    assert !h.listOnly;
    keys(OK);
    assert h.listOnly;
    h.prefs.edit().putBoolean("motion", false).apply();
    h.go(0);
    draw("cinema");
    assert h.screen.featured() && h.screen.gold == Profiles.color("ice");
    assert h.screen.access.targets.containsKey(102);
    keys(UP, RIGHT, RIGHT);
    draw("masquer");
    keys(OK);
    assert h.masks.size() == 1 && h.masks.contains(four);
    assert h.current().list.size() == 3 && !h.current().list.contains(four);
    assert h.library.contains(four);
    h.go(1);
    assert h.rows.stream()
        .noneMatch(r -> r.title.equals("Animes en cours") && r.list.contains(four));
    Home.Item next = four.sources.get(1);
    assert !h.masks.contains(next);
    h.go(0);
    keys(BACK, UP, LEFT, LEFT, OK);
    assert h.profile == 0 && !h.cinema && !h.listOnly && h.theme.equals("gold");
    assert !h.masks.contains(four) && h.item() == four;
    h.changeProfile(2);
    assert h.masks.contains(four) && h.cinema && h.listOnly && h.theme.equals("ice");
    setting(Home.HIDDEN);
    keys(OK);
    draw("reprises-masquees");
    keys(OK, BACK);
    assert h.masks.size() == 0 && h.action == Home.HIDDEN;
    h.go(0);
    assert h.current().list.contains(four);
    setting(Home.REVIEW);
    keys(OK);
    assert h.review.active();
    keys(BACK, DOWN, OK);
    assert h.pinPanel != null;
    keys(BACK, DOWN, DOWN, DOWN);
    assert h.pinPanel == null && h.action == Home.STATUS;
    draw("diagnostic");
    assert h.screen.optionValue(Home.STATUS).equals("À vérifier");
    keys(DOWN);
    assert h.action == Home.KEEP_PINS && !h.option(Home.KEEP_PINS);
    keys(DOWN);
    draw("sauvegarde");
    assert h.action == Home.BACKUP;
    keys(DOWN, DOWN);
    assert h.action == Home.SETTINGS.length - 1;
    keys(BACK);
    assert !h.press(KEYCODE_MEDIA_PLAY, 0);
    assert tv.launches == 2;
    h.onReturnToHome();
    assert h.profile == 2 && h.page == 0;
    h.global.edit().putInt("profile22", 0).apply();
    h.afterRestore();
    assert h.profile == 0 && h.item() == four && h.option(Home.WAKE);
    keys(OK);
    draw("fiche-23");
  }

  static void suggestions() {
    setup();
    h.changeProfile(3);
    Home.Item a = film("Alizé", "Comédie", 1, 0), b = film("Boréal", "Aventure", 3, 0);
    Home.Item watch = episode(4);
    watch.genre = "Aventure";
    load(a, b, watch);
    assert h.listOnly && h.recommended().get(0) == a;
    setting(Home.SUGGEST);
    keys(OK);
    assert h.recommended().get(0) == b;
    setting(Home.SUGGEST);
    keys(OK);
    assert h.listOnly && h.recommended().get(0) == a;
    h.toggle(watch);
    assert h.recommended().get(0) == b;
    h.changeProfile(0);
    assert !h.listOnly && h.saved().isEmpty();
    assert new ResumeMasks(new HashSet<>(Arrays.asList("?", ".", "x.##"))).size() == 0;
  }

  public static void main(String[] args) throws Exception {
    profilesAndMasks();
    suggestions();
    System.out.println(
        "SalonTest OK (sélecteur rapide, thèmes, cinéma, masquage, lecture, suggestions,"
            + " réglages)");
  }
}
