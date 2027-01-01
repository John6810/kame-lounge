package local.kame.cinema;

import static android.view.KeyEvent.*;

import java.util.*;

/** Local overlays, profile-specific classification and shared selection. */
final class Options24 {
  static final int TITLE = 1, FILTERS = 2, HEALTH = 3;
  static final String SHARED = "Soirée à deux";
  final Home h;
  Catalog.Selection together;
  Set<String> overrides = Collections.emptySet();
  String titleKey = "";
  int mode, cursor;
  final Search24 search = new Search24();

  Options24(Home owner) {
    h = owner;
  }

  void reset() {
    mode = 0;
    search.clear();
  }

  void resolve() {
    overrides = h.prefs.getStringSet("anime24", Collections.emptySet());
    for (Home.Item m : h.library) {
      Boolean pick =
          overrides.contains("+" + m.key)
              ? Boolean.TRUE
              : overrides.contains("-" + m.key) ? Boolean.FALSE : null;
      m.animeOverride = pick;
      for (Home.Item s : m.sources) s.animeOverride = pick;
    }
    together =
        h.catalogIndex.resolve(
            h.global.getStringSet("together24", Collections.emptySet()), h.blocked || h.loading);
  }

  void sharedRow() {
    if (together != null && !together.keys.isEmpty())
      h.shelf(SHARED, i -> together.keys.contains(i.key), true);
  }

  boolean validTitle() {
    return h.detail && h.item() != null && titleKey.equals(h.item().key);
  }

  void openTitle() {
    if (h.item() == null || !h.detail) return;
    titleKey = h.item().key;
    cursor = 0;
    mode = TITLE;
  }

  void openFilters() {
    search.begin(h);
    mode = FILTERS;
    cursor = 0;
  }

  void health() {
    mode = HEALTH;
    h.status = HomeStatus.service(h);
    cursor = 0;
  }

  void toggleShared() {
    boolean removing = together.keys.contains(titleKey);
    Catalog.Selection next = together.toggle(titleKey);
    if (!removing && !h.fits(next.stored)) return;
    together = next;
    h.global.edit().putStringSet("together24", next.stored).apply();
    h.toast(removing ? "Retiré de Soirée à deux" : "Ajouté à Soirée à deux");
  }

  void classify(int dir) {
    Set<String> next = new HashSet<>(overrides);
    int current = next.contains("+" + titleKey) ? 1 : next.contains("-" + titleKey) ? 2 : 0;
    next.remove("+" + titleKey);
    next.remove("-" + titleKey);
    int pick = (current + dir + 3) % 3;
    if (pick != 0) next.add((pick == 1 ? "+" : "-") + titleKey);
    if (pick != 0 && !h.fits(next)) return;
    h.prefs.edit().putStringSet("anime24", next).apply();
    resolve();
  }

  private String classification() {
    if (overrides.contains("+" + titleKey)) return "Oui";
    if (overrides.contains("-" + titleKey)) return "Non";
    return "Auto";
  }

  private String hdmiStatus() {
    if (h.inputsFailed) return "À relancer dans Entrées";
    long count = h.inputs.stream().filter(entry -> entry.state >= 0).count();
    return (count == 0 ? "Aucune" : count + (count > 1 ? " détectées" : " détectée"))
        + (h.inputsSettling ? " · en cours" : "");
  }

  private String[] labels() {
    if (mode == FILTERS) return search.labels(h);
    if (mode == TITLE)
      return new String[] {
        together.keys.contains(titleKey) ? "Retirer de Soirée à deux" : "Ajouter à Soirée à deux",
        "Classer comme anime     ‹  " + classification() + "  ›",
        "Retour à la fiche"
      };
    return new String[] {
      "Service Home",
      "Retour au réveil",
      "Entrées TV",
      "Catalogue",
      "Cache d’images en mémoire",
      "Fermer"
    };
  }

  private String[] values() {
    return new String[] {
      h.status,
      h.option(Home.WAKE) ? "Oui" : "Non",
      hdmiStatus(),
      h.loading ? "Chargement…" : h.blocked ? "Lecture incomplète" : h.library.size() + " titres",
      h.images.status(),
      ""
    };
  }

