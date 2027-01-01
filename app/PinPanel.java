package local.kame.cinema;

import static android.view.KeyEvent.*;

import java.util.*;
import local.kame.cinema.Home.Item;
import local.kame.cinema.Home.Screen;

/** Remote-first editor. Editing a shortcut never tunes the associated TV input. */
final class PinPanel {
  private enum Mode {
    LIST,
    ACTION,
    MOVE,
    SOURCE,
    REMOVE,
    ASSOCIATE
  }

  private static final String MOVE = "Déplacer",
      RETRY = "Réessayer la détection",
      ASSOCIATE = "Réassocier",
      REMOVE = "Détacher";
  private final Home home;
  private final HomeLayout owner;
  private final List<String> order;
  private final Map<String, Item> candidates = new LinkedHashMap<>();
  private final Set<String> invalidated = new HashSet<>();
  private Mode mode = Mode.LIST;
  private int index, action, original, source, answer;

  PinPanel(Home home) {
    this.home = home;
    owner = home.layout;
    home.rememberPinNames();
    order = new ArrayList<>(owner.pins);
  }

  private String selected() {
    return order.isEmpty() ? "" : order.get(index);
  }

  private String title(String id) {
    Item candidate = candidates.get(id);
    if (candidate != null) return candidate.title;
    return owner.pinNames.getOrDefault(id, id.startsWith("input:") ? "Entrée TV" : id.substring(4));
  }

  private Item available(String id) {
    for (Item item : home.inputs) if (id.equals(home.identity(item))) return item;
    for (Item item : home.apps) if (id.equals(home.identity(item))) return item;
    return null;
  }

  private String status(String id) {
    if (candidates.containsKey(id) && invalidated.contains(id))
      return "Entrée modifiée · Retour pour actualiser";
    Item item = available(id);
    if (item != null) return item.app ? "Application" : item.extra;
    if (id.startsWith("input:") && home.inputsSettling) return "Détection…";
    return "Indisponible";
  }

  // Reusing an identifier and label after a removal must not silently validate
  // the old confirmation. Keep the existing list stable until it is reopened.
  void inputsChanged() {
    for (String id : candidates.keySet()) {
      Item item = available(id);
      if (item == null || !home.confirmedInput(item) || !item.title.equals(title(id)))
        invalidated.add(id);
    }
  }

  private List<String> actions() {
    List<String> result = new ArrayList<>();
    if (order.size() > 1) result.add(MOVE);
    if (selected().startsWith("input:")) {
      result.add(RETRY);
      result.add(ASSOCIATE);
    }
    result.add(REMOVE);
    return result;
  }

  private void back() {
    switch (mode) {
      case MOVE:
        order.add(original, order.remove(index));
        index = original;
        mode = Mode.LIST;
        break;
      case ASSOCIATE:
        mode = Mode.SOURCE;
        break;
      case SOURCE:
      case REMOVE:
        mode = Mode.ACTION;
        candidates.clear();
        break;
      case ACTION:
        mode = Mode.LIST;
        break;
      default:
        home.pinPanel = null;
    }
  }

  private void chooseAction(String choice) {
    if (choice.equals(MOVE)) {
      mode = Mode.MOVE;
      original = index;
    } else if (choice.equals(RETRY)) {
      home.retryInputs();
      mode = Mode.LIST;
    } else if (choice.equals(ASSOCIATE)) {
      // Freeze the choices, so a hotplug event cannot silently change the target of OK.
      candidates.clear();
      invalidated.clear();
      for (Item item : home.inputs) {
        String id = home.identity(item);
        if (item.state >= 0 && !owner.pins.contains(id)) candidates.put(id, item);
      }
      if (candidates.isEmpty()) {
        home.toast("Aucune autre entrée disponible et non épinglée");
        return;
      }
      source = 0;
      mode = Mode.SOURCE;
    } else {
      answer = 0;
      mode = Mode.REMOVE;
    }
  }

  private String replacement() {
    return new ArrayList<>(candidates.keySet()).get(source);
  }

  private void confirm() {
    if (answer == 0) {
      back();
      return;
    }
    if (mode == Mode.REMOVE) {
      owner.togglePin(selected());
      order.remove(index);
      index = Navigation.limit(index, order.size());
      home.toast("Épingle retirée");
    } else {
      String id = replacement();
      Item actual = available(id);
      if (invalidated.contains(id)
          || actual == null
          || !home.confirmedInput(actual)
          || !actual.title.equals(title(id))
          || !owner.replacePin(selected(), id, actual.title)) {
        home.toast("Entrée modifiée ou indisponible. Choisis une autre entrée.");
        mode = Mode.ACTION;
        candidates.clear();
        return;
      }
      order.set(index, id);
      candidates.clear();
      home.toast("Épingle réassociée");
    }
    home.savePins();
    mode = Mode.LIST;
  }

