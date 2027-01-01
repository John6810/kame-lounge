package local.kame.cinema;

import java.nio.charset.StandardCharsets;
import java.util.*;

// A local display preference. Never store provider URIs or modify Watch Next.
final class ResumeMasks {
  private static final String SERIES = "series24:", SEP = "\u241e";
  private final Map<String, String> labels = new LinkedHashMap<>();
  private final Set<String> individualWorks = new HashSet<>();

  private void put(String id, String label) {
    labels.put(id, label);
    if (id.contains(SEP + "episode25:")) individualWorks.add(work(id));
  }

  ResumeMasks(Set<String> entries) {
    for (String line : new TreeSet<>(entries)) {
      int dot = line.indexOf('.');
      if (dot <= 0 || dot == line.length() - 1) continue;
      try {
        String key = decode(line.substring(0, dot));
        String title = decode(line.substring(dot + 1));
        if (!key.isEmpty() && !title.isEmpty()) put(key, title);
      } catch (IllegalArgumentException obsolete) {
        // An unknown entry does not invalidate other saved choices.
      }
    }
  }

  private static boolean needsId(Home.Item card) {
    return (card.type == 1 || card.type == 3 || !card.ep.isEmpty())
        && (card.season.isEmpty() || card.ep.isEmpty());
  }

  static boolean canHideEpisode(Home.Item card) {
    return card != null && (!needsId(card) || !individualId(card).isEmpty());
  }

  // An unnumbered series card (type 1) does not identify a particular episode.
  // Never reuse a series-wide ID or link shared by another card in the same app.
  private static String individualId(Home.Item card) {
    if (card.type != 3 && card.ep.isEmpty()) return "";
    boolean provider = !card.providerId.isEmpty(), content = !card.contentId.isEmpty();
    boolean link = !card.link.isEmpty();
    for (Home.Item other : card.peers == null ? card.sources : card.peers) {
      if (other == card || !card.pkg.equals(other.pkg)) continue;
      if (card.providerId.equals(other.providerId)) provider = false;
      if (card.contentId.equals(other.contentId)) content = false;
      if (card.link.equals(other.link)) link = false;
    }
    if (provider) return Catalog.episodeId(card, "p", card.providerId);
    if (content) return Catalog.episodeId(card, "c", card.contentId);
    return link ? Catalog.episodeId(card, "l", card.link) : "";
  }

  private static String key(Home.Item card) {
    if (needsId(card)) {
      String id = individualId(card);
      return id.isEmpty() ? "" : card.preferenceKey() + SEP + "episode25:" + id + SEP;
    }
    return card.preferenceKey() + SEP + card.season + SEP + card.ep;
  }

  private static String seriesKey(Home.Item card) {
    return SERIES + encode(card.preferenceKey());
  }

  private static String work(String id) {
    int sep = id.lastIndexOf(SEP);
    if (sep > 0) {
      sep = id.lastIndexOf(SEP, sep - 1);
      if (sep > 0) return id.substring(0, sep);
    }
    if (id.startsWith(SERIES)) {
      try {
        return decode(id.substring(SERIES.length()));
      } catch (IllegalArgumentException obsolete) {
        return "";
      }
    }
    return "";
  }

  void collectKeys(Set<String> keys) {
    for (String id : labels.keySet()) {
      String key = work(id);
      if (!key.isEmpty()) keys.add(key);
    }
  }

  ResumeMasks migrate(Map<String, String> moves) {
    ResumeMasks result = new ResumeMasks(Collections.emptySet());
    labels.forEach((id, label) -> {
      String previous = work(id), next = moves.get(previous);
      String target = next == null ? id : id.contains(SEP)
          ? next + id.substring(previous.length()) : SERIES + encode(next);
      result.put(target, label);
    });
    return result;
  }

  private static String encode(String text) {
    return Base64.getUrlEncoder()
        .withoutPadding()
        .encodeToString(text.getBytes(StandardCharsets.UTF_8));
  }

  private static String decode(String part) {
    return new String(Base64.getUrlDecoder().decode(part), StandardCharsets.UTF_8);
  }

  boolean contains(Home.Item item) {
    if (labels.isEmpty()) return false;
    if (labels.containsKey(key(item)) || labels.containsKey(seriesKey(item))) return true;
    // A provider can publish the episode number after the viewer has hidden this item.
    if (item.type != 3 || needsId(item) || !individualWorks.contains(item.preferenceKey())) return false;
    String prefix = item.preferenceKey() + SEP + "episode25:";
    return labels.containsKey(prefix + individualId(item) + SEP);
  }

  int size() {
    return labels.size();
  }

  void hide(Home.Item card) {
    String id = key(card);
    if (id.isEmpty()) return;
    String label =
        Home.join(
            card.title,
            card.season.isEmpty() ? "" : "S" + card.season,
            card.ep.isEmpty() ? "" : "Ép. " + card.ep,
            needsId(card) ? card.provider() : "");
    put(id, label);
  }

  void hideSeries(Home.Item card) {
    labels.put(seriesKey(card), Home.join(card.title, "Série entière"));
  }

  List<String> sortedKeys() {
    List<String> result = new ArrayList<>(labels.keySet());
    result.sort(
        Comparator.comparing((String k) -> labels.get(k), String.CASE_INSENSITIVE_ORDER)
            .thenComparing(k -> k));
    return result;
  }

  String title(String id) {
    return labels.get(id);
  }

  void show(String id) {
    labels.remove(id);
  }

  void clear() {
    labels.clear();
    individualWorks.clear();
  }

  Set<String> encodeAll() {
    Set<String> result = new LinkedHashSet<>();
    labels.forEach((key, title) -> result.add(encode(key) + "." + encode(title)));
    return result;
  }
}
