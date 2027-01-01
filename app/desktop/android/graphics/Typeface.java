package android.graphics;

public class Typeface {
  int style;

  public static Typeface create(String name, int style) {
    Typeface face = new Typeface();
    face.style = name.endsWith("medium") ? java.awt.Font.BOLD : java.awt.Font.PLAIN;
    return face;
  }
}
