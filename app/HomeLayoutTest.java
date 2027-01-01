package local.kame.cinema;

import static local.kame.cinema.HomeLayout.Shelf.*;

import java.util.*;

public class HomeLayoutTest {
  public static void main(String[] args) {
    HomeLayout layout = new HomeLayout("", "");
    assert layout.order.equals(Arrays.asList(values()));
    assert layout.move(0, -1) == 0;
    assert layout.move(0, 1) == 1;
    assert layout.move(1, 1) == 2;
    layout.toggle(2);
    assert layout.hidden.contains(PINS);
    assert layout.togglePin("app:test.app");
    assert layout.togglePin("input:HDMI,1/Écran");
    HomeLayout again = new HomeLayout(layout.encodeRows(), layout.encodePins());
    assert again.order.equals(layout.order);
    assert again.hidden.equals(layout.hidden);
    assert Arrays.equals(layout.pins.toArray(), again.pins.toArray());
    again.resetRows();
    assert again.hidden.isEmpty() && again.order.equals(Arrays.asList(values()));
    assert again.pins.equals(layout.pins);
    assert !again.togglePin("app:test.app");
    assert again.pins.contains("input:HDMI,1/Écran");
    String invalid = "NEXT,-NEXT,SOMETHING,-LIST,,";
    again = new HomeLayout(invalid, "bad!," + again.encodePins());
    assert again.order.get(0) == NEXT && again.order.size() == values().length;
    assert again.hidden.equals(Collections.singleton(LIST));
    assert again.pins.size() == 1;
    String port = "input:HDMI,1/Écran";
    assert again.rememberPin(port, "Console, HDMI 1 : salon");
    assert !again.rememberPin("app:unknown", "Ignore");
    assert !again.rememberPin(port, "Console, HDMI 1 : salon");
    String namesEncoded = again.encodePinNames();
    again.loadPinNames("bad:!,," + namesEncoded);
    assert again.pinNames.get(port).equals("Console, HDMI 1 : salon");
    assert again.togglePin("app:test.app");
    assert !again.replacePin(port, "app:test.app", "Écran");
    assert again.replacePin(port, "input:2", "PS5");
    assert new ArrayList<>(again.pins).equals(Arrays.asList("input:2", "app:test.app"));
    assert !again.pinNames.containsKey(port);
    assert again.pinNames.get("input:2").equals("PS5");
    assert !again.togglePin("input:2") && again.pinNames.isEmpty();
    Set<String> names = new HashSet<>();
    for (int i = 0; i < HomeLayout.PROFILES; i++) assert names.add(HomeLayout.file(i));
    assert HomeLayout.file(0).equals("kame");
    assert HomeLayout.file(100).equals("kame") && HomeLayout.file(-1).equals("kame");
    System.out.println("HomeLayoutTest OK");
  }
}
