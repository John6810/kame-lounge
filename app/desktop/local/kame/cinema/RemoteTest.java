package local.kame.cinema;

import static android.view.KeyEvent.*;

import android.app.Activity;
import android.graphics.Canvas;
import java.io.File;
import java.util.*;
import javax.imageio.ImageIO;

// Run Home's actual key routing, preferences logic and drawing code against PC-only adapters.
public class RemoteTest {
  static final int OK = KEYCODE_DPAD_CENTER,
      LEFT = KEYCODE_DPAD_LEFT,
      RIGHT = KEYCODE_DPAD_RIGHT,
      UP = KEYCODE_DPAD_UP,
      DOWN = KEYCODE_DPAD_DOWN,
      BACK = KEYCODE_BACK,
      MENU = KEYCODE_MENU;
  static Home h;
  static final String ORIGINAL = "com.demo.a,com.demo.absent,com.demo.b,com.demo.c";

  static Home.Item episode(int n) {
    Home.Item s = new Home.Item();
    s.title = "Le ciel de minuit";
    s.normalized = Home.norm(s.title);
    s.pkg = Home.J;
    s.link = "demo:serie";
    s.type = 3;
    s.kind = n == 4 ? 0 : 1;
    s.season = "2";
    s.ep = "" + n;
    s.desc = "Une série de démonstration";
    return s;
  }

  static void start() {
    h = new Home();
    h.global = h.getSharedPreferences("kame", 0);
    h.selectProfile(h.global.getInt("profile22", 0));
    h.screen = h.new Screen();
    for (String id : Arrays.asList("a", "b", "c")) {
      Home.Item m = new Home.Item();
      m.app = true;
      m.title = "Application " + id.toUpperCase(Locale.ROOT);
      m.pkg = "com.demo." + id;
      h.apps.add(m);
    }
    Home.Item hdmi = new Home.Item();
    hdmi.id = "tv.testing/hdmi,1";
    hdmi.title = "Console • HDMI 1";
    hdmi.state = 0;
    hdmi.extra = "Connectée";
    hdmi.input = true;
    h.inputs.add(hdmi);
    loadCatalog();
  }

  static void loadCatalog() {
    List<Home.Item> items = Arrays.asList(episode(4), episode(5), episode(4));
    h.library.clear();
    for (List<Home.Item> group : Catalog.groups(items)) {
      Home.Item m = group.get(0);
      m.sources = group;
      h.library.add(m);
    }
    h.catalogIndex = new Catalog.Index(items);
    h.loading = false;
    h.resolveList();
    h.restoreRows();
  }

  static void keys(int... codes) {
    for (int key : codes) {
      assert h.press(key, 0);
      h.refresh();
    }
  }

  static void draw(String name) throws Exception {
    android.os.SystemClock.advanceFrame();
    Canvas frame = new Canvas();
    h.screen.onDraw(frame);
    frame.dispose();
    if (name != null) {
      File dir = new File("apercus");
      if (!dir.isDirectory() && !dir.mkdirs()) throw new IllegalStateException();
      ImageIO.write(frame.image, "png", new File(dir, name + ".png"));
    }
  }

  static void favorites() throws Exception {
    h.go(5);
    keys(MENU, RIGHT, OK, RIGHT, RIGHT);
    assert h.move != null && h.item().pkg.endsWith(".a") && h.current().index == 2;
    assert h.prefs.getString("fav", "").equals(ORIGINAL);
    keys(BACK);
    assert h.move == null && h.current().index == 0 && h.item().pkg.endsWith(".a");
    start();
    assert h.prefs.getString("fav", "").equals(ORIGINAL);
    h.go(5);
    keys(MENU, RIGHT, OK, RIGHT);
    draw("favoris");
    assert h.screen.access.targets.size() == 4;
    assert h.screen.access.targets.get(412).label.contains("position 2 sur 3");
    h.screen.access.targets.get(413).click.run();
    assert h.move == null && h.current().index == 0;
    keys(MENU, RIGHT, OK, RIGHT);
    draw(null);
    h.screen.access.targets.get(411).click.run();
    draw(null);
    h.screen.access.targets.get(412).click.run();
    start();
    assert h.prefs.getString("fav", "").equals("com.demo.b,com.demo.absent,com.demo.c,com.demo.a");
    h.go(5);
    keys(MENU, RIGHT, OK, RIGHT);
    h.onStop();
    assert h.move == null && h.item().pkg.endsWith(".b");
    keys(MENU, RIGHT, RIGHT, OK);
    assert h.layout.pins.contains("app:com.demo.b");
    h.go(6);
    keys(MENU, OK);
    assert h.layout.pins.size() == 2;
    h.go(0);
    assert h.current().title.equals("Épinglés") && h.item().app;
    keys(RIGHT);
    assert h.item().input;
    draw("epingles");
    Home.Item console = h.item();
    Home.Item port = new Home.Item();
    port.input = true;
    port.id = "raw-hdmi";
    port.title = "HDMI 1";
    port.state = 1;
    h.publishInputs(Collections.singletonList(port), true);
    assert h.current().list.size() == 2 && h.item().id.equals(console.id);
    assert h.item().state == -1 && h.item().extra.equals("Détection…");
    keys(OK);
    h.publishInputs(Collections.singletonList(console), true);
    assert h.item() == console && h.item().state == 0;
    h.go(6);
    h.publishInputs(Collections.singletonList(port), true);
    assert h.item() == port;
    h.publishInputs(Collections.singletonList(console), true);
    assert h.item() == console;
    h.go(0);
    h.publishInputs(Collections.emptyList(), true);
    assert h.current().list.size() == 2;
    h.publishInputs(Collections.emptyList(), false);
    assert h.current().list.size() == 1 && h.layout.pins.size() == 2;
    start();
    assert h.current().list.size() == 2;
  }

