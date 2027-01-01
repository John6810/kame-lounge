package local.kame.cinema;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class FavoriteMoveTest {
  public static void main(String[] args) {
    List<String> saved = new ArrayList<>(Arrays.asList("x", "a", "y", "b", "c", "z"));
    List<String> visible = Arrays.asList("a", "b", "c");
    FavoriteMove<String> move = new FavoriteMove<>(saved, visible, 0, s -> s);
    assert move.step(-1) == 0;
    assert move.step(1) == 1;
    assert move.step(1) == 2;
    assert move.step(1) == 2;
    assert move.step(0) == 2;
    assert move.preview().equals(Arrays.asList("b", "c", "a"));
    assert move.original().equals(Arrays.asList("a", "b", "c"));
    assert move.startIndex == 0;
    assert saved.equals(Arrays.asList("x", "a", "y", "b", "c", "z"));
    FavoriteMove<String> retry =
        new FavoriteMove<>(saved, move.original(), move.startIndex, s -> s);
    assert retry.commit().equals(saved);
    retry.step(1);
    retry.step(1);
    assert retry.commit().equals(Arrays.asList("x", "b", "y", "c", "a", "z"));
    assert retry.step(-1) == 1;
    assert retry.commit().equals(Arrays.asList("x", "b", "y", "a", "c", "z"));
    assert retry.step(-1) == 0;
    assert retry.commit().equals(saved);
    FavoriteMove<String> stale = new FavoriteMove<>(saved, Arrays.asList("a", "d"), 0, s -> s);
    stale.step(1);
    assert stale.commit().equals(saved);
    System.out.println("FavoriteMoveTest OK");
  }
}
