package local.kame.cinema;

import android.content.SharedPreferences;
import java.util.*;

/** Reconnect only the current profile's choices to an edition with matching source evidence. */
final class MediaLinks {
  private static final String SETTING = "mediaLinks25", SEP = "\u241f";

  private MediaLinks() {}

  private static String alias(Catalog.Index index, String key, Set<String> previous) {
    // A name alone is not proof, even if a single remake remains.
    if (previous == null || index.byKey.containsKey(key)) return null;
    String family = key.substring(0, key.lastIndexOf(SEP) + 1);
    String candidate = index.aliases.get(family);
    if (candidate == null || candidate.isEmpty()) return null;
    if (!key.endsWith(SEP) && !candidate.endsWith(SEP)) return null;
    Set<String> current = index.byKey.get(candidate);
    boolean match = false;
    for (String id : previous) {
      String target = index.identities.get(id);
      if (target == null) continue;
      if (!candidate.equals(target)) return null;
      match = true;
    }
    // A link may be recycled. Never let it override contradictory provider identifiers.
    for (String type : Arrays.asList("p", "c")) {
      if (previous.stream().anyMatch(id -> id.startsWith(type))
          && current.stream().anyMatch(id -> id.startsWith(type))
          && current.stream().noneMatch(id -> id.startsWith(type) && previous.contains(id)))
        return null;
    }
    return match ? candidate : null;
  }

  private static Set<String> activeKeys(Home h, Set<String> anime, Set<String> sources) {
    Set<String> active = new TreeSet<>();
    for (String entry : anime) if (entry.length() > 1) active.add(entry.substring(1));
    for (String entry : sources) active.add(MediaChoice.work(entry));
    h.masks.collectKeys(active);
    active.removeIf(key -> !key.contains(SEP));
    return active;
  }

  static boolean mayConfirm(Home h, Home.Item card) {
    if (card == null || h.loading || h.blocked || h.backup.restoring()) return false;
    String family = card.family() + SEP;
    if (!card.key.startsWith(family) || !card.key.substring(family.length()).matches("[0-9]{4}")
        || h.catalogIndex.byKey.containsKey(family) || !h.catalogIndex.byKey.containsKey(card.key))
      return false;
    if (h.library.stream().noneMatch(group -> group.key.equals(card.key) && group.sources.contains(card)))
      return false;
    Set<String> active = activeKeys(h, h.prefs.getStringSet("anime24", Collections.emptySet()),
        h.prefs.getStringSet("sources24", Collections.emptySet()));
    return active.contains(family) && !active.contains(card.key);
  }

  static boolean confirm(Home h, Home.Item card) {
    if (!mayConfirm(h, card) || !sync(h, card)) return false;
    h.options.resolve();
    return true;
  }

  static void sync(Home h) {
    sync(h, null);
  }

  private static boolean sync(Home h, Home.Item confirmed) {
    for (Home.Item group : h.library) {
      for (Home.Item source : group.sources) {
        source.linkedKey = null;
        source.peers = group.sources;
      }
    }
    if (h.loading || h.blocked || h.backup.restoring()) return false;
    SharedPreferences prefs = h.prefs;
    Set<String> anime = prefs.getStringSet("anime24", Collections.emptySet());
    Set<String> sources = prefs.getStringSet("sources24", Collections.emptySet());
    Set<String> saved = prefs.getStringSet(SETTING, Collections.emptySet());
    Set<String> active = activeKeys(h, anime, sources);
    if (active.isEmpty() && saved.isEmpty()) return false;

    Map<String, Set<String>> evidence = new HashMap<>();
    for (String row : saved) {
      int split = row.indexOf(':');
      if (split <= 0) continue;
      String work = row.substring(split + 1);
      if (active.contains(work))
        evidence.put(work, new TreeSet<>(Arrays.asList(row.substring(0, split).split(","))));
    }

    // Promote an undated key once. If a date later disappears, keep the dated
    // preference on disk and bind it temporarily, never to a different known year.
    Map<String, String> moves = new HashMap<>(), temporary = new HashMap<>();
    if (confirmed != null) moves.put(confirmed.family() + SEP, confirmed.key);
    for (String key : active) {
      if (confirmed != null && key.endsWith(SEP)) continue;
      String match = alias(h.catalogIndex, key, evidence.get(key));
      if (match == null || active.contains(match)) continue;
      if (key.endsWith(SEP)) moves.put(key, match);
      else temporary.merge(match, key, (a, b) -> "");
    }
    for (Home.Item group : h.library) {
      String held = temporary.get(group.key);
      if (held != null && !held.isEmpty())
        for (Home.Item source : group.sources) source.linkedKey = held;
    }

    // Only keep fingerprints for active choices. Bound the evidence per work,
    // including across episode rotations and long periods offline.
    Set<String> next = new LinkedHashSet<>();
    for (String key : active) {
      String target = moves.getOrDefault(key, key);
      Set<String> current = h.catalogIndex.byKey.get(target);
      // On an explicit reassociation discard the old edition's fingerprints.
      Set<String> old = confirmed != null && moves.containsKey(key) ? Collections.emptySet()
          : evidence.getOrDefault(key, Collections.emptySet());
      if (current == null) current = old;
      Set<String> ids = new LinkedHashSet<>();
      for (String kind : Arrays.asList("p", "c", "l")) {
        Set<String> pool = current.stream().anyMatch(s -> s.startsWith(kind)) ? current : old;
        pool.stream().filter(s -> s.startsWith(kind)).limit(3).forEach(ids::add);
      }
      if (!ids.isEmpty()) next.add(String.join(",", ids) + ":" + target);
    }
    if (!BackupStore.fits(next)) return false;
    SharedPreferences.Editor editor = prefs.edit();
    if (!moves.isEmpty()) {
      Set<String> updatedAnime = new HashSet<>(), updatedSources = new HashSet<>();
      for (String entry : anime) {
        String to = entry.isEmpty() ? null : moves.get(entry.substring(1));
        updatedAnime.add(to == null ? entry : entry.substring(0, 1) + to);
      }
      for (String entry : sources) {
        String to = moves.get(MediaChoice.work(entry));
        updatedSources.add(to == null ? entry : MediaChoice.prefix(to) + entry.substring(entry.indexOf('.') + 1));
      }
      ResumeMasks masks = h.masks.migrate(moves);
      Set<String> encoded = masks.encodeAll();
      if (!BackupStore.fits(updatedAnime) || !BackupStore.fits(updatedSources)
          || !BackupStore.fits(encoded)) return false;
      if (!updatedAnime.equals(anime)) editor.putStringSet("anime24", updatedAnime);
      if (!updatedSources.equals(sources)) editor.putStringSet("sources24", updatedSources);
      if (!encoded.equals(h.masks.encodeAll())) {
        editor.putStringSet("hiddenResume23", encoded);
        h.masks = masks;
        if (h.settings == Home.MASKS) h.maskedIds = masks.sortedKeys();
      }
      if (h.undoMask != null) h.undoMask = new ResumeMasks(h.undoMask).migrate(moves).encodeAll();
    }
    if (!next.equals(saved) || !moves.isEmpty()) editor.putStringSet(SETTING, next).apply();
    return true;
  }
}
