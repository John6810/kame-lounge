package local.kame.cinema;

import static android.view.KeyEvent.*;
import java.util.*;

/** Every proposed action points at the exact source the viewer saw. */
final class CinemaSources {
  private final Home home;
  private Home.Item card;
  private int index;

  CinemaSources(Home home) {
    this.home = home;
  }

  void open() {
    card = home.item();
    index = Math.max(0, card.sources.indexOf(home.preferred(card)));
  }

  boolean current() {
    return card != null && card == home.item() && index < card.sources.size();
  }

  void clear() {
    card = null;
  }

  private void select() {
    if (!current()) {
      home.options.closeSources();
      return;
    }
    Home.Item target = card.sources.get(index);
    int position = index;
    home.options.closeSources();
    // Use the same launch and preference checks as an explicit choice on the sheet.
    home.open(home.item());
    home.chooseSource(position);
    home.sourceChosen = true;
    try {
      home.launch(target);
    } finally {
      home.detail = home.expanded = home.sourceChosen = false;
    }
  }

  boolean key(int key) {
    if (!current() || key == KEYCODE_BACK) home.options.closeSources();
    else if (home.confirm(key) || key == KEYCODE_MEDIA_PLAY || key == KEYCODE_MEDIA_PLAY_PAUSE) select();
    else {
      int delta = key == KEYCODE_DPAD_LEFT || key == KEYCODE_DPAD_UP ? -1
          : key == KEYCODE_DPAD_RIGHT || key == KEYCODE_DPAD_DOWN ? 1 : 0;
      index = Navigation.limit(index + delta, card.sources.size());
    }
    return true;
  }

  static String action(Home.Item s) {
    if (s.type == 1) return "Ouvrir la série";
    if (s.type == 2) return "Ouvrir la saison";
    if (s.kind == 0 && s.pos > 0) return "Reprendre à " + Home.time(s.pos);
    return s.type == 3 ? "Ouvrir l’épisode" : s.type == 0 ? "Ouvrir le film" : "Ouvrir le titre";
  }

  static String destination(Home.Item s) {
    return Home.join(s.provider(),
        s.season.isEmpty() ? "" : "S" + s.season,
        s.ep.isEmpty() ? "" : "Ép. " + s.ep, action(s));
  }

  static String providers(Home.Item m) {
    Set<String> names = new LinkedHashSet<>();
    names.add(m.provider());
    for (Home.Item other : m.sources) names.add(other.provider());
    return String.join("  /  ", names).toUpperCase(Locale.FRANCE);
  }

  void draw(Home.Screen s) {
    if (!current()) return;
    final Home.Item shown = card;
    List<Home.Item> choices = card.sources;
    int first = Math.max(0, Math.min(index - 2, choices.size() - 6));
    s.txt(Brand.NAME + "     /     SOURCES", 81, 69, 17, s.gold, 860);
    s.txt(card.title, 79, 125, 38, s.white, 1095);
    s.txt("Choisir une destination", 81, 178, 21, s.white, 680);
    s.txt((index + 1) + " / " + choices.size(), 680, 178, 18, s.muted, 125);
    for (int i = first; i < Math.min(choices.size(), first + 6); i++) {
      final int row = i;
      Home.Item m = choices.get(i);
      int y = 201 + (i - first) * 67;
      boolean on = i == index;
      String text = destination(m);
      s.box(80, y, 707, 56, 12, on ? s.gold : s.panel);
      s.txt(text, 100, y + 36, 20, on ? s.ink : s.white, 666);
      s.access.add(4600 + i - first, Home.join(card.title, text, m.meta()), 80, y, 707, 56, on,
          () -> {
            if (home.options.mode == Options24.SOURCES && shown == card && current()) {
              index = row;
              select();
              home.refresh();
            }
          });
    }
    Home.Item pick = choices.get(index);
    s.box(817, 201, 381, 391, 18, s.panel);
    s.txt(pick.provider(), 844, 252, 25, s.gold, 330);
    s.lines(Home.first(pick.meta(), pick.label()), 844, 295, 319, 18, 3);
    String info = pick.type == 1 ? "Cette destination ouvre la fiche de la série. Elle ne remplace pas la reprise d’un épisode."
        : "Pour cette série, " + Brand.NAME + " retient ton choix sur ce profil si la même destination reste disponible.";
    if (pick.type == 0) info = "Selon la plateforme, la fiche du film ou le lecteur s’ouvrira.";
    s.lines(info, 844, 414, 316, 18, 6);
    s.txt("↑ ↓   Choisir       OK   Ouvrir       Retour   Annuler", 80, 669, 18, s.muted, 1060);
  }
}
