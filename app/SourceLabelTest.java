package local.kame.cinema;

public class SourceLabelTest {
  public static void main(String[] args) {
    String first = SourceLabel.format("ADN", "2", "4", 0, 2);
    String next = SourceLabel.format("ADN", "2", "5", 1, 2);
    assert first.equals("ADN, saison 2, épisode 4, source 1 sur 2");
    assert next.equals("ADN, saison 2, épisode 5, source 2 sur 2");
    assert SourceLabel.format("Jellyfin", "", "", 1, 3).equals("Jellyfin, source 2 sur 3");
    assert SourceLabel.format("ADN", "", "7", 0, 2).equals("ADN, épisode 7, source 1 sur 2");
    SourceLabel changes = new SourceLabel();
    assert !changes.changed(first);
    assert changes.changed(next);
    assert !changes.changed(next);
    assert changes.changed(first);
    assert changes.changed(SourceLabel.format("ADN", "2", "4", 1, 2));
    assert !changes.changed(null);
    assert !changes.changed(next);
    System.out.println("SourceLabelTest OK");
  }
}
