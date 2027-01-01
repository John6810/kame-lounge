package local.kame.cinema;

import static android.view.KeyEvent.*;

import java.util.*;

/** Chooses one edition for a single unresolved entry of the current profile. */
final class ListReview {
  private final Home home;
  private Catalog.Selection snapshot;
  private final List<String> entries = new ArrayList<>();
  private final List<Home.Item> choices = new ArrayList<>();
  private String entry;
  private int index, choice, confirm = -1;

  ListReview(Home home) {
    this.home = home;
  }

  int count() {
    return home.selection.pending.size();
  }

  boolean active() {
    return snapshot != null;
  }

  void close() {
    snapshot = null;
    entry = null;
    entries.clear();
    choices.clear();
    index = choice = 0;
    confirm = -1;
  }

  void open() {
    close();
    snapshot = home.selection;
    entries.addAll(snapshot.pending);
    entries.sort(
        Comparator.comparing((String e) -> !snapshot.undecided.contains(e))
            .thenComparing(Catalog::titleOf)
            .thenComparing(Catalog::yearOf)
            .thenComparing(Comparator.naturalOrder()));
  }

  // A catalog arriving between OK and confirmation must never substitute an edition.
  private boolean current() {
    if (!active()) return false;
    if (home.selection == snapshot) return true;
    open();
    home.toast("Ma liste a changé • Vérifie le titre");
    return false;
  }

  private void inspect() {
    entry = entries.get(index);
    choice = 0;
    choices.clear();
    for (Home.Item m : home.library) if (snapshot.candidate(entry, m.key)) choices.add(m);
    choices.sort(
        Comparator.comparing((Home.Item m) -> Catalog.yearOf(m.key)).thenComparing(m -> m.key));
  }

  private int size() {
    if (confirm >= 0) return 2;
    return entry == null ? Math.max(1, entries.size()) : choices.size() + 1;
  }

  private int cursor() {
    return confirm >= 0 ? confirm : entry == null ? index : choice;
  }

  private void select(int position) {
    int selected = Navigation.limit(position, size());
    if (confirm >= 0) confirm = selected;
    else if (entry == null) index = selected;
    else choice = selected;
  }

  private void back() {
    if (confirm >= 0) confirm = -1;
    else if (entry != null) entry = null;
    else close();
  }

  private void activate() {
    if (entries.isEmpty()) {
      close();
    } else if (entry == null) {
      inspect();
    } else if (confirm < 0) {
      confirm = 0; // Default to cancellation, including when removal is the only action.
    } else if (confirm == 0) {
      back();
    } else {
      String key = choice < choices.size() ? choices.get(choice).key : null;
      if (home.backup.restoring() || home.loading || home.blocked) {
        home.toast("Attends le retour du catalogue complet");
        back();
        return;
      }
      Catalog.Selection updated = snapshot.review(entry, key);
      if (updated != snapshot) {
        if (key != null && !home.fits(updated.stored)) return;
        int position = index;
        home.selection = updated;
        home.saveList();
        home.restoreRows();
        open();
        select(position);
        home.toast(key == null ? "Entrée retirée de Ma liste" : "Édition enregistrée");
      }
    }
  }

  boolean press(int key) {
    boolean ok = home.confirm(key);
    if (!ok
        && key != KEYCODE_BACK
        && key != KEYCODE_DPAD_LEFT
        && key != KEYCODE_DPAD_RIGHT
        && key != KEYCODE_DPAD_UP
        && key != KEYCODE_DPAD_DOWN
        && key != KEYCODE_MENU
        && key != KEYCODE_SEARCH) return false;
    if (!current()) return true;
    if (key == KEYCODE_BACK || key == KEYCODE_DPAD_LEFT) back();
    else if (key == KEYCODE_DPAD_UP) select(cursor() - 1);
    else if (key == KEYCODE_DPAD_DOWN) select(cursor() + 1);
    else if (ok) activate();
    return true;
  }

  private static String title(String key) {
    String value = Catalog.titleOf(key);
    if (value.isEmpty()) return "Titre inconnu";
    return Home.join(
        value.substring(0, 1).toUpperCase(Locale.FRANCE) + value.substring(1), Catalog.yearOf(key));
  }

