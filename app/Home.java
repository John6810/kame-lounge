package local.kame.cinema;

import static android.view.KeyEvent.*;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.database.Cursor;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.media.tv.*;
import android.net.Uri;
import android.os.*;
import android.speech.RecognizerIntent;
import android.view.*;
import android.widget.Toast;
import java.io.*;
import java.net.*;
import java.text.Normalizer;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;

public class Home extends Activity {
  static final String J = "org.jellyfin.androidtv",
      C = "com.crunchyroll.crunchyroid",
      A = "fr.anidn";

  static String norm(String s) {
    return Normalizer.normalize(s, Normalizer.Form.NFD)
        .replaceAll("\\p{M}", "")
        .toLowerCase(Locale.ROOT)
        .trim();
  }

  static String join(String... ss) {
    StringJoiner j = new StringJoiner("   ·   ");
    for (String s : ss) if (!s.isEmpty()) j.add(s);
    return j.toString();
  }

  static String time(long ms) {
    return String.format(Locale.FRANCE, "%d:%02d", ms / 60000, ms / 1000 % 60);
  }

  static class Item extends Catalog.Source {
    String quarter = "",
        synopsis = "",
        title = "",
        art = "",
        artworkOwner = "",
        desc = "",
        genre = "",
        rate = "",
        extra = "",
        id = "";
    int state = -1;
    boolean app, input;
    List<Item> sources = new ArrayList<>();

    String imageProvider() {
      return artworkOwner.isEmpty() ? pkg : artworkOwner;
    }

    static boolean acceptsImage(String owner, Uri uri) {
      try {
        return acceptsImage(
            owner, uri.getScheme(), uri.getHost(), uri.getAuthority(), uri.getUserInfo());
      } catch (IllegalArgumentException | UnsupportedOperationException badUri) {
        return false;
      }
    }

    static boolean acceptsImage(
        String owner, String scheme, String host, String authority, String userInfo) {
      if (host == null || userInfo != null) return false;
      if (J.equals(owner))
        return "content".equals(scheme)
            && "org.jellyfin.androidtv.integration.provider.ImageProvider".equals(authority);
      return "https".equals(scheme)
          && (C.equals(owner) && host.matches("(.+\\.)?crunchyroll(cdn)?\\.com")
              || A.equals(owner) && host.matches("(.+\\.)?animationdigitalnetwork\\.com"));
    }

    // The title may use a different app for playback. Never check a borrowed
    // thumbnail against that app's permissions or allowed network origins.
    void borrowArtwork(Item other) {
      if (art.isEmpty() && !other.art.isEmpty()) {
        art = other.art;
        artworkOwner = other.imageProvider();
      }
    }

    private String searchText;

    static String searchable(String value) {
      return norm(value).replaceAll("[^\\p{L}\\p{N}]+", "");
    }

    boolean matchesTitle(String needle) {
      if (searchText == null) searchText = searchable(title);
      return searchText.contains(needle);
    }

    String provider() {
      return pkg.equals(J) ? "Jellyfin" : pkg.equals(C) ? "Crunchyroll" : "ADN";
    }

    boolean anime() {
      return !pkg.equals(J)
          || norm(genre).contains("anim")
          || type == 1 && norm(title).equals("monster")
          || norm(title)
              .matches(
                  "(dragon ball|ergo proxy|takopi|haikyu|demon slayer|jujutsu kaisen|frieren|cowboy"
                      + " bebop|ranma|psycho-pass|dorohedoro|ghost in the shell).*");
    }

    String label() {
      return type == 0 ? "Film" : type == 1 ? "Série" : type == 3 ? "Épisode" : "";
    }

    String cachedMeta, cachedSub;

    String meta() {
      if (cachedMeta != null) return cachedMeta;
      return cachedMeta =
          join(
              year,
              season.isEmpty() ? "" : "Saison " + season,
              ep.isEmpty() ? label() : "Épisode " + ep,
              len > 0 ? (pos > 0 ? time(pos) + " / " + time(len) : len / 60000 + " min") : "",
              rate,
              genre);
    }

    String sub() {
      if (cachedSub != null) return cachedSub;
      String episode =
          ep.isEmpty() ? "" : (season.isEmpty() ? "" : "S" + season + "  ") + "Ép. " + ep;
      String status =
          kind == 2
              ? "Nouvel épisode"
              : kind == 1
                  ? "À suivre"
                  : pos > 0 ? (len > 0 ? time(pos) + " / " + time(len) : time(pos)) : "";
      return cachedSub =
          !episode.isEmpty() || !status.isEmpty() ? join(episode, status) : join(label(), year);
    }
  }

  List<Item> library = new ArrayList<>(), apps = new ArrayList<>(), inputs = new ArrayList<>();

  static String col(Cursor c, String n) {
    int i = c.getColumnIndex(n);
    return i < 0 || c.isNull(i) ? "" : c.getString(i).trim();
  }

  static long num(Cursor c, String n, long def) {
    try {
      return Long.parseLong(col(c, n));
    } catch (Exception e) {
      return def;
    }
  }

  static String first(String... s) {
    for (String v : s) if (!v.isEmpty()) return v;
    return "";
  }

  boolean blocked;
  private boolean readFailed; // Single-threaded catalog executor only.

  String seasonOf(String d) {
    if (!d.matches("\\d{4}-\\d{2}.*")) return "";
    return d.substring(0, 4) + "Q" + ((Integer.parseInt(d.substring(5, 7)) - 1) / 3);
  }

  void read(List<Item> records, boolean watch) {
    try (Cursor c =
        getContentResolver()
            .query(
                Uri.parse(
                    "content://android.media.tv/"
                        + (watch ? "watch_next_program" : "preview_program")),
                null,
                null,
                null,
                null)) {
      if (c == null) {
        readFailed = true;
        return;
      }
      while (c.moveToNext()) {
        Item m = new Item();
        m.pkg = col(c, "package_name");
        if (!Arrays.asList(J, C, A).contains(m.pkg)) continue;
        m.providerId = col(c, "internal_provider_id");
        m.contentId = col(c, "content_id");
        m.title = col(c, "title");
        m.link = col(c, "intent_uri");
        if (m.title.isEmpty() || m.link.isEmpty()) continue;
        m.type = (int) num(c, "type", -1);
        m.ep = col(c, "episode_display_number");
        m.season = col(c, "season_display_number");
        m.date = num(c, "last_engagement_time_utc_millis", 0);
        m.len = num(c, "duration_millis", 0);
        m.pos = num(c, "last_playback_position_millis", 0);
        if (watch) {
          m.kind = (int) num(c, "watch_next_type", -1);
          if (m.kind < 0
              || m.kind > 2
              || m.date < System.currentTimeMillis() - 5184000000L
              || m.kind == 0 && (m.pos <= 0 || m.len > 0 && m.pos >= m.len * .95)) continue;
        }
        for (String column : new String[] {"poster_art_uri", "thumbnail_uri"}) {
          String image = col(c, column);
          if (!image.isEmpty() && Item.acceptsImage(m.pkg, Uri.parse(image))) {
            m.art = image;
            break;
          }
        }
        m.desc = first(col(c, "long_description"), col(c, "short_description"));
        m.synopsis = m.desc;
        m.genre = first(col(c, "genre"), col(c, "canonical_genre")).replace(",", ", ");
        String y = col(c, "release_date");
        m.quarter = seasonOf(y);
        if (y.matches("\\d{4}.*")) m.year = y.substring(0, 4);
        String rating = col(c, "review_rating");
        if (!rating.isEmpty()) m.rate = "★ " + rating;
        String flags = col(c, "video_format");
        if (!flags.matches("(?i).*(HDR|DOLBY|2160|1080|720).*")) flags = "";
        long h = num(c, "video_height", 0);
        m.extra = join(col(c, "audio_language"), h > 0 ? h + "p" : flags);
        m.normalized = norm(m.title);
        records.add(m);
      }
    } catch (Exception e) {
      readFailed = true;
    }
  }

  SharedPreferences prefs, global;
  HomeLayout layout;
  int profile;
  final Backup backup = new Backup(this);
  final ListReview review = new ListReview(this);
  ResumeMasks masks;
  int quickProfile = -1;
  String status = "";
  boolean cinema, listOnly;
  String theme;
  Catalog.Index catalogIndex = new Catalog.Index(Collections.emptyList());
  Catalog.Selection selection = catalogIndex.resolve(Collections.emptySet());

  void selectProfile(int slot) {
    quickProfile = -1;
    review.close();
    pinPanel = null;
    profile = HomeLayout.profile(slot);
    prefs = getSharedPreferences(HomeLayout.file(profile), MODE_PRIVATE);
    layout = new HomeLayout(prefs.getString("rows22", ""), prefs.getString("pins22", ""));
    loadPinNames();
    masks = new ResumeMasks(prefs.getStringSet("hiddenResume23", Collections.emptySet()));
    cinema = prefs.getBoolean("cinema", false);
    listOnly = prefs.getBoolean("listOnly", profile != 0);
    theme = prefs.getString("theme", "gold");
    navigation = new Navigation();
    query = "";
    filter = 0;
    resolveList();
  }

  void changeProfile(int slot) {
    cancelMove();
    cancelHold();
    rows.clear();
    row = 0;
    selectProfile(slot);
    global.edit().putInt("profile22", profile).apply();
    go(0);
    toast("Profil • " + profileName(profile));
  }

  void afterRestore() {
    changeProfile(global.getInt("profile22", 0));
    refresh();
  }

  String profileName(int slot) {
    return slot == 0 ? "Commun" : global.getString("name" + slot, "Profil " + slot);
  }

  void resolveList() {
    // Keep V2.1's data intact for a possible return to that release.
    boolean migrated = prefs.contains("list22");
    Set<String> stored = prefs.getStringSet(migrated ? "list22" : "list", Collections.emptySet());
    selection = catalogIndex.resolve(stored, blocked);
    if (!loading && !blocked && (!migrated || !stored.equals(selection.stored))) saveList();
  }

  void saveList() {
    if (backup.restoring()) return;
    prefs.edit().putStringSet("list22", selection.stored).apply();
  }

  HdmiWatcher hdmi;
  PinPanel pinPanel;
  boolean inputsPending, inputsSettling, inputsFailed;

  void loadPinNames() {
    layout.loadPinNames(prefs.getString("pinNames23", ""));
    rememberPinNames();
  }

  void savePins() {
    if (backup.restoring()) return;
    prefs
        .edit()
        .putString("pins22", layout.encodePins())
        .putString("pinNames23", layout.encodePinNames())
        .apply();
  }

  void rememberPinNames() {
    boolean changed = false;
    for (Item a : inputs) if (a.state >= 0) changed |= layout.rememberPin(identity(a), a.title);
    for (Item a : apps) changed |= layout.rememberPin(identity(a), a.title);
    if (changed) savePins();
  }

  private Item pendingInput(String id, String label, boolean failed) {
    Item item = new Item();
    item.input = true;
    item.id = id;
    item.title = label;
    item.state = failed ? -2 : -1;
    item.extra = failed ? "Indisponible · Réessayer" : "Détection…";
    return item;
  }

