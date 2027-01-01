package local.kame.cinema;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;

final class Catalog {
  static class Source {
    String normalized = "", pkg = "", link = "", year = "", season = "", ep = "", key = "";
    String providerId = "", contentId = "";
    int type = -1, kind = -1;
    long pos, len, date;

    // A season or episode date is not a series premiere year.
    String family() {
      return normalized + "\u241f" + (type == 2 || type == 3 ? 1 : type);
    }

    String edition() {
      return type == 0 || type == 1 ? year : "";
    }
  }

  private static final Comparator<Source> PRIORITY =
      Comparator.comparingInt((Source s) -> s.kind == 0 ? 0 : s.kind > 0 ? 1 : 2)
          .thenComparing((a, b) -> Long.compare(b.date, a.date))
          .thenComparingInt(s -> s.kind)
          .thenComparing(s -> s.pkg)
          .thenComparing(s -> s.link)
          .thenComparing(s -> s.season)
          .thenComparing(s -> s.ep)
          .thenComparingInt(s -> s.type)
          .thenComparing(s -> s.year)
          .thenComparing((a, b) -> Long.compare(b.pos, a.pos))
          .thenComparingLong(s -> s.len)
          .thenComparing(s -> s.providerId)
          .thenComparing(s -> s.contentId);

  static <T extends Source> List<List<T>> groups(List<T> rows) {
    Map<String, String> years = new HashMap<>();
    Map<List<String>, List<T>> editions = new HashMap<>();
    for (T s : rows) {
      if (s.edition().isEmpty()) continue;
      years.merge(s.family(), s.edition(), Catalog::unique);
      editions.computeIfAbsent(Arrays.asList(s.family(), s.pkg), k -> new ArrayList<>()).add(s);
    }
    Map<String, List<T>> groups = new TreeMap<>();
    for (T s : rows) {
      String year = s.edition().isEmpty() ? years.getOrDefault(s.family(), "") : s.edition();
      // A provider can publish a dated remake alongside an undated original.
      // Require corroboration before assigning its year within that same provider.
      if ((s.type == 0 || s.type == 1) && s.year.isEmpty()) {
        List<T> local = editions.get(Arrays.asList(s.family(), s.pkg));
        if (local != null) {
          String match = null;
          for (T other : local) {
            if ((!s.providerId.isEmpty() && s.providerId.equals(other.providerId))
                || (!s.contentId.isEmpty() && s.contentId.equals(other.contentId))
                || (!s.link.isEmpty() && s.link.equals(other.link)))
              match = unique(match, other.year);
          }
          year = match == null ? "" : match;
        }
      }
      s.key = s.family() + "\u241f" + year;
      groups.computeIfAbsent(s.key, k -> new ArrayList<>()).add(s);
    }
    for (List<T> group : groups.values()) {
      group.sort(PRIORITY);
      Set<List<String>> seen = new HashSet<>();
      group.removeIf(
          s -> !seen.add(Arrays.asList(s.pkg, s.link, Integer.toString(s.type), s.season, s.ep)));
    }
    return new ArrayList<>(groups.values());
  }

  // Only opaque fingerprints of provider values and destinations go into preferences.
  private static final String PREFIX = "k22:";
  private static final String SEP = "\u241f";

  private static String fingerprint(MessageDigest digest, Source s, String field, String value) {
    String input = s.pkg + "\0" + field + "\0" + value;
    return Base64.getUrlEncoder()
        .withoutPadding()
        .encodeToString(digest.digest(input.getBytes(StandardCharsets.UTF_8)));
  }

  private static String unique(String a, String b) {
    if (a == null) return b;
    return b == null || a.equals(b) ? a : "";
  }

  static final class Index {
    // null means missing, "" means multiple distinct works.
    final Map<String, String> aliases = new HashMap<>();
    final Set<String> episodeKeys = new HashSet<>();
    final Map<String, String> identities = new HashMap<>();
    final Map<String, SortedSet<String>> byKey = new HashMap<>();

    Index(List<? extends Source> rows) {
      MessageDigest digest;
      try {
        digest = MessageDigest.getInstance("SHA-256");
      } catch (NoSuchAlgorithmException impossible) {
        throw new AssertionError(impossible);
      }
      for (Source s : rows) {
        if (s.type == 3) episodeKeys.add(s.key);
        aliases.merge(s.normalized, s.key, Catalog::unique);
        aliases.merge(s.normalized + "|" + s.type + "|" + s.year, s.key, Catalog::unique);
        aliases.merge(s.family() + SEP, s.key, Catalog::unique);
        aliases.merge(s.key, s.key, Catalog::unique);
        SortedSet<String> ids = byKey.computeIfAbsent(s.key, k -> new TreeSet<>());
        if (!s.providerId.isEmpty())
          add(ids, s.key, "p" + fingerprint(digest, s, "p", s.providerId));
        if (!s.contentId.isEmpty()) add(ids, s.key, "c" + fingerprint(digest, s, "c", s.contentId));
        if (!s.link.isEmpty()) add(ids, s.key, "l" + fingerprint(digest, s, "l", s.link));
      }
    }