  static void layoutAndProfiles() throws Exception {
    h.go(8);
    keys(DOWN);
    draw("reglages");
    keys(OK, RIGHT, RIGHT);
    draw(null);
    h.screen.access.targets.get(323).click.run();
    assert h.action == 3 && h.layout.hidden.isEmpty();
    draw(null);
    h.screen.access.targets.get(363).click.run();
    assert h.layout.hidden.contains(HomeLayout.Shelf.PICKS);
    assert h.layout.order.get(2) == HomeLayout.Shelf.PINS;
    draw("rangees");
    keys(BACK, UP, OK);
    draw("profils");
    keys(DOWN, OK);
    assert h.page == 0 && h.profile == 1 && h.layout.pins.isEmpty() && h.layout.hidden.isEmpty();
    assert h.saved().isEmpty() && h.option(Home.WAKE);
    keys(MENU);
    assert h.saved().size() == 1;
    keys(MENU);
    assert h.saved().isEmpty();
    h.go(8);
    keys(DOWN, DOWN, OK);
    assert !h.option(2);
    for (int i = 2; i < Home.WAKE; i++) keys(DOWN);
    keys(OK);
    assert !h.global.getBoolean("homeOnWake", true) && !h.prefs.contains("homeOnWake");
    keys(OK);
    h.go(5);
    keys(MENU, OK);
    h.record("com.demo.c");
    start();
    assert h.profile == 1 && !h.option(2) && h.order("recent").contains("com.demo.c");
    h.go(8);
    keys(OK, UP, OK);
    assert h.page == 0 && h.profile == 0 && h.option(2) && h.option(Home.WAKE);
    assert h.order("recent").isEmpty() && h.saved().size() == 1;
    assert h.layout.pins.size() == 2 && h.layout.hidden.contains(HomeLayout.Shelf.PICKS);
    assert h.layout.order.get(2) == HomeLayout.Shelf.PINS;
    h.editLayout();
    for (int i = 0; i < 7; i++) {
      if (!h.layout.hidden.contains(h.layout.order.get(i))) keys(OK);
      keys(DOWN);
    }
    h.go(0);
    assert h.item() == null;
    draw(null);
    assert h.screen.access.targets.get(520).rect.left == 119;
    keys(OK);
    assert h.settings == Home.ROWS;
    for (int i = 0; i < 7; i++) keys(DOWN);
    keys(OK);
    assert h.layout.hidden.isEmpty() && h.layout.pins.size() == 2;
    h.go(0);
    assert h.current().title.equals("Épinglés");
    keys(RIGHT, MENU, OK);
    assert h.layout.pins.size() == 1 && h.item().app;
  }

  static void details() throws Exception {
    assert h.item().ep.equals("4") && h.item().sub().contains("Ép. 4");
    keys(DOWN);
    assert h.item().ep.equals("5") && h.item().sub().contains("Ép. 5");
    keys(OK);
    assert h.detail && h.source == 1;
    draw(null);
    assert h.screen.access.targets.get(592).label.contains("épisode 5");
    h.screen.access.targets.get(592).click.run();
    draw(null);
    assert h.screen.announcement.toString().contains("épisode 4, source 1 sur 2");
    keys(RIGHT);
    draw(null);
    assert h.screen.announcement.toString().contains("épisode 5, source 2 sur 2");
    loadCatalog();
    assert h.detail && h.source == 1;
    keys(BACK);
  }

  public static void main(String[] args) throws Exception {
    Activity.files.clear();
    start();
    h.global
        .edit()
        .remove("list22")
        .putString("fav", ORIGINAL)
        .putBoolean("homeOnWake", true)
        .putBoolean("catalog21", true)
        .putStringSet("list", Collections.singleton(h.item().key))
        .apply();
    start();
    assert h.profile == 0 && h.saved().size() == 1;
    assert h.global.getStringSet("list", Collections.emptySet()).contains(h.item().key);
    assert h.global
        .getStringSet("list22", Collections.emptySet())
        .iterator()
        .next()
        .startsWith("k22:");
    details();
    favorites();
    layoutAndProfiles();
    for (int i = 0; i < h.nav.length; i++) {
      h.go(i);
      draw(null);
    }
    h.go(8);
    keys(OK, DOWN, DOWN, OK);
    h.blocked = true;
    h.prefs
        .edit()
        .remove("list22")
        .putStringSet("list", Collections.singleton("le ciel de minuit"))
        .apply();
    h.resolveList();
    assert h.saved().isEmpty() && !h.prefs.contains("list22");
    h.blocked = false;
    h.resolveList();
    assert h.saved().size() == 1;
    System.out.println(
        "RemoteTest OK (Home, TvAccess, profils, rangées, entrées, favoris, épisodes)");
  }
}
