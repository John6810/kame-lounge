package local.kame.cinema;

import java.nio.charset.StandardCharsets;
import java.util.*;

// A local display preference. Never store provider URIs or modify Watch Next.
final class ResumeMasks {
  private final Map<String, String> labels = new LinkedHashMap<>();

  ResumeMasks(Set<String> entries) {
    for (String line : new TreeSet<>(entries)) {
      int dot = line.indexOf('.');
      if (dot <= 0 || dot == line.length() - 1) continue;
      try {
        String key = decode(line.substring(0, dot));
        String title = decode(line.substring(dot + 1));
        if (!key.isEmpty() && !title.isEmpty()) labels.put(key, title);
      } catch (IllegalArgumentException obsolete) {
        // An unknown entry does not invalidate other saved choices.
      }
    }
  }

  private static String key(Home.Item card) {
    return card.key + "\u241e" + card.season + "\u241e" + card.ep;
  }

  private static String seriesKey(Home.Item card) {
    // Episode masks always contain two separators, even for an unnumbered title.
    return "series24:" + encode(card.key);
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
    return labels.containsKey(key(item)) || labels.containsKey(seriesKey(item));
  }

  int size() {
    return labels.size();
  }

  void hide(Home.Item card) {
    String label =
        Home.join(
            card.title,
            card.season.isEmpty() ? "" : "S" + card.season,
            card.ep.isEmpty() ? "" : "Ép. " + card.ep);
    labels.put(key(card), label);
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
  }

  Set<String> encodeAll() {
    Set<String> result = new LinkedHashSet<>();
    labels.forEach((key, title) -> result.add(encode(key) + "." + encode(title)));
    return result;
  }
}