  private List<Item> staleInputs(boolean failed) {
    List<Item> stale = new ArrayList<>();
    for (Item m : inputs) stale.add(pendingInput(m.id, m.title, failed));
    return stale;
  }

  void beginInputs() {
    // Do this synchronously before dispatching any work or accepting remote input.
    rememberPinNames();
    publishInputs(staleInputs(false), true);
  }

  boolean confirmedInput(Item item) {
    if (!item.input || item.state < 0) return false;
    for (Item current : inputs) if (current.state >= 0 && current.id.equals(item.id)) return true;
    return false;
  }

  void retryInputs() {
    if (hdmi != null) hdmi.start();
    else toast("Service HDMI indisponible");
  }

  private boolean sameInputs(List<Item> current) {
    if (inputs.size() != current.size()) return false;
    for (int i = 0; i < inputs.size(); i++) {
      Item a = inputs.get(i), b = current.get(i);
      if (!a.id.equals(b.id) || !a.title.equals(b.title) || a.state != b.state) return false;
    }
    return true;
  }

  void publishInputs(List<Item> current, boolean settling) {
    boolean failed = current == null;
    if (failed) current = staleInputs(true);
    if (sameInputs(current) && inputsSettling == settling && inputsFailed == failed) return;
    inputsSettling = settling;
    inputsFailed = failed;
    inputs = current;
    rememberPinNames();
    if (pinPanel != null) screen.invalidate();
    if (loading
        || (page != 6
            && (page != 0
                || layout.hidden.contains(HomeLayout.Shelf.PINS)
                || layout.pins.stream().noneMatch(id -> id.startsWith("input:"))))) return;
    if (move != null) inputsPending = true;
    else restoreRows();
  }

  List<Item> pinned() {
    Map<String, Item> available = new HashMap<>();
    for (Item a : apps) available.put(identity(a), a);
    for (Item a : inputs) available.put(identity(a), a);
    List<Item> result = new ArrayList<>();
    for (String id : layout.pins) {
      if (available.containsKey(id)) result.add(available.get(id));
      else if ((inputsSettling || inputsFailed) && id.startsWith("input:"))
        result.add(
            pendingInput(
                id.substring(6), layout.pinNames.getOrDefault(id, "Entrée TV"), inputsFailed));
    }
    return result;
  }

  void pin(Item m) {
    boolean added = layout.togglePin(identity(m));
    if (added) layout.rememberPin(identity(m), m.title);
    savePins();
    if (added && page != 0 && !layout.hidden.contains(HomeLayout.Shelf.PINS))
      navigation.page(0).row = new Navigation.Position(0, HomeLayout.Shelf.PINS.label);
    toast(
        !added
            ? "Détaché de l’accueil"
            : layout.hidden.contains(HomeLayout.Shelf.PINS)
                ? "Épinglé • Rangée masquée dans Réglages"
                : "Épinglé à l’accueil");
    restoreRows();
  }

  List<String> order(String name) {
    List<String> result =
        new ArrayList<>(
            Arrays.asList(
                prefs
                    .getString(
                        name,
                        name.equals("fav")
                            ? J
                                + ","
                                + C
                                + ","
                                + A
                                + ",com.google.android.youtube.tv,com.netflix.ninja,com.disney.disneyplus"
                            : "")
                    .split(",")));
    result.removeAll(Collections.singleton(""));
    return result;
  }

  List<Item> ordered(String name) {
    List<Item> l = new ArrayList<>();
    for (String p : order(name)) for (Item a : apps) if (a.pkg.equals(p)) l.add(a);
    return l;
  }