  private String choiceLabel(int i) {
    if (i == choices.size()) return "Retirer cette entrée de Ma liste";
    Home.Item m = choices.get(i);
    String type = m.type == 2 || m.type == 3 ? "Série" : m.label();
    Set<String> providers = new LinkedHashSet<>();
    for (Home.Item source : m.sources) providers.add(source.provider());
    return Home.join(
        type, Home.first(Catalog.yearOf(m.key), "Année inconnue"), String.join(", ", providers));
  }

  private String label(int i) {
    if (entries.isEmpty()) return "Retour";
    if (confirm >= 0)
      return i == 0
          ? "Annuler"
          : (choice == choices.size() ? "Confirmer le retrait" : "Confirmer cette édition");
    if (entry != null) return choiceLabel(i);
    String key = entries.get(i);
    return Home.join(
        title(key), snapshot.undecided.contains(key) ? "À identifier" : "Indisponible");
  }

  private String hint() {
    if (entries.isEmpty()) return "Aucun titre en attente pour ce profil.";
    if (home.loading || home.blocked)
      return "Le catalogue est incomplet. Les changements seront possibles au prochain chargement"
          + " complet.";
    if (entry == null)
      return "Choisis une entrée pour identifier la bonne édition ou retirer son ancienne"
          + " référence. Les autres profils restent inchangés.";
    if (confirm >= 0)
      return choice == choices.size()
          ? "Seule cette référence sera retirée du profil. Les autres titres resteront dans Ma"
              + " liste."
          : "Cette édition restera associée à ce profil, même si elle disparaît temporairement du"
              + " catalogue.";
    if (choices.isEmpty())
      return "Aucune édition disponible. Retour conserve le titre pour le prochain chargement.";
    return "Vérifie l’année et le type de programme. Retour conserve l’entrée en attente.";
  }

  void draw(Home.Screen s) {
    current();
    int count = size(), pos = cursor(), first = Math.max(0, Math.min(pos - 2, count - 6));
    String heading = entry == null ? "À identifier" : title(entry);
    String sub =
        entries.isEmpty()
            ? "Ma liste est à jour"
            : entry == null
                ? "Titres en attente"
                : confirm < 0 ? "Choisir une édition" : "Vérifier le choix";
    s.txt("MA LISTE    /    " + home.profileName(home.profile), 80, 68, 18, s.gold, 960);
    s.txt(heading, 78, 123, 38, s.white, 1094);
    s.txt(sub, 80, 178, 21, s.white, 604);
    if (!entries.isEmpty()) s.txt((pos + 1) + " / " + count, 665, 178, 18, s.muted, 132);
    s.box(800, 200, 400, 396, 18, s.panel);
    s.txt(confirm >= 0 ? "Confirmation" : "Ce profil", 828, 250, 22, s.gold, 347);
    if (confirm >= 0) s.lines(choiceLabel(choice), 828, 292, 335, 19, 3);
    s.lines(hint(), 828, confirm >= 0 ? 390 : 300, 335, 19, 7);
    for (int i = first; i < Math.min(count, first + 6); i++) {
      int y = 200 + (i - first) * 67;
      boolean on = i == pos;
      String text = label(i);
      s.box(80, y, 688, 56, 12, on ? s.gold : s.panel);
      s.txt(text, 100, y + 36, 20, on ? s.ink : s.white, 645);
      final int row = i, stage = confirm >= 0 ? 2 : entry != null ? 1 : 0;
      final Catalog.Selection shown = snapshot;
      String spoken = Home.join(heading, confirm >= 0 ? choiceLabel(choice) : "", text);
      s.access.add(
          2200 + stage * 10 + i - first,
          spoken,
          80,
          y,
          688,
          56,
          on,
          () -> {
            if (shown != snapshot || stage != (confirm >= 0 ? 2 : entry != null ? 1 : 0)) return;
            if (current()) {
              select(row);
              activate();
            }
            home.refresh();
          });
    }
    s.txt("↑ ↓   Choisir       OK   Valider       Retour   Revenir", 80, 670, 18, s.muted, 1060);
  }
}