  void press(int key) {
    if (home.layout != owner || home.pinPanel != this) return;
    if (key == KEYCODE_BACK) {
      back();
      return;
    }
    boolean ok = home.confirm(key);
    int dy = key == KEYCODE_DPAD_UP ? -1 : key == KEYCODE_DPAD_DOWN ? 1 : 0;
    int dx = key == KEYCODE_DPAD_LEFT ? -1 : key == KEYCODE_DPAD_RIGHT ? 1 : 0;
    switch (mode) {
      case LIST:
        if (order.isEmpty()) {
          if (ok || dx < 0) back();
          return;
        }
        index = Navigation.limit(index + dy, order.size());
        if (ok || dx > 0) {
          action = 0;
          mode = Mode.ACTION;
        } else if (dx < 0) back();
        break;
      case ACTION:
        List<String> options = actions();
        action = Navigation.limit(action + dy, options.size());
        if (ok) chooseAction(options.get(action));
        else if (dx < 0) back();
        break;
      case MOVE:
        if (ok) {
          owner.pins.clear();
          owner.pins.addAll(order);
          home.savePins();
          mode = Mode.LIST;
          home.toast("Ordre des épingles enregistré");
        } else {
          int target = Navigation.limit(index + dx + dy, order.size());
          Collections.swap(order, index, target);
          index = target;
        }
        break;
      case SOURCE:
        source = Navigation.limit(source + dy, candidates.size());
        if (ok) {
          answer = 0;
          mode = Mode.ASSOCIATE;
        } else if (dx < 0) back();
        break;
      default:
        answer = Navigation.limit(answer + dx + dy, 2);
        if (ok) confirm();
    }
  }

  private void activate(int code) {
    press(code);
    home.refresh();
  }

  private void button(Screen s, int index, int y, String label, boolean on, Runnable click) {
    s.box(795, y, 383, 51, 11, on ? s.gold : 0xff25354c);
    s.txt(label, 816, y + 34, 20, on ? s.ink : s.white, 347);
    Mode drawn = mode;
    String spoken = order.isEmpty() ? label : label + ", " + title(selected());
    if (mode == Mode.ASSOCIATE) spoken += " vers " + title(replacement());
    else if (mode == Mode.REMOVE) spoken += ", retrait du profil actif";
    s.access.add(
        7100 + index,
        spoken,
        795,
        y,
        383,
        51,
        on,
        () -> {
          if (mode == drawn && home.pinPanel == this && home.layout == owner) click.run();
        });
  }

  private void drawRows(Screen s) {
    boolean choosing = mode == Mode.SOURCE || mode == Mode.ASSOCIATE;
    List<String> ids = choosing ? new ArrayList<>(candidates.keySet()) : order;
    int cursor = choosing ? source : index;
    int start = Math.max(0, Math.min(cursor - 2, ids.size() - 6));
    boolean handling = mode == Mode.LIST || mode == Mode.MOVE || mode == Mode.SOURCE;
    if (ids.isEmpty()) {
      s.txt("Aucune épingle", 74, 207, 30, s.white, 580);
      s.lines(
          "Maintiens OK sur une application ou une entrée TV, puis choisis Épingler.",
          74,
          257,
          574,
          20,
          4);
      return;
    }
    s.txt((cursor + 1) + " / " + ids.size(), 615, 90, 18, s.muted, 127);
    for (int i = start; i < Math.min(start + 6, ids.size()); i++) {
      String id = ids.get(i), name = title(id), status = status(id);
      int y = 131 + (i - start) * 84;
      boolean highlight = cursor == i, on = handling && highlight;
      s.box(68, y, 664, 74, 14, on ? s.gold : highlight ? 0xff33455f : s.panel);
      s.txt(Integer.toString(i + 1), 93, y + 46, 22, on ? s.ink : s.gold, 50);
      s.txt(name, 153, y + 32, 22, on ? s.ink : s.white, 552);
      s.txt(status, 153, y + 58, 17, on ? s.ink : s.muted, 550);
      if (!handling || (mode == Mode.MOVE && !on)) continue;
      int position = i;
      Mode drawn = mode;
      String spoken = name + ", " + status + ", position " + (i + 1) + " sur " + ids.size();
      s.access.add(
          7000 + i - start,
          spoken + (mode == Mode.MOVE ? ", enregistrer" : ""),
          68,
          y,
          664,
          74,
          on,
          () -> {
            if (home.pinPanel != this || mode != drawn) return;
            if (choosing) source = position;
            else index = position;
            activate(KEYCODE_DPAD_CENTER);
          });
    }
  }

