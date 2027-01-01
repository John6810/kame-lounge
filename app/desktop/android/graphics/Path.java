package android.graphics;

import java.awt.geom.RoundRectangle2D;

public class Path {
  public enum Direction {
    CW
  }

  RoundRectangle2D.Float shape;

  public void rewind() {
    shape = null;
  }

  public void addRoundRect(float l, float t, float r, float b, float rx, float ry, Direction d) {
    shape = new RoundRectangle2D.Float(l, t, r - l, b - t, 2 * rx, 2 * ry);
  }
}
