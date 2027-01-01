package android.graphics;

import java.awt.Font;
import java.awt.font.FontRenderContext;

public class Paint {
  public enum Style {
    FILL,
    STROKE
  }

  private static final FontRenderContext context = new FontRenderContext(null, true, true);
  Style style = Style.FILL;
  Typeface face = new Typeface();
  Shader shader;
  float width = 1, size = 16;
  int color;

  public Paint(int flags) {}

  public void setAlpha(int a) {
    color = (color & 0x00ffffff) | a << 24;
  }

  public void setColor(int c) {
    color = c;
  }

  public void setStyle(Style s) {
    style = s;
  }

  public void setStrokeWidth(float w) {
    width = w;
  }

  public Shader setShader(Shader s) {
    return shader = s;
  }

  public Typeface setTypeface(Typeface f) {
    return face = f;
  }

  public void setTextSize(float s) {
    size = s;
  }

  Font font() {
    return new Font("Segoe UI", face.style, Math.round(size));
  }

  public int breakText(String text, boolean forward, float width, float[] measuredWidth) {
    Font f = font();
    int n = text.length();
    while (n > 0 && f.getStringBounds(text, 0, n, context).getWidth() > width) n--;
    return n;
  }
}