  private String help() {
    if (mode == TITLE)
      return cursor == 1
          ? "Le classement ne concerne que ce profil. Auto rétablit le choix du catalogue. Le"
                + " changement s’applique à la fermeture de la fiche."
          : "Cette liste se retrouve dans Ma liste sur les quatre profils. Les listes personnelles"
                + " et le suivi de lecture restent séparés de cette sélection.";
    if (mode == HEALTH)
      return "État local de KAME. Ouvre Entrées pour relancer la détection HDMI en cas d’erreur. Le"
                 + " cache indiqué est celui des images en mémoire vive.";
    return "Gauche et droite modifient un filtre. OK sur Afficher ouvre les résultats. Retour"
               + " annule les changements.";
  }

  boolean key(int key) {
    if (key == KEYCODE_BACK) {
      mode = 0;
      return true;
    }
    if (mode == TITLE && !validTitle()) {
      mode = 0;
      return true;
    }
    if (mode == HEALTH) {
      if (h.confirm(key)) mode = 0;
      return true;
    }
    if (key == KEYCODE_DPAD_UP || key == KEYCODE_DPAD_DOWN) {
      cursor = Navigation.limit(cursor + (key == KEYCODE_DPAD_UP ? -1 : 1), labels().length);
      return true;
    }
    int direction = key == KEYCODE_DPAD_LEFT ? -1 : key == KEYCODE_DPAD_RIGHT ? 1 : 0;
    boolean ok = h.confirm(key);
    if (!ok && direction == 0) return true;
    if (mode == TITLE) {
      if (cursor == 0 && ok) toggleShared();
      if (cursor == 1) classify(ok ? 1 : direction);
      if (cursor == 2 && ok) mode = 0;
    } else if (mode == FILTERS) {
      if (cursor < 4) search.cycle(cursor, ok ? 1 : direction);
      else if (ok && cursor == 4) {
        search.apply(h);
        mode = 0;
        h.rebuild();
        h.zone = h.item() == null ? 2 : 0;
      } else if (ok) search.resetDraft();
    }
    return true;
  }

  void draw(Home.Screen s) {
    String heading =
        mode == TITLE ? "Options du titre" : mode == HEALTH ? "Diagnostic KAME" : "Filtres rapides";
    String[] lines = labels();
    boolean info = mode == HEALTH;
    String[] vals = info ? values() : null;
    s.txt("K A M E    /    " + h.profileName(h.profile), 87, 68, 17, s.gold, 940);
    s.txt(heading, 85, 129, 39, s.white, 1050);
    s.txt(
        mode == TITLE
            ? h.item().title
            : info
                ? "Système et médiathèque"
                : "Recherche  ·  " + (h.query.isEmpty() ? "Tous les titres" : h.query),
        88,
        176,
        21,
        s.muted,
        1095);
    int stage = mode;
    for (int i = 0; i < lines.length; i++) {
      final int j = i;
      int y = 211 + i * 64;
      boolean rowInfo = info && i != lines.length - 1, on = info ? !rowInfo : i == cursor;
      s.box(86, y, 686, 54, 13, on ? s.gold : s.panel);
      s.txt(lines[i], 107, y + 35, 20, on ? s.ink : s.white, rowInfo ? 307 : 645);
      if (rowInfo) s.txt(vals[i], 422, y + 34, 18, s.gold, 335);
      s.access.add(
          4400 + stage * 10 + i,
          Home.join(lines[i], rowInfo ? vals[i] : "", on ? help() : ""),
          86,
          y,
          686,
          54,
          on,
          rowInfo
              ? null
              : () -> {
                if (mode == stage) {
                  cursor = j;
                  key(KEYCODE_DPAD_CENTER);
                  h.refresh();
                }
              });
    }
    s.box(802, 211, 392, 374, 20, 0xff111e30);
    s.box(829, 241, 48, 4, 2, s.gold);
    s.txt(
        mode == TITLE && cursor != 1
            ? "Liste commune"
            : mode == FILTERS ? "Affiner les résultats" : info ? "Sur cette TV" : "Profil actif",
        829,
        289,
        23,
        s.white,
        340);
    s.lines(help(), 829, 340, 330, 19, 8);
    s.txt(
        info
            ? "OK ou Retour    Fermer"
            : "↑ ↓    Choisir         ← →    Modifier         OK    Valider         Retour   "
                  + " Fermer",
        89,
        662,
        18,
        s.muted,
        1080);
  }
}
