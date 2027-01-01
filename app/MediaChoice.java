package local.kame.cinema;

import java.nio.charset.StandardCharsets;
import java.util.*;

/** The profile remembers a platform, never a playback URI or an episode number. */
final class MediaChoice {
  private static final String SETTING = "sources24";

  private MediaChoice() {}

  private static String prefix(Home.Item item) {
    byte[] key = item.key.getBytes(StandardCharsets.UTF_8);
    return Base64.getUrlEncoder().withoutPadding().encodeToString(key) + ".";
  }

  private static boolean series(Home.Item item) {
    return item != null && item.type >= 1 && item.type <= 3 && !item.key.isEmpty();
  }

  static void remember(Home home, Home.Item selected) {
    Home.Item card = home.item();
    if (!home.detail
        || !home.sourceChosen
        || !series(selected)
        || card == null
        || !card.key.equals(selected.key)
        || home.source < 0
        || home.source >= card.sources.size()
        || card.sources.get(home.source) != selected
        || card.sources.stream().noneMatch(src -> !src.pkg.equals(selected.pkg))) return;
    String key = prefix(selected);
    Set<String> entries = new HashSet<>(home.prefs.getStringSet(SETTING, Collections.emptySet()));
    entries.removeIf(entry -> entry.startsWith(key));
    entries.add(key + selected.pkg);
    if (BackupStore.fits(entries)) home.prefs.edit().putStringSet(SETTING, entries).apply();
    else home.toast("La préférence de plateforme n’a pas pu être enregistrée");
  }

  private static boolean sameTarget(Home.Item current, Home.Item alternative) {
    if (current.type != alternative.type
        || !current.key.equals(alternative.key)
        || !current.season.equals(alternative.season)
        || !current.ep.equals(alternative.ep)) return false;
    // Missing season/episode numbers cannot establish a cross-platform match.
    if (current.type == 3 && (current.season.isEmpty() || current.ep.isEmpty())) return false;
    if (current.type == 2 && current.season.isEmpty()) return false;
    return current.kind != 0 || (alternative.kind == 0 && alternative.pos > 0);
  }

  static Home.Item preferred(Home home, Home.Item item) {
    if (!series(item) || item.sources.size() < 2) return item;
    Set<String> entries = home.prefs.getStringSet(SETTING, Collections.emptySet());
    if (entries.isEmpty()) return item;
    String key = prefix(item);
    if (entries.contains(key + item.pkg)) return item;
    for (Home.Item other : item.sources)
      if (entries.contains(key + other.pkg) && sameTarget(item, other))
        return MediaRows.card(item, other);
    return item;
  }
}