    void add(Set<String> ids, String key, String id) {
      ids.add(id);
      identities.merge(id, key, Catalog::unique);
    }

    // Keep the previous provider identifiers through a refresh with incomplete metadata.
    // Replace each kind when present so episode identifiers cannot accumulate indefinitely.
    String encode(String key, Set<String> previous) {
      SortedSet<String> ids = new TreeSet<>(byKey.get(key));
      boolean hasProvider = ids.stream().anyMatch(id -> id.startsWith("p"));
      boolean hasContent = ids.stream().anyMatch(id -> id.startsWith("c"));
      for (String id : previous) {
        if ((!hasProvider && id.startsWith("p")) || (!hasContent && id.startsWith("c")))
          ids.add(id);
      }
      return PREFIX + String.join(",", ids) + ":" + key;
    }

    String lookup(String key, Set<String> ids, boolean incomplete) {
      if (ids.isEmpty()) return incomplete ? null : aliases.get(key);
      String provider = null, link = null;
      for (String id : ids) {
        String match = identities.get(id);
        if (id.startsWith("l")) link = unique(link, match);
        else provider = unique(provider, match);
      }
      if (provider != null) return provider;
      if (incomplete) return key.equals(link) ? key : null;
      // A shared series link must never override a known edition.
      if (!key.endsWith(SEP)) return aliases.get(key);
      if (link != null && (link.isEmpty() || link.startsWith(key))) return link;
      // Episode identifiers and links can rotate every week. Never infer a different year.
      if (episodeKeys.contains(key) && key.equals(aliases.get(key))) return key;
      // No matching provider or destination. A lone remake is not evidence.
      return "".equals(aliases.get(key)) ? "" : null;
    }

    Selection resolve(Set<String> saved) {
      return resolve(saved, false);
    }

    Selection resolve(Set<String> saved, boolean incomplete) {
      Map<String, Set<String>> selected = new LinkedHashMap<>();
      Set<String> pending = new LinkedHashSet<>();
      int ambiguous = 0;
      for (String entry : saved) {
        int end = entry.indexOf(':', PREFIX.length());
        String original = entry;
        Set<String> ids = new HashSet<>();
        if (entry.startsWith(PREFIX) && end > PREFIX.length() && entry.indexOf(SEP, end) >= 0) {
          Collections.addAll(ids, entry.substring(PREFIX.length(), end).split(","));
          original = entry.substring(end + 1);
        }
        String key = lookup(original, ids, incomplete);
        if (key == null || key.isEmpty()) {
          pending.add(entry);
          if (key != null) ambiguous++;
        } else {
          Set<String> values = selected.computeIfAbsent(key, k -> new LinkedHashSet<>());
          if (incomplete) values.add(entry);
          else values.addAll(ids);
        }
      }
      // A failing query must not rewrite another provider's saved identities.
      if (!incomplete) selected.replaceAll((key, ids) -> Collections.singleton(encode(key, ids)));
      return new Selection(this, selected, pending, ambiguous);
    }
  }

  static final class Selection {
    final Set<String> keys, stored;
    final int ambiguous, missing;
    private final Index index;
    private final Map<String, Set<String>> selected;
    private final Set<String> pending;

    private Selection(
        Index index, Map<String, Set<String>> selected, Set<String> pending, int ambiguous) {
      this.index = index;
      this.selected = selected;
      this.keys = Collections.unmodifiableSet(selected.keySet());
      this.pending = pending;
      this.ambiguous = ambiguous;
      missing = pending.size() - ambiguous;
      Set<String> entries = new LinkedHashSet<>(pending);
      for (Set<String> originals : selected.values()) entries.addAll(originals);
      stored = Collections.unmodifiableSet(entries);
    }

    Selection toggle(String key) {
      if (!index.byKey.containsKey(key)) return this;
      Map<String, Set<String>> next = new LinkedHashMap<>(selected);
      if (next.remove(key) == null)
        next.put(key, Collections.singleton(index.encode(key, Collections.emptySet())));
      return new Selection(index, next, pending, ambiguous);
    }
  }

  static Selection resolve(Set<String> saved, List<? extends Source> rows) {
    return new Index(rows).resolve(saved);
  }
}
