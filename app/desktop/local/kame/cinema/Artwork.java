package local.kame.cinema;

import android.graphics.Bitmap;

// No image loader, package manager or device backend in desktop checks.
final class Artwork {
  Artwork(Home home) {}

  String status() {
    return "Simulation PC";
  }

  final java.util.Map<String, Bitmap> fixtures = new java.util.HashMap<>();

  Bitmap get(String key) {
    return fixtures.get(key);
  }

  final java.util.Set<String> visible = new java.util.LinkedHashSet<>();
  final java.util.Set<String> idle = new java.util.LinkedHashSet<>();

  void begin(Home.Item item) {
    visible.clear();
    idle.clear();
    warm(item);
  }

  void warm(Home.Item item) {
    if (item != null && !item.art.isEmpty()) visible.add(item.art);
  }

  void display() {}

  void preload(java.util.List<Home.Item> items) {
    for (Home.Item item : items) if (!visible.contains(item.art)) idle.add(item.art);
  }

  void pause() {}

  void resume() {}

  void shutdownNow() {}

  void trimCache() {}
}
