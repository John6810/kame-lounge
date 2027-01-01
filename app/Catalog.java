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

    void fillMissing(Source other) {}

    boolean compatible(Source other) {
      return (providerId.isEmpty() || other.providerId.isEmpty() || providerId.equals(other.providerId))
          && (contentId.isEmpty() || other.contentId.isEmpty() || contentId.equals(other.contentId));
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
            if (!s.compatible(other)) continue;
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
      // A Watch Next entry often lacks the metadata of its preview. Preserve progress
      // and only borrow fields for the very same provider and playback destination.
      Map<List<String>, T> seen = new HashMap<>();
      group.removeIf(s -> {
        List<String> target = Arrays.asList(s.pkg, s.link, Integer.toString(s.type), s.season, s.ep);
        T first = seen.putIfAbsent(target, s);
        if (first == null || !first.compatible(s)) return false;
        first.fillMissing(s);
        return true;
      });
    }
    return new ArrayList<>(groups.values());
  }

  // Only opaque fingerprints of provider values and destinations go into preferences.
  private static final String PREFIX = "k22:";
  private static final String SEP = "\u241f";
  private static final String WAIT = "k23-wait:";
  private static final String CHOICE = "k23-choice:";
  private static final String CONFIRMED = "k24-choice:";

  private static int tokenEnd(String entry) {
    String prefix = entry.startsWith(CONFIRMED) ? CONFIRMED : PREFIX;
    if (!entry.startsWith(prefix)) return -1;
    int end = entry.indexOf(':', prefix.length());
    return end > prefix.length() && entry.indexOf(SEP, end) >= 0 ? end : -1;
  }

  // Extract a display name from legacy keys, never display opaque provider values.
  static String entryKey(String entry) {
    if (entry.startsWith(WAIT)) return entry.substring(WAIT.length());
    if (entry.startsWith(CHOICE)) return entry.substring(CHOICE.length());
    int end = tokenEnd(entry);
    if (end >= 0) return entry.substring(end + 1);
    return entry;
  }

  static String titleOf(String entry) {
    String key = entryKey(entry);
    int sep = key.indexOf(SEP);
    if (sep >= 0) return key.substring(0, sep);
    return key.replaceFirst("\\|-?\\d+\\|(?:\\d{4})?$", "");
  }

  static String yearOf(String entry) {
    String key = entryKey(entry);
    int last = Math.max(key.lastIndexOf(SEP), key.lastIndexOf('|'));
    if (last < 0) return "";
    String value = key.substring(last + 1);
    return value.matches("\\d{4}") ? value : "";
  }

  private static String fingerprint(MessageDigest digest, Source s, String field, String value) {
    String input = s.pkg + "\0" + field + "\0" + value;
    return Base64.getUrlEncoder()
        .withoutPadding()
        .encodeToString(digest.digest(input.getBytes(StandardCharsets.UTF_8)));
  }

  static String episodeId(Source s, String field, String value) {
    try {
      return field + fingerprint(MessageDigest.getInstance("SHA-256"), s, field, value);
    } catch (NoSuchAlgorithmException impossible) {
      throw new AssertionError(impossible);
    }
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
    String encode(String key, Set<String> previous, boolean confirmed) {
      SortedSet<String> ids = new TreeSet<>(byKey.get(key));
      boolean hasProvider = ids.stream().anyMatch(id -> id.startsWith("p"));
      boolean hasContent = ids.stream().anyMatch(id -> id.startsWith("c"));
      for (String id : previous) {
        if ((!hasProvider && id.startsWith("p")) || (!hasContent && id.startsWith("c")))
          ids.add(id);
      }
      if (ids.isEmpty()) return confirmed ? CHOICE + key : key;
      return (confirmed ? CONFIRMED : PREFIX) + String.join(",", ids) + ":" + key;
    }

    // A confirmed dated edition is authoritative even when two remakes share
    // an app link. An undated one needs positive evidence after a refresh.
    private String confirmedKey(String key, Set<String> ids, boolean incomplete) {
      if (!key.endsWith(SEP)) return byKey.containsKey(key) ? key : null;
      String provider = null, link = null;
      for (String id : ids) {
        String match = identities.get(id);
        if (match == null || match.isEmpty()) continue;
        if (id.startsWith("l")) link = unique(link, match);
        else provider = unique(provider, match);
      }
      if (provider != null) return provider;
      if (link != null && link.startsWith(key) && (!incomplete || link.equals(key))) {
        Set<String> current = byKey.get(link);
        // A URI reused for a different title cannot outweigh conflicting IDs.
        for (String field : Arrays.asList("p", "c")) {
          if (ids.stream().anyMatch(id -> id.startsWith(field))
              && current.stream().anyMatch(id -> id.startsWith(field))
              && current.stream().noneMatch(id -> id.startsWith(field) && ids.contains(id)))
            return null;
        }
        return link;
      }
      return "".equals(aliases.get(key)) ? "" : null;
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
      Set<String> ambiguous = new HashSet<>(), explicit = new HashSet<>();
      for (String entry : saved) {
        if (entry.startsWith(WAIT)) {
          // A legacy title which had several matches must not be assigned to
          // the last available remake when a different edition goes offline.
          pending.add(entry);
          ambiguous.add(entry);
          continue;
        }
        if (entry.startsWith(CHOICE)) {
          String chosen = entryKey(entry);
          if (byKey.containsKey(chosen)) {
            explicit.add(chosen);
            Set<String> originals = selected.computeIfAbsent(chosen, k -> new LinkedHashSet<>());
            if (incomplete) originals.add(entry);
          } else if (!incomplete && chosen.endsWith(SEP) && aliases.containsKey(titleOf(chosen))) {
            // Version 2.3 saved only the display key. Never give a missing
            // undated choice to the next undated homonym without confirmation.
            pending.add(WAIT + chosen);
            ambiguous.add(WAIT + chosen);
          } else pending.add(entry);
          continue;
        }
        int end = tokenEnd(entry);
        boolean confirmed = end >= 0 && entry.startsWith(CONFIRMED);
        String original = entry;
        Set<String> ids = new HashSet<>();
        if (end >= 0) {
          int first = confirmed ? CONFIRMED.length() : PREFIX.length();
          Collections.addAll(ids, entry.substring(first, end).split(","));
          original = entry.substring(end + 1);
        }
        String key =
            confirmed ? confirmedKey(original, ids, incomplete) : lookup(original, ids, incomplete);
        if (key == null || key.isEmpty()) {
          String held = key != null && ids.isEmpty() && !incomplete ? WAIT + entry : entry;
          pending.add(held);
          if (key != null) ambiguous.add(held);
        } else {
          if (confirmed) explicit.add(key);
          Set<String> values = selected.computeIfAbsent(key, k -> new LinkedHashSet<>());
          if (incomplete) values.add(entry);
          else values.addAll(ids);
        }
      }
      // A failing query must not rewrite another provider's saved identities.
      if (!incomplete)
        selected.replaceAll(
            (key, ids) -> Collections.singleton(encode(key, ids, explicit.contains(key))));
      return new Selection(this, selected, pending, ambiguous);
    }
  }

  static final class Selection {
    final Set<String> keys, stored;
    final int ambiguous, missing;
    private final Index index;
    private final Map<String, Set<String>> selected;
    final Set<String> pending, undecided;

    private Selection(
        Index index,
        Map<String, Set<String>> selected,
        Set<String> pending,
        Set<String> undecided) {
      this.index = index;
      this.selected = selected;
      this.keys = Collections.unmodifiableSet(selected.keySet());
      this.pending = Collections.unmodifiableSet(pending);
      this.undecided = Collections.unmodifiableSet(undecided);
      ambiguous = undecided.size();
      missing = pending.size() - ambiguous;
      Set<String> entries = new LinkedHashSet<>(pending);
      for (Set<String> originals : selected.values()) entries.addAll(originals);
      stored = Collections.unmodifiableSet(entries);
    }

    Selection toggle(String key) {
      if (!index.byKey.containsKey(key)) return this;
      Map<String, Set<String>> next = new LinkedHashMap<>(selected);
      if (next.remove(key) == null)
        next.put(key, Collections.singleton(index.encode(key, Collections.emptySet(), false)));
      return new Selection(index, next, pending, undecided);
    }

    boolean candidate(String entry, String key) {
      return pending.contains(entry)
          && index.byKey.containsKey(key)
          && titleOf(entry).equals(titleOf(key));
    }

    // Exactly one pending record is replaced or discarded. The UI confirms
    // the action separately and checks this snapshot before committing.
    Selection review(String entry, String chosen) {
      if (!pending.contains(entry) || (chosen != null && !candidate(entry, chosen))) return this;
      Set<String> waiting = new LinkedHashSet<>(pending);
      Set<String> conflicts = new HashSet<>(undecided);
      waiting.remove(entry);
      conflicts.remove(entry);
      Map<String, Set<String>> next = new LinkedHashMap<>(selected);
      if (chosen != null)
        next.put(chosen, Collections.singleton(index.encode(chosen, Collections.emptySet(), true)));
      return new Selection(index, next, waiting, conflicts);
    }
  }

  static Selection resolve(Set<String> saved, List<? extends Source> rows) {
    return new Index(rows).resolve(saved);
  }
}
