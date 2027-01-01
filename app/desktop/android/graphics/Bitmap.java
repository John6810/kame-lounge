package android.graphics;

import java.awt.image.BufferedImage;

// In-memory fixture supplied by the PC checks. Never used by the APK.
public final class Bitmap {
  final BufferedImage picture;

  public Bitmap(BufferedImage picture) {
    this.picture = picture;
  }

  public int getWidth() {
    return picture.getWidth();
  }

  public int getHeight() {
    return picture.getHeight();
  }

  public Bitmap posterFixture() {
    return new Bitmap(picture.getSubimage(520, 0, 410, 620));
  }
}
