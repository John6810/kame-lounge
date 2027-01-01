package android.graphics;

import java.awt.Color;

public class LinearGradient extends Shader {
  public LinearGradient(float x, float y, float a, float b, int start, int end, TileMode mode) {
    paint = new java.awt.GradientPaint(x, y, new Color(start, true), a, b, new Color(end, true));
  }
}
