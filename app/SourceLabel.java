package local.kame.cinema;

final class SourceLabel {
  static String format(String provider, String season, String episode, int index, int count) {
    StringBuilder text = new StringBuilder(provider);
    if (!season.isEmpty()) text.append(", saison ").append(season);
    if (!episode.isEmpty()) text.append(", épisode ").append(episode);
    return text.append(", source ").append(index + 1).append(" sur ").append(count).toString();
  }

  private String previous;

  // A new detail screen establishes a baseline. Only subsequent changes are announced.
  boolean changed(String current) {
    boolean changed = previous != null && current != null && !previous.equals(current);
    previous = current;
    return changed;
  }
}
