package local.kame.cinema;

import android.graphics.Bitmap;
import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.util.Random;

// Original, procedural landscape fixtures. No network, no Android content provider.
final class Scenery {
  private static final int[][] PALETTES = {
    {0x151832, 0x695187, 0xff9868, 0xffecc1, 0x100f27},
    {0x132d45, 0x28999c, 0xd5eeba, 0xe9fffb, 0x062039},
    {0x2b111e, 0xa82c34, 0xffb05a, 0xffedd5, 0x1d0f18},
    {0x070b28, 0x28468d, 0xd593bb, 0xcdf7ff, 0x0d1024},
    {0x211533, 0x674260, 0xe28da1, 0xffd5aa, 0x151022},
    {0x042234, 0x206889, 0x99d1f6, 0xf0fbf9, 0x031a26}
  };

  static Bitmap landscape(int n) {
    int[] p = PALETTES[n % PALETTES.length];
    BufferedImage image = new BufferedImage(1080, 620, BufferedImage.TYPE_INT_RGB);
    Graphics2D g = image.createGraphics();
    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
    Random rng = new Random(217 + n);
    g.setPaint(
        new LinearGradientPaint(
            0,
            0,
            0,
            620,
            new float[] {0f, .35f, .62f, 1f},
            new Color[] {new Color(p[0]), new Color(p[1]), new Color(p[2]), new Color(p[4])}));
    g.fillRect(0, 0, 1080, 620);
    for (int i = 0; i < 320; i++) {
      g.setColor(new Color(255, 255, 255, rng.nextInt(180)));
      g.fillOval(rng.nextInt(1080), rng.nextInt(230), 2, 2);
    }
    int sunX = n % 2 == 0 ? 732 : 602, sunY = 201 + 20 * (n % 3), radius = n == 0 ? 104 : 69;
    g.setPaint(
        new RadialGradientPaint(
            sunX,
            sunY,
            radius * 2.7f,
            new float[] {0, .44f, 1},
            new Color[] {
              new Color(p[3]), new Color(p[2] | 0x5c000000, true), new Color(p[2], true)
            }));
    g.fillRect(0, 0, 1080, 620);
    g.setColor(new Color(p[3]));
    g.fillOval(sunX - radius, sunY - radius, radius * 2, radius * 2);
    g.setColor(new Color(p[1] | 0x69000000, true));
    for (int i = 0; i < 16; i++)
      g.fillRoundRect(
          350 + rng.nextInt(690),
          127 + rng.nextInt(170),
          22 + rng.nextInt(136),
          1 + rng.nextInt(5),
          4,
          4);
    for (int j = 0; j < 4; j++) {
      int y = 290 + j * 55;
      g.setColor(new Color((p[4] & 0x00ffffff) | ((72 + 60 * j) << 24), true));
      Polygon ridge = new Polygon();
      ridge.addPoint(0, 620);
      for (int x = 0; x <= 1100; x += 10) {
        double dy = 58 * Math.sin(x * .009 + j + n) + 32 * Math.sin(x * .023 + j * 7);
        int height = (int) (y + dy + rng.nextInt(14));
        ridge.addPoint(x, height);
        if (j == 2 && n % 2 == 1) g.fillRect(x, height - rng.nextInt(110), 13, 146);
        if (j == 3 && n % 2 == 0) {
          int tall = 18 + rng.nextInt(76);
          g.fillPolygon(
              new int[] {x - 12, x, x + 12},
              new int[] {height + 20, height - tall, height + 20},
              3);
        }
      }
      ridge.addPoint(1100, 620);
      g.fillPolygon(ridge);
    }
    g.setColor(new Color(p[4]));
    if (n % 2 == 0) {
      int a = 847;
      g.fillPolygon(new int[] {a - 18, a + 18, a + 35, a - 35}, new int[] {245, 245, 453, 453}, 4);
      g.fillRect(a - 26, 233, 52, 10);
      g.fillRect(a - 29, 303, 58, 8);
      g.fillPolygon(new int[] {a - 29, a, a + 29}, new int[] {208, 184, 208}, 3);
      g.fillRect(a - 2, 165, 4, 26);
      for (int x = a - 19; x <= a + 20; x += 12) g.fillRect(x, 206, 3, 33);
      g.setColor(new Color(p[3]));
      g.fillRect(a - 5, 262, 9, 14);
      g.fillRect(a - 12, 348, 8, 18);
    }
    g.setStroke(new BasicStroke(3f));
    g.setColor(new Color(p[4]));
    for (int i = 0; i < 7; i++) {
      int x = 580 + rng.nextInt(180), y = 100 + rng.nextInt(100), w = 6 + rng.nextInt(11);
      g.draw(new QuadCurve2D.Float(x - w, y - 5, x - 3, y - 5, x, y));
      g.draw(new QuadCurve2D.Float(x, y, x + 2, y - 6, x + w, y - 8));
    }
    g.dispose();
    return new Bitmap(image);
  }
}
