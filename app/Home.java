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
        desc = "",
        genre = "",
        rate = "",
        extra = "",
        id = "";
    int state = -1;
    boolean app, input;
    List<Item> sources = new ArrayList<>();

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
      return cachedSub =
          kind == 2
              ? "Nouvel épisode"
              : kind == 1
                  ? "À suivre"
                  : pos > 0
                      ? join(ep.isEmpty() ? "" : "Ép. " + ep, time(pos) + " / " + time(len))
                      : join(label(), year);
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
      while (c != null && c.moveToNext()) {
        Item m = new Item();
        m.pkg = col(c, "package_name");
        if (!Arrays.asList(J, C, A).contains(m.pkg)) continue;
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
        m.art = first(col(c, "poster_art_uri"), col(c, "thumbnail_uri"));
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
      blocked = true;
    }
  }

  SharedPreferences prefs;

  List<String> order(String name) {
    return new ArrayList<>(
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
  }

  List<Item> ordered(String name) {
    List<Item> l = new ArrayList<>();
    for (String p : order(name)) for (Item a : apps) if (a.pkg.equals(p)) l.add(a);
    return l;
  }

  void load() {
    blocked = false;
    List<Item> records = new ArrayList<>();
    read(records, true);
    read(records, false);
    List<Item> catalog = new ArrayList<>();
    for (List<Item> sources : Catalog.groups(records)) {
      Item p = sources.get(0);
      p.sources = sources;
      for (Item m : sources) {
        p.desc = m.pkg.equals(J) ? first(m.desc, p.desc) : first(p.desc, m.desc);
        if (m.type == 1 || m.type == 0) p.year = first(p.year, m.year);
        p.genre = first(p.genre, m.genre);
        p.art = first(p.art, m.art);
        p.extra = first(p.extra, m.extra);
        p.rate = first(p.rate, m.rate);
      }
      catalog.add(p);
    }
    catalog.sort((a, b) -> Long.compare(b.date, a.date));
    PackageManager pm = getPackageManager();
    List<Item> ap = new ArrayList<>(), in = new ArrayList<>();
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
    try {
      TvInputManager tm = getSystemService(TvInputManager.class);
      List<TvInputInfo> all = new ArrayList<>(tm.getTvInputList());
      all.removeIf(t -> !t.isPassthroughInput() || t.isHidden(this));
      for (TvInputInfo t : all) {
        if (all.stream().anyMatch(q -> t.getId().equals(q.getParentId()))) continue;
        Item a = new Item();
        a.input = true;
        a.id = t.getId();
        CharSequence name = t.loadCustomLabel(this);
        a.title = String.valueOf(name == null ? t.loadLabel(this) : name);
        a.state = tm.getInputState(a.id);
        a.extra = a.state == 0 ? "Connectée" : a.state == 1 ? "En veille" : "Déconnectée";
        in.add(a);
      }
    } catch (Exception ignored) {
    }
    runOnUiThread(
        () -> {
          if (isDestroyed()) return;
          library = catalog;
          apps = ap;
          inputs = in;
          loading = false;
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
  boolean loading = true, detail, expanded, moving;
  String query = "";
  long changed;
  Screen screen;

  Set<String> saved() {
    return new LinkedHashSet<>(prefs.getStringSet("list", Collections.emptySet()));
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
      if (keys.contains(i.key) || i.kind >= 0)
        for (String g : (i.genre + "," + i.label() + "," + (i.anime() ? "anime" : "")).split(","))
          if (!g.trim().isEmpty()) scores.merge(g.trim(), 1, Integer::sum);
    List<Item> r = subset(i -> !keys.contains(i.key) && i.kind < 0 && i.type != 3);
    r.sort(
        Comparator.comparingInt(
            (Item i) -> {
              int n = 0;
              for (String g :
                  (i.genre + "," + i.label() + "," + (i.anime() ? "anime" : "")).split(","))
                n += scores.getOrDefault(g.trim(), 0);
              return -n;
            }));
    return r;
  }

  void rebuild() {
    rows.clear();
    row = 0;
    if (!loading && !blocked && !library.isEmpty() && !prefs.getBoolean("catalog21", false)) {
      List<Item> sources = new ArrayList<>();
      for (Item item : library) sources.addAll(item.sources);
      prefs
          .edit()
          .putStringSet("list", Catalog.migrate(saved(), sources))
          .putBoolean("catalog21", true)
          .apply();
    }
    Set<String> keys = saved();
    switch (page) {
      case 0:
        shelf("Reprendre", i -> i.kind == 0, false);
        List<Item> upcoming = new ArrayList<>();
        for (Item group : library)
          for (Item src : group.sources)
            if (src.kind > 0) {
              src.sources = group.sources;
              upcoming.add(src);
              break;
            }
        upcoming.sort((a, b) -> Long.compare(b.date, a.date));
        add("À suivre et nouveaux épisodes", upcoming, false);
        add("Pour toi", recommended(), true);
        shelf("Ma liste", i -> keys.contains(i.key), true);
        shelf("Toute la bibliothèque", i -> true, true);
        add("Applications favorites", ordered("fav"), false);
        break;
      case 1:
        shelf("Animes en cours", i -> i.anime() && i.kind == 0, false);
        shelf(
            "Derniers épisodes",
            i -> i.anime() && (i.kind > 0 || i.kind < 0 && i.type == 3),
            false);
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
            keys.isEmpty() ? "Ta liste est vide  •  Suggestions" : "À découvrir",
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
        shelf(
            "Résultats",
            i ->
                norm(i.title).contains(norm(query))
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

  final Navigation navigation = new Navigation();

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
    String selected = identity(item());
    String previousLink = detail && item() != null ? item().sources.get(source).link : null;
    remember();
    rebuild();
    restorePositions();
    if (item() == null || !selected.equals(identity(item()))) {
      detail = expanded = moving = false;
      if (zone == 3) zone = 0;
      return;
    }
    moving = moving && canMove();
    if (detail) {
      source = limit(source, item().sources.size());
      for (int k = 0; k < item().sources.size(); k++)
        if (item().sources.get(k).link.equals(previousLink)) {
          source = k;
          break;
        }
      refresh();
      detailAction = limit(detailAction, item().desc.isEmpty() ? 2 : 3);
    }
    if (zone == 3) action = limit(action, Navigation.actions(item().input, canMove()));
  }

  void go(int n) {
    remember();
    page = menu = n;
    zone = n == 7 ? 2 : 0;
    action = ky = kx = 0;
    detail = expanded = moving = false;
    rebuild();
    restorePositions();
  }

  void toast(String s) {
    Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
  }

  void toggle(Item m) {
    Set<String> keys = saved();
    boolean added = keys.add(m.key);
    if (!added) keys.remove(m.key);
    prefs.edit().putStringSet("list", keys).apply();
    toast(added ? "Ajouté à ma liste" : "Retiré de ma liste");
    if (page == 4 || page == 0) {
      detail = false;
      restoreRows();
    }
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
    if (req == 42 && result == RESULT_OK && i != null) {
      ArrayList<String> l = i.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
      if (l != null && !l.isEmpty()) {
        query = l.get(0);
        rebuild();
      }
    }
  }

  void back() {
    if (moving) moving = false;
    else if (expanded) expanded = false;
    else if (detail) detail = false;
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
    int dx = k == KEYCODE_DPAD_LEFT ? -1 : k == KEYCODE_DPAD_RIGHT ? 1 : 0,
        dy = k == KEYCODE_DPAD_UP ? -1 : k == KEYCODE_DPAD_DOWN ? 1 : 0;
    boolean ok = confirm(k);
    Item m = item();
    Row r = current();
    if (k == KEYCODE_BACK) {
      back();
      return true;
    }
    if (k == KEYCODE_SEARCH) {
      detail = expanded = false;
      go(7);
      return true;
    }
    if (k == KEYCODE_MENU && m != null && !m.input && zone == 0 && !moving && !expanded) {
      if (m.app) showActions();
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
      detailAction = limit(detailAction + dy, m.desc.isEmpty() ? 2 : 3);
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
      menu = limit(menu + dy, nav.length);
      if (ok || dx > 0) {
        if (menu == page) zone = page == 7 ? 2 : 0;
        else go(menu);
      }
      return true;
    }
    if (page == 8) {
      if (dx < 0) zone = 1;
      action = limit(action + dy, 6);
      if (ok) {
        if (action == 5) {
          try {
            startActivity(new Intent(android.provider.Settings.ACTION_SETTINGS));
          } catch (Exception ignored) {
          }
        } else {
          String key =
              new String[] {"large", "motion", "compact", "roomy", HomeKeyService.WAKE}[action];
          prefs.edit().putBoolean(key, !prefs.getBoolean(key, action < 3)).apply();
        }
      }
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
      if (page == 7) zone = 2;
      else zone = 1;
      return true;
    }
    if (moving) {
      if (ok) {
        moving = false;
        return true;
      }
      int target = limit(r.index + dx, r.list.size());
      if (target == r.index) return true;
      Collections.swap(r.list, r.index, target);
      r.index = target;
      List<String> ord = new ArrayList<>();
      for (Item a : r.list) ord.add(a.pkg);
      prefs.edit().putString("fav", String.join(",", ord)).apply();
      return true;
    }
    if (zone == 3) {
      if (dy > 0) zone = 0;
      else if (dx < 0 && action == 0) zone = 1;
      else action = limit(action + dx, Navigation.actions(m.input, canMove()));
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
        else if (action == 2 && canMove()) moving = true;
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
    if (zone != 0 || detail || moving || page == 7 || item() == null || item().input) return "";
    return page + "/" + current().title + "/" + identity(item());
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
      } else if (confirm(k) || k == KEYCODE_BACK || k == KEYCODE_MENU || k == KEYCODE_SEARCH)
        return true;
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
    prefs = getSharedPreferences("kame", 0);
    screen = new Screen();
    setContentView(screen);
    data.execute(this::loadLogos);
    data.execute(this::trimCache);
  }

  protected void onResume() {
    super.onResume();
    if (checkSelfPermission("android.permission.READ_TV_LISTINGS") != 0
        && !prefs.getBoolean("asked", false)) {
      prefs.edit().putBoolean("asked", true).apply();
      requestPermissions(new String[] {"android.permission.READ_TV_LISTINGS"}, 31);
    } else data.execute(this::load);
  }

  public void onRequestPermissionsResult(int req, String[] p, int[] g) {
    super.onRequestPermissionsResult(req, p, g);
    if (req == 31) data.execute(this::load);
  }

  protected void onDestroy() {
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
    final String[] symbols = {"⌂", "★", "▶", "▤", "♡", "▦", "↗", "⌕", "⚙"};
    final Map<String, List<String>> texts = new LinkedHashMap<>();
    final RectF target = new RectF();
    final Path clip = new Path();
    final Map<Long, LinearGradient> shades = new HashMap<>();

    Bitmap oldHero, lastHero;
    long transition, minute = -1;
    String clock = "";
    int alpha = 255;

    void overlay(Bitmap next) {
      long now = SystemClock.uptimeMillis();
      if (next != lastHero && next != null) {
        oldHero = lastHero;
        lastHero = next;
        transition = now;
      }
      boolean fade = prefs.getBoolean("motion", true) && oldHero != null && now - transition < 145;
      if (fade && next != null) {
        art(oldHero, 600, 0, 680, 380, false);
        alpha = (int) ((now - transition) * 255 / 145);
        postInvalidateOnAnimation();
      } else if (!fade) oldHero = null;
      art(next, 600, 0, 680, 380, false);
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
      p.setTypeface(normal);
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
      List<String> l = wrap(s, w, size);
      if (expanded) scroll = limit(scroll, Math.max(1, l.size() - max + 1));
      int start = expanded ? scroll : 0;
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
      if (access.active && (detail ? y >= 448 : page == 8 || y < 448)) {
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
        } else if (page == 8) {
          int a = (y - 160) / 66;
          access.add(
              300 + a,
              s,
              x,
              y,
              w,
              42,
              on,
              () -> {
                zone = 0;
                action = a;
                activate();
              });
        } else {
          int a = x == 212 ? 0 : x == 398 ? 1 : 2;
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
          h = y > 480 ? 130 : r.tall ? 217 : 154;
      txt(r.title, 211 - left, y, 22, white, 850);
      txt((r.index + 1) + " / " + r.list.size(), 1162, y, 17, muted, 100);
      for (int j = 0; j < n && r.start() + j < r.list.size(); j++) {
        int i = r.start() + j;
        int x = 212 - left + j * (w + 14);
        if (access.active && !detail) {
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

    void hero(Item m) {
      if (m == null) {
        txt(
            loading ? "Chargement…" : blocked ? "Catalogue indisponible" : "Aucun titre disponible",
            211,
            190,
            30,
            white,
            970);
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
      String desc = m.app ? "Maintiens OK pour gérer tes favoris" : m.input ? "" : m.desc;
      if (blocked && page == 0 && library.isEmpty())
        desc =
            "Autorise l’accès aux programmes TV dans les réglages Android pour afficher les"
                + " titres.";
      else if (page == 4 && saved().isEmpty())
        desc = "Sélectionne un titre puis appuie sur Menu ou utilise le bouton + Ma liste.";
      lines(desc, 212, 177, 550, 17, 2);
      pill(
          m.input ? "Afficher l’entrée" : m.app ? "Ouvrir" : "Voir la fiche",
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
      c.restore();
    }

    void search() {
      txt("Recherche", 210, 53, 30, white, 300);
      txt(query.isEmpty() ? "Un titre…" : query, 450, 54, 24, gold, 700);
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
              first(m.sources.get(source).synopsis, m.desc),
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
          access.add(
              592,
              "Source suivante",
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
        lines(first(m.sources.get(source).synopsis, m.desc), 146, 182, 950, 22, 14);
        txt("↑ ↓  Lire     Retour  Fermer", 146, 631, 18, gold, 800);
        return;
      }
      Item s = m.sources.get(source);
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
      if (!m.desc.isEmpty()) pill("Synopsis complet", 483, 554, 601, detailAction == 2);
      txt("Retour   Fermer", 483, 635, 17, muted, 450);
    }

    void linesTitle(String title) {
      List<String> l = wrap(title, 600, 30);
      for (int i = 0; i < Math.min(2, l.size()); i++)
        txt(l.get(i), 483, 155 + i * 34, 30, white, 663);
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
      long ms = SystemClock.uptimeMillis() - changed;
      zoom = prefs.getBoolean("motion", true) ? 1 + .025f * Math.min(1, ms / 140f) : 1;
      if (ms < 140 && zone == 0 && !detail && prefs.getBoolean("motion", true))
        postInvalidateOnAnimation();
      if (page == 7) search();
      else if (page == 8) {
        txt("Réglages", 219, 104, 39, white, 800);
        String[] opts = {
          "Texte agrandi     " + (prefs.getBoolean("large", true) ? "Oui" : "Non"),
          "Animations     " + (prefs.getBoolean("motion", true) ? "Oui" : "Non"),
          "Menu rétractable     " + (prefs.getBoolean("compact", true) ? "Oui" : "Non"),
          "Affiches grand format     " + (prefs.getBoolean("roomy", false) ? "Oui" : "Non"),
          "Toujours afficher KAME au réveil     "
              + (prefs.getBoolean(HomeKeyService.WAKE, false) ? "Oui" : "Non"),
          "Réglages de la TV"
        };
        for (int i = 0; i < opts.length; i++)
          pill(opts[i], 220, 160 + 66 * i, 575, zone == 0 && action == i);
      } else {
        hero(item());
        if (!rows.isEmpty()) {
          rail(row, 309);
          if (row + 1 < rows.size()) rail(row + 1, current().tall ? 588 : 511);
        }
      }
      if (compact) {
        box(0, 0, 91, 720, 0, 0xff0d1626);
        txt("K", 33, 60, 35, gold, 48);
        for (int i = 0; i < nav.length; i++) {
          int y = 125 + i * 52;
          if (i == page) box(17, y, 56, 43, 12, 0xff30384a);
          if (i == 7) {
            p.setColor(i == page ? gold : muted);
            p.setStrokeWidth(2.7f);
            p.setStyle(Paint.Style.STROKE);
            c.drawCircle(43, y + 19, 8, p);
            c.drawLine(49, y + 25, 56, y + 32, p);
            p.setStyle(Paint.Style.FILL);
          } else txt(symbols[i], 33, y + 30, 23, i == page ? gold : muted, 43);
        }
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
        txt(clock, 26, 665, 25, white, 150);
      }
      if (!detail && access.active)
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
          moving
              ? "← →   Déplacer       OK   Terminer"
              : page == 8
                  ? "↑ ↓   Options       OK   Modifier       Retour   Menu"
                  : zone == 3
                      ? "← →   Actions       OK   Valider       ↓   Retour à la carte"
                      : page == 7
                          ? "↑ ↓   Clavier / résultats      OK   Sélectionner      Retour   Menu"
                          : zone == 1
                              ? "↑ ↓   Rubriques       OK   Ouvrir       Retour   "
                                  + (page == 0 ? "Quitter" : "Accueil")
                              : "Retour   Menu       ↑ ↓   Rangées       ← →   Parcourir       OK  "
                                  + " Ouvrir"
                                  + (page < 5 && item() != null && !item().app
                                      ? "       Menu   Ma liste"
                                      : item() != null && item().app
                                          ? "       OK long   Favoris"
                                          : ""),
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
