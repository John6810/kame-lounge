package local.kame.cinema;

import android.graphics.Bitmap;

// No image loader, package manager or device backend in desktop checks.
final class Artwork {
  Artwork(Home home) {}

  final java.util.Map<String, Bitmap> fixtures = new java.util.HashMap<>();

  Bitmap get(String key) {
    return fixtures.get(key);
  }

  void begin(Home.Item item) {}

  void warm(Home.Item item) {}

  void display() {}

  void preload(java.util.List<Home.Item> items) {}

  void pause() {}

  void resume() {}

  void shutdownNow() {}

  void trimCache() {}
}
