package local.kame.cinema;

import static android.view.KeyEvent.*;

import java.util.*;

final class Profiles {
  private static final String[] THEMES = {"gold", "ice", "mint", "rose"};
  private static final String[] COLORS = {"Or", "Glacier", "Menthe", "Rose"};
  private static final int[] ACCENTS = {0xffffd595, 0xff96cdff, 0xff8be4c2, 0xffffafcc};

  static int index(String name) {
    return Math.max(0, Arrays.asList(THEMES).indexOf(name));
  }

  static String next(String name) {
    return THEMES[(index(name) + 1) % THEMES.length];
  }

  static String label(String name) {
    return COLORS[index(name)];
  }

  static int color(String name) {
    return ACCENTS[index(name)];
  }

  static String badge(Home home, int id) {
    String name = home.profileName(id);
    if (id > 0 && name.equals("Profil " + id)) return "" + id;
    return name.isEmpty()
        ? "?"
        : name.substring(0, name.offsetByCodePoints(0, 1)).toUpperCase(Locale.FRANCE);
  }

  static void key(Home h, int k) {
    if (k == KEYCODE_BACK) {
      h.quickProfile = -1;
      h.zone = h.page == 7 ? 2 : 0;
      h.menu = h.page;
    } else if (h.confirm(k)) h.changeProfile(h.quickProfile);
    else if (k == KEYCODE_DPAD_LEFT || k == KEYCODE_DPAD_RIGHT) {
      h.quickProfile =
          Navigation.limit(h.quickProfile + (k == KEYCODE_DPAD_LEFT ? -1 : 1), HomeLayout.PROFILES);
    }
  }

  static void draw(Home h, Home.Screen s) {
    s.box(0, 0, 1280, 720, 0, 0xe5090f1c);
    s.box(114, 105, 1052, 509, 30, 0xff142237);
    s.txt(Brand.NAME + "     /     PROFILS", 166, 167, 16, s.gold, 900);
    s.txt("Qui regarde ?", 164, 222, 38, s.white, 850);
    for (int i = 0; i < HomeLayout.PROFILES; i++) {
      int id = i, x = 168 + i * 240;
      boolean on = h.quickProfile == i;
      int tint = color(h.getSharedPreferences(HomeLayout.file(id), 0).getString("theme", "gold"));
      s.box(x, 266, 222, 194, 18, on ? tint : 0xff20314a);
      s.box(x + 18, 286, 67, 67, 34, on ? s.ink : tint);
      s.txt(badge(h, i), x + 40, 331, 30, on ? tint : s.ink, 40);
      s.txt(h.profileName(i), x + 18, 397, 22, on ? s.ink : s.white, 186);
      s.txt(
          h.profile == i ? "Profil actif" : "Choisir", x + 18, 431, 16, on ? s.ink : s.muted, 180);
      s.access.add(
          710 + i,
          Home.join(h.profileName(i), h.profile == i ? "Profil actif" : "Choisir"),
          x,
          266,
          222,
          194,
          on,
          () -> {
            h.changeProfile(id);
            h.refresh();
          });
    }
    s.txt(
        "La reprise Android TV reste partagée. Les listes et les épingles sont personnelles.",
        168,
        511,
        18,
        s.muted,
        950);
    s.txt(
        "← →    Choisir           OK    Confirmer           Retour    Annuler",
        168,
        565,
        18,
        s.gold,
        950);
    s.access.add(
        715,
        "Annuler le choix du profil",
        580,
        532,
        345,
        51,
        false,
        () -> {
          key(h, KEYCODE_BACK);
          h.refresh();
        });
  }
}
