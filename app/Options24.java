package local.kame.cinema;

import static android.view.KeyEvent.*;

import java.util.*;

/** Local overlays, profile-specific classification and shared selection. */
final class Options24 {
  static final int TITLE = 1, FILTERS = 2, HEALTH = 3, SOURCES = 4, LINK = 5;
  static final String SHARED = "Soirée à deux";
  final Home h;
  Catalog.Selection together;
  Set<String> overrides = Collections.emptySet();
  String titleKey = "";
  private Home.Item linkTarget;
  private int titleProfile;
  int mode, cursor;
  final Search24 search = new Search24();
  final CinemaSources sources;

  Options24(Home owner) {
    h = owner;
    sources = new CinemaSources(h);
  }

  void openSources() {
    sources.open();
    mode = SOURCES;
  }

  void closeSources() {
    sources.clear();
    linkTarget = null;
    mode = 0;
  }

  void reset() {
    closeSources();
    search.clear();
  }

  void resolve() {
    MediaLinks.sync(h);
    Set<String> stored = h.prefs.getStringSet("anime24", Collections.emptySet());
    overrides = new HashSet<>();
    for (Home.Item m : h.library) {
      Boolean pick =
          stored.contains("+" + m.preferenceKey())
              ? Boolean.TRUE
              : stored.contains("-" + m.preferenceKey()) ? Boolean.FALSE : null;
      if (pick != null) overrides.add((pick ? "+" : "-") + m.key);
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

  boolean titleMode() {
    return mode == TITLE || mode == LINK;
  }

  boolean validTitle() {
    return h.detail && h.item() != null && h.profile == titleProfile && titleKey.equals(h.item().key)
        && (linkTarget == null || linkTarget == h.item());
  }

  void openTitle() {
    if (h.item() == null || !h.detail) return;
    titleKey = h.item().key;
    titleProfile = h.profile;
    linkTarget = MediaLinks.mayConfirm(h, h.item()) ? h.item() : null;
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
    saveShared(next);
    h.toast(removing ? "Retiré de Soirée à deux" : "Ajouté à Soirée à deux");
  }

  void saveShared(Catalog.Selection next) {
    if (h.backup.restoring()) return;
    together = next;
    h.global.edit().putStringSet("together24", next.stored).apply();
  }

  void classify(int dir) {
    Set<String> next = new HashSet<>(h.prefs.getStringSet("anime24", Collections.emptySet()));
    String work = h.item() != null && titleKey.equals(h.item().key) ? h.item().preferenceKey() : titleKey;
    int current = next.contains("+" + work) ? 1 : next.contains("-" + work) ? 2 : 0;
    next.remove("+" + work);
    next.remove("-" + work);
    int pick = (current + dir + 3) % 3;
    if (pick != 0) next.add((pick == 1 ? "+" : "-") + work);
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
    if (mode == LINK)
      return new String[] {"Annuler", "Rattacher à cette édition · " + Catalog.yearOf(titleKey)};
    if (mode == FILTERS) {
      String[] result = search.labels(h);
      if (search.genres.size() <= 1) result[1] = "Genre indisponible";
      if (search.years.size() <= 1) result[2] = "Année indisponible";
      return result;
    }
    String share = together.keys.contains(titleKey) ? "Retirer de Soirée à deux" : "Ajouter à Soirée à deux";
    String anime = "Classer comme anime     ‹  " + classification() + "  ›";
    return linkTarget != null
      ? new String[] {share, anime, "Retrouver les anciens choix", "Retour à la fiche"}
      : new String[] {share, anime, "Retour à la fiche"};
  }

  private boolean unavailable(int index) {
    return mode == FILTERS && (index == 1 && search.genres.size() <= 1
        || index == 2 && search.years.size() <= 1);
  }

  private String help() {
    if (mode == LINK || mode == TITLE && linkTarget != null && cursor == 2)
      return "D’anciens choix sans année portent ce titre. Rattache leur classement, leurs masquages et leur plateforme à cette édition seulement si c’est bien la même œuvre.";
    if (mode == TITLE && cursor == labels().length-1) return "Ferme les options pour revenir à la fiche.";
    if (mode == TITLE)
      return cursor == 1
          ? "Le classement ne concerne que ce profil. Auto rétablit le choix du catalogue. Le"
                + " changement s’applique à la fermeture de la fiche."
          : "Cette liste se retrouve dans Ma liste sur les quatre profils. Les listes personnelles"
                + " et le suivi de lecture restent séparés de cette sélection.";
    if (unavailable(cursor)) return "Le catalogue chargé ne fournit aucun choix pour ce filtre. Les autres critères restent disponibles.";
    return "Gauche et droite modifient un filtre. OK sur Afficher ouvre les résultats. Retour"
               + " annule les changements.";
  }

  boolean key(int key) {
    if (mode == SOURCES) return sources.key(key);
    if (titleMode() && !validTitle()) {
      closeSources();
      return true;
    }
    if (key == KEYCODE_BACK) {
      if (mode == LINK) {
        mode = TITLE;
        cursor = 2;
      } else closeSources();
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
    if (mode == LINK) {
      if (!ok) return true;
      if (cursor == 0) {
        mode = TITLE;
        cursor = 2;
      } else {
        boolean saved = MediaLinks.confirm(h, linkTarget);
        h.toast(saved ? "Choix rattachés à cette édition" : "Rattachement indisponible");
        openTitle();
      }
    } else if (mode == TITLE) {
      if (cursor == 0 && ok) toggleShared();
      if (cursor == 1) {
        classify(ok ? 1 : direction);
        if (linkTarget != null && !MediaLinks.mayConfirm(h, linkTarget)) linkTarget = null;
      }
      if (cursor >= 2 && ok) {
        if (cursor == 2 && linkTarget != null) {
          mode = LINK;
          cursor = 0;
        } else closeSources();
      }
    } else if (mode == FILTERS) {
      if (unavailable(cursor)) return true;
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
    if (mode == SOURCES) {
      sources.draw(s);
      return;
    }
    if (mode == HEALTH) {
      Diagnostic25.draw(h, s, hdmiStatus());
      return;
    }
    String heading = mode == LINK ? "Confirmer l’édition" : mode == TITLE ? "Options du titre" : "Filtres rapides";
    String[] lines = labels();
    s.txt(Brand.NAME + "    /    " + h.profileName(h.profile), 87, 68, 17, s.gold, 940);
    s.txt(heading, 85, 129, 39, s.white, 1050);
    s.txt(
        titleMode()
            ? Home.join(h.item().title, Catalog.yearOf(titleKey))
            : "Recherche  ·  " + (h.query.isEmpty() ? "Tous les titres" : h.query),
        88,
        176,
        21,
        s.muted,
        1095);
    int stage = mode;
    Home.Item shown = h.item();
    for (int i = 0; i < lines.length; i++) {
      final int j = i;
      int y = 211 + i * 64;
      boolean rowInfo = unavailable(i), on = i == cursor;
      s.box(86, y, 686, 54, 13, on ? s.gold : s.panel);
      s.txt(lines[i], 107, y + 35, 20, on ? s.ink : rowInfo ? s.muted : s.white, 645);
      s.access.add(
          4400 + stage * 10 + i,
          Home.join(lines[i], on ? help() : ""),
          86,
          y,
          686,
          54,
          on,
          rowInfo
              ? null
              : () -> {
                if (mode == stage && (mode == FILTERS || shown == h.item())) {
                  cursor = j;
                  key(KEYCODE_DPAD_CENTER);
                  h.refresh();
                }
              });
    }
    s.box(802, 211, 392, 374, 20, 0xff111e30);
    s.box(829, 241, 48, 4, 2, s.gold);
    s.txt(
        mode == TITLE && cursor == 0
            ? "Liste commune"
            : mode == FILTERS ? "Affiner les résultats" : "Profil actif",
        829,
        289,
        23,
        s.white,
        340);
    s.lines(help(), 829, 340, 330, 19, 8);
    s.txt(
        mode == LINK ? "↑ ↓    Choisir         OK    Valider         Retour    Annuler" :
        "↑ ↓    Choisir         ← →    Modifier         OK    Valider         Retour    Fermer",
        89,
        662,
        18,
        s.muted,
        1080);
  }
}
