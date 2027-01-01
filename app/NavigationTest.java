package local.kame.cinema;

public final class NavigationTest {
  static void check(boolean condition) {
    if (!condition) throw new AssertionError();
  }

  public static void main(String[] args) {
    Navigation nav = new Navigation();
    nav.page(5).row = new Navigation.Position(1, "Toutes");
    nav.page(5).cards.put("Toutes", new Navigation.Position(2, "app"));
    nav.page(0).cards.put("Toutes", new Navigation.Position(0, "other"));
    check(nav.page(5).row.resolve(2, i -> i == 0 ? "Toutes" : "Favoris") == 0);
    Navigation.Position p = nav.page(5).cards.get("Toutes");
    check(p.resolve(3, i -> i == 1 ? "app" : "other") == 1);
    check(p.resolve(2, i -> "other") == 1);
    check(
        p.resolve(
                0,
                i -> {
                  throw new AssertionError();
                })
            == 0);
    check(nav.page(0).cards.get("Toutes").index == 0);
    check(Navigation.stride(0) == 1 && Navigation.stride(6) == 2 && Navigation.stride(16) == 4);
    check(Navigation.movable("Favoris") && Navigation.movable("Applications favorites"));
    check(!Navigation.movable("Toutes les applications"));
    check(
        Navigation.actions(false, false) == 2
            && Navigation.actions(true, true) == 4
            && Navigation.actions(true, false) == 3);
    Navigation.Hold h = new Navigation.Hold();
    h.start(23, "A");
    check(h.release(23, "A") && !h.release(23, "A"));
    h.start(66, "A");
    check(h.show("A") && !h.show("A") && !h.release(66, "A"));
    h.start(23, "A");
    check(!h.show("B") && !h.release(23, "B"));
    h.start(23, "A");
    h.cancel();
    check(!h.show("A") && !h.release(23, "A"));
    System.out.println("NavigationTest OK");
  }
}