  void draw(Screen s) {
    s.txt(Brand.NAME + "    /    " + home.profileName(home.profile), 70, 49, 18, s.gold, 680);
    boolean choosing = mode == Mode.SOURCE || mode == Mode.ASSOCIATE;
    s.txt(choosing ? "Nouvelle entrée" : "Gérer les épingles", 68, 96, 36, s.white, 520);
    drawRows(s);
    s.box(765, 131, 444, 494, 20, s.panel);
    s.txt(order.isEmpty() ? "Épinglés" : title(selected()), 795, 185, 26, s.white, 385);
    String help = "↑ ↓   Épingles       OK   Actions       Retour   Réglages";
    if (order.isEmpty()) {
      button(s, 0, 237, "Retour aux réglages", true, () -> activate(KEYCODE_BACK));
      help = "Retour   Réglages";
    } else if (mode == Mode.REMOVE || mode == Mode.ASSOCIATE) {
      String prompt =
          mode == Mode.REMOVE
              ? "Détacher cette épingle du profil actif ?"
              : "Remplacer cette épingle par « " + title(replacement()) + " » ?";
      s.lines(prompt, 795, 237, 379, 20, 5);
      for (int i = 0; i < 2; i++) {
        int wanted = i;
        Mode drawn = mode;
        String label =
            i == 0 ? "Annuler" : mode == Mode.REMOVE ? "Détacher" : "Confirmer le remplacement";
        button(
            s,
            i,
            400 + i * 65,
            label,
            answer == i,
            () -> {
              if (mode == drawn) {
                answer = wanted;
                activate(KEYCODE_DPAD_CENTER);
              }
            });
      }
      help = "↑ ↓   Choisir       OK   Valider       Retour   Annuler";
    } else if (mode == Mode.MOVE) {
      s.txt("Position " + (index + 1) + " sur " + order.size(), 795, 226, 20, s.gold, 380);
      String[] names = {"Remonter", "Descendre", "Enregistrer", "Annuler"};
      int[] keys = {KEYCODE_DPAD_UP, KEYCODE_DPAD_DOWN, KEYCODE_DPAD_CENTER, KEYCODE_BACK};
      for (int i = 0; i < names.length; i++) {
        int key = keys[i];
        if ((i != 0 || index > 0) && (i != 1 || index + 1 < order.size()))
          button(s, i, 263 + i * 66, names[i], false, () -> activate(key));
      }
      help = "↑ ↓   Déplacer       OK   Enregistrer       Retour   Annuler";
    } else if (mode == Mode.SOURCE) {
      s.lines(
          "Sélectionne la nouvelle entrée. La position de l’épingle sera conservée. "
              + "Aucune entrée ne sera ouverte.",
          795,
          239,
          378,
          20,
          6);
      button(s, 0, 433, "Annuler", false, () -> activate(KEYCODE_BACK));
      help = "↑ ↓   Entrées       OK   Choisir       Retour   Annuler";
    } else {
      List<String> options = actions();
      for (int i = 0; i < options.size(); i++) {
        int wanted = i;
        String id = selected();
        button(
            s,
            i,
            226 + i * 66,
            options.get(i),
            mode == Mode.ACTION && action == i,
            () -> {
              if (!id.equals(selected()) || (mode != Mode.ACTION && mode != Mode.LIST)) return;
              mode = Mode.ACTION;
              action = wanted;
              activate(KEYCODE_DPAD_CENTER);
            });
      }
      s.lines(
          owner.hidden.contains(HomeLayout.Shelf.PINS)
              ? "Cette rangée est masquée sur l’accueil."
              : "Les modifications concernent ce profil uniquement.",
          795,
          538,
          378,
          18,
          3);
      if (mode == Mode.ACTION) help = "↑ ↓   Actions       OK   Choisir       Retour   Épingles";
    }
    s.txt(help, 70, 683, 18, s.muted, 1115);
  }
}
