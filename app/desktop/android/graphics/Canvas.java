package android.graphics;

import java.awt.*;
import java.awt.Color;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.util.ArrayDeque;

// Mirror the subset used by Home.Screen. Desktop fonts and rasterization differ from Android.
public class Canvas {
  public final BufferedImage image = new BufferedImage(1280, 720, BufferedImage.TYPE_INT_RGB);
  final ArrayDeque<Graphics2D> stack = new ArrayDeque<>();
  Graphics2D g = image.createGraphics();

  public Canvas() {
    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
    g.setRenderingHint(
        RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
    g.setRenderingHint(
        RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
  }

  public int save() {
    stack.push(g);
    g = (Graphics2D) g.create();
    return stack.size();
  }

  public void restore() {
    g.dispose();
    g = stack.pop();
  }

  public void scale(float x, float y) {
    g.scale(x, y);
  }

  public void scale(float x, float y, float a, float b) {
    g.translate(a, b);
    g.scale(x, y);
    g.translate(-a, -b);
  }

  public void translate(float x, float y) {
    g.translate(x, y);
  }

  public boolean clipPath(Path p) {
    g.clip(p.shape);
    return true;
  }

  public boolean clipRect(float x, float y, float right, float bottom) {
    g.clip(new Rectangle2D.Float(x, y, right - x, bottom - y));
    return !g.getClipBounds().isEmpty();
  }

  public void drawColor(int c) {
    g.setColor(new Color(c, true));
    g.fillRect(0, 0, 1280, 720);
  }

  public void drawBitmap(Bitmap b, Rect source, RectF target, Paint paint) {
    assert source == null;
    Composite old = g.getComposite();
    g.setComposite(AlphaComposite.SrcOver.derive(((paint.color >>> 24) & 255) / 255f));
    g.setRenderingHint(
        RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
    g.drawImage(
        b.picture,
        Math.round(target.l),
        Math.round(target.t),
        Math.round(target.r),
        Math.round(target.b),
        0,
        0,
        b.getWidth(),
        b.getHeight(),
        null);
    g.setComposite(old);
  }

  void shape(Shape s, Paint p) {
    g.setPaint(p.shader == null ? new Color(p.color, true) : p.shader.paint);
    if (p.style == Paint.Style.STROKE) {
      g.setStroke(new BasicStroke(p.width));
      g.draw(s);
    } else g.fill(s);
  }

  public void drawRoundRect(float x, float y, float r, float b, float rx, float ry, Paint p) {
    shape(new RoundRectangle2D.Float(x, y, r - x, b - y, rx * 2, ry * 2), p);
  }

  public void drawLine(float x, float y, float a, float b, Paint p) {
    shape(new Line2D.Float(x, y, a, b), p);
  }

  public void drawCircle(float x, float y, float r, Paint p) {
    shape(new Ellipse2D.Float(x - r, y - r, 2 * r, 2 * r), p);
  }

  public void drawText(String s, float x, float y, Paint p) {
    g.setFont(p.font());
    g.setColor(new Color(p.color, true));
    g.drawString(s, x, y);
  }

  public void dispose() {
    assert stack.isEmpty();
    g.dispose();
  }
}
