package local.kame.cinema;

import java.util.*;
import java.util.function.BiPredicate;

/** Select a source for the requested row without changing the catalog representative. */
final class MediaRows {
  private MediaRows() {}

  static Home.Item card(Home.Item group, Home.Item source) {
    source.sources = group.sources;
    return source;
  }

  static List<Home.Item> select(
      List<Home.Item> library, BiPredicate<Home.Item, Home.Item> matches) {
    List<Home.Item> cards = new ArrayList<>();
    for (Home.Item group : library) {
      for (Home.Item source : group.sources) {
        if (!matches.test(group, source)) continue;
        cards.add(card(group, source));
        break;
      }
    }
    cards.sort((a, b) -> Long.compare(b.date, a.date));
    return cards;
  }

  static List<Home.Item> resumes(Home home, boolean animeOnly) {
    return select(
        home.library,
        (group, source) ->
            source.kind == 0
                && !home.masks.contains(source)
                && (!animeOnly || source.anime() || group.anime()));
  }

  static List<Home.Item> latestAnime(List<Home.Item> library) {
    return select(
        library,
        (group, source) ->
            source.type == 3
                && (source.kind > 0 || group.kind < 0)
                && (source.anime() || group.anime()));
  }

  static Home.Item activity(Home.Item group, ResumeMasks masks) {
    for (Home.Item source : group.sources) {
      if (source.kind < 0) break;
      if (source.kind > 0 || !masks.contains(source)) return source;
    }
    return null;
  }

  static Set<String> tags(Home.Item item) {
    Set<String> tags = new HashSet<>();
    for (String genre : item.genre.split("[,;]")) {
      String tag = Home.Item.searchable(genre);
      if (!tag.isEmpty()) tags.add(tag);
    }
    if (!item.label().isEmpty()) tags.add(Home.Item.searchable(item.label()));
    if (item.anime()) tags.add("anime");
    return tags;
  }
}
