package local.kame.cinema;

import static local.kame.cinema.RemoteTest.*;

import android.app.Activity;
import java.util.*;

public final class PinPanelTest {
  private static final class TestHome extends Home {
    int retries;

    @Override
    void retryInputs() {
      retries++;
      beginInputs();
    }
  }

  static void coldInputs() throws Exception {
    Activity.files.clear();
    TestHome home = new TestHome();
    h = home;
    h.global = h.getSharedPreferences("kame", 0);
    h.selectProfile(0);
    h.screen = h.new Screen();
    h.go(6);
    h.beginInputs();
    draw(null);
    assert h.loading && h.inputsSettling && h.item() == null;
    assert h.screen.access.targets.get(522).click == null;
    keys(OK);
    assert home.retries == 0 && h.zone == 0;
    h.publishInputs(null, false);
    draw("entrees-echec");
    assert h.inputsFailed && h.layout.pins.isEmpty();
    assert h.screen.access.targets.get(522).label.contains("Réessayer");
    keys(OK);
    assert home.retries == 1 && h.zone == 0 && h.inputsSettling;
    h.publishInputs(Collections.emptyList(), false);
    draw(null);
    assert h.screen.access.targets.get(522).label.contains("Aucune entrée");
    Runnable retry = h.screen.access.targets.get(522).click;
    retry.run();
    assert home.retries == 2 && h.inputsSettling;
    Home.Item console = console("ps5", "PlayStation 5");
    Home.Item port = console("port", "HDMI 4");
    h.publishInputs(Arrays.asList(console, port), true);
    assert h.loading && h.item() == console && h.confirmedInput(console);
    retry.run();
    assert home.retries == 2; // The empty state no longer exists.
    h.pin(console);
    h.go(0);
    assert h.loading && h.item() == console;
    h.inputRemoved("ps5");
    assert h.item().state == -1 && h.item().title.equals(console.title);
    assert !h.confirmedInput(console) && h.confirmedInput(port);
    orderIs("input:ps5");
    h.publishInputs(Collections.singletonList(port), false);
    assert h.item() == null;
    h.publishInputs(Arrays.asList(port, console), false);
    assert h.loading && h.item() == console;
    orderIs("input:ps5");
  }

  static Home.Item console(String id, String label) {
    Home.Item input = new Home.Item();
    input.input = true;
    input.title = label;
    input.id = id;
    input.state = 1;
    input.extra = "En veille";
    return input;
  }

  static void orderIs(String... expected) {
    assert new ArrayList<>(h.layout.pins).equals(Arrays.asList(expected));
    HomeLayout saved = new HomeLayout("", h.prefs.getString("pins22", ""));
    saved.loadPinNames(h.prefs.getString("pinNames23", ""));
    assert new ArrayList<>(saved.pins).equals(Arrays.asList(expected));
    assert saved.pinNames.equals(h.layout.pinNames);
  }

  static void wake() throws Exception {
    Activity.files.clear();
    start();
    Home.Item play = console("old", "PlayStation 5");
    h.publishInputs(Collections.singletonList(play), true);
    h.go(6);
    h.pin(h.apps.get(0));
    h.pin(play);
    h.go(0);
    keys(RIGHT);
    assert h.item() == play && h.confirmedInput(play);
    h.beginInputs();
    assert !h.confirmedInput(play) && h.item().state == -1;
    h.launch(play); // A stale event references the REAL item from the last session.
    keys(OK);
    h.publishInputs(Collections.emptyList(), true);
    assert h.item().title.equals("PlayStation 5") && h.item().state == -1;
    h.publishInputs(null, false);
    assert h.item().state == -2 && h.item().extra.contains("Réessayer");
    draw("entree-indisponible");
    keys(OK);
    h.beginInputs();
    h.publishInputs(Collections.singletonList(play), true);
    assert h.confirmedInput(play) && h.item() == play;
    h.publishInputs(Collections.emptyList(), false);
    assert h.pinned().size() == 1;
    // Simulate process recreation and an HDMI lookup that has not finished yet.
    start();
    h.inputs.clear();
    h.beginInputs();
    assert h.pinned().size() == 2 && h.pinned().get(1).title.equals(play.title);
    h.publishInputs(Collections.emptyList(), false);
    assert h.pinned().size() == 1;
  }

  static void editor() throws Exception {
    h.go(8);
    assert HomeStatus.service(h).equals("À vérifier");
    assert HomeStatus.summary(h).contains("au réveil désactivé");
    h.global.edit().putBoolean("homeOnWake", true).apply();
    assert HomeStatus.summary(h).contains("au réveil activé");
    h.action = Home.PINS;
    keys(OK);
    assert h.pinPanel != null;
    keys(DOWN);
    draw("gerer-epingles");
    assert h.screen.access.targets.get(7001).label.contains("PlayStation 5");
    keys(OK, OK, UP);
    draw("deplacer-epingle");
    orderIs("app:com.demo.a", "input:old");
    keys(BACK);
    orderIs("app:com.demo.a", "input:old");
    keys(OK, OK, LEFT, OK);
    orderIs("input:old", "app:com.demo.a");
    keys(OK, DOWN, DOWN, OK); // No other input available, keep actions open.
    Home.Item other = console("other", "Nouvelle console");
    h.publishInputs(Collections.singletonList(other), false);
    keys(OK, OK);
    draw("reassocier-epingle");
    h.publishInputs(Collections.emptyList(), false);
    keys(DOWN, OK);
    orderIs("input:old", "app:com.demo.a");
    h.publishInputs(Collections.singletonList(other), false);
    keys(OK, OK);
    h.inputRemoved("other");
    h.publishInputs(Collections.singletonList(console("other", "Nouvelle console")), false);
    keys(RIGHT, OK);
    orderIs("input:old", "app:com.demo.a");
    keys(OK, OK, RIGHT, OK);
    orderIs("input:other", "app:com.demo.a");
    h.publishInputs(Collections.emptyList(), false);
    keys(OK, DOWN, DOWN, DOWN, OK, OK); // The default is cancel.
    orderIs("input:other", "app:com.demo.a");
    keys(OK, DOWN, OK);
    orderIs("app:com.demo.a");
    keys(BACK);
    assert h.pinPanel == null;
    h.selectProfile(1);
    assert h.layout.pins.isEmpty() && h.layout.pinNames.isEmpty();
    h.selectProfile(0);
    orderIs("app:com.demo.a");
  }

  public static void main(String[] args) throws Exception {
    coldInputs();
    wake();
    editor();
    System.out.println(
        "PinPanelTest OK (cold retry, catalog delay, hotplug, offline edit, reorder, profiles)");
  }
}
