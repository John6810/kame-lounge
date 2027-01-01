package local.kame.cinema;

import android.graphics.Bitmap;

// No image loader, package manager or device backend in desktop checks.
final class Artwork {
  Artwork(Home home) {}

  Bitmap get(String key) {
    return null;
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