  void load() {
    readFailed = false;
    List<Item> records = new ArrayList<>();
    read(records, true);
    read(records, false);
    List<Item> catalog = new ArrayList<>();
    List<List<Item>> groups = Catalog.groups(records);
    // Index all raw aliases before decorating a representative with data from other sources.
    Catalog.Index index = new Catalog.Index(records);
    for (List<Item> sources : groups) {
      Item p = sources.get(0);
      p.sources = sources;
      for (Item m : sources) {
        p.desc = m.pkg.equals(J) ? first(m.desc, p.desc) : first(p.desc, m.desc);
        if (m.type == 1 || m.type == 0) p.year = first(p.year, m.year);
        p.genre = first(p.genre, m.genre);
        p.borrowArtwork(m);
        p.extra = first(p.extra, m.extra);
        p.rate = first(p.rate, m.rate);
      }
      for (Item m : sources) m.borrowArtwork(p);
      catalog.add(p);
    }
    catalog.sort((a, b) -> Long.compare(b.date, a.date));
    PackageManager pm = getPackageManager();
    List<Item> ap = new ArrayList<>();
    for (ResolveInfo r :
        pm.queryIntentActivities(
            new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER), 0)) {
      Item a = new Item();
      a.pkg = r.activityInfo.packageName;
      if (a.pkg.equals(getPackageName()) || ap.stream().anyMatch(x -> x.pkg.equals(a.pkg)))
        continue;
      a.app = true;
      a.title = a.pkg.equals(A) ? "ADN" : r.loadLabel(pm).toString();
      a.art = "app:" + a.pkg;
      ap.add(a);
    }
    ap.sort(Comparator.comparing(a -> a.title));
    boolean failed = readFailed;
    runOnUiThread(
        () -> {
          if (isDestroyed()) return;
          library = catalog;
          apps = ap;
          rememberPinNames();
          loading = false;
          blocked = failed;
          catalogIndex = index;
          resolveList();
          restoreRows();
          preload();
        });
  }

  ExecutorService data = Executors.newSingleThreadExecutor();
  final Artwork pool = new Artwork(this);
  final Artwork images = pool;

  void warm(Item m) {
    images.warm(m);
  }

  void preload() {
    List<Item> queue = new ArrayList<>();
    for (int t = 0; t < 2; t++) {
      int count = 0;
      for (Item m : library) {
        if (!tagged(m, t)) continue;
        queue.add(m);
        if (++count == 6) break;
      }
    }
    queue.addAll(library.subList(0, Math.min(8, library.size())));
    images.preload(queue);
  }

  void trimCache() {
    images.trimCache();
  }

  class Row {
    String title;
    List<Item> list;
    int index;
    boolean tall;

    Row(String s, List<Item> l, boolean t) {
      title = s;
      list = l;
      tall = t;
    }

    int count() {
      return tall
          ? (prefs.getBoolean("roomy", false) ? 5 : 7)
          : list.get(0).app || list.get(0).input ? 5 : 4;
    }

    int start() {
      return Math.max(0, Math.min(index - 2, list.size() - count()));
    }
  }

  String[] nav = {
    "Accueil",
    "Animes",
    "Films",
    "Séries",
    "Ma liste",
    "Applications",
    "Entrées",
    "Recherche",
    "Réglages"
  };
  String[] filters = {"Tout", "Jellyfin", "Crunchyroll", "ADN"};
  String[] keyboard = {"ABCDEFGHI", "JKLMNOPQR", "STUVWXYZ0", "123456789"};
  List<Row> rows = new ArrayList<>();
  int page, menu, row, zone, action, ky, kx, filter, source, detailAction, scroll;
  boolean loading = true, detail, expanded;
  FavoriteMove<Item> move;
  String query = "";
  long changed;
  Screen screen;

  Set<String> saved() {
    return selection.keys;
  }

  void add(String s, List<Item> l, boolean t) {
    if (!l.isEmpty()) rows.add(new Row(s, l, t));
  }

  List<Item> subset(Predicate<Item> p) {
    List<Item> l = new ArrayList<>();
    for (Item i : library) if (p.test(i)) l.add(i);
    return l;
  }

  void shelf(String s, Predicate<Item> p, boolean t) {
    add(s, subset(p), t);
  }

  boolean tagged(Item m, int type) {
    return m.sources.stream().anyMatch(x -> x.type == type);
  }

  List<Item> recommended() {
    Set<String> keys = saved();
    Map<String, Integer> scores = new HashMap<>();
    for (Item i : library)
      if (keys.contains(i.key) || (!listOnly && i.kind >= 0))
        for (String g : (i.genre + "," + i.label() + "," + (i.anime() ? "anime" : "")).split(","))
          if (!g.trim().isEmpty()) scores.merge(g.trim(), 1, Integer::sum);
    List<Item> r = subset(i -> !keys.contains(i.key) && i.kind < 0 && i.type != 3);
    if (scores.isEmpty()) return r;
    // Score each card only once, including when input discovery rebuilds the home shelves.
    Map<Item, Integer> weights = new IdentityHashMap<>();
    for (Item i : r) {
      int rank = 0;
      for (String g : (i.genre + "," + i.label() + "," + (i.anime() ? "anime" : "")).split(","))
        rank += scores.getOrDefault(g.trim(), 0);
      weights.put(i, rank);
    }
    r.sort((a, b) -> Integer.compare(weights.get(b), weights.get(a)));
    return r;
  }

  void rebuild() {
    inputsPending = false;
    rows.clear();
    row = 0;
    Set<String> keys = saved();
    switch (page) {
      case 0:
        for (HomeLayout.Shelf shelf : layout.order) {
          if (layout.hidden.contains(shelf)) continue;
          switch (shelf) {
            case PINS:
              add(shelf.label, pinned(), false);
              break;
            case RESUME:
              shelf(shelf.label, i -> i.kind == 0 && !masks.contains(i), false);
              break;
            case NEXT:
              List<Item> upcoming = new ArrayList<>();
              for (Item group : library)
                for (Item src : group.sources)
                  if (src.kind > 0) {
                    src.sources = group.sources;
                    upcoming.add(src);
                    break;
                  }
              upcoming.sort((a, b) -> Long.compare(b.date, a.date));
              add(shelf.label, upcoming, false);
              break;
            case PICKS:
              add(shelf.label, recommended(), true);
              break;
            case LIST:
              shelf(shelf.label, i -> keys.contains(i.key), true);
              break;
            case ALL:
              shelf(shelf.label, i -> true, true);
              break;
            case FAVORITES:
              add(shelf.label, ordered("fav"), false);
              break;
          }
        }
        break;
      case 1:
        shelf("Animes en cours", i -> i.anime() && i.kind == 0 && !masks.contains(i), false);
        List<Item> latest = new ArrayList<>();
        for (Item group : library) {
          // A series may simultaneously have an episode to resume and one to watch next.
          Item next = null;
          for (Item src : group.sources) {
            if (src.kind > 0 && (src.anime() || group.anime())) {
              next = src;
              break;
            }
          }
          if (next == null && group.kind < 0 && group.type == 3 && group.anime()) next = group;
          if (next != null) {
            next.sources = group.sources;
            latest.add(next);
          }
        }
        latest.sort((a, b) -> Long.compare(b.date, a.date));
        add("Derniers épisodes", latest, false);
        shelf("Tous les animes", Item::anime, true);
        shelf("Univers Dragon Ball", i -> i.key.startsWith("dragon ball"), true);
        shelf(
            "Classiques",
            i ->
                i.anime()
                    && (!i.year.isEmpty() && i.year.compareTo("2010") < 0
                        || i.key.matches("(dragon ball|cowboy bebop|ranma|monster|ergo proxy).*")),
            true);
        shelf(
            "Cette saison",
            i ->
                i.anime()
                    && i.quarter.equals(
                        Calendar.getInstance().get(Calendar.YEAR)
                            + "Q"
                            + Calendar.getInstance().get(Calendar.MONTH) / 3),
            false);
        break;
      case 2:
        shelf("Films", i -> tagged(i, 0), true);
        shelf("Animation", i -> tagged(i, 0) && i.anime(), true);
        break;
      case 3:
        shelf("Séries", i -> tagged(i, 1), true);
        shelf("Séries animées", i -> tagged(i, 1) && i.anime(), true);
        shelf("Épisodes", i -> tagged(i, 3), false);
        break;
      case 4:
        shelf("Ma liste", i -> keys.contains(i.key), true);
        add(
            selection.stored.isEmpty() ? "Ta liste est vide  •  Suggestions" : "À découvrir",
            recommended(),
            true);
        break;
      case 5:
        add("Favoris", ordered("fav"), false);
        add("Ouvertes récemment", ordered("recent"), false);
        for (int i = 0; i < apps.size(); i += 5)
          add(
              i == 0
                  ? "Toutes les applications"
                  : "Applications   ·   " + (i + 1) + " – " + Math.min(i + 5, apps.size()),
              apps.subList(i, Math.min(i + 5, apps.size())),
              false);
        break;
      case 6:
        add("Sources TV", inputs, false);
        break;
      case 7:
        String needle = Item.searchable(query);
        shelf(
            "Résultats",
            i ->
                i.matchesTitle(needle)
                    && (filter == 0
                        || i.sources.stream().anyMatch(x -> x.provider().equals(filters[filter]))),
            true);
        break;
      case 8:
        break;
    }
    refresh();
  }

  Row current() {
    return rows.isEmpty() ? null : rows.get(row);
  }

  Item item() {
    Row r = current();
    return r == null ? null : r.list.get(r.index);
  }

  Item preferred(Item m) {
    if (page == 7 && filter > 0 && m != null)
      for (Item q : m.sources) if (q.provider().equals(filters[filter])) return q;
    return m;
  }

  void refresh() {
    if (inputsPending && move == null) {
      restoreRows();
      return;
    }
    changed = SystemClock.uptimeMillis();
    Item selected = item();
    Item active = preferred(selected);
    if (detail && selected != null && source >= 0 && source < selected.sources.size())
      active = selected.sources.get(source);
    images.begin(active);
    if (page != 7 || detail) warm(selected);
    for (int j = row; j < Math.min(rows.size(), row + 2); j++) {
      Row r = rows.get(j);
      int start = r.start();
      for (int k = start; k < Math.min(r.list.size(), start + r.count()); k++)
        warm(preferred(r.list.get(k)));
    }
    images.display();
    screen.invalidate();
  }

  Navigation navigation = new Navigation();

  String identity(Item i) {
    return i == null ? "" : i.app ? "app:" + i.pkg : i.input ? "input:" + i.id : "media:" + i.key;
  }

  boolean canMove() {
    return item() != null && item().app && Navigation.movable(current().title);
  }

  void remember() {
    if (rows.isEmpty()) return;
    Navigation.Page pos = navigation.page(page);
    pos.row = new Navigation.Position(row, current().title);
    pos.cards.clear();
    for (Row r : rows)
      pos.cards.put(r.title, new Navigation.Position(r.index, identity(r.list.get(r.index))));
  }

  void restorePositions() {
    Navigation.Page pos = navigation.page(page);
    if (pos.row == null || rows.isEmpty()) return;
    row = pos.row.resolve(rows.size(), i -> rows.get(i).title);
    for (Row r : rows) {
      Navigation.Position card = pos.cards.get(r.title);
      if (card != null) r.index = card.resolve(r.list.size(), i -> identity(r.list.get(i)));
    }
    refresh();
  }

  void restoreRows() {
    cancelMove();
    String selected = identity(item());
    Item previous =
        detail && item() != null && source >= 0 && source < item().sources.size()
            ? item().sources.get(source)
            : null;
    remember();
    rebuild();
    restorePositions();
    // A row can move or disappear when an item enters Ma liste. Keep the
    // selected source if the same work still has a visible card elsewhere.
    if (detail && previous != null && !selected.equals(identity(item()))) {
      outer:
      for (int j = 0; j < rows.size(); j++) {
        Row candidate = rows.get(j);
        for (int i = 0; i < candidate.list.size(); i++) {
          if (!selected.equals(identity(candidate.list.get(i)))) continue;
          row = j;
          candidate.index = i;
          break outer;
        }
      }
    }
    if (item() == null || !selected.equals(identity(item()))) {
      if (detail) toast("Ce titre n’est plus disponible ici");
      detail = expanded = false;
      if (zone == 3) zone = 0;
      return;
    }

    if (detail) {
      int match = -1;
      for (int k = 0; k < item().sources.size(); k++)
        if (sameSource(item().sources.get(k), previous)) {
          match = k;
          break;
        }
      if (match < 0) {
        detail = expanded = false;
        source = detailAction = scroll = 0;
        toast("Source ou épisode indisponible • Choisis à nouveau");
        refresh();
        return;
      }
      source = match;
      if (!hasSynopsis()) expanded = false;
      refresh();
      detailAction = limit(detailAction, hasSynopsis() ? 3 : 2);
    }
    if (zone == 3) action = limit(action, actionCount());
  }

  boolean sameSource(Item a, Item b) {
    return b != null
        && a.pkg.equals(b.pkg)
        && a.link.equals(b.link)
        && a.type == b.type
        && a.season.equals(b.season)
        && a.ep.equals(b.ep);
  }

  int actionCount() {
    return canHide() || canReview() ? 3 : Navigation.actions(item().app, canMove());
  }

  boolean canReview() {
    return page == 4 && review.count() > 0;
  }

  boolean canHide() {
    return item() != null
        && item().kind == 0
        && !item().input
        && !item().app
        && (HomeLayout.Shelf.RESUME.label.equals(current().title)
            || "Animes en cours".equals(current().title));
  }

  void storeMasks() {
    prefs.edit().putStringSet("hiddenResume23", masks.encodeAll()).apply();
  }

  void hideResume() {
    if (!canHide()) return;
    masks.hide(item());
    storeMasks();
    zone = 0;
    restoreRows();
    toast("Masqué pour ce profil • Réglages → Reprises masquées");
  }

  void cancelMove() {
    if (move == null) return;
    Row r = current();
    if (r != null && r.list == move.preview()) {
      r.list = move.original();
      r.index = move.startIndex;
    }
    move = null;
  }

  void go(int n) {
    review.close();
    pinPanel = null;
    quickProfile = -1;
    cancelMove();
    settings = GENERAL;
    remember();
    page = menu = n;
    if (page == 8) status = HomeStatus.service(this);
    zone = n == 7 ? 2 : 0;
    action = ky = kx = 0;
    detail = expanded = false;
    rebuild();
    restorePositions();
  }

  void toast(String s) {
    Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
  }

  void toggle(Item m) {
    boolean added = !saved().contains(m.key);
    selection = selection.toggle(m.key);
    saveList();
    toast(added ? "Ajouté à ma liste" : "Retiré de ma liste");
    if (page == 4 || page == 0) {
      // Rebuilding now could move a recommendation while the sheet is open.
      if (!detail || !added) restoreRows();
    }
  }

  void closeSheet() {
    detail = expanded = false;
    if (page == 0 || page == 4) restoreRows();
  }

  boolean hasSynopsis() {
    Item m = item();
    if (m == null || source < 0 || source >= m.sources.size()) return false;
    Item s = m.sources.get(source);
    return !s.synopsis.isEmpty() || !s.desc.isEmpty() || !m.desc.isEmpty();
  }

  void record(String pkg) {
    List<String> r = order("recent");
    r.remove(pkg);
    r.add(0, pkg);
    prefs.edit().putString("recent", String.join(",", r)).apply();
  }

  void launch(Item m) {
    try {
      if (m.input) {
        if (!confirmedInput(m)) {
          if (m.state == -2 || inputsFailed) retryInputs();
          else toast(inputsSettling ? "Détection HDMI en cours" : "Entrée indisponible");
          return;
        }
        startActivity(
            new Intent(Intent.ACTION_VIEW, TvContract.buildChannelUriForPassthroughInput(m.id)));
        return;
      }
      if (!m.app)
        try {
          Intent orig = Intent.parseUri(m.link, Intent.URI_INTENT_SCHEME);
          if (orig.getComponent() == null || m.pkg.equals(orig.getComponent().getPackageName())) {
            orig.setSelector(null);
            orig.setPackage(m.pkg);
            orig.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            orig.setClipData(null);
            startActivity(orig);
            record(m.pkg);
            return;
          }
        } catch (Exception ignored) {
        }
      Intent i = getPackageManager().getLeanbackLaunchIntentForPackage(m.pkg);
      if (i == null) throw new Exception();
      startActivity(i);
      record(m.pkg);
    } catch (Exception e) {
      toast("Ouverture indisponible");
    }
  }

  void voice() {
    try {
      startActivityForResult(
          new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
              .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "fr-FR")
              .putExtra(
                  RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM),
          42);
    } catch (Exception e) {
      toast("Reconnaissance vocale indisponible");
    }
  }

  protected void onActivityResult(int req, int result, Intent i) {
    super.onActivityResult(req, result, i);
    if (backup.result(req, result, i)) return;
    if (req == 42 && result == RESULT_OK && i != null) {
      ArrayList<String> l = i.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
      if (l != null && !l.isEmpty()) {
        query = l.get(0);
        rebuild();
      }
    }
  }

  static final int GENERAL = 0, PROFILES = 1, ROWS = 2, MASKS = 3;
  static final int CINEMA = 7,
      THEME = 8,
      SUGGEST = 9,
      HIDDEN = 10,
      REVIEW = 11,
      PINS = 12,
      STATUS = 13,
      BACKUP = 14;
  List<String> maskedIds = Collections.emptyList();
  static final String[] OPTIONS = {"large", "motion", "compact", "roomy", HomeKeyService.WAKE};
  static final String[] SETTINGS = {
    "Profils locaux",
    "Rangées de l’accueil",
    "Texte agrandi",
    "Animations",
    "Menu rétractable",
    "Affiches grand format",
    "Toujours afficher KAME au réveil",
    "Mode cinéma",
    "Couleur du profil",
    "Pour toi d’après",
    "Reprises masquées",
    "Ma liste · À identifier",
    "Gérer les épingles",
    "Service du bouton Home",
    "Sauvegarde et restauration",
    "Réglages de la TV"
  };
  int settings;

  void showPanel(int panel) {
    if (panel == MASKS) maskedIds = masks.sortedKeys();
    settings = panel;
    zone = 0;
    action = panel == PROFILES ? profile : 0;
  }

  void editLayout() {
    go(8);
    showPanel(ROWS);
  }

  void renameProfile() {
    final int slot = profile;
    if (slot == 0) return;
    android.widget.EditText text = new android.widget.EditText(this);
    text.setSingleLine(true);
    text.setFilters(new android.text.InputFilter[] {new android.text.InputFilter.LengthFilter(18)});
    text.setText(profileName(slot));
    text.selectAll();
    new AlertDialog.Builder(this)
        .setTitle("Nom du profil")
        .setView(text)
        .setNegativeButton("Annuler", null)
        .setPositiveButton(
            "Enregistrer",
            (dialog, button) -> {
              String name = text.getText().toString().trim();
              if (name.isEmpty() || name.equalsIgnoreCase("Commun")) {
                toast("Choisis un nom personnel");
                return;
              }
              for (int i = 1; i < HomeLayout.PROFILES; i++) {
                if (i != slot && name.equalsIgnoreCase(profileName(i))) {
                  toast("Nom déjà utilisé");
                  return;
                }
              }
              global.edit().putString("name" + slot, name).apply();
              refresh();
            })
        .show();
  }

  int optionCount() {
    if (settings == MASKS) return maskedIds.size() + 1;
    if (settings == ROWS) return layout.order.size() + 1;
    if (settings == PROFILES) return HomeLayout.PROFILES + (profile > 0 ? 1 : 0);
    return SETTINGS.length;
  }

  boolean option(int index) {
    String key = OPTIONS[index - 2];
    return (HomeKeyService.WAKE.equals(key) ? global : prefs).getBoolean(key, index < 5);
  }

  void settingsKey(int dx, int dy, boolean ok) {
    action = limit(action + dy, optionCount());
    if (settings == ROWS) {
      if (action < layout.order.size()) {
        if (dx != 0) action = layout.move(action, dx);
        else if (ok) layout.toggle(action);
        else return;
      } else if (ok) {
        layout.resetRows();
        action = 0;
        toast("Disposition rétablie • Épinglés conservés");
      } else return;
      prefs.edit().putString("rows22", layout.encodeRows()).apply();
      navigation.page(0).row = null;
      return;
    }
    if (dx < 0) {
      if (settings != GENERAL) back();
      else zone = 1;
      return;
    }
    if (!ok) return;
    if (settings == MASKS) {
      if (maskedIds.isEmpty()) {
        back();
        return;
      }
      if (action == maskedIds.size()) masks.clear();
      else masks.show(maskedIds.get(action));
      storeMasks();
      maskedIds = masks.sortedKeys();
      action = limit(action, Math.max(1, maskedIds.size()));
      toast("Reprises mises à jour");
    } else if (settings == PROFILES) {
      if (action == HomeLayout.PROFILES) renameProfile();
      else changeProfile(action);
    } else if (action == 0) showPanel(PROFILES);
    else if (action == 1) showPanel(ROWS);
    else if (action == CINEMA) {
      cinema = !cinema;
      prefs.edit().putBoolean("cinema", cinema).apply();
    } else if (action == THEME) {
      theme = Profiles.next(theme);
      prefs.edit().putString("theme", theme).apply();
    } else if (action == SUGGEST) {
      listOnly = !listOnly;
      prefs.edit().putBoolean("listOnly", listOnly).apply();
    } else if (action == HIDDEN) showPanel(MASKS);
    else if (action == REVIEW) review.open();
    else if (action == PINS) pinPanel = new PinPanel(this);
    else if (action == STATUS) HomeStatus.open(this);
    else if (action == BACKUP) backup.open();
    else if (action == SETTINGS.length - 1) {
      try {
        startActivity(new Intent(android.provider.Settings.ACTION_SETTINGS));
      } catch (RuntimeException unavailable) {
        toast("Réglages système indisponibles");
      }
    } else {
      String key = OPTIONS[action - 2];
      SharedPreferences file = HomeKeyService.WAKE.equals(key) ? global : prefs;
      file.edit().putBoolean(key, !option(action)).apply();
    }
  }

  void back() {
    if (move != null) cancelMove();
    else if (page == 8 && settings != GENERAL && zone != 1) {
      action = settings == ROWS ? 1 : settings == MASKS ? HIDDEN : 0;
      settings = GENERAL;
    } else if (expanded) expanded = false;
    else if (detail) closeSheet();
    else if (zone == 3) zone = 0;
    else if (page == 7 && zone == 0) zone = 2;
    else if (zone != 1) {
      zone = 1;
      menu = page;
    } else if (page != 0) go(0);
    else finish();
  }

  int limit(int x, int n) {
    return Navigation.limit(x, n);
  }

  void showActions() {
    zone = 3;
    action = 1;
  }

  boolean confirm(int k) {
    return k == KEYCODE_DPAD_CENTER || k == KEYCODE_ENTER || k == KEYCODE_NUMPAD_ENTER;
  }

  boolean press(int k, int repeat) {
    if (backup.restoring()) {
      if (backup.retryNeeded() && confirm(k)) backup.open();
      return true;
    }
    if (quickProfile >= 0) {
      Profiles.key(this, k);
      return true;
    }
    if (pinPanel != null) {
      pinPanel.press(k);
      return true;
    }
    if (review.active()) return review.press(k);
    int dx = k == KEYCODE_DPAD_LEFT ? -1 : k == KEYCODE_DPAD_RIGHT ? 1 : 0,
        dy = k == KEYCODE_DPAD_UP ? -1 : k == KEYCODE_DPAD_DOWN ? 1 : 0;
    boolean ok = confirm(k);
    Item m = item();
    Row r = current();
    if (k == KEYCODE_MEDIA_PLAY || k == KEYCODE_MEDIA_PLAY_PAUSE) {
      if (m == null || m.app || m.input || move != null || expanded || (zone != 0 && !detail))
        return false;
      if (repeat == 0) launch(detail ? m.sources.get(source) : preferred(m));
      return true;
    }
    if (k == KEYCODE_BACK) {
      back();
      return true;
    }
    if (k == KEYCODE_SEARCH) {
      detail = expanded = false;
      go(7);
      return true;
    }
    if (k == KEYCODE_MENU && m != null && zone == 0 && move == null && !expanded) {
      if (m.app || m.input) showActions();
      else toggle(m);
      return true;
    }
    if (!ok && dx == 0 && dy == 0) return false;
    if (detail) {
      if (expanded) {
        scroll = Math.max(0, scroll + dy);
        if (ok) expanded = false;
        return true;
      }
      source = limit(source + dx, m.sources.size());
      detailAction = limit(detailAction + dy, hasSynopsis() ? 3 : 2);
      if (ok) {
        if (detailAction == 0) launch(m.sources.get(source));
        else if (detailAction == 1) toggle(m);
        else {
          expanded = true;
          scroll = 0;
        }
      }
      return true;
    }
    if (zone == 1) {
      if (menu == 0 && dy < 0 && repeat == 0) {
        quickProfile = profile;
        return true;
      }
      menu = limit(menu + dy, nav.length);
      if (ok || dx > 0) {
        if (menu == page) zone = page == 7 ? 2 : 0;
        else go(menu);
      }
      return true;
    }
    if (page == 8) {
      settingsKey(dx, dy, ok);
      return true;
    }
    if (page == 7 && zone == 2) {
      if (dx < 0 && kx == 0) {
        zone = 1;
        return true;
      }
      if (dy > 0 && ky == 4 && m != null) {
        zone = 0;
        return true;
      }
      ky = limit(ky + dy, 5);
      kx = limit(kx + dx, ky == 4 ? 5 : 9);
      if (ok) {
        if (ky < 4) query += keyboard[ky].charAt(kx);
        else if (kx == 0) query += " ";
        else if (kx == 1 && !query.isEmpty()) query = query.substring(0, query.length() - 1);
        else if (kx == 2) query = "";
        else if (kx == 3) filter = (filter + 1) % 4;
        else if (kx == 4) voice();
        rebuild();
      }
      return true;
    }
    if (m == null) {
      if (page == 0 && ok && !loading) editLayout();
      else if (canReview() && ok) review.open();
      else if (page == 7) zone = 2;
      else zone = 1;
      return true;
    }
    if (move != null) {
      if (ok) {
        prefs.edit().putString("fav", String.join(",", move.commit())).apply();
        move = null;
        toast("Ordre des favoris enregistré");
      } else r.index = move.step(dx);
      return true;
    }
    if (zone == 3) {
      if (dy > 0) zone = 0;
      else if (dx < 0 && action == 0) zone = 1;
      else action = limit(action + dx, actionCount());
      if (ok) {
        zone = 0;
        if (action == 0) open(m);
        else if (action == 1 && m.app) {
          List<String> f = order("fav");
          boolean added = !f.remove(m.pkg);
          if (added) f.add(m.pkg);
          prefs.edit().putString("fav", String.join(",", f)).apply();
          toast(added ? "Ajouté aux favoris" : "Retiré des favoris");
          restoreRows();
        } else if (action == 1 && !m.input) toggle(m);
        else if (action == 2 && canReview()) review.open();
        else if (action == 2 && canHide()) hideResume();
        else if (action == 2 && canMove()) {
          move = new FavoriteMove<>(order("fav"), r.list, r.index, a -> a.pkg);
          r.list = move.preview();
        } else if (m.app || m.input) pin(m);
      }
      return true;
    }
    if (repeat > 0 && (dx < 0 && r.index == 0 || dy < 0 && row == 0)) return true;
    if (dx < 0 && r.index == 0) zone = 1;
    else if (dy < 0 && row == 0) {
      zone = page == 7 ? 2 : 3;
      action = 0;
    } else if (ok) open(m);
    else {
      r.index = limit(r.index + dx * Navigation.stride(repeat), r.list.size());
      row = limit(row + dy, rows.size());
    }
    return true;
  }

  void onReturnToHome() {
    cancelHold();
    backup.pause();
    detail = expanded = false;
    go(0);
  }

  protected void onNewIntent(Intent i) {
    super.onNewIntent(i);
    if (i.hasCategory(Intent.CATEGORY_HOME)) onReturnToHome();
  }

  void open(Item i) {
    if (i.app || i.input) launch(i);
    else {
      detail = true;
      detailAction = 0;
      source = Math.max(0, i.sources.indexOf(preferred(i)));
    }
  }

  final Navigation.Hold hold = new Navigation.Hold();

  String focusedCard() {
    if (backup.restoring() || quickProfile >= 0 || pinPanel != null || review.active()) return "";
    if (zone != 0 || detail || move != null || page == 7 || item() == null) return "";
    return page
        + "/"
        + current().title
        + "/"
        + identity(item())
        + "/"
        + item().pkg
        + "/"
        + item().season
        + "/"
        + item().ep;
  }

  final Runnable longOk =
      () -> {
        if (hasWindowFocus() && hold.show(focusedCard())) {
          showActions();
          refresh();
        }
      };

  void cancelHold() {
    screen.removeCallbacks(longOk);
    hold.cancel();
  }

  public void onWindowFocusChanged(boolean focused) {
    super.onWindowFocusChanged(focused);
    if (!focused && screen != null) cancelHold();
  }

  public boolean dispatchKeyEvent(KeyEvent e) {
    int k = e.getKeyCode();
    int repeat = e.getRepeatCount();
    if (e.getAction() == KeyEvent.ACTION_UP && hold.active(k)) {
      screen.removeCallbacks(longOk);
      if (e.isCanceled()) hold.cancel();
      else {
        if (e.getEventTime() - e.getDownTime() >= ViewConfiguration.getLongPressTimeout())
          longOk.run();
        if (hold.release(k, focusedCard()) && press(k, 0)) refresh();
      }
      return true;
    }
    if (e.getAction() == KeyEvent.ACTION_DOWN) {
      if (repeat == 0) {
        cancelHold();
        if (confirm(k) && !focusedCard().isEmpty()) {
          hold.start(k, focusedCard());
          screen.postDelayed(longOk, ViewConfiguration.getLongPressTimeout());
          return true;
        }
      } else if (confirm(k)
          || k == KEYCODE_BACK
          || k == KEYCODE_MENU
          || k == KEYCODE_SEARCH
          || k == KEYCODE_MEDIA_PLAY
          || k == KEYCODE_MEDIA_PLAY_PAUSE) return true;
      else if (k < KEYCODE_DPAD_UP || k > KEYCODE_DPAD_RIGHT) return super.dispatchKeyEvent(e);
      if (press(k, repeat)) {
        refresh();
        return true;
      }
    }
    return super.dispatchKeyEvent(e);
  }

  protected void onCreate(Bundle b) {
    super.onCreate(b);
    global = getSharedPreferences(HomeLayout.file(0), MODE_PRIVATE);
    selectProfile(global.getInt("profile22", 0));
    hdmi = new HdmiWatcher(this);
    screen = new Screen();
    setContentView(screen);
    backup.recoverIfNeeded();
    data.execute(this::loadLogos);
    data.execute(this::trimCache);
  }

  protected void onResume() {
    super.onResume();
    if (page == 8) status = HomeStatus.service(this);
    hdmi.start();
    refresh();
    preload();
    pool.resume();
    if (checkSelfPermission("android.permission.READ_TV_LISTINGS") != 0
        && !global.getBoolean("asked", false)) {
      global.edit().putBoolean("asked", true).apply();
      requestPermissions(new String[] {"android.permission.READ_TV_LISTINGS"}, 31);
    } else data.execute(this::load);
  }

  public void onRequestPermissionsResult(int req, String[] p, int[] g) {
    super.onRequestPermissionsResult(req, p, g);
    if (req == 31) data.execute(this::load);
  }

  @Override
  protected void onStop() {
    backup.pause();
    if (hdmi != null) hdmi.stop();
    review.close();
    pinPanel = null;
    quickProfile = -1;
    pool.pause();
    cancelHold();
    cancelMove();
    super.onStop();
  }

  protected void onDestroy() {
    backup.close();
    if (hdmi != null) hdmi.close();
    screen.access.release();
    screen.removeCallbacks(screen.tick);
    cancelHold();
    data.shutdownNow();
    pool.shutdownNow();
    super.onDestroy();
  }

  final Map<String, Bitmap> logos = new ConcurrentHashMap<>();

  void loadLogos() {
    for (String pkg : new String[] {C, J, A})
      try {
        Drawable icon = getPackageManager().getApplicationIcon(pkg);
        Bitmap bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
        icon.setBounds(0, 0, 64, 64);
        icon.draw(new Canvas(bitmap));
        logos.put(pkg, bitmap);
      } catch (Exception ignored) {
      }
  }

  class Screen extends View {
    final TvAccess access = new TvAccess(this);

    public android.view.accessibility.AccessibilityNodeProvider getAccessibilityNodeProvider() {
      return access;
    }

    void activate() {
      press(KEYCODE_DPAD_CENTER, 0);
      refresh();
    }

    int left;
    boolean compact, large;

    final Map<String, List<String>> texts = new LinkedHashMap<>();
    final RectF target = new RectF();
    final Path clip = new Path();
    final Map<Long, LinearGradient> shades = new HashMap<>();

    Bitmap oldHero, lastHero;
    long transition, minute = -1;
    String clock = "";
    int alpha = 255;

    boolean featured() {
      return cinema && page < 5 && item() != null && !item().app && !item().input;
    }

    void overlay(Bitmap next) {
      int x = featured() ? 328 - left : 600;
      int height = featured() ? 530 : 380;
      long now = SystemClock.uptimeMillis();
      if (next != lastHero && next != null) {
        oldHero = lastHero;
        lastHero = next;
        transition = now;
      }
      boolean fade = prefs.getBoolean("motion", true) && oldHero != null && now - transition < 145;
      if (fade && next != null) {
        art(oldHero, x, 0, 1280 - x, height, false);
        alpha = (int) ((now - transition) * 255 / 145);
        postInvalidateOnAnimation();
      } else if (!fade) oldHero = null;
      art(next, x, 0, 1280 - x, height, false);
      alpha = 255;
    }

    Paint p = new Paint(7);
    Canvas c;
    int bg = 0xff090f1c,
        panel = 0xff172335,
        white = 0xfffaf9f5,
        muted = 0xffbac6d8,
        gold = 0xffffd595,
        accent,
        ink = 0xff10182a;
    Typeface normal = Typeface.create("sans-serif", 0),
        bold = Typeface.create("sans-serif-medium", 0);
    float zoom;

    Screen() {
      super(Home.this);
      setFocusable(true);
    }

    void box(float x, float y, float w, float h, float rad, int color) {
      p.setColor(color);
      c.drawRoundRect(x, y, x + w, y + h, rad, rad, p);
    }

    void fade(float x, float y, float w, float h, int a, int b, boolean vert) {
      long id =
          ((((((long) a * 31 + b) * 1531 + (int) x) * 1531 + (int) y) * 1531 + (int) w) * 1531
                      + (int) h)
                  * 2
              + (vert ? 1 : 0);
      LinearGradient shader = shades.get(id);
      if (shader == null) {
        shader =
            new LinearGradient(
                x, y, vert ? x : x + w, vert ? y + h : y, a, b, Shader.TileMode.CLAMP);
        if (shades.size() > 240) shades.clear();
        shades.put(id, shader);
      }
      p.setShader(shader);
      box(x, y, w, h, 0, white);
      p.setShader(null);
    }

    void txt(String text, float x, float y, float size, int color, float width) {
      if (text.isEmpty() || width <= 0) return;
      p.setColor(color);
      p.setTypeface(size >= 19 || color == gold ? bold : normal);
      p.setTextSize(size < 20 && !large ? size * .89f : size);
      int n = p.breakText(text, true, width, null);
      if (n < text.length()) text = text.substring(0, Math.max(0, n - 2)) + "…";
      c.drawText(text, x, y, p);
    }

    List<String> wrap(String s, int width, int size) {
      String cacheKey = width + "|" + size + "|" + s;
      if (texts.containsKey(cacheKey)) return texts.get(cacheKey);
      p.setTextSize(size);
      p.setTypeface(size >= 19 ? bold : normal);
      List<String> l = new ArrayList<>();
      s = s.replace('\n', ' ').trim();
      while (!s.isEmpty()) {
        int n = p.breakText(s, true, width, null);
        if (n < s.length() && s.lastIndexOf(' ', n) > 0) n = s.lastIndexOf(' ', n);
        n = Math.max(1, n);
        l.add(s.substring(0, n));
        s = s.substring(n).trim();
      }
      if (texts.size() > 80) texts.clear();
      texts.put(cacheKey, l);
      return l;
    }

    void lines(String s, int x, int y, int w, int size, int max) {
      lines(s, x, y, w, size, max, false);
    }

    void lines(String s, int x, int y, int w, int size, int max, boolean scrolling) {
      List<String> l = wrap(s, w, size);
      if (scrolling) scroll = limit(scroll, Math.max(1, l.size() - max + 1));
      int start = scrolling ? scroll : 0;
      for (int i = 0; i < max && start + i < l.size(); i++)
        txt(
            l.get(start + i) + (i == max - 1 && l.size() > start + max ? "…" : ""),
            x,
            y + i * (size + 7),
            size,
            muted,
            w + 12);
    }

    void pill(String s, int x, int y, int w, boolean on) {
      if (access.active && move == null && (detail ? y >= 448 : y < 448)) {
        if (detail) {
          int a = (y - 448) / 53;
          access.add(
              500 + a,
              s,
              x,
              y,
              w,
              42,
              on,
              () -> {
                detailAction = a;
                activate();
              });
        } else if (page == 7) {
          int j = (y - 77) / 49, i = (x - 211) / (j == 4 ? 205 : 114);
          access.add(
              200 + j * 10 + i,
              s,
              x,
              y,
              w,
              42,
              on,
              () -> {
                zone = 2;
                ky = j;
                kx = i;
                activate();
              });
        } else {
          int a = x == 212 ? 0 : x == 398 ? 1 : x == 616 ? 2 : 3;
          access.add(
              100 + a,
              s,
              x - left,
              y,
              w,
              42,
              on,
              () -> {
                zone = 3;
                action = a;
                activate();
              });
        }
      }
      box(x, y, w, 42, 12, on ? gold : 0xdf233148);
      txt(s, x + 15, y + 28, 18, on ? ink : white, w - 24);
    }

    void art(Bitmap b, float x, float y, float w, float h, boolean fit) {
      if (b == null) return;
      float sw = w / b.getWidth(),
          sh = h / b.getHeight(),
          s = fit ? Math.min(sw, sh) : Math.max(sw, sh);
      float ww = b.getWidth() * s, hh = b.getHeight() * s;
      float left = x + (w - ww) / 2, top = y + (h - hh) * (fit ? .5f : .33f);
      c.save();
      c.clipRect(x, y, x + w, y + h);
      p.setColor(white);
      target.set(left, top, left + ww, top + hh);
      p.setAlpha(alpha);
      c.drawBitmap(b, null, target, p);
      p.setAlpha(255);
      c.restore();
    }

    int tint(Item m) {
      if (m == null) return panel;
      if (m.input) return m.title.contains("PlayStation") ? 0xff10439c : 0xff254252;
      if (m.app)
        return m.pkg.equals(C)
            ? 0xff91421c
            : m.pkg.contains("netflix") || m.pkg.contains("youtube") ? 0xff8a172b : 0xff303777;
      return 0xff233853;
    }

    void symbol(Item m, float x, float y) {
      c.save();
      c.translate(x, y);
      p.setColor(white);
      if (m.title.contains("PlayStation")) {
        box(-48, -24, 96, 44, 21, white);
        box(-29, -14, 5, 21, 2, ink);
        box(-37, -6, 21, 5, 2, ink);
        box(20, -12, 7, 7, 4, ink);
        box(29, -3, 7, 7, 4, ink);
      } else if (m.title.startsWith("HT-")) {
        box(-69, -10, 138, 20, 7, white);
        for (int j = -55; j < 60; j += 10) box(j, -3, 5, 5, 3, ink);
      } else if (m.title.startsWith("AV")) {
        for (int j = -1; j <= 1; j++) {
          box(j * 32 - 13, -13, 26, 26, 13, j < 0 ? gold : j == 0 ? white : 0xfff45b52);
          box(j * 32 - 6, -6, 12, 12, 6, ink);
        }
      } else {
        box(-36, -20, 72, 30, 6, white);
        box(-26, 5, 52, 13, 3, white);
        box(-26, -13, 52, 16, 2, ink);
        for (int j = -20; j <= 20; j += 5) box(j, -5, 2, 9, 0, gold);
      }
      c.restore();
    }

    void card(Item m, int x, int y, int w, int h, boolean on, boolean tall) {
      c.save();
      if (on) {
        c.scale(zoom, zoom, x + w / 2, y + h / 2);
        box(x - 4, y - 4, w + 8, h + 8, 15, gold);
      }
      Path path = clip;
      path.rewind();
      path.addRoundRect(x, y, x + w, y + h, 11, 11, Path.Direction.CW);
      c.clipPath(path);
      box(x, y, w, h, 10, tint(m));
      fade(x, y, w, h, 0x00223456, 0xcc090f1c, true);
      Bitmap b = images.get(m.art);
      if (m.input) symbol(m, x + w / 2, y + h / 2 - 20);
      else if (m.app) art(b, x + 10, y + 9, w - 20, h - 52, true);
      else {
        if (b == null) {
          txt(
              m.title.isEmpty() ? "" : m.title.substring(0, 1),
              x + 18,
              y + h / 2 + 12,
              38,
              muted,
              w - 22);
          box(x + 12, y + 15, w * .34f, 3, 1, gold);
        } else art(b, x, y, w, h, false);
        fade(x, y + h - 110, w, 67, 0x0008101b, 0xed060b15, true);
        box(x, y + h - 43, w, 43, 0, 0xed060b15);
        int color = m.pkg.equals(C) ? 0xffff8c43 : m.pkg.equals(J) ? 0xffa4caff : 0xff81dfed;
        box(x + 9, y + 9, 31, 26, 8, 0xe7081222);
        Bitmap logo = logos.get(m.pkg);
        if (logo != null) art(logo, x + 11, y + 9, 27, 26, true);
        else txt(m.provider().substring(0, 1), x + 18, y + 28, 17, color, 20);
      }
      String sub = m.input ? m.extra : m.app ? "" : m.sub();
      txt(m.title, x + 11, y + h - (sub.isEmpty() ? 15 : 33), tall ? 17 : 19, white, w - 19);
      txt(sub, x + 11, y + h - 11, 16, m.input && m.state == 0 ? 0xff85e5c4 : muted, w - 18);
      if (m.pos > 0 && m.len > 0) {
        box(x, y + h - 6, w, 6, 0, 0xff506078);
        box(x, y + h - 6, w * Math.min(1, m.pos / (float) m.len), 6, 0, gold);
      }
      c.restore();
    }

    void rail(int index, int y) {
      Row r = rows.get(index);
      int n = r.count(),
          w = (1040 + left) / (r.tall ? n : Math.min(n, Math.max(2, r.list.size()))) - 14,
          h = y > 480 ? 130 : r.tall ? 217 : featured() ? 198 : 154;
      txt(r.title, 211 - left, y, 22, white, 850);
      txt((r.index + 1) + " / " + r.list.size(), 1162, y, 17, muted, 100);
      for (int j = 0; j < n && r.start() + j < r.list.size(); j++) {
        int i = r.start() + j;
        int x = 212 - left + j * (w + 14);
        if (access.active && !detail && move == null) {
          Item m = preferred(r.list.get(i));
          access.add(
              10000 + index * 1000 + i,
              join(r.title, m.title, m.app || m.input ? m.extra : m.provider(), m.sub()),
              x,
              y + 17,
              w,
              h,
              index == row && zone == 0 && i == r.index,
              () -> {
                if (index < rows.size() && rows.get(index) == r) {
                  row = index;
                  zone = 0;
                  r.index = i;
                  open(item());
                  refresh();
                }
              });
        }
        card(
            preferred(r.list.get(i)),
            x,
            y + 17,
            w,
            h,
            index == row && zone == 0 && i == r.index,
            r.tall);
      }
    }

    String listNotice() {
      if (selection.ambiguous == 0 && selection.missing == 0) return "";
      return join(
              selection.ambiguous > 0 ? selection.ambiguous + " à identifier" : "",
              selection.missing > 0
                  ? selection.missing
                      + (selection.missing == 1 ? " titre indisponible" : " titres indisponibles")
                  : "")
          + ". Choisis À identifier pour gérer ces titres.";
    }

    void moveControls(Item m) {
      Row r = current();
      String position = m.title + ", position " + (r.index + 1) + " sur " + r.list.size();
      txt(
          "Position " + (r.index + 1) + " sur " + r.list.size() + "   •   Favoris",
          212,
          177,
          19,
          gold,
          600);
      int[] keys = {KEYCODE_DPAD_LEFT, KEYCODE_DPAD_RIGHT, KEYCODE_DPAD_CENTER, KEYCODE_BACK};
      String[] labels = {"←  Gauche", "Droite  →", "Enregistrer", "Annuler"};
      for (int i = 0; i < keys.length; i++) {
        int x = 212 + i * 163;
        int key = keys[i];
        boolean enabled = (i != 0 || r.index > 0) && (i != 1 || r.index + 1 < r.list.size());
        box(x, 222, 150, 42, 12, enabled ? 0xdf233148 : panel);
        txt(labels[i], x + 16, 250, 18, !enabled ? 0xff778499 : i == 2 ? gold : white, 125);
        if (enabled)
          access.add(
              410 + i,
              join(position, labels[i]),
              x - left,
              222,
              150,
              42,
              i == 2,
              () -> {
                if (move != null && current() == r) {
                  press(key, 0);
                  refresh();
                }
              });
      }
    }

    void mediaAction(int y) {
      if (canHide()) pill("Masquer", 616, y, 132, zone == 3 && action == 2);
      else if (canReview()) pill("À identifier", 616, y, 165, zone == 3 && action == 2);
    }

    void cinemaHero(Item m) {
      int origin = 184 - left;
      box(origin, 0, 1280 - origin, 530, 0, tint(m));
      overlay(images.get(m.art));
      box(origin, 0, 145, 530, 0, bg);
      fade(origin + 144, 0, 670, 530, bg, 0x08090f1c, false);
      fade(origin, 0, 805, 530, 0xc0090f1c, 0x00090f1c, false);
      fade(origin, 158, 1280 - origin, 372, 0x00090f1c, bg, true);
      c.save();
      c.translate(-left, 0);
      box(213, 67, 35, 3, 2, gold);
      txt(
          join(
              m.provider().toUpperCase(Locale.ROOT),
              m.kind == 0 ? "REPRENDRE" : m.label().toUpperCase(Locale.FRANCE)),
          264,
          75,
          17,
          gold,
          600);
      int size = m.title.length() > 39 ? 40 : 52;
      List<String> title = wrap(m.title, 660, size);
      int y = title.size() > 1 ? 144 : 177;
      for (int i = 0; i < Math.min(title.size(), 2); i++)
        txt(
            title.get(i) + (i == 1 && title.size() > 2 ? "…" : ""),
            210,
            y + i * (size + 4),
            size,
            white,
            680);
      txt(m.meta(), 213, 240, 20, white, 675);
      if (canReview() && !listNotice().isEmpty()) txt(listNotice(), 213, 270, 16, gold, 715);
      pill("Voir la fiche", 212, 298, 174, zone == 3 && action == 0);
      pill(
          saved().contains(m.key) ? "✓ Dans ma liste" : "+  Ma liste",
          398,
          298,
          205,
          zone == 3 && action == 1);
      mediaAction(298);
      c.restore();
    }

    void hero(Item m) {
      if (m == null) {
        txt(
            loading
                ? "Chargement…"
                : page == 0
                    ? "Aucune rangée à afficher"
                    : blocked ? "Catalogue indisponible" : "Aucun titre disponible",
            211 - left,
            190,
            30,
            white,
            970);
        if (!loading && page == 0) {
          txt("OK   Personnaliser les rangées de l’accueil", 211 - left, 245, 20, gold, 950);
          if (!detail)
            access.add(
                520,
                "Personnaliser les rangées de l’accueil",
                211 - left,
                210,
                620,
                52,
                zone == 0,
                () -> {
                  editLayout();
                  refresh();
                });
        }
        if (!loading && page == 4) lines(listNotice(), 211 - left, 245, 850, 19, 3);
        if (!loading && canReview()) {
          txt("OK    À identifier", 211 - left, 355, 22, gold, 690);
          if (!detail)
            access.add(
                521,
                "Ma liste · À identifier",
                211 - left,
                315,
                600,
                56,
                zone == 0,
                () -> {
                  review.open();
                  refresh();
                });
        }
        return;
      }
      if (featured()) {
        cinemaHero(m);
        return;
      }
      Bitmap b = images.get(m.art);
      box(190 - left, 0, 1090 + left, 365, 0, tint(m));
      if (!m.input && !m.app) {
        overlay(b);
        fade(600, 0, 215, 380, bg, 0x00090f1c, false);
      } else if (m.app) art(b, 825, 60, 350, 195, true);
      else {
        c.save();
        c.scale(2.6f, 2.6f, 1000, 155);
        symbol(m, 1000, 155);
        c.restore();
      }
      box(190 - left, 0, 440 + left, 380, 0, bg);
      fade(630, 0, 335, 380, bg, 0x00090f1c, false);
      if (!m.app && !m.input) fade(630, 0, 240, 380, 0xc5090f1c, 0x00090f1c, false);
      fade(190 - left, 179, 1090 + left, 201, 0x00090f1c, bg, true);
      c.save();
      c.translate(-left, 0);
      txt(
          m.app
              ? "APPLICATIONS"
              : m.input
                  ? "ENTRÉES TV"
                  : join(
                      m.provider().toUpperCase(Locale.ROOT),
                      m.sources.stream().map(a -> a.pkg).distinct().count() > 1
                          ? "MULTISOURCE"
                          : "",
                      m.kind == 0 ? "REPRENDRE" : ""),
          211,
          50,
          16,
          gold,
          750);
      txt(m.title, 209, 105, m.title.length() > 29 ? 29 : 43, white, 688);
      txt(m.app ? "" : m.input ? m.extra : m.meta(), 212, 141, 19, white, 650);
      if (move != null) {
        moveControls(m);
        c.restore();
        return;
      }
      String desc =
          m.app
              ? "Maintiens OK pour gérer tes favoris ou épingler cette appli"
              : m.input ? "Maintiens OK pour épingler ou détacher cette entrée" : m.desc;
      if (blocked && page == 0 && library.isEmpty())
        desc =
            "Autorise l’accès aux programmes TV dans les réglages Android pour afficher les"
                + " titres.";
      else if (page == 4 && selection.stored.isEmpty())
        desc = "Sélectionne un titre puis appuie sur Menu ou utilise le bouton + Ma liste.";
      if (page == 4) desc = first(listNotice(), desc);
      lines(desc, 212, 177, 550, 17, 2);
      pill(
          m.input
              ? (m.state == -2 ? "Réessayer" : m.state < 0 ? "Détection…" : "Afficher l’entrée")
              : m.app ? "Ouvrir" : "Voir la fiche",
          212,
          222,
          174,
          zone == 3 && action == 0);
      if (!m.input)
        pill(
            m.app
                ? (order("fav").contains(m.pkg) ? "Retirer des favoris" : "Ajouter aux favoris")
                : saved().contains(m.key) ? "✓ Dans ma liste" : "+  Ma liste",
            398,
            222,
            205,
            zone == 3 && action == 1);
      if (m.app && canMove()) pill("Déplacer", 616, 222, 122, zone == 3 && action == 2);
      if (!m.app && !m.input) mediaAction(222);
      if (m.app || m.input) {
        int x = m.input ? 398 : canMove() ? 750 : 616;
        pill(
            layout.pins.contains(identity(m)) ? "Détacher" : "Épingler",
            x,
            222,
            145,
            zone == 3 && action == actionCount() - 1);
      }
      c.restore();
    }

    void search() {
      txt("Recherche", 210, 53, 30, white, 300);
      txt(query.isEmpty() ? "Un titre…" : query, 450, 54, 24, gold, 575);
      int count = rows.isEmpty() ? 0 : rows.get(0).list.size();
      String summary =
          count == 0 ? "Aucun résultat" : count + (count == 1 ? " résultat" : " résultats");
      txt(summary, 1040, 53, 18, muted, 205);
      if (!detail && access.active)
        access.searchStatus(
            join(
                "Recherche",
                query.isEmpty() ? "Tous les titres" : query,
                filters[filter],
                summary));
      String[] controls = {
        "Espace", "Effacer", "Tout effacer", "Filtre · " + filters[filter], "Micro"
      };
      for (int j = 0; j < 5; j++)
        for (int i = 0; i < (j == 4 ? 5 : 9); i++) {
          int w = j == 4 ? 205 : 114;
          pill(
              j == 4 ? controls[i] : "" + keyboard[j].charAt(i),
              211 + i * w,
              77 + j * 49,
              w - 7,
              zone == 2 && kx == i && ky == j);
        }
      if (rows.isEmpty()) txt("Aucun résultat pour cette recherche", 212, 400, 23, muted, 900);
      else rail(0, 378);
    }

    void sheet(Item m) {
      Item s = m.sources.get(source);
      box(0, 0, 1280, 720, 0, 0xe4050910);
      box(89, 52, 1102, 616, 26, panel);
      if (access.active) {
        access.add(
            590,
            "Fermer la fiche",
            121,
            603,
            300,
            42,
            false,
            () -> {
              back();
              refresh();
            });
        if (expanded)
          access.add(
              591,
              first(s.synopsis, s.desc, m.desc),
              145,
              150,
              950,
              450,
              true,
              () -> {
                back();
                refresh();
              });
        else if (m.sources.size() > 1)
          access.addSource(
              592,
              SourceLabel.format(s.provider(), s.season, s.ep, source, m.sources.size()),
              483,
              395,
              620,
              42,
              false,
              () -> {
                source = (source + 1) % m.sources.size();
                refresh();
              });
      }
      if (expanded) {
        txt(m.title, 145, 128, 34, white, 965);
        lines(first(s.synopsis, s.desc, m.desc), 146, 182, 950, 22, 14, true);
        txt("↑ ↓  Lire     Retour  Fermer", 146, 631, 18, gold, 800);
        return;
      }
      Bitmap b = images.get(s.art);
      if (b == null && s.art.isEmpty()) b = images.get(m.art);
      art(b, 123, 97, 317, 520, true);
      txt("FICHE    /    " + s.provider().toUpperCase(Locale.ROOT), 483, 110, 17, gold, 640);
      linesTitle(m.title);
      txt(first(s.meta(), m.meta()), 483, 225, 19, white, 665);
      txt(first(s.extra, m.extra), 483, 254, 17, muted, 660);
      lines(
          first(
              s.synopsis,
              s.desc,
              m.desc,
              "Les informations détaillées sont disponibles dans " + s.provider() + "."),
          483,
          298,
          637,
          19,
          4);
      txt(
          m.sources.size() > 1
              ? "‹    "
                  + (source + 1)
                  + " / "
                  + m.sources.size()
                  + "    ›    Changer de source ou d’épisode"
              : "SOURCE",
          483,
          427,
          17,
          gold,
          650);
      pill(
          (s.kind == 0 ? "Reprendre sur " : "Ouvrir dans ")
              + s.provider()
              + (!s.ep.isEmpty()
                  ? "   •   " + (s.season.isEmpty() ? "" : "S" + s.season + "  ") + "Ép. " + s.ep
                  : ""),
          483,
          448,
          601,
          detailAction == 0);
      pill(
          saved().contains(m.key) ? "Retirer de ma liste" : "Ajouter à ma liste",
          483,
          501,
          601,
          detailAction == 1);
      if (hasSynopsis()) pill("Synopsis complet", 483, 554, 601, detailAction == 2);
      txt("Retour   Fermer", 483, 635, 17, muted, 450);
    }

    void linesTitle(String title) {
      List<String> l = wrap(title, 600, 30);
      for (int i = 0; i < Math.min(2, l.size()); i++)
        txt(l.get(i), 483, 155 + i * 34, 30, white, 663);
    }

    String optionName(int i) {
      if (settings == MASKS)
        return maskedIds.isEmpty()
            ? "Aucune reprise masquée"
            : i == maskedIds.size() ? "Tout réafficher" : masks.title(maskedIds.get(i));
      if (settings == GENERAL) return SETTINGS[i];
      if (settings == PROFILES)
        return i == HomeLayout.PROFILES ? "Renommer le profil actif" : profileName(i);
      if (i == layout.order.size()) return "Rétablir la disposition par défaut";
      return (i + 1) + "     " + layout.order.get(i).label;
    }

    String optionValue(int i) {
      if (settings == MASKS) return i == maskedIds.size() ? "" : "Réafficher";
      if (settings == PROFILES) return i == profile ? "Actif" : "";
      if (settings == ROWS)
        return i == layout.order.size()
            ? ""
            : layout.hidden.contains(layout.order.get(i)) ? "Masquée" : "Visible";
      if (i == 0) return profileName(profile);
      if (i == 1) return (layout.order.size() - layout.hidden.size()) + " / " + layout.order.size();
      if (i == CINEMA) return cinema ? "Oui" : "Non";
      if (i == THEME) return Profiles.label(theme);
      if (i == SUGGEST) return listOnly ? "Ma liste" : "Liste + TV";
      if (i == HIDDEN) return "" + masks.size();
      if (i == REVIEW) return "" + review.count();
      if (i == PINS) return "" + layout.pins.size();
      if (i == STATUS) return status;
      if (i == BACKUP) return "›";
      if (i == SETTINGS.length - 1) return "›";
      return option(i) ? "Oui" : "Non";
    }

    String help() {
      if (settings == MASKS)
        return maskedIds.isEmpty()
            ? "Maintiens OK sur un titre de Reprendre puis choisis Masquer. Le suivi Android TV"
                  + " reste intact."
            : "Réaffiche une reprise pour ce profil. Elle reviendra si Android TV la propose"
                  + " encore.";
      if (settings == ROWS) {
        if (action == layout.order.size())
          return "Retrouve l’ordre initial et affiche toutes les rangées. Tes épingles et tes"
              + " favoris sont conservés.";
        return "Gauche et droite déplacent la rangée. Appuie sur OK pour la masquer ou la"
            + " réafficher. Elle apparaîtra dès qu’elle aura du contenu.";
      }
      if (settings == PROFILES || action == 0)
        return "Sur l’accueil, appuie sur Retour puis Haut pour changer de profil. Les listes et"
            + " épingles sont personnelles. La reprise Android TV reste partagée.";
      switch (action) {
        case 1:
          return "Choisis l’ordre des rangées et masque celles que tu ne regardes pas. Maintiens OK"
              + " sur une appli ou une entrée pour l’épingler.";
        case 2:
          return "Agrandis les libellés, les résumés et les informations sous les affiches.";
        case 3:
          return "Active le fondu des images et le léger zoom sur la carte sélectionnée.";
        case 4:
          return "Réduis le menu aux icônes lorsque tu parcours les rangées. Retour affiche tous"
              + " les noms.";
        case 5:
          return "Affiche cinq grandes affiches par rangée au lieu de sept.";
        case 6:
          return "Option commune aux quatre profils. Le service du bouton Home doit être actif. "
              + "État du service • "
              + status;
        case CINEMA:
          return "Donne plus de place à l’image avec une seule rangée à la fois, sans résumé sur"
                     + " l’accueil. Bas passe à la rangée suivante.";
        case THEME:
          return "Choisis la couleur de sélection de ce profil. OK passe à la couleur suivante.";
        case SUGGEST:
          return listOnly
              ? "Seuls les titres de Ma liste orientent les suggestions. Si la liste est vide, le"
                    + " classement reste neutre."
              : "Les suggestions tiennent compte de Ma liste et des reprises partagées de la TV. OK"
                    + " limite les suggestions à Ma liste.";
        case HIDDEN:
          return "Réaffiche les reprises masquées pour ce profil. L’historique des plateformes ne"
                     + " change pas.";
        case REVIEW:
          return "Identifie les éditions en attente dans Ma liste ou retire une ancienne entrée"
                     + " après confirmation.";
        case PINS:
          return "Déplace une épingle, associe une nouvelle entrée HDMI ou détache une carte, même"
                     + " hors ligne.";
        case STATUS:
          return HomeStatus.summary(Home.this);
        case BACKUP:
          return "Sauvegarde ou restaure les quatre profils de KAME et les options communes. Les"
                     + " comptes des plateformes sont exclus.";
        default:
          return "Ouvre les paramètres système Android TV.";
      }
    }

    void settingsPanel() {
      String heading =
          settings == GENERAL
              ? "Réglages"
              : settings == ROWS ? SETTINGS[1] : settings == MASKS ? SETTINGS[HIDDEN] : SETTINGS[0];
      txt(
          settings == GENERAL ? "KAME    /    2.3" : "RÉGLAGES    /    KAME",
          224,
          52,
          16,
          gold,
          510);
      txt(heading, 222, 103, 37, white, 850);
      int start = Math.max(0, Math.min(action - 4, optionCount() - 8));
      if (optionCount() > 8) {
        txt((action + 1) + " / " + optionCount(), 707, 101, 17, muted, 105);
        box(811, 139, 4, 478, 2, panel);
        float bar = Math.max(12f, 478f * 8 / optionCount());
        box(811, 139 + start * (478 - bar) / (optionCount() - 8), 4, bar, 2, gold);
        for (int d : new int[] {-1, 1}) {
          boolean up = d < 0;
          if (up ? start == 0 : start + 8 == optionCount()) continue;
          access.add(
              up ? 385 : 386,
              up ? "Options précédentes" : "Options suivantes",
              222,
              up ? 103 : 618,
              581,
              34,
              false,
              () -> {
                zone = 0;
                action = limit(action + d * 6, optionCount());
                refresh();
              });
        }
      }
      for (int i = start; i < Math.min(optionCount(), start + 8); i++) {
        int y = 139 + (i - start) * 61;
        boolean on = zone == 0 && action == i;
        String name = optionName(i), value = optionValue(i);
        box(222, y, 581, 51, 12, on ? gold : panel);
        txt(name, 242, y + 33, 19, on ? ink : white, value.isEmpty() ? 536 : 381);
        txt(value, 643, y + 33, 17, on ? ink : muted, 145);
        final int index = i;
        if (settings == ROWS && i < layout.order.size()) {
          access.add(
              320 + i,
              join(name, value, "Sélectionner pour déplacer"),
              222,
              y,
              391,
              51,
              on,
              () -> {
                zone = 0;
                action = index;
                refresh();
              });
          String verb = layout.hidden.contains(layout.order.get(i)) ? "Afficher" : "Masquer";
          access.add(
              360 + i,
              verb + " " + layout.order.get(i).label,
              613,
              y,
              190,
              51,
              false,
              () -> {
                zone = 0;
                action = index;
                activate();
              });
          continue;
        }
        access.add(
            settings == MASKS ? 20000 + i : 300 + 10 * settings + i,
            join(name, value, on ? help() : ""),
            222,
            y,
            581,
            51,
            on,
            () -> {
              zone = 0;
              action = index;
              activate();
            });
      }
      box(836, 139, 395, 478, 20, 0xff111e30);
      box(864, 168, 43, 4, 2, gold);
      txt("PROFIL ACTIF", 865, 207, 15, muted, 320);
      txt(profileName(profile), 864, 249, 30, white, 335);
      box(865, 275, 334, 1, 0, 0xff334358);
      lines(help(), 865, 318, 321, 19, 8);
      if (settings == GENERAL && action == THEME) {
        String[] shades = {"gold", "ice", "mint", "rose"};
        for (int i = 0; i < shades.length; i++) {
          int x = 866 + 82 * i;
          if (shades[i].equals(theme)) box(x - 5, 499, 65, 36, 12, white);
          box(x, 504, 55, 26, 9, Profiles.color(shades[i]));
        }
      }
      if (settings == ROWS && action < layout.order.size()) {
        for (int d : new int[] {-1, 1}) {
          int x = d < 0 ? 864 : 1037;
          boolean can = action + d >= 0 && action + d < layout.order.size();
          String label = d < 0 ? "←  Monter" : "→  Descendre";
          box(x, 544, 159, 45, 10, can ? 0xff263c55 : panel);
          txt(label, x + 17, 573, 18, can ? gold : muted, 140);
          if (can)
            access.add(
                350 + d,
                label + " " + layout.order.get(action).label,
                x,
                544,
                159,
                45,
                false,
                () -> {
                  settingsKey(d, 0, false);
                  refresh();
                });
        }
      } else {
        String note =
            settings == PROFILES
                ? "OK     " + (action == HomeLayout.PROFILES ? "Renommer" : "Choisir ce profil")
                : settings == ROWS
                    ? "OK     Rétablir"
                    : settings == MASKS
                        ? (maskedIds.isEmpty() ? "OK     Retour" : "OK     Réafficher")
                        : action < 2 || action >= HIDDEN ? "OK     Ouvrir" : "OK     Modifier";
        txt(note, 865, 574, 18, gold, 321);
      }
    }

    // Stroke icons keep the collapsed menu readable even on TVs missing symbol fonts.
    void icon(int i, int y) {
      c.save();
      c.translate(45, y + 21);
      p.setColor(i == page ? gold : muted);
      p.setStrokeWidth(2.2f);
      p.setStyle(Paint.Style.STROKE);
      switch (i) {
        case 0:
          c.drawLine(-12, 0, 0, -11, p);
          c.drawLine(0, -11, 12, 0, p);
          c.drawLine(-9, -3, -9, 10, p);
          c.drawLine(9, -3, 9, 10, p);
          c.drawLine(-10, 10, 10, 10, p);
          c.drawLine(0, 10, 0, 2, p);
          break;
        case 1:
          float lastX = 0, lastY = -12;
          for (int k = 1; k <= 10; k++) {
            double angle = Math.PI * k / 5;
            int radius = k % 2 == 0 ? 12 : 6;
            float x = (float) Math.sin(angle) * radius, v = -(float) Math.cos(angle) * radius;
            c.drawLine(lastX, lastY, x, v, p);
            lastX = x;
            lastY = v;
          }
          break;
        case 2:
          c.drawCircle(0, 0, 11, p);
          c.drawLine(-3, -5, 5, 0, p);
          c.drawLine(5, 0, -3, 5, p);
          c.drawLine(-3, 5, -3, -5, p);
          break;
        case 3:
          c.drawRoundRect(-11, -9, 11, 6, 3, 3, p);
          c.drawLine(-7, 10, 7, 10, p);
          break;
        case 4:
          c.drawLine(-7, -10, 7, -10, p);
          c.drawLine(-7, -10, -7, 11, p);
          c.drawLine(7, -10, 7, 11, p);
          c.drawLine(-7, 11, 0, 5, p);
          c.drawLine(0, 5, 7, 11, p);
          break;
        case 5:
          for (int k = 0; k < 4; k++) {
            int x = k % 2 * 13 - 10, v = k / 2 * 13 - 10;
            c.drawRoundRect(x, v, x + 7, v + 7, 2, 2, p);
          }
          break;
        case 6:
          c.drawLine(-11, 0, 5, 0, p);
          c.drawLine(0, -5, 5, 0, p);
          c.drawLine(0, 5, 5, 0, p);
          c.drawLine(-5, -9, 10, -9, p);
          c.drawLine(10, -10, 10, 10, p);
          c.drawLine(-5, 9, 10, 9, p);
          break;
        case 7:
          c.drawCircle(-2, -2, 8, p);
          c.drawLine(4, 4, 11, 11, p);
          break;
        case 8:
          c.drawCircle(0, 0, 8, p);
          c.drawCircle(0, 0, 3, p);
          for (int k = 0; k < 8; k++) {
            float x = (float) Math.cos(Math.PI * k / 4), v = (float) Math.sin(Math.PI * k / 4);
            c.drawLine(8 * x, 8 * v, 12 * x, 12 * v, p);
          }
          break;
      }
      p.setStyle(Paint.Style.FILL);
      c.restore();
    }

    Runnable tick = () -> invalidate();

    protected void onDraw(Canvas canvas) {
      c = canvas;
      c.save();
      access.begin();
      long now = System.currentTimeMillis();
      if (minute != now / 60000) {
        minute = now / 60000;
        clock = android.text.format.DateFormat.format("HH:mm", new Date(now)).toString();
        removeCallbacks(tick);
        postDelayed(tick, 60010 - now % 60000);
      }
      compact = zone != 1 && prefs.getBoolean("compact", true) && page < 7;
      large = prefs.getBoolean("large", true);
      left = compact ? 92 : 0;
      c.scale(getWidth() / 1280f, getHeight() / 720f);
      c.drawColor(bg);
      gold = Profiles.color(theme);
      if (backup.retryNeeded()) {
        txt("Restauration interrompue", 145, 269, 38, white, 990);
        txt(
            "Libère de l’espace dans les réglages Android si nécessaire.",
            145,
            319,
            21,
            muted,
            990);
        txt("OK    Réessayer la récupération", 145, 405, 23, gold, 990);
        access.add(
            909,
            "Restauration interrompue. Réessayer la récupération",
            145,
            358,
            810,
            64,
            true,
            backup::open);
        access.end();
        c.restore();
        return;
      }
      if (quickProfile >= 0 || pinPanel != null || review.active()) {
        if (quickProfile >= 0) Profiles.draw(Home.this, this);
        else if (pinPanel != null) pinPanel.draw(this);
        else review.draw(this);
        access.end();
        c.restore();
        return;
      }
      long ms = SystemClock.uptimeMillis() - changed;
      zoom = prefs.getBoolean("motion", true) ? 1 + .025f * Math.min(1, ms / 140f) : 1;
      if (ms < 140 && zone == 0 && !detail && prefs.getBoolean("motion", true))
        postInvalidateOnAnimation();
      if (page == 7) search();
      else if (page == 8) settingsPanel();
      else {
        hero(item());
        if (!rows.isEmpty()) {
          rail(row, featured() ? 403 : 309);
          if (!featured() && row + 1 < rows.size()) rail(row + 1, current().tall ? 588 : 511);
        }
      }
      if (compact) {
        box(0, 0, 91, 720, 0, 0xff0d1626);
        txt("K", 33, 60, 35, gold, 48);
        for (int i = 0; i < nav.length; i++) {
          int y = 125 + i * 52;
          if (i == page) box(17, y, 56, 43, 12, 0xff30384a);
          icon(i, y);
        }
        box(27, 598, 36, 36, 18, gold);
        txt(Profiles.badge(Home.this, profile), 38, 623, 19, ink, 24);
        txt(clock, 19, 665, 18, white, 70);
      } else {
        box(0, 0, 183, 720, 0, 0xff0d1626);
        box(182, 0, 1, 720, 0, 0xff263044);
        txt("K A M E", 25, 56, 29, gold, 150);
        txt("CINÉMATHÈQUE", 26, 82, 14, muted, 150);
        for (int i = 0; i < nav.length; i++) {
          int y = 125 + i * 52;
          boolean focus = zone == 1 && menu == i;
          if (focus) box(12, y, 160, 43, 11, gold);
          else if (page == i) {
            box(12, y, 160, 43, 11, panel);
            box(12, y + 9, 4, 25, 2, gold);
          }
          txt(nav[i], 28, y + 28, 19, focus ? ink : page == i ? gold : muted, 144);
        }
        txt(profileName(profile), 26, 630, 16, gold, 140);
        txt(clock, 26, 665, 25, white, 150);
      }
      if (!detail && move == null && access.active)
        access.add(
            20,
            "Changer de profil. Profil actif " + profileName(profile),
            10,
            596,
            162 - left,
            44,
            false,
            () -> {
              quickProfile = profile;
              refresh();
            });
      if (!detail && move == null && access.active)
        for (int i = 0; i < nav.length; i++) {
          int target = i;
          access.add(
              10 + i,
              nav[i],
              10,
              125 + i * 52,
              162 - left,
              43,
              zone == 1 && menu == i,
              () -> go(target));
        }
      box(185 - left, 663, 1095 + left, 57, 0, bg);
      txt(
          move != null
              ? "← →   Déplacer       OK   Enregistrer       Retour   Annuler"
              : zone == 1
                  ? (menu == 0 ? "↑   Profils       ↓   Rubriques" : "↑ ↓   Rubriques")
                      + "       OK   Ouvrir       Retour   "
                      + (page == 0 ? "Quitter" : "Accueil")
                  : page == 8
                      ? settings == ROWS
                          ? "↑ ↓   Choisir       ← →   Déplacer       OK   Afficher / masquer      "
                              + " Retour   Réglages"
                          : "↑ ↓   Options       OK   Valider       Retour   "
                              + (settings == GENERAL ? "Menu" : "Réglages")
                      : zone == 3
                          ? "← →   Actions       OK   Valider       ↓   Retour à la carte"
                          : page == 7
                              ? "↑ ↓   Clavier / résultats      OK   Sélectionner      Retour  "
                                  + " Menu"
                              : page == 0 && item() == null && !loading
                                  ? "Retour   Menu       OK   Personnaliser l’accueil"
                                  : "Retour   Menu       ↑ ↓   Rangées       ← →   Parcourir      "
                                      + " OK   Ouvrir"
                                      + (item() == null
                                          ? ""
                                          : item().app || item().input
                                              ? "       OK long   Actions"
                                              : (canHide() || canReview()
                                                  ? "       OK long   Actions       Lecture  "
                                                        + " Lancer"
                                                  : "       Menu   Ma liste       Lecture  "
                                                        + " Lancer")),
          211 - left,
          696,
          16,
          muted,
          1040);
      if (detail && item() != null) sheet(item());
      access.end();
      c.restore();
    }
  }
}
